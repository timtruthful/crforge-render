#!/usr/bin/env python3
"""Bakes the 2D effects the roster's rows name, from the raw game package, into what the plugin loads.

Reads the asset split (`innerApk` in version.properties) as bake_roster.py does, and never runs
anything from it. From it:

  assets/csv_logic/**               the rows and which effect each moment's column names
  assets/legacy_vfx/effects.json    effects and their timed components (W-16)
  assets/legacy_vfx/emitters.json   particle emitters
  assets/sc/<file>.sc, _<n>.sctx    clips, shapes and atlases

Writes under <out>:

  effects.json          rows' effect columns, the played spell rows' Effect, effects, emitters; only
                        what is drawn; and the buffs whose Scale a carrier's body takes
  sc/fx_<file>.json     a file's clips, only what effects use. Named apart from the roster's bake,
  sc/fx_<file>_<n>.png  which it never touches, so that the two can be baked in either order
  effects-manifest.json versions, every source's hash, every output's hash, and what was not baked

Sound-only components are dropped here: sound is the audio bake's. Prefab and text components are not
drawn, and are counted in the manifest's "notDrawn" (docs/parity/effects.md). A filter is not art: its clip
recolours, and for a hit or a deploy nudges, the unit it is on, so it is baked as its first child's colour and matrix on
each frame (docs/findings/effects-colour.md). The output is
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
from bake_roster import (  # noqa: E402
    IDENTITY_COLOR,
    IDENTITY_MATRIX,
    NO_INDEX,
    Refused,
    Rows,
    ScFile,
    number,
    read_sc,
    read_sctx,
    round_float,
    sc_path,
    short_sha,
    unpack,
    write_json,
)

# The columns each kind's moments read: docs/findings/effects.md says when each fires.
COLUMNS = {
    "CHARACTER": (
        "SpawnEffect", "DeathEffect", "AttackStartEffect", "ProjectileEffect", "DamageEffect", "DamageEffectSpecial",
        "MoveEffect", "ContinuousEffect", "KamikazeEffect", "TargetedHitEffect", "TargetedHitEffectSpecial",
        "TargettedDamageEffect1", "TargettedDamageEffect2", "TargettedDamageEffect3", "LandingEffect",
        "DestroyAtLimitEffect", "DashStartEffect", "ChargeEffect", "DashEffect",
    ),
    "PROJECTILE": ("HitEffect", "TrailEffect", "DeathEffect"),
    # An area's HitEffect plays on each of its hit passes (16.402.20's area update; the fork's
    # TickFrame.areaHitPasses; docs/provenance/effects.md, effects-area-hit).
    "AEO": ("ScaledEffect", "LoopingEffect", "OneShotEffect", "HitEffect"),
    "BUFF": ("ContinuousEffect", "PreContinuousEffect", "MarkEffect", "Effect", "HitEffect", "TopEffect", "RemoveEffect", "DeathEffectOverride"),
}
COLUMNS["BUILDING"] = COLUMNS["CHARACTER"]
# A card play's spell row: 16.402.20's play routine spawns its `Effect` at the placed point with no owner
# (docs/findings/effects.md, "A card play"). Kept for each row a hand card's form puts down.
SPELL_SECTION = "SPELL"
SPELL_EFFECT = "Effect"
# `ChargeEffect` is kept on every row that names one: whether a unit has the charge's clip slot, the
# client's condition for it (docs/findings/effects.md), is the plugin's to tell from the art it shows.
# A column kept only on a row whose flag is set: `DestroyAtLimitEffect` plays only as a `DestroyAtLimit`
# row leaves at its spawn limit (16.402.20's spawn routine; docs/parity/effects.md, limit), as the
# audio bake keeps it.
FLAGGED = {"DestroyAtLimitEffect": "DestroyAtLimit"}
# The drop clips a maker names for the units it makes, by 16.402.20's makers (docs/findings/deploy.md,
# "Who names a made unit's clip"): a character's or building's SpawnDeployBaseAnim, which the batch maker
# names for a unit of that row, and its DeathSpawnDeployBaseAnim, which its death spawn names; an area's
# SpawnDeployBaseAnim, which its own spawner names.
SPAWN_FILTER = "SpawnDeployBaseAnim"
MAKER_FILTERS = ((SPAWN_FILTER, "spawnDeployFilter"), ("DeathSpawnDeployBaseAnim", "deathSpawnDeployFilter"))
# A made unit's deploy timer and mark (docs/findings/deploy.md, "Other makers' marks" and "A made unit's
# deploy timer"). 16.402.20's batch maker makes a timer for a unit of a row whose hit points at level 0
# are 0 (FUN_00ee07cc), whose deploy time is 1 to 9999 ms, which does not tunnel in and which lists no
# BoostItems (+0x77c); the timer starts DeployTimerDelay (+0x494) before its clock's 0.
MADE_TIMER_MAX_MS = 9999
# The action rows whose run is 16.402.20's ActionSpawn (FUN_00fcf4dc), which calls the batch maker.
ACTION_SPAWN = "ActionSpawn"
# A buff's numbers its effects read (docs/findings/effects.md, "Status effects"): the hit clock and
# its damage gate for HitEffect, and RemoveEffect's scale.
BUFF_NUMBERS = (
    "EffectScale", "ContinuousEffectScale", "PreContinuousEffectScale", "PreContinuousEffectExclusiveTime",
    "TopEffectVerticalOffset", "RemoveEffectScale", "HitFrequency", "DamagePerSecond", "CrownTowerDamagePerHit",
    "BaseDamage", "TowerDamage",
)
BUFF_FLAGS = ("LoopContinuousEffect", "HitTickFromSource")
# A character's numbers its effects read: the inferno's beam stages (docs/findings/effects-colour.md).
CHARACTER_NUMBERS = ("LoadTime", "VariableDamageTime1", "VariableDamageTime2")
# The file the client's own filters are in: a unit's hit nudge and the clone look (Believed: the client
# names the file through a run-time global; these exports are only in this one).
FILTER_FILE = "sc/effects.sc"
# The clone look when a row names none (16.402.20's character graphics).
CLONE_FILTER = "filter_hologram_character"
# A hit's nudge: the row's DamageExportName with each direction, in the client's order.
HIT_DIRECTIONS = ("_down", "_left", "_up", "_right")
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
        self.effects, self.emitters, self.filters = {}, {}, {}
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
            part = {"sc": sc, "export": component["ExportName"], "timeMs": at, "layer": layer, "scale": scale}
            flash_width = number(component, "FlashWidth")
            if flash_width:
                part["flashWidth"] = flash_width  # a beam: stretched and turned to a target
            return part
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
        if kind == "Filter":
            key = self.filter(component.get("FileName"), component.get("ExportName"), effect_name)
            if key is None:
                return None
            return {"filter": key, "timeMs": at, "layer": layer, "scale": scale}
        self.note(str(kind))  # Prefab
        return None

    def filter(self, file_name, export, where):
        """Takes a filter clip; its key, or None and a gap."""
        if not file_name or not export:
            return None
        name = sc_path(file_name)
        key = "%s:%s" % (name[3:-3], export)
        if key in self.filters:
            return key if self.filters[key] is not None else None
        self.filters[key] = None
        try:
            sc = self.load_sc(name).sc
        except KeyError:
            sc = None
        clip_id = None if sc is None else sc["exports"].get(export)
        if clip_id is None or clip_id not in sc["clips"] or not sc["clips"][clip_id]["fps"]:
            self.gaps.append({"where": where, "filter": export, "file": name, "why": "no such filter clip"})
            return None
        self.filters[key] = {"fps": sc["clips"][clip_id]["fps"], "frames": filter_frames(sc, clip_id)}
        return key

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


def filter_frames(sc, clip_id):
    """A filter clip's first child's colour (multiply RGBA, add RGB) and matrix on each frame. The client reads
    them from that child as each frame is set; a frame that does not place it keeps the last (Believed)."""
    clip = sc["clips"][clip_id]
    matrices, colors = sc["banks"][clip["bank"]]
    color, matrix, out, at = IDENTITY_COLOR, IDENTITY_MATRIX, [], clip["offset"]
    for count, _ in clip["frames"]:
        for i in range(count):
            child, m, c = sc["elements"][at + 3 * i : at + 3 * i + 3]
            if child == 0:
                matrix = tuple(matrices[m]) if m != NO_INDEX else IDENTITY_MATRIX
                color = tuple(int(v) for v in colors[c]) if c != NO_INDEX else IDENTITY_COLOR
        at += 3 * count
        out.append(list(color) + [round_float(v) for v in matrix])
    return out


def uses_animator(rows, row):
    """UseAnimator on the last row of a row's AttachedCharacter chain, as 16.402.20's character graphics
    reads it to choose how a unit with directional clips drops in (docs/findings/deploy.md)."""
    seen = set()
    while True:
        attached = row.get("AttachedCharacter")
        if not isinstance(attached, str) or not attached or attached in seen:
            return bool(row.get("UseAnimator"))
        seen.add(attached)
        found = [key for key in rows.by_name.get(attached, ()) if key[0] in ("CHARACTER", "BUILDING")]
        if not found:
            return bool(row.get("UseAnimator"))
        row = rows.merged(found[0])


def is_ruin(emitter):
    return emitter.get("ParticleMinLife", 0) >= RUIN_LIFE_MS and emitter.get("ParticleCount") == 1


def reached_rows(rows, apk):
    """The rows the 2D forms reach, by the roster's own walk, and the towers and what they fire.

    No card reaches a tower, so its row and the projectile rows it fires are added: every tower a
    tower selection stands (bake_roster.tower_rows, tower_projectiles).
    """
    towers = roster.tower_rows(rows, apk)
    actions = roster.selection_actions(rows, apk)
    reached = set(towers) | set(actions) | set(roster.tower_projectiles(rows, towers, actions))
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
        if section == "BUFF":
            row = buff_damage(row)
        found = {}
        for column in columns:
            if column in FLAGGED and not row.get(FLAGGED[column]):
                continue
            effect = row.get(column)
            if isinstance(effect, str) and effect and bake_state.effect(effect):
                found[column] = effect
        entry = {}
        if found:
            entry["columns"] = found
        if section == "PROJECTILE" and number(row, "ProjectileRange"):
            entry["flyingBody"] = True
        if section == "AEO":
            clip = row.get(SPAWN_FILTER)
            if isinstance(clip, str) and clip and bake_state.filter(FILTER_FILE, clip, name):
                entry["spawnDeployFilter"] = clip
        if section == "BUFF":
            key = bake_state.filter(row.get("FilterFile"), row.get("FilterExportName"), name)
            if key:
                entry["filter"] = key
            numbers = {field: number(row, field) for field in BUFF_NUMBERS if row.get(field)}
            numbers.update({field: 1 for field in BUFF_FLAGS if row.get(field)})
            if found and numbers:
                entry["numbers"] = numbers
        if section in ("CHARACTER", "BUILDING"):
            if row.get("Kamikaze"):
                entry["kamikaze"] = True
            damage = row.get("DamageExportName")
            if isinstance(damage, str) and damage:
                keys = [bake_state.filter(FILTER_FILE, damage + way, name) for way in HIT_DIRECTIONS]
                if all(keys):
                    entry["hitFilter"] = damage
            clone = row.get("CustomCloneFilter")
            if isinstance(clone, str) and clone and bake_state.filter(FILTER_FILE, clone, name):
                entry["cloneFilter"] = clone
            # The row's DashFilter loops on the unit, its matrix too, while the dash wind-up timer
            # runs (16.402.20's character graphics; docs/findings/dash-leap.md). The wind-up's
            # length, DashCooldown, bounds a wind-up the battle does not tell the end of.
            dash_filter = row.get("DashFilter")
            if isinstance(dash_filter, str) and dash_filter and bake_state.filter(FILTER_FILE, dash_filter, name):
                entry["dashFilter"] = dash_filter
                entry["dashCooldownMs"] = number(row, "DashCooldown")
            deploy = row.get("DeployBaseAnimExportName")
            if isinstance(deploy, str) and deploy and bake_state.filter(FILTER_FILE, deploy, name):
                entry["deployFilter"] = deploy
            # Kept with a drop clip or none: 16.402.20's graphics hold the SpawnEffect and alpha of any
            # UseAnimator row with directional clips to its mark, and a maker may name its clip.
            if uses_animator(rows, row):
                entry["useAnimator"] = True
            for column, field in MAKER_FILTERS:
                clip = row.get(column)
                if isinstance(clip, str) and clip and bake_state.filter(FILTER_FILE, clip, name):
                    entry[field] = clip
            deploy_ms = number(row, "DeployTime")
            if deploy_ms > 0:
                entry["deployTime"] = deploy_ms
            if number(row, "DeathSpawnDeployTime") > 0:
                entry["deathSpawnDeployTime"] = number(row, "DeathSpawnDeployTime")
            if row.get("SpawnCharacterWithDeploy"):
                entry["spawnWithDeploy"] = True
            if number(row, "SpawnPathfindSpeed") > 0:
                entry["tunnels"] = True
            if made_timer(row):
                if number(row, "DeployTimerDelay"):
                    bake_state.note("a made unit's deploy timer with a DeployTimerDelay")
                else:
                    entry["madeTimer"] = True
            numbers = {field: number(row, field) for field in CHARACTER_NUMBERS if row.get(field)}
            if numbers and any(c.startswith("TargettedDamageEffect") for c in found):
                entry["numbers"] = numbers
            projectile = row.get("Projectile")
            if isinstance(projectile, str) and projectile:
                entry["projectile"] = projectile.split(".")[-1]
            if row.get("LoopMoveEffect"):
                entry["loopMove"] = True
        if entry:
            value[section] = entry
    return value or None


def made_timer(row):
    """Whether 16.402.20's batch maker makes a deploy timer for a unit of this row (FUN_0108aac8's gate):
    no hit points, a deploy time of 1 to 9999 ms, no tunnelling and no BoostItems. The deploy time is the
    row's own; a maker may hand another, which the plugin takes."""
    boost = row.get("BoostItems")
    return (
        number(row, "Hitpoints") == 0
        and 0 < number(row, "DeployTime") <= MADE_TIMER_MAX_MS
        and number(row, "SpawnPathfindSpeed") == 0
        and not boost
    )


