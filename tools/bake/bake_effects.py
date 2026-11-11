#!/usr/bin/env python3
"""Bakes the 2D effects the roster's rows name, from the raw game package, into what the plugin loads.

Reads split_3.apk as bake_roster.py does, and never runs anything from it. From it:

  assets/csv_logic/**               the rows and which effect each moment's column names
  assets/legacy_vfx/effects.json    effects and their timed components (W-16)
  assets/legacy_vfx/emitters.json   particle emitters
  assets/sc/<file>.sc, _<n>.sctx    clips, shapes and atlases

Writes under <out>:

  effects.json          rows' effect columns, effects, emitters; only what is drawn
  sc/fx_<file>.json     a file's clips, only what effects use. Named apart from the roster's bake,
  sc/fx_<file>_<n>.png  which it never touches, so that the two can be baked in either order
  effects-manifest.json versions, every source's hash, every output's hash, and what was not baked

Sound-only components are dropped here: sound is the audio bake's. Prefab, Filter and text components
are not drawn, and are counted in the manifest's "notDrawn" (docs/parity/effects.md). The output is
deterministic, and the source hashes must equal the lock's or the bake is refused.

Usage: bake_effects.py --xapk <file> --out <dir> --work <dir> --lock <file> [--write-lock]
"""
import argparse
import json
import os
import shutil
import sys
import zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import bake_roster as roster  # noqa: E402
from bake_roster import Refused, Rows, ScFile, number, read_sc, read_sctx, sc_path, short_sha, unpack, write_json  # noqa: E402

# The columns each kind's moments read: docs/findings/effects.md says when each fires.
COLUMNS = {
    "CHARACTER": (
        "SpawnEffect", "DeathEffect", "AttackStartEffect", "ProjectileEffect", "DamageEffect", "DamageEffectSpecial",
        "MoveEffect", "ContinuousEffect",
    ),
    "PROJECTILE": ("HitEffect", "TrailEffect", "DeathEffect"),
    "AEO": ("ScaledEffect", "LoopingEffect", "OneShotEffect"),
    "BUFF": ("ContinuousEffect", "PreContinuousEffect", "MarkEffect", "Effect", "HitEffect", "TopEffect", "RemoveEffect", "DeathEffectOverride"),
}
COLUMNS["BUILDING"] = COLUMNS["CHARACTER"]
# A buff's numbers its effects read (docs/findings/effects.md, "Status effects").
BUFF_NUMBERS = (
    "EffectScale", "ContinuousEffectScale", "PreContinuousEffectScale", "PreContinuousEffectExclusiveTime",
    "TopEffectVerticalOffset",
)
BUFF_FLAGS = ("LoopContinuousEffect",)
# A particle living this long is a tower's lasting ruin, which the arena draws (W-16).
RUIN_LIFE_MS = 100000
# The emitter fields the runtime reads, with the default a row without one means.
EMITTER_INTS = (
    "ParticleCount", "MinLife", "MaxLife", "ParticleMinInterval", "ParticleMaxInterval", "ParticleMinLife",
    "ParticleMaxLife", "ParticleMinAngle", "ParticleMaxAngle", "ParticleMinSpeed", "ParticleMaxSpeed",
    "ParticleMinRadius", "ParticleMaxRadius", "ParticleMinVelocityZ", "ParticleMaxVelocityZ", "ParticleGravity",
    "ParticleStartX", "ParticleStartZ", "ParticleStartXYAreaRadius", "StartScale", "EndScale", "RandomScale",
    "FadeInDuration", "FadeOutDuration", "Inertia", "RotateMinSpeed", "RotateMaxSpeed",
)
EMITTER_FLAGS = (
    "ParticleRandomAngle", "ParticleAngleRelativeToParent", "RotateToDirection", "LoopParticleClip",
    "PlayParticleClipOnce", "NoBounce", "StopOnBounce", "InverseSpeed", "ParticlesFollowParent",
)
# Fields read at load whose behaviour is not drawn: counted, so that a gap has a size.
EMITTER_NOT_DRAWN = (
    "Shadow", "TrailSWF", "ParticleMaxTailLength", "AngularSpeed", "FrameFromAngle", "ResourceFromAngle",
    "SpecialEffect", "Modifiers", "ParticleSpecificEmitter", "ParticleSpecificFollow",
)