def maker_rows(rows):
    """What 16.402.20's batch maker reads of the rows the API names as a making's (MakerFrame.row): each
    ActionSpawn row, with its UseDeploy, Count and DeployTime when set, and each buff whose death spawn
    sets the mark's flag (DeathSpawnDeployDelay), with its DeathSpawnCount."""
    actions, buffs = {}, {}
    for section, key in sorted(rows.rows):
        if section == "ACTION":
            row = rows.merged((section, key))
            if row.get("ClassType") != ACTION_SPAWN:
                continue
            entry = {}
            if row.get("UseDeploy"):
                entry["useDeploy"] = True
            for column, field in (("Count", "count"), ("DeployTime", "deployTime")):
                if number(row, column):
                    entry[field] = number(row, column)
            actions[key] = entry
        elif section == "BUFF":
            row = rows.merged((section, key))
            if row.get("DeathSpawnDeployDelay"):
                buffs[key] = {"deathSpawnCount": number(row, "DeathSpawnCount")}
    return {"actionSpawns": actions, "deathSpawnDeployBuffs": buffs}


def buff_damage(row):
    """A buff row with client 17.456's `Damage` table read into the columns its hit moments use.

    16.635 gave a buff's damage over time as `DamagePerSecond` and `CrownTowerDamagePerHit`, and the
    effect each hit plays as `HitEffect`. 17.456 moved them into a `Damage` table: `BaseDamage`,
    `TowerDamage` and `Effect` (`Vines_Trap_Snare_Base`: `HitEffect` `vine_spell_hit_01`,
    `DamagePerSecond` 60 and `CrownTowerDamagePerHit` 14 became `Damage` {`BaseDamage` 60,
    `TowerDamage` 14, `Effect` `vine_spell_hit_01`}; docs/findings/version-move-17456.md). So the
    table's `Effect` stands for `HitEffect` where the row has none, and its two numbers are carried
    as `BaseDamage` and `TowerDamage`, the damage gate's inputs beside the old columns. That client
    17.456 plays `Damage.Effect` on each hit as 16.402.20 plays `HitEffect` is Believed, not read.
    """
    damage = row.get("Damage")
    if not isinstance(damage, dict):
        return row
    row = dict(row)
    effect = damage.get("Effect")
    if not row.get("HitEffect") and isinstance(effect, str) and effect:
        row["HitEffect"] = effect
    for field in ("BaseDamage", "TowerDamage"):
        if isinstance(damage.get(field), (int, float)) and not isinstance(damage.get(field), bool):
            row[field] = damage[field]
    return row