class Bake:
    """What the rows reach: effects and emitters, with their clips held to what can be drawn."""

    def __init__(self, rows, emitters, load_sc):
        self.rows, self.source_emitters, self.load_sc = rows, emitters, load_sc
        self.effects, self.emitters = {}, {}
        self.gaps, self.not_drawn = [], {}

    def note(self, what):
        self.not_drawn[what] = self.not_drawn.get(what, 0) + 1

    def art(self, file_name, export, where):
        """The file's short name in the plugin if an export can be drawn, else None and a gap."""
        name = sc_path(file_name)
        try:
            why = self.load_sc(name).add_export(export)
        except KeyError:
            why = "no such file"
        if why:
            self.gaps.append({"where": where, "clip": export, "file": name, "why": why})
            return None
        return "fx_" + name[3:-3]

    def effect(self, name):
        """Takes an effect and all it reaches; False if it names nothing that draws."""
        if name in self.effects:
            return self.effects[name] is not None
        source = self.rows.effects.get(name)
        if source is None:
            self.gaps.append({"where": name, "why": "no such effect"})
            self.effects[name] = None
            return False
        self.effects[name] = None  # no cycles were found (W-16); this holds that if one appears
        parts = []
        for component in source.get("RenderableComponents") or []:
            part = self.component(name, component)
            if part is not None:
                parts.append(part)
        enemy = source.get("EnemyVersion")
        has_enemy = bool(enemy) and enemy != name and self.effect(enemy)
        if not parts and not has_enemy:
            return False
        value = {
            "parts": parts,
            "scale": number(source, "Scale", 100),
            "loop": bool(source.get("Loop")),
            "forcedMs": number(source, "ForcedLength"),
            "follow": bool(source.get("FollowParent")),
        }
        if has_enemy:
            value["enemy"] = enemy
        if source.get("ShakeScreen"):
            self.note("ShakeScreen")
        self.effects[name] = value
        return True

    def component(self, effect_name, component):
        kind = component.get("Type")
        at = number(component, "Time")
        layer = component.get("Layer") or "Ground"
        scale = number(component, "RenderableScale", 100)
        if kind == "SWF":
            if not (component.get("FileName") and component.get("ExportName")):
                return None  # sound only
            if component.get("TextInstanceName"):
                self.note("SWF text")
            sc = self.art(component["FileName"], component["ExportName"], effect_name)
            if sc is None:
                return None
            return {"sc": sc, "export": component["ExportName"], "timeMs": at, "layer": layer, "scale": scale}
        if kind == "ParticleEmitter":
            name = component.get("ParticleEmitterName")
            if component.get("EmitterReplaceType"):
                self.note("EmitterReplaceType")  # W-16's G6: what fills it is open
            if not name or not self.emitter(name):
                return None
            return {"emitter": name, "timeMs": at, "layer": layer, "scale": scale}
        if kind == "Effect":
            name = component.get("Effect")
            if not name or not self.effect(name):
                return None
            return {"effect": name, "timeMs": at, "layer": layer, "scale": scale}
        self.note(str(kind))  # Filter and Prefab
        return None

    def emitter(self, name):
        """Takes an emitter; False if it has nothing to spawn."""
        if name in self.emitters:
            return self.emitters[name] is not None
        source = self.source_emitters.get(name)
        self.emitters[name] = None
        if source is None:
            self.gaps.append({"where": name, "why": "no such emitter"})
            return False
        clips = []
        for file_name, export in zip(source.get("ParticleResource") or [], source.get("ParticleExportName") or []):
            sc = self.art(file_name, export, name)
            if sc is not None:
                clips.append([sc, export])
        enemy = source.get("EnemyVersion")
        has_enemy = bool(enemy) and enemy != name and self.emitter(enemy)
        if not clips and not has_enemy:
            return False
        value = {"clips": clips}
        for field in EMITTER_INTS:
            if source.get(field):
                value[field] = number(source, field)
        for field in EMITTER_FLAGS:
            if source.get(field):
                value[field] = True
        if has_enemy:
            value["enemy"] = enemy
        for field in EMITTER_NOT_DRAWN:
            if source.get(field):
                self.note("emitter " + field)
        self.emitters[name] = value
        return True


def is_ruin(emitter):
    return emitter.get("ParticleMinLife", 0) >= RUIN_LIFE_MS and emitter.get("ParticleCount") == 1


def reached_rows(rows, apk):
    """The rows the 2D forms reach, by the roster's own walk, and the towers and what they fire.

    No card reaches a tower, so its row and the projectile rows it fires are added: every tower a
    tower selection stands (bake_roster.tower_rows, tower_projectiles).
    """
    towers = roster.tower_rows(rows, apk)
    reached = set(towers) | set(roster.tower_projectiles(rows, towers))
    for form in rows.forms():
        walked = rows.walk(form["row"])
        if not walked["prefab"]:
            reached |= walked["rows"]
    return sorted(reached)


def row_value(rows, bake_state, name):
    """A row's kinds and effect columns, or None if it names no drawn effect."""
    value = {}
    for section, key in rows.by_name.get(name, ()):
        columns = COLUMNS.get(section)
        if columns is None:
            continue
        row = rows.merged((section, key))
        found = {}
        for column in columns:
            effect = row.get(column)
            if isinstance(effect, str) and effect and bake_state.effect(effect):
                found[column] = effect
        entry = {}
        if found:
            entry["columns"] = found
        if section == "PROJECTILE" and number(row, "ProjectileRange"):
            entry["flyingBody"] = True
        if section == "BUFF":
            numbers = {field: number(row, field) for field in BUFF_NUMBERS if row.get(field)}
            numbers.update({field: 1 for field in BUFF_FLAGS if row.get(field)})
            if found and numbers:
                entry["numbers"] = numbers
        if section in ("CHARACTER", "BUILDING"):
            projectile = row.get("Projectile")
            if isinstance(projectile, str) and projectile:
                entry["projectile"] = projectile.split(".")[-1]
            if row.get("LoopMoveEffect"):
                entry["loopMove"] = True
        if entry:
            value[section] = entry
    return value or None