def spell_rows(rows, bake_state):
    """The spell rows a play puts down whose `Effect` draws, as `{name: {"columns": {"Effect": effect}}}`.

    The rows are the pool's forms (`Rows.forms`: each visible, in-use hand card's own row and the
    evolved and hero rows its `EvolvedSpells` lists), the rows 16.402.20's play resolver can take.
    """
    found = {}
    for form in rows.forms():
        name = form["row"]
        effect = rows.spells.get(name, {}).get(SPELL_EFFECT)
        if isinstance(effect, str) and effect and bake_state.effect(effect):
            found[name] = {"columns": {SPELL_EFFECT: effect}}
    return found


def buff_scales(rows):
    """Each buff row's Scale that a carrier's body takes, by name (docs/findings/unit-art-scale.md).

    16.402.20's buff list on a character's graphics multiplies its body by Scale / 100 of each buff it
    holds, unless the row names both a FilterFile and a FilterExportName: those scale through the filter
    instead (filter_scales; `placement-scale` in docs/parity/README.md). A row with no Scale is
    left out, as the client skips a Scale of 0.
    """
    scales = {}
    for name in sorted(rows.by_name):
        for section, key in rows.by_name[name]:
            if section != "BUFF":
                continue
            row = rows.merged((section, key))
            scale = number(row, "Scale")
            filtered = bool(row.get("FilterFile")) and bool(row.get("FilterExportName"))
            if scale and not filtered:
                scales[name] = scale
    return scales


def filter_scales(rows, bake_state):
    """Each buff row's Scale that grows its carrier through its filter, by name
    (docs/findings/unit-art-scale.md, "A buff with a filter scales through it").

    16.402.20's buff graphics object (FUN_00934f74) sets its carrier's registered parts to
    1 + min(v * 0.0025, 1) * (Scale - 100) / 100 while its filter runs, for a buff row whose Scale is set
    and that names both a FilterFile and a FilterExportName. The setter (FUN_0092ef6c) acts only while the
    filter clip has a child, so a row is kept only when its filter is baked and every frame of the filter
    clip places one; a filter with an empty frame is a gap. Only the filters the reached rows took are
    looked at: a buff no reached row names draws nothing.
    """
    scales = {}
    for name in sorted(rows.by_name):
        for section, key in rows.by_name[name]:
            if section != "BUFF":
                continue
            row = rows.merged((section, key))
            scale = number(row, "Scale")
            file_name, export = row.get("FilterFile"), row.get("FilterExportName")
            if not scale or not file_name or not export:
                continue
            sc_name = sc_path(file_name)
            filter_key = "%s:%s" % (sc_name[3:-3], export)
            if bake_state.filters.get(filter_key) is None:
                continue
            sc = bake_state.load_sc(sc_name).sc
            clip = sc["clips"][sc["exports"][export]]
            if any(count == 0 for count, _ in clip["frames"]):
                bake_state.gaps.append(
                    {"where": name, "filter": export, "file": sc_name, "why": "a frame with no child: the growth's gate"}
                )
                continue
            scales[name] = scale
    return scales