def bake(args):
    os.makedirs(args.out, exist_ok=True)
    os.makedirs(args.work, exist_ok=True)
    apk_path = os.path.join(args.work, roster.INNER_APK)
    with zipfile.ZipFile(args.xapk) as package:
        size = package.getinfo(roster.INNER_APK).file_size
        if not os.path.exists(apk_path) or os.path.getsize(apk_path) != size:
            with package.open(roster.INNER_APK) as source, open(apk_path, "wb") as target:
                shutil.copyfileobj(source, target, 1 << 20)
    with zipfile.ZipFile(apk_path) as apk:
        run_bake(args, apk)


def run_bake(args, apk):
    rows = Rows(apk)
    fingerprint = json.loads(unpack(apk.read("assets/fingerprint.json")))
    emitters = json.loads(rows.read(apk, "assets/legacy_vfx/emitters.json"))
    sources, sc_files = {}, {}

    def load_sc(name):
        if name not in sc_files:
            data = apk.read("assets/" + name)
            sources["assets/" + name] = short_sha(data)
            sc_files[name] = ScFile(name, read_sc(data))
        return sc_files[name]

    state = Bake(rows, emitters, load_sc)
    table = {}
    for name in reached_rows(rows, apk):
        value = row_value(rows, state, name)
        if value:
            table[name] = value
    sources.update(rows.read_files)
    baked = []
    for name in sorted(sc_files):
        sc_file = sc_files[name]
        if not sc_file.exports:
            continue
        value, textures = sc_file.bake()
        atlases = []
        for texture in textures:
            path = sc_file.sc["atlases"][texture]
            if not path:
                raise Refused("%s: texture %d is not external" % (name, texture))
            sources["assets/sc/" + path] = short_sha(apk.read("assets/sc/" + path))
            atlases.append((texture, path))
        baked.append(("fx_" + name[3:-3], value, atlases))

    sources = dict(sorted(sources.items()))
    if args.write_lock:
        write_json(args.lock, {"dataVersion": roster.DATA_VERSION, "sources": sources}, compact=False)
    with open(args.lock, encoding="utf-8") as lock_file:
        lock = json.load(lock_file)
    if sources != lock["sources"]:
        changed = sorted(k for k in set(sources) | set(lock["sources"]) if sources.get(k) != lock["sources"].get(k))
        raise Refused("sources are not the lock's: %s" % changed[:12])

    sc_dir = os.path.join(args.out, "sc")
    os.makedirs(sc_dir, exist_ok=True)
    outputs = {}
    for short, value, atlases in baked:
        value["atlases"] = {}
        for texture, path in atlases:
            atlas_file = "%s_%d" % (short, texture)
            image = read_sctx(apk.read("assets/sc/" + path))[0]
            target = os.path.join(sc_dir, atlas_file + ".png")
            image.save(target, format="PNG", compress_level=6, optimize=False)
            with open(target, "rb") as written:
                outputs["sc/%s.png" % atlas_file] = short_sha(written.read())
            value["atlases"][str(texture)] = {"file": atlas_file + ".png", "width": image.width, "height": image.height}
        path = os.path.join(sc_dir, short + ".json")
        write_json(path, value, compact=True)
        with open(path, "rb") as written:
            outputs["sc/%s.json" % short] = short_sha(written.read())

    drawn_effects = {name: value for name, value in sorted(state.effects.items()) if value is not None}
    drawn_emitters = {name: value for name, value in sorted(state.emitters.items()) if value is not None}
    effects_path = os.path.join(args.out, "effects.json")
    write_json(
        effects_path,
        {
            "rows": table,
            "effects": drawn_effects,
            "emitters": drawn_emitters,
            "ruins": sorted(name for name, value in drawn_emitters.items() if is_ruin(value)),
        },
        compact=True,
    )
    with open(effects_path, "rb") as written:
        outputs["effects.json"] = short_sha(written.read())
    write_json(
        os.path.join(args.out, "effects-manifest.json"),
        {
            "dataVersionOfPackage": fingerprint.get("version"),
            "fingerprintSha": fingerprint.get("sha"),
            "package": os.path.basename(args.xapk),
            "dataVersion": lock["dataVersion"],
            "rowCount": len(table),
            "effectCount": len(drawn_effects),
            "emitterCount": len(drawn_emitters),
            "scFiles": len(baked),
            "notDrawn": dict(sorted(state.not_drawn.items())),
            "gaps": state.gaps,
            "sources": sources,
            "outputs": dict(sorted(outputs.items())),
        },
        compact=False,
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--xapk", required=True)
    parser.add_argument("--out", required=True)
    parser.add_argument("--work", required=True, help="where the inner package is unpacked; not output")
    parser.add_argument("--lock", required=True)
    parser.add_argument("--write-lock", action="store_true")
    args = parser.parse_args()
    try:
        bake(args)
    except Refused as refused:
        sys.exit("refused: %s" % refused)


if __name__ == "__main__":
    main()