def body_node_rows(rows, names):
    """The reached character and building rows that draw their body without directional clips: no
    UseAnimator on the last row of their AttachedCharacter chain. 16.402.20's character graphics put such
    a row's clip in its body node (+0x138), whose own scale is the row's Scale times the buff chain, while
    a row with UseAnimator gets directional clips that carry that scale themselves, under the gfx's own
    node (FUN_00936e58, FUN_0094a7f8, FUN_0093d2e0). A filter's growth sets both nodes' scale, so it
    multiplies the second and replaces the first (docs/findings/unit-art-scale.md)."""
    found = set()
    for name in names:
        for section, key in rows.by_name.get(name, ()):
            if section in ("CHARACTER", "BUILDING") and not uses_animator(rows, rows.merged((section, key))):
                found.add(name)
    return sorted(found)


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
    if not state.filter(FILTER_FILE, CLONE_FILTER, "clone"):
        raise Refused("no clone filter %s in %s" % (CLONE_FILTER, FILTER_FILE))
    table = {}
    reached = reached_rows(rows, apk)
    for name in reached:
        value = row_value(rows, state, name)
        if value:
            table[name] = value
    for name, entry in spell_rows(rows, state).items():
        table.setdefault(name, {})[SPELL_SECTION] = entry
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
            "filters": {name: value for name, value in sorted(state.filters.items()) if value is not None},
            "filterFile": FILTER_FILE[3:-3],
            "cloneFilter": CLONE_FILTER,
            "buffScales": buff_scales(rows),
            "filterScales": filter_scales(rows, state),
            "bodyNodeRows": body_node_rows(rows, reached),
            "makers": maker_rows(rows),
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
