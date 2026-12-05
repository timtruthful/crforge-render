#!/usr/bin/env python3
"""Bakes the art of the 2D card roster from the raw game package into what the plugin loads.

Reads the asset split (`innerApk` in version.properties) out of the XAPK into a work file (it is
deflated inside the XAPK, so seeking in it there would inflate it again for every read) and never runs anything from it. From it:

  assets/csv_logic/**              the card, character, building, projectile and area effect rows
  assets/legacy_vfx/effects.json   the components of the effects an area effect row names
  assets/sc/<file>.sc, _<n>.sctx   clips, shapes and atlases (SC v5, SC2 flatbuffers)
  assets/csv_logic/{arenas,locations,decos}.csv, assets/locations/<file>.csv   the arena's layout
  assets/legacy_vfx/emitters.json  the towers' ruins

Writes under <out>:

  roster.json         every row a 2D form reaches, with what the plugin needs to choose its clips
  arena.json          one arena's ground and decos, and the towers' art (docs/parity/README.md)
  sc/<file>.json      a file's exports, clips, shapes, matrices and colours, only what the roster uses
  sc/<file>_<n>.png   its atlases
  manifest.json       versions, every source's hash, every output's hash, and what was not baked

The output is deterministic: the same package gives the same bytes. The source hashes must equal
the lock's, or the bake is refused: another package's art is never presented as this one's.

What the bake cannot show is reported, not approximated: manifest.json's "gaps" lists each row and
clip it left out and why, and the plugin draws a visible stand-in for those
(docs/parity/roster-2d.md).

Layouts follow SupercellFlash @41e894d (MIT, sc2_schemas/) and SupercellTexture @ebd2b0e (read for
layout only). The field slots below are those schemas' declaration order.

Usage: bake_roster.py --xapk <file> --out <dir> --work <dir> --lock <file> [--write-lock]
"""
import argparse
import csv
import hashlib
import io
import json
import lzma
import os
import re
import shutil
import struct
import sys
import tomllib
import zipfile

import texture2ddecoder
import zstandard
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from package_tables import Refused, row_tomls, table_csv  # noqa: E402

# The game version under work, named once at the repository root (docs/migration.md).
VERSION_FILE = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))), "version.properties")


def read_version(path=VERSION_FILE):
    """version.properties as {key: value}: `key=value` lines, `#` comments."""
    values = {}
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if line and not line.startswith("#") and "=" in line:
                key, value = line.split("=", 1)
                values[key.strip()] = value.strip()
    return values


# The game package this bake reads. A version move changes version.properties, the locks, and the
# other places docs/migration.md lists.
VERSION = read_version()
INNER_APK = VERSION["innerApk"]
DATA_VERSION = VERSION["dataVersion"]

# The location whose shadow colour the renderer uses (docs/parity/README.md, shadow-look).
SHADOW_LOCATION = "PvP_goblin"

SHADOW_LOOK_COLUMNS = {
    "r": "ShadowR",
    "g": "ShadowG",
    "b": "ShadowB",
    "a": "ShadowA",
    "offsetX": "ShadowOffsetX",
    "offsetY": "ShadowOffsetY",
}

NO_INDEX = 0xFFFF
# ScPixel values with the square ASTC blocks the census found (SupercellTexture ScPixel.hpp): the
# block's side by pixel type. Any other type is refused.
ASTC_BLOCK = {186: 4, 190: 6, 194: 8, 204: 4, 208: 6, 212: 8}
PRECISION = {2: 20.0, 3: 1024.0}  # SC2 Precision: Twip, Optimized; others are 1
# Blend values the plugin draws, by client 16.402.20's child setup (docs/findings/effects-colour.md,
# "How the client blends 2D art"): the low six bits pick a stage mode from a 16-entry table, bit 0x40
# hides the child, and bit 0x80 is not read. A value whose low six bits are past the table, where the
# client reads past it, is left out with its clip.
BLEND_TABLE_SIZE = 16


def blend_known(value):
    """Whether the plugin draws a child blend value as the client does."""
    return (value & 0x3F) < BLEND_TABLE_SIZE
ZSTD_MAGIC = b"\x28\xb5\x2f\xfd"
FLOAT_DECIMALS = 4
IDENTITY_MATRIX = (1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
IDENTITY_COLOR = (255, 255, 255, 255, 0, 0, 0)

# The apk's row tables, as coverage-inventory.md walks them.
OBJECT_SECTIONS = ("CHARACTER", "BUILDING", "PROJECTILE", "AEO", "BUFF", "ACTION", "ABILITY", "CLIENT_ACTION", "EXT")
ENTITY_SECTIONS = ("CHARACTER", "BUILDING", "PROJECTILE", "AEO")
# The table of the tower selections. A battle stands the towers of each side's selection: the rows its
# spawn group places (docs/parity/README.md, tower-troops).
SUPPORT_CARDS = "assets/csv_logic/support_cards.toml"
TOP_LEVEL_TABLES = {
    "characters_base.toml": "CHARACTER",
    "buildings.toml": "BUILDING",
    "buildings_evo.toml": "BUILDING",
    "projectiles.toml": "PROJECTILE",
    "projectiles_evo.toml": "PROJECTILE",
    "area_effect_objects.toml": "AEO",
    "area_effect_objects_evo.toml": "AEO",
    "character_buffs.toml": "BUFF",
    "character_buffs_evo.toml": "BUFF",
    "actions.toml": "ACTION",
    "spawn_groups.toml": "ABILITY",
}
SPELL_TABLES = ("spells_characters", "spells_buildings", "spells_other", "spells_evolved", "spells_hero_form")
BASE_SPELL_TABLES = SPELL_TABLES[:3]
SPELL_SECTIONS = ("SPELL_CHARACTER", "SPELL_BUILDING", "SPELL_OTHER", "SPELL_EVOLVED", "SPELL_HERO")
SKIP_COLUMN = re.compile(
    r"^(Name|Base|TID.*|Rarity|ClonedVersion|EvolvedSpells|Icon.*|Highres.*|StatsTags|UnlockArena"
    r"|Tribe|PveDefenseType|ReleaseDate)$"
)
COSMETIC_COLUMN = re.compile(r"Prestige|Skin")
# Columns that compare against a name rather than use the row: coverage-inventory.md, coverage-002.
NOT_FOLLOWED = {
    "IgnoreBuff", "DamageMultiplierPerUnitNames", "MatchName", "ExcludeName", "IncludeCharactersWithData",
    "ContainerName", "BuffToConsider", "ValidTargetBuff", "IgnoreTargetsWithBuff", "Stats", "CardDataForStats",
    "CardGroup", "TargetIndicatorType", "BlueExportName", "RedExportName", "ExportName", "SpellData",
    "CardPropertyTags", "RequiredBuff", "ExcludedBuff",
}
# The clip tokens W-05's slot table names, and those W-06 found on this build.
CLIP_TOKEN = re.compile(
    r"^(idle\d|run\d|attack\d|attacking\d|deploy\d|dash\d|jump\d|ability\d|charge\d|bersek\d|idle_ability\d)$"
)
AEO_EFFECT_COLUMNS = ("ScaledEffect", "LoopingEffect", "OneShotEffect")
# The one arena baked, by its arenas.csv row: the first with a PvP location. The API tells no arena
# (docs/parity/README.md, arena-choice).
ARENA_ROW = "Arena1"
# The King's art, which no row names: strings of libg's swap of the tower's king_dummy child (CRRL
# arena-art-king-composition), with the exports found in the file.
RULER_SC = "sc/chr_king.sc"
RULER_EXPORTS = {"blue": "King_blue", "red": "King_red"}
# Child names the plugin looks up in a clip. Others are dropped.
NAMED_SLOTS = ("turret", "king_dummy")
# The tower skin sets (docs/provenance/hud.md, hud-028): the set rows, and the names of the plain ones.
SKIN_SETS = "tower_skin_sets"
SKIN_SET_NAMES = "assets/csv_logic/tower_skin_sets.toml"
# The `Default` set's id, which the client never asks for names (hud-021).
DEFAULT_SKIN_SET = 87000001
# A chronos set's id is 94000000 plus its Id modulo 1000000 (libg FUN_010db6b4(94, Id), hud-028).
CHRONOS_SKIN_BASE = 94000000
# The towers a set names, by the SkinType that asks for them, and the stem a chronos set's names are
# built on: `<stem>_blue`, `<stem>_red`, `<stem>_blue_top`, `<stem>_red_top` (libg FUN_012d0b84).
SKIN_TOWERS = {"KingTower": "kingtower", "PrincessTower": "princesstower"}
# The towers whose top a set's names give: only a row with IsSummonerTower and no IsSummoner takes the
# set's top (hud-021), and every such row has SkinType PrincessTower; the King's names give its body.
SKIN_TOPS = ("PrincessTower",)
# A plain set's keys, in the order of the slots they are believed to fill (hud-028), by the side each
# names; a chronos set builds the same parts.
SKIN_NAME_KEYS = (
    ("blue", "ExportName", "%s_blue"),
    ("red", "ExportNameRed", "%s_red"),
    ("blueTop", "TopExportName", "%s_blue_top"),
    ("redTop", "TopExportNameRed", "%s_red_top"),
)
# A particle living this long is a tower's lasting ruin: 800,000 ms on both towers' rows.
RUIN_LIFE_MS = 100000
OPERATORS = ("=", "+", "-", "*", "/", "%")


class Table:
    """A flatbuffer table: reads a field by its schema slot."""

    def __init__(self, buf, pos):
        self.buf, self.pos = buf, pos
        self.vtable = pos - struct.unpack_from("<i", buf, pos)[0]
        self.vsize = struct.unpack_from("<H", buf, self.vtable)[0]

    @classmethod
    def root(cls, buf):
        return cls(buf, struct.unpack_from("<I", buf, 0)[0])

    def _offset(self, slot):
        entry = 4 + 2 * slot
        if entry >= self.vsize:
            return 0
        return struct.unpack_from("<H", self.buf, self.vtable + entry)[0]

    def has(self, slot):
        return self._offset(slot) != 0

    def scalar(self, slot, fmt, default=0):
        off = self._offset(slot)
        return struct.unpack_from("<" + fmt, self.buf, self.pos + off)[0] if off else default

    def _vector(self, slot):
        off = self._offset(slot)
        if not off:
            return None, 0
        at = self.pos + off
        start = at + struct.unpack_from("<I", self.buf, at)[0]
        return start + 4, struct.unpack_from("<I", self.buf, start)[0]

    def length(self, slot):
        return self._vector(slot)[1]

    def scalars(self, slot, fmt):
        start, count = self._vector(slot)
        if not count:
            return []
        return list(struct.unpack_from("<%d%s" % (count, fmt), self.buf, start))

    def tables(self, slot):
        start, count = self._vector(slot)
        result = []
        for i in range(count or 0):
            at = start + 4 * i
            result.append(Table(self.buf, at + struct.unpack_from("<I", self.buf, at)[0]))
        return result

    def table(self, slot):
        off = self._offset(slot)
        if not off:
            return None
        at = self.pos + off
        return Table(self.buf, at + struct.unpack_from("<I", self.buf, at)[0])

    def string(self, slot):
        off = self._offset(slot)
        if not off:
            return None
        at = self.pos + off
        s = at + struct.unpack_from("<I", self.buf, at)[0]
        n = struct.unpack_from("<I", self.buf, s)[0]
        return self.buf[s + 4 : s + 4 + n].decode("utf-8", "replace")

    def structs(self, slot, size):
        start, count = self._vector(slot)
        return [start + i * size for i in range(count or 0)]

    def strings(self, slot):
        start, count = self._vector(slot)
        result = []
        for i in range(count or 0):
            at = start + 4 * i
            s = at + struct.unpack_from("<I", self.buf, at)[0]
            n = struct.unpack_from("<I", self.buf, s)[0]
            result.append(self.buf[s + 4 : s + 4 + n].decode("utf-8", "replace"))
        return result


def read_sc(data):
    """The clips of an SC v5 file: exports, shapes, points, matrix banks, clips, modifiers, atlases."""
    if data[:2] != b"SC":
        raise Refused("not an SC file")
    version = struct.unpack_from("<I", data, 2)[0]
    if version != 5:
        raise Refused("SC version %d, only 5 is read" % version)
    size = struct.unpack_from("<I", data, 6)[0]
    pos = 10
    header = Table.root(data[pos : pos + size])
    pos += size
    if header.scalar(12, "I"):
        raise Refused("external matrix banks")
    compressed = header.scalar(11, "I")
    body = data[pos : pos + (compressed or len(data) - pos)]
    if body[:4] == ZSTD_MAGIC:
        body = zstandard.ZstdDecompressor().decompressobj().decompress(body)
    scale_div = PRECISION.get(header.scalar(1, "I"), 1.0)
    move_div = PRECISION.get(header.scalar(0, "I"), 1.0)

    storage_size = struct.unpack_from("<I", body, 0)[0]
    storage = Table.root(body[4 : 4 + storage_size])
    strings = storage.strings(0)
    elements = storage.scalars(4, "H")
    points_start, points_bytes = storage._vector(5)
    if points_bytes % 12:
        raise Refused("points are not 12-byte vertices")
    points = list(struct.iter_unpack("<ffHH", storage.buf[points_start : points_start + points_bytes]))
    banks = [read_bank(bank, scale_div, move_div) for bank in storage.tables(6)]

    # After the data storage, size-prefixed chunks: export names, text fields, shapes, clips,
    # modifiers, textures.
    chunks, at = [], header.scalar(8, "I")
    while at + 4 <= len(body):
        n = struct.unpack_from("<I", body, at)[0]
        chunks.append(body[at + 4 : at + 4 + n])
        at += 4 + n
    if len(chunks) != 6:
        raise Refused("%d chunks, 6 are read" % len(chunks))
    names = Table.root(chunks[0])
    exports = {strings[r]: i for r, i in zip(names.scalars(1, "I"), names.scalars(0, "H"))}

    shapes = {}
    for shape in Table.root(chunks[2]).tables(0):
        # 16 bytes: an unused word, then the texture, the point count and the point offset
        commands = [struct.unpack_from("<III", shape.buf, c + 4) for c in shape.structs(1, 16)]
        shapes[shape.scalar(0, "H")] = commands

    clips = {}
    for clip in Table.root(chunks[3]).tables(0):
        frames = [struct.unpack_from("<II", clip.buf, f) for f in clip.structs(8, 8)]
        if not frames:
            # Short frames carry no label: the empty string, which is string 0 in this format.
            frames = [(used, None) for used in clip.scalars(12, "H")]
        clips[clip.scalar(0, "H")] = {
            "children": clip.scalars(5, "H"),
            "names": clip.scalars(6, "I"),
            "blend": clip.scalars(7, "B"),
            "frames": frames,
            "offset": clip.scalar(9, "I"),
            "bank": clip.scalar(10, "I"),
            "fps": clip.scalar(2, "B"),
            "grid": clip.has(11),
        }
    modifiers = {}
    modifier_table = Table.root(chunks[4])
    for m in modifier_table.structs(0, 4):
        modifiers[struct.unpack_from("<H", modifier_table.buf, m)[0]] = modifier_table.buf[m + 2]
    atlases = []
    for texture_set in Table.root(chunks[5]).tables(0):
        high = texture_set.table(1)
        atlases.append(high.string(5) if high else None)
    return {
        "strings": strings,
        "elements": elements,
        "points": points,
        "banks": banks,
        "exports": exports,
        "shapes": shapes,
        "clips": clips,
        "modifiers": modifiers,
        "atlases": atlases,
    }


def read_bank(bank, scale_div, move_div):
    buf = bank.buf
    matrices = [struct.unpack_from("<6f", buf, m) for m in bank.structs(0, 24)]
    if not matrices:
        matrices = [
            tuple(v / scale_div for v in raw[:4]) + tuple(v / move_div for v in raw[4:])
            for raw in (struct.unpack_from("<6h", buf, m) for m in bank.structs(2, 12))
        ]
    colors = [struct.unpack_from("<7B", buf, c) for c in bank.structs(1, 7)]
    return matrices, colors


def round_float(value):
    rounded = round(float(value), FLOAT_DECIMALS)
    return 0.0 if rounded == 0 else rounded


def astc_size(width, height, block):
    """The bytes of one ASTC image of square blocks."""
    return ((width + block - 1) // block) * ((height + block - 1) // block) * 16


def sctx_level0(data, mipmaps=False):
    """An .sctx file's pixel type, size, ASTC block and level 0 bytes.

    Its payload is one zstd stream of every level, level 0 first. A 2D atlas has one level; a 3D
    texture (client 17.456) a full chain, which only `mipmaps` accepts.
    """
    n = struct.unpack_from("<I", data, 0)[0]
    head = data[4 : 4 + n]
    if head[4:8] != b"SCTX":
        raise Refused("not an SCTX header")
    table = Table.root(head)
    pixel, width, height = table.scalar(1, "I"), table.scalar(2, "H"), table.scalar(3, "H")
    levels, flags, length = table.scalar(4, "B", 1), table.scalar(6, "I"), table.scalar(7, "i")
    if levels != 1 and not mipmaps:
        raise Refused("%d mip levels" % levels)
    block = ASTC_BLOCK.get(pixel)
    if block is None:
        raise Refused("pixel type %d" % pixel)
    at = 4 + n
    at += 4 + struct.unpack_from("<I", data, at)[0]
    if flags & 8:
        at = (at + 15) & ~15
    if data[at : at + 4] != ZSTD_MAGIC:
        raise Refused("payload is not zstd")
    payload = zstandard.ZstdDecompressor().stream_reader(data[at:]).read(length)
    expected = sum(astc_size(max(1, width >> level), max(1, height >> level), block) for level in range(levels))
    if len(payload) != expected:
        raise Refused("payload is %d bytes, %d expected" % (len(payload), expected))
    return pixel, width, height, block, payload[: astc_size(width, height, block)]


def read_sctx(data):
    """The atlas of an .sctx file as a PIL image."""
    pixel, width, height, block, payload = sctx_level0(data)
    raw = texture2ddecoder.decode_astc(payload, width, height, block, block)
    return Image.frombuffer("RGBA", (width, height), raw, "raw", "BGRA", 0, 1).copy(), pixel, block


def unpack(data):
    """A table file: LZMA with a 32-bit size, or plain."""
    if data[:1] == b"\x5d":
        try:
            return lzma.LZMADecompressor(format=lzma.FORMAT_ALONE).decompress(data[:9] + b"\0\0\0\0" + data[9:])
        except lzma.LZMAError:
            pass
    return data


def parse_toml(text):
    """A row file. Repeated keys and tables are dropped, keeping the first, as W-06 did."""
    try:
        return tomllib.loads(text)
    except tomllib.TOMLDecodeError:
        pass
    seen, table, kept = set(), "", []
    for line in text.splitlines():
        stripped = line.strip()
        if stripped.startswith("["):
            table = stripped
        found = re.match(r'^([\w."]+)\s*=', stripped)
        if found:
            key = (table, found.group(1))
            if key in seen:
                continue
            seen.add(key)
        kept.append(line)
    headers, skip, result = set(), False, []
    for line in kept:
        stripped = line.strip()
        if stripped.startswith("[") and not stripped.startswith("[["):
            skip = stripped in headers
            headers.add(stripped)
        if not skip:
            result.append(line)
    return tomllib.loads("\n".join(result))


class Rows:
    """The package's rows: object rows with their Base chains, spell rows and effects."""

    def __init__(self, apk):
        self.read_files = {}
        tomls = {}
        for name in row_tomls(apk.namelist()):
            tomls[name] = parse_toml(self.read(apk, name).decode("utf-8", "replace"))
        self.rows, ext = {}, {}
        for name, table in tomls.items():
            for section in OBJECT_SECTIONS:
                for key, value in table.get(section, {}).items():
                    if isinstance(value, dict):
                        if section == "EXT":
                            ext.setdefault(key, {}).update(value)
                        else:
                            self.rows.setdefault((section, key), {}).update(value)
            top = TOP_LEVEL_TABLES.get(os.path.basename(name))
            if top:
                for key, value in table.items():
                    if key not in OBJECT_SECTIONS and not key.isupper() and isinstance(value, dict):
                        self.rows.setdefault((top, key), {}).update(value)
        for table in ("character_abilities", "spawn_groups"):
            path = "assets/csv_logic/%s.csv" % table
            if path in apk.namelist():
                for row in self.csv_rows(apk, path):
                    self.rows.setdefault(("ABILITY", row["Name"]), {}).update({a: b for a, b in row.items() if b})

        def ext_section(key, depth=0):
            base = ext[key].get("Base", "")
            if not isinstance(base, str) or depth > 20 or "." not in base:
                return "UNK"
            section, target = base.split(".", 1)
            if section == "EXT":
                return ext_section(target, depth + 1) if target in ext else "UNK"
            return section

        for key, value in ext.items():
            section = ext_section(key)
            merged = dict(self.rows.get((section, key), {}))
            merged.update(value)
            self.rows[(section, key)] = merged
        self.by_name = {}
        for section, key in self.rows:
            self.by_name.setdefault(key, []).append((section, key))

        self.spells, self.spell_table = {}, {}
        for table in SPELL_TABLES:
            for row in self.csv_rows(apk, table_csv(apk.namelist(), table)):
                self.spells[row["Name"]] = dict(row)
                self.spell_table[row["Name"]] = table
        for table, path in (
            ("spells_characters", "spells_characters"),
            ("spells_buildings", "spells_buildings"),
            ("spells_other", "spells_other"),
            ("spells_evolved", "spells_evolved"),
            ("spells_hero_form", "spells_heroes"),
        ):
            name = "assets/csv_logic/%s.toml" % path
            for key, value in tomls.get(name, {}).items():
                if key in self.spells and isinstance(value, dict):
                    self.spells[key].update(value)
        section_table = dict(zip(SPELL_SECTIONS, SPELL_TABLES))
        for table in tomls.values():
            for section in SPELL_SECTIONS:
                for key, value in table.get(section, {}).items():
                    if key in self.spells:
                        self.spells[key].update(value)
                    else:
                        self.spells[key] = dict(value)
                        self.spell_table[key] = section_table[section]
        self.effects = json.loads(self.read(apk, "assets/legacy_vfx/effects.json"))

    def read(self, apk, name):
        data = apk.read(name)
        self.read_files[name] = short_sha(data)
        return unpack(data)

    def csv_rows(self, apk, name):
        text = self.read(apk, name).decode("utf-8", "replace")
        lines = list(csv.reader(io.StringIO(text)))
        return [dict(zip(lines[0], line)) for line in lines[2:] if line and line[0]]

    def merged(self, key, seen=()):
        row = self.rows.get(key)
        if row is None or key in seen:
            return {}
        base = row.get("Base")
        out = {}
        if isinstance(base, str) and "." in base:
            section, target = base.split(".", 1)
            parent = (section if section != "EXT" else key[0], target)
            if parent not in self.rows:
                # A Base may name a row by another table: CHARACTER.x for a row in BUILDING.
                parent = next((k for k in self.by_name.get(target, ()) if k[0] in ENTITY_SECTIONS), parent)
            out.update(self.merged(parent, seen + (key,)))
            row = {column: resolved(value, out.get(column)) for column, value in row.items()}
        out.update(row)
        return out

    def forms(self):
        """The pool, by coverage-001: visible, in-use base rows and the forms they list."""
        result = []
        for name, table in self.spell_table.items():
            if table not in BASE_SPELL_TABLES:
                continue
            spell = self.spells[name]
            if truthy(spell.get("NotVisible")) or truthy(spell.get("NotInUse")):
                continue
            result.append({"card": name, "form": "base", "row": name})
            listed = spell.get("EvolvedSpells") or []
            listed = listed if isinstance(listed, list) else str(listed).split(";")
            for entry in listed:
                form = str(entry).split(".")[-1].strip()
                if not form or form not in self.spells:
                    continue
                kind = "hero" if self.spell_table.get(form) == "spells_hero_form" else "evo"
                result.append({"card": name, "form": kind, "row": form})
        return result

    def walk(self, form):
        """What a form reaches, by coverage-002: its rows, and whether any of them needs 3D."""
        reached = {"rows": set(), "effects": set(), "prefab": False}
        self._walk_value(self.spells[form], reached, None)
        return reached

    def _walk_value(self, value, reached, column):
        if isinstance(value, dict):
            for key, item in value.items():
                if SKIP_COLUMN.match(key) or COSMETIC_COLUMN.search(key):
                    continue
                self._walk_value(item, reached, key)
        elif isinstance(value, list):
            for item in value:
                self._walk_value(item, reached, column)
        elif isinstance(value, str) and value:
            if column == "SpellData" and value in self.spells:
                self._walk_value(self.spells[value], reached, None)
            if value.split("#")[0].rstrip("/").startswith("sc3d/"):
                reached["prefab"] = True
            elif not value.endswith(".sc"):
                self._walk_effect(value, reached)
                target = value.split(".")[-1] if value.split(".")[0] in OBJECT_SECTIONS else value
                if target in self.by_name and column not in NOT_FOLLOWED:
                    self._walk_row(target, reached)

    def _walk_effect(self, name, reached):
        effect = self.effects.get(name)
        if effect is None or name in reached["effects"]:
            return
        reached["effects"].add(name)
        if effect.get("EnemyVersion"):
            self._walk_effect(effect["EnemyVersion"], reached)
        for component in effect.get("RenderableComponents") or []:
            if component.get("Effect"):
                self._walk_effect(component["Effect"], reached)
            if component.get("PrefabAsset"):
                reached["prefab"] = True

    def _walk_row(self, name, reached):
        if name in reached["rows"]:
            return
        reached["rows"].add(name)
        for key in self.by_name[name]:
            self._walk_value(self.merged(key), reached, None)


def truthy(value):
    return value not in (None, "", False, "false", "FALSE", 0, "0")


def short_sha(data):
    return hashlib.sha256(data).hexdigest()[:16]


def sc_path(file_name):
    name = file_name if file_name.endswith(".sc") else file_name + ".sc"
    return name


def number(row, column, default=0):
    value = row.get(column, default)
    try:
        return int(value)
    except (TypeError, ValueError):
        raise Refused("%s is not a number: %r" % (column, value)) from None


def wrap32(value):
    return (value + (1 << 31)) % (1 << 32) - (1 << 31)


def truncated(value, by):
    quotient = abs(value) // abs(by)
    return quotient if (value < 0) == (by < 0) else -quotient


def resolved(value, inherited):
    """A value of an inherited row: an operator pair against the base's value, by crforge's TableResolver."""
    if not (isinstance(value, list) and len(value) == 2 and isinstance(value[0], str) and value[0] in OPERATORS):
        return value
    op, operand = value
    try:
        operand = wrap32(int(operand))
    except (TypeError, ValueError):
        raise Refused("an operator's operand is not a number: %r" % (value,)) from None
    base = inherited_int(inherited)
    if op == "=":
        return operand
    if op == "+":
        return wrap32(base + operand)
    if op == "-":
        return wrap32(base - operand)
    if op == "*":
        return wrap32(base * operand)
    if op == "/":
        return 0 if operand == 0 else wrap32(truncated(base, operand))
    return truncated(wrap32(base * operand), 100)


def inherited_int(value):
    """The base's value as an operator reads it: the first of a list, and anything else not a number is 0."""
    if isinstance(value, list):
        value = value[0] if value else 0
    if isinstance(value, str) and re.fullmatch(r"-?\d+", value):
        value = int(value)
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        return 0
    return wrap32(int(value))


class ScFile:
    """One .sc file's bake: the clips asked for, with all they hold, pruned to what is used."""

    def __init__(self, name, sc):
        self.name, self.sc = name, sc
        self.clip_ids, self.shape_ids = set(), set()
        self.exports, self.refused = {}, {}
        self.features = {"nested": 0, "text": 0, "grid": 0, "mask": 0, "blends": {}}

    def add_export(self, export):
        """Takes an export if all it holds can be shown; returns why not, or None."""
        if export in self.exports:
            return None
        if export in self.refused:
            return self.refused[export]
        clip_id = self.sc["exports"].get(export)
        if clip_id is None:
            return "no such export"
        if clip_id not in self.sc["clips"]:
            self.refused[export] = "not a clip"
            return self.refused[export]
        why, clips, shapes = self._reach(clip_id, set(), set())
        if why:
            self.refused[export] = why
            return why
        self.clip_ids |= clips
        self.shape_ids |= shapes
        self.exports[export] = clip_id
        return None

    def _reach(self, clip_id, clips, shapes):
        """(why it is refused or None, clips, shapes) of everything a clip holds."""
        if clip_id in clips:
            return None, clips, shapes
        clips.add(clip_id)
        clip = self.sc["clips"][clip_id]
        if clip["grid"]:
            return "a scaling grid in clip %d" % clip_id, clips, shapes
        for blend in clip["blend"]:
            if not blend_known(blend):
                return "blend %d in clip %d" % (blend, clip_id), clips, shapes
        used, at = set(), clip["offset"]
        for count, _ in clip["frames"]:
            for i in range(count):
                used.add(self.sc["elements"][at + 3 * i])
            at += 3 * count
        for index in sorted(used):
            child = clip["children"][index]
            if child in self.sc["modifiers"]:
                return "a mask in clip %d" % clip_id, clips, shapes
            if child in self.sc["shapes"]:
                shapes.add(child)
            elif child in self.sc["clips"]:
                why = self._reach(child, clips, shapes)[0]
                if why:
                    return why, clips, shapes
            # Anything else is a text field: not drawn, and tracked (parity list, text-fields).
        return None, clips, shapes

    def bake(self):
        """The file's JSON value."""
        sc = self.sc
        matrices, colors = {IDENTITY_MATRIX: 0}, {IDENTITY_COLOR: 0}
        clips = {}
        for clip_id in sorted(self.clip_ids):
            clip = sc["clips"][clip_id]
            bank_matrices, bank_colors = sc["banks"][clip["bank"]]
            frames, labels, at = [], {}, clip["offset"]
            for index, (count, label) in enumerate(clip["frames"]):
                if label is not None and sc["strings"][label]:
                    labels[sc["strings"][label]] = index
                elements = []
                for i in range(count):
                    child, m, c = sc["elements"][at + 3 * i : at + 3 * i + 3]
                    target = clip["children"][child]
                    if target not in sc["shapes"] and target not in sc["clips"]:
                        self.features["text"] += 1
                        continue
                    matrix = tuple(round_float(v) for v in bank_matrices[m]) if m != NO_INDEX else IDENTITY_MATRIX
                    color = tuple(int(v) for v in bank_colors[c]) if c != NO_INDEX else IDENTITY_COLOR
                    elements += [child, matrices.setdefault(matrix, len(matrices)), colors.setdefault(color, len(colors))]
                at += 3 * count
                frames.append(elements)
            for blend in clip["blend"]:
                key = str(blend)
                self.features["blends"][key] = self.features["blends"].get(key, 0) + 1
            if any(target in sc["clips"] for target in clip["children"]):
                self.features["nested"] += 1
            clips[str(clip_id)] = {
                "fps": clip["fps"],
                "labels": labels,
                "children": clip["children"],
                "blend": clip["blend"],
                "frames": frames,
            }
            named = {sc["strings"][n]: slot for slot, n in enumerate(clip["names"]) if sc["strings"][n] in NAMED_SLOTS}
            if named:
                clips[str(clip_id)]["named"] = named
        shapes, textures = {}, set()
        for shape_id in sorted(self.shape_ids):
            strips = []
            for texture, count, offset in sc["shapes"][shape_id]:
                textures.add(texture)
                strip = [texture]
                for x, y, u, v in sc["points"][offset : offset + count]:
                    strip += [round_float(x), round_float(y), round(u / 65535, 6), round(v / 65535, 6)]
                strips.append(strip)
            shapes[str(shape_id)] = strips
        return {
            "exports": dict(sorted(self.exports.items())),
            "matrices": [v for matrix in matrices for v in matrix],
            "colors": [v for color in colors for v in color],
            "clips": clips,
            "shapes": shapes,
        }, sorted(textures)


DASH_COLUMNS = (
    ("DashCooldown", "cooldownMs"),
    ("DashConstantTime", "constantTimeMs"),
    ("DashLandingTime", "landingTimeMs"),
    ("JumpHeight", "jumpHeight"),
)


def character_dash(row):
    """The columns client 16.402.20's character graphics update times a dash's clips by, or None.

    The wind-up runs `DashCooldown` (row `+0x448`), the flight `DashConstantTime` (`+0x6a4`), the
    landing hold `DashLandingTime` (`+0x6a8`), and a row with `JumpHeight` (`+0x44c`) shows its run
    variant through the wind-up (docs/findings/dash-leap.md). Written only where a row sets one, so
    other rows' entries are unchanged.
    """
    dash = {key: number(row, column) for column, key in DASH_COLUMNS if number(row, column) > 0}
    return dash or None


def character_hiding(row):
    """The columns that pick a hiding row's frames, or None for a row that does not hide while it
    does not attack (docs/findings/hiding-buildings.md)."""
    if not row.get("HidesWhenNotAttacking"):
        return None
    return {"hideTimeMs": number(row, "HideTimeMs"), "upTimeMs": number(row, "UpTimeMs")}


# AttackSequenceMode by name, as client 16.402.20's loader reads it (FUN_00edfdfc); another name is 0.
ATTACK_SEQUENCE_MODES = {"None": 0, "StaticLoop": 1, "HittimeLoop": 2, "Hittime": 3, "Manual": 4}


def attack_order(row):
    """A row's attack sequence as client 16.402.20's loader builds it: (order, mode, entries).

    The order is the AttackSequence column, whose mode is AttackSequenceMode's, 1 for none named.
    Without that column, the order is a single 0; and for a row without an AttackSequenceList, while
    the last entry has a variable damage time the next numbered entry joins it (`VariableDamageTime1`,
    then `VariableDamageTime2`), the first of them making the mode 3 (`Hittime`). The entries are
    the list's, or else the row's own columns, in order (docs/findings/attack-clips.md).
    """
    order = row.get("AttackSequence")
    order = [order] if isinstance(order, int) else list(order or [])
    listed = row.get("AttackSequenceList") or []
    if order:
        mode = ATTACK_SEQUENCE_MODES.get(row.get("AttackSequenceMode") or "StaticLoop", 0)
    else:
        order, mode = [0], 0
        if not listed and number(row, "VariableDamageTime1") >= 1:
            order, mode = [0, 1], 3
            if number(row, "VariableDamageTime2") >= 1:
                order.append(2)
    if listed:
        entries = [entry if isinstance(entry, dict) else {} for entry in listed]
    else:
        entries = [{"VisualHitSpeed": number(row, "VisualHitSpeed")}]
        entries += [{"VisualHitSpeed": number(row, "VisualHitSpeed%d" % n)} for n in (2, 3)]
    return [int(step) for step in order], mode, entries


def character_attack(row, name, gaps):
    """The columns that pick a row's attack clip (docs/findings/attack-clips.md),
    or None for a row whose attack always shows `attack1` by them."""
    attack = {}
    if number(row, "AttackStateCount") >= 2:
        attack["stateCount"] = number(row, "AttackStateCount")
        attack["finishTimeMs"] = number(row, "AttackFinishTime")
    order, mode, entries = attack_order(row)
    if len(order) > 1:
        steps = [entries[step] if 0 <= step < len(entries) else {} for step in order]
        if any(truthy(step.get("DisableAttackAnimationFrameMatching")) for step in steps):
            # The client plays such a step's clip at its own rate, a rule the plugin does not draw.
            gaps.append({"row": name, "why": "an attack sequence step disables attack animation frame matching"})
            return attack or None
        attack["sequence"] = order
        attack["sequenceMode"] = mode
        first = number(steps[0], "VisualHitSpeed")
        if first > 0:
            attack["visualHitSpeedMs"] = first
    if truthy(row.get("ResetHitTimerWhenNoTarget")):
        attack["resetHitTimerWhenNoTarget"] = True
    return attack or None


def character_shadow(row, name, gaps):
    """The columns of a row's silhouette, or None if the row does not draw one
    (docs/findings/character-shadow.md)."""
    for column in ("ShadowCustomLow", "BlueShadowExportName", "RedShadowExportName"):
        if row.get(column):
            gaps.append({"row": name, "why": "shadow art of its own, in %s" % column})
            return None
    if not number(row, "ShadowScaleX"):
        return None
    return {
        "scaleX": number(row, "ShadowScaleX"),
        "scaleY": number(row, "ShadowScaleY"),
        "skew": number(row, "ShadowSkew"),
        "x": number(row, "ShadowX"),
        "y": number(row, "ShadowY"),
    }


def shadow_look(rows, apk):
    """What a location's shadows composite with, and how far their edge spreads."""
    location = next(r for r in rows.csv_rows(apk, "assets/csv_logic/locations.csv") if r["Name"] == SHADOW_LOCATION)
    blur = next(r for r in rows.csv_rows(apk, "assets/csv_client/client_globals.csv") if r[" "] == "SHADOW_BLUR_DISTANCE")
    look = {key: int(location[column] or 0) for key, column in SHADOW_LOOK_COLUMNS.items()}
    look["location"] = SHADOW_LOCATION
    look["blurDistance"] = int(blur["NumberValue"])
    return look


def row_art(rows, name, kind, row, load_sc, gaps):
    """A row's entry in roster.json, or None if it has no art of its own."""
    entry = {"kind": kind}
    file_name = row.get("FileName")
    if kind in ("CHARACTER", "BUILDING"):
        entry.update(
            {
                "hitSpeedMs": number(row, "HitSpeed"),
                "loadTimeMs": number(row, "LoadTime"),
                "deployTimeMs": number(row, "DeployTime"),
                "flyingHeight": number(row, "FlyingHeight"),
                "rotationOnTimeline": bool(row.get("HasRotationOnTimeline")),
            }
        )
        # The client's unit update poses the `turret` child of a HasRotationOnTimeline row whose
        # graphics hold no set of directional clips, which its set-up makes only for a row with
        # UseAnimator; a shot pushes the turret back by TurretMovement (docs/findings/aim-angles.md,
        # the turret's rule and "timeline-turn's rows").
        if truthy(row.get("HasRotationOnTimeline")) and not truthy(row.get("UseAnimator")):
            entry["turretMovement"] = number(row, "TurretMovement")
            if row.get("Projectile"):
                entry["projectile"] = row["Projectile"]
        hiding = character_hiding(row)
        if hiding:
            entry["hiding"] = hiding
        if kind == "CHARACTER":
            attack = character_attack(row, name, gaps)
            if attack:
                entry["attack"] = attack
            # The client shows the run in logic state 7 (INGAME_PATHFIND) only for a row with
            # IngamePathfindVisible, else idle (docs/findings/state-clips.md). Written only where
            # set, so other rows' entries are unchanged.
            if truthy(row.get("IngamePathfindVisible")):
                entry["ingamePathfindVisible"] = True
            dash = character_dash(row)
            if dash:
                entry["dash"] = dash
        shadow = character_shadow(row, name, gaps)
        if shadow:
            entry["shadow"] = shadow
    entry["scalePercent"] = number(row, "Scale", 100)
    if kind == "AEO" and any(row.get(column) for column in AEO_EFFECT_COLUMNS):
        components = aeo_components(rows, row, load_sc, name, gaps)
        if components:
            entry["components"] = components
    if not file_name:
        return entry if "components" in entry else None
    sc_name = sc_path(str(file_name))
    entry["sc"] = sc_name[3:-3]
    if kind == "PROJECTILE":
        entry["use360Frames"] = bool(row.get("use360Frames"))
        entry["speed"] = number(row, "Speed")
        entry["flyingBody"] = number(row, "ProjectileRadius") >= 1 and (
            (not row.get("Homing") and number(row, "ProjectileRange") > 0)
            or bool(row.get("CheckCollisions"))
            or row.get("Scatter") == "Circle"
        )
        entry["shadowDisableRotate"] = bool(row.get("ShadowDisableRotate"))
    blue = row.get("BlueExportName") or row.get("ExportName")
    red = row.get("RedExportName") or blue
    if not blue:
        return entry if "components" in entry else None
    sc_file = load_sc(sc_name)
    entry["blue"], entry["red"] = blue, red
    for side, export in (("blueClips", blue), ("redClips", red)):
        entry[side] = clip_set(sc_file, export, name, gaps)
    # Two more columns of parts: the art shown while a shield holds, and a part drawn over the body.
    for side, column in (("blue", "BlueShieldExportName"), ("red", "RedShieldExportName")):
        if row.get(column):
            shield = clip_set(sc_file, row[column], name, gaps)
            if shield:
                entry[side + "Shield"] = row[column]
                entry[side + "ShieldClips"] = shield
    for side, column in (("blueTop", "BlueTopExportName"), ("redTop", "RedTopExportName")):
        if row.get(column):
            why = sc_file.add_export(row[column])
            if why:
                gaps.append({"row": name, "clip": row[column], "why": why})
            else:
                entry[side] = row[column]
    for side, column in (("blueClips", blue), ("redClips", red)):
        if entry["blueClips"] or entry["redClips"]:
            if not entry[side]:
                gaps.append({"row": name, "why": "no export of %s in %s, for one side" % (column, sc_name)})
    if not entry["blueClips"] and not entry["redClips"]:
        gaps.append({"row": name, "why": "no export of %s or %s in %s" % (blue, red, sc_name)})
        del entry["blue"], entry["red"], entry["sc"], entry["blueClips"], entry["redClips"]
        return entry if "components" in entry else None
    if kind == "PROJECTILE":
        # A side with no shadow column of its own takes the row's, as the client does.
        shadows = (("blueShadow", row.get("ShadowExportName")),
                   ("redShadow", row.get("RedShadowExportName") or row.get("ShadowExportName")))
        for side, export in shadows:
            if export:
                why = sc_file.add_export(export)
                if why:
                    gaps.append({"row": name, "clip": export, "why": why})
                else:
                    entry[side] = export
    return entry


def clip_set(sc_file, export, row, gaps):
    """The clips of an export name: {"exact": name} and {"tokens": {token: directions}}."""
    result = {}
    names = sc_file.sc["exports"]
    if export in names:
        why = sc_file.add_export(export)
        if why:
            gaps.append({"row": row, "clip": export, "why": why})
        else:
            result["exact"] = export
    tokens = {}
    pattern = re.compile(re.escape(export) + r"_(.+)_(\d+)$")
    for name in sorted(names):
        found = pattern.match(name)
        if found and CLIP_TOKEN.match(found.group(1)):
            why = sc_file.add_export(name)
            if why:
                gaps.append({"row": row, "clip": name, "why": why})
            else:
                tokens.setdefault(found.group(1), []).append(int(found.group(2)))
    if tokens:
        result["tokens"] = {token: sorted(digits) for token, digits in sorted(tokens.items())}
    return result


def aeo_components(rows, row, load_sc, name, gaps):
    """An area effect's drawn parts, by column and by side's effect: SWF components, flattened."""
    result = {}
    for column in AEO_EFFECT_COLUMNS:
        effect = row.get(column)
        if not effect or effect not in rows.effects:
            continue
        blue = flatten_effect(rows, effect, 0, load_sc, name, gaps, set())
        enemy = rows.effects[effect].get("EnemyVersion") or effect
        red = flatten_effect(rows, enemy, 0, load_sc, name, gaps, set())
        looping = column == "LoopingEffect" or bool(rows.effects[effect].get("Loop"))
        if blue or red:
            result[column] = {"loop": looping, "blue": blue, "red": red}
            if not blue or not red:
                gaps.append({"row": name, "why": "effect %s draws on one side only" % column})
    return result


def flatten_effect(rows, effect_name, delay, load_sc, row, gaps, seen):
    effect = rows.effects.get(effect_name)
    if effect is None or effect_name in seen:
        return []
    seen = seen | {effect_name}
    parts = []
    for component in effect.get("RenderableComponents") or []:
        kind = component.get("Type")
        at = delay + number(component, "Time")
        if kind == "Effect" and component.get("Effect"):
            parts += flatten_effect(rows, component["Effect"], at, load_sc, row, gaps, seen)
        elif kind == "SWF" and component.get("FileName") and component.get("ExportName"):
            sc_name = sc_path(component["FileName"])
            export = component["ExportName"]
            why = load_sc(sc_name).add_export(export)
            if why:
                gaps.append({"row": row, "clip": export, "why": "effect %s: %s" % (effect_name, why)})
                continue
            parts.append(
                {
                    "sc": sc_name[3:-3],
                    "export": export,
                    "timeMs": at,
                    "layer": component.get("Layer") or "Ground",
                    "scalePercent": number(component, "RenderableScale", 100),
                }
            )
    return parts


def read_location(text):
    """A location file's ground and its objects: (sc, export), [(name, x, y)] in the file's order.

    The file holds sections named in its first column. A coordinate left blank is 0, as a blank
    number is in the other tables (Believed: docs/parity/README.md, arena-layout).
    """
    section, name, ground, objects = None, None, None, []
    for line in csv.reader(io.StringIO(text)):
        cells = (line + [""] * 4)[:4]
        if cells[0]:
            section = cells[0]
        elif section == "FileName" and cells[1].startswith("sc/"):
            ground = (cells[1], cells[2])
        elif section == "Objects" and cells[1]:
            name = cells[1]
        elif section == "Objects" and cells[2] not in ("x", "int") and (cells[2] or cells[3]):
            objects.append((name, int(cells[2] or 0), int(cells[3] or 0)))
    if ground is None:
        raise Refused("a location with no ground")
    return ground, objects


def arena_art(rows, apk, load_sc, gaps):
    """The one arena's value in arena.json: its ground and decos, and what it leaves out."""
    arena = next(r for r in rows.csv_rows(apk, "assets/csv_logic/arenas.csv") if r["Name"] == ARENA_ROW)
    locations = rows.csv_rows(apk, "assets/csv_logic/locations.csv")
    location = next(r for r in locations if r["Name"] == arena["PvpLocation"])
    decos = {r["Name"]: r for r in rows.csv_rows(apk, "assets/csv_logic/decos.csv")}
    text = rows.read(apk, "assets/" + location["FileName"]).decode("utf-8", "replace")
    (ground_sc, ground_export), objects = read_location(text)
    why = load_sc(ground_sc).add_export(ground_export)
    if why:
        raise Refused("the ground %s: %s" % (ground_export, why))
    placed = []
    for name, x, y in objects:
        row = decos.get(name)
        if row is None:
            gaps.append({"row": location["Name"], "clip": name, "why": "no decos.csv row"})
            continue
        if name.startswith("foldable"):
            gaps.append({"row": location["Name"], "clip": name, "why": "a foldable display's frame, not baked"})
            continue
        sc_file = load_sc(row["FileName"])
        why = sc_file.add_export(row["ExportName"])
        if why:
            gaps.append({"row": location["Name"], "clip": name, "why": why})
            continue
        for column in ("Effect", "Animate", "SpecialType", "ClassType"):
            if row.get(column):
                gaps.append({"row": location["Name"], "clip": name, "why": "%s is not played" % column})
        if row.get("Visibility") not in ("", None, "Always"):
            gaps.append({"row": location["Name"], "clip": name, "why": "shown at all times, not by Visibility"})
        if row["Layer"] != "Object":
            raise Refused("%s: a deco on the %s layer, which the renderer does not paint" % (name, row["Layer"]))
        placed.append({"name": name, "sc": row["FileName"][3:-3], "export": row["ExportName"], "x": x, "y": y})
    for column in ("OverlaySC", "CloudFileName", "CrowdEffects", "WalkEffect", "LoopingEffect", "ChainedSWF"):
        if location.get(column):
            gaps.append({"row": location["Name"], "clip": column, "why": "the location's column is not drawn"})
    for column in ("Water", "BgGlow", "Glow"):
        if truthy(arena.get(column)):
            gaps.append({"row": ARENA_ROW, "clip": column, "why": "the arena's column is not drawn"})
    return {
        "arena": ARENA_ROW,
        "location": location["Name"],
        "ground": {"sc": ground_sc[3:-3], "export": ground_export},
        "decos": placed,
    }


def tower_rows(rows, apk):
    """The building rows a tower selection can stand: each in-use support card's spawn group's objects."""
    cards = parse_toml(rows.read(apk, SUPPORT_CARDS).decode("utf-8", "replace"))
    names = set()
    for key, card in cards.items():
        if not isinstance(card, dict) or truthy(card.get("NotInUse")):
            continue
        group = rows.rows.get(("ABILITY", card.get("SpawnGroup")))
        if group is None or not group.get("Objects"):
            raise Refused("support card %s: spawn group %s places nothing" % (key, card.get("SpawnGroup")))
        for placed in group["Objects"]:
            if ("BUILDING", placed["Data"]) not in rows.rows:
                raise Refused("support card %s places %s, which is no building" % (key, placed["Data"]))
            names.add(placed["Data"])
    return sorted(names)


def selection_actions(rows, apk):
    """Each in-use support card's `SummonerAction`, by action: the tower it belongs to.

    Client 17.456 moved the Royal Chef's cooking from its own king tower's row (`ChefTowerKing`,
    gone) to the selection: `King_ChefTowers`' `SummonerAction` `ChefTower_CookingAction`, which
    throws `ChefTower_pancake_projectile`. The action belongs to the card's `StatCharacter`
    (`ChefTower`), the tower its troop stands on.
    """
    cards = parse_toml(rows.read(apk, SUPPORT_CARDS).decode("utf-8", "replace"))
    actions = {}
    for key, card in cards.items():
        if not isinstance(card, dict) or truthy(card.get("NotInUse")):
            continue
        action = card.get("SummonerAction")
        if isinstance(action, str) and action:
            owner = card.get("StatCharacter")
            if not isinstance(owner, str) or ("BUILDING", owner) not in rows.rows:
                raise Refused("support card %s: its SummonerAction %s has no tower (StatCharacter %s)" % (key, action, owner))
            actions[action] = owner
    return actions


def tower_projectiles(rows, towers, actions=None):
    """What the towers fire, by tower: every projectile row a walk from the tower's row reaches.

    That is its `Projectile`, its troop's, and any its actions fire, such as the Royal Chef's
    pancakes, and any its selection's `SummonerAction` fires (`selection_actions`). No card reaches
    them, as a tower is no card.
    """
    fired = {}
    walks = [(tower, tower) for tower in towers] + sorted((actions or {}).items())
    for start, tower in walks:
        reached = {"rows": set(), "effects": set(), "prefab": False}
        rows._walk_row(start, reached)
        for name in reached["rows"]:
            if any(section == "PROJECTILE" for section, _ in rows.by_name.get(name, ())):
                fired.setdefault(name, set()).add(tower)
    return fired


def tower_art(rows, apk, load_sc, gaps, names):
    """The towers' value in arena.json: each tower's clips, its troop, ruler and ruin, by row."""
    emitters = json.loads(rows.read(apk, "assets/legacy_vfx/emitters.json"))
    towers = {}
    for name in names:
        row = rows.merged(("BUILDING", name))
        sc_file = load_sc(row["FileName"])
        entry = {
            "sc": row["FileName"][3:-3],
            "blue": row["BlueExportName"],
            "red": row["RedExportName"],
            "hitSpeedMs": number(row, "HitSpeed"),
            "loadTimeMs": number(row, "LoadTime"),
        }
        # A row with HasRotationOnTimeline has its `turret` child posed by the client's unit update,
        # pushed back by TurretMovement as it fires (docs/findings/aim-angles.md, the turret's rule).
        if truthy(row.get("HasRotationOnTimeline")):
            entry["turretMovement"] = number(row, "TurretMovement")
        if row.get("Projectile"):
            entry["projectile"] = row["Projectile"]
        for export in (entry["blue"], entry["red"]):
            why = sc_file.add_export(export)
            if why:
                raise Refused("%s: %s: %s" % (name, export, why))
        for side, column in (("blueTop", "BlueTopExportName"), ("redTop", "RedTopExportName")):
            if row.get(column):
                why = sc_file.add_export(row[column])
                if why:
                    raise Refused("%s: %s: %s" % (name, row[column], why))
                entry[side] = row[column]
        troop = row.get("AttachedCharacter")
        if troop:
            character = rows.merged(("CHARACTER", troop))
            troop_file = load_sc(character["FileName"])
            entry["troop"] = {
                "row": troop,
                "sc": character["FileName"][3:-3],
                "blue": character["BlueExportName"],
                "red": character["RedExportName"],
                "height": number(row, "AttachedCharacterHeight"),
                "blueClips": clip_set(troop_file, character["BlueExportName"], troop, gaps),
                "redClips": clip_set(troop_file, character["RedExportName"], troop, gaps),
            }
            # A part the troop's row draws over it, as a unit's (Roster's top).
            for side, column in (("blueTop", "BlueTopExportName"), ("redTop", "RedTopExportName")):
                if character.get(column):
                    why = troop_file.add_export(character[column])
                    if why:
                        raise Refused("%s: %s: %s" % (troop, character[column], why))
                    entry["troop"][side] = character[column]
        if bool(row.get("IsSummoner")):
            ruler_file = load_sc(RULER_SC)
            for export in RULER_EXPORTS.values():
                why = ruler_file.add_export(export)
                if why:
                    raise Refused("%s: %s: %s" % (name, export, why))
            entry["ruler"] = dict(RULER_EXPORTS, sc=RULER_SC[3:-3])
        # Which names a tower skin set gives it (hud-028), and whether those move its bar: only a row
        # with IsSummonerTower and no IsSummoner takes the set's clip as its bar's (hud-021).
        if row.get("SkinType") in SKIN_TOWERS:
            entry["skinType"] = row["SkinType"]
        if truthy(row.get("IsSummonerTower")) and not truthy(row.get("IsSummoner")):
            entry["skinBar"] = True
            if entry.get("skinType", "PrincessTower") not in SKIN_TOPS:
                raise Refused("%s: a set's top is baked only for %s, not %s" % (name, SKIN_TOPS, entry["skinType"]))
        ruin = tower_ruin(rows, emitters, row["DeathEffect"], load_sc)
        if ruin is None:
            gaps.append({"row": name, "why": "%s names no lasting particle" % row["DeathEffect"]})
        else:
            entry["ruin"] = ruin
        towers[name] = entry
    return towers


def skin_sets(rows, apk, load_sc, gaps):
    """The tower skin sets' value in arena.json, by the id the client knows each by.

    Each set but `Default`, which the client never asks: its file and, for each tower it names, the
    exports of each side, as the client's names object holds them (hud-028). A plain set's names are
    its toml table's; a set with no table for a tower, as every chronos set, builds them from the
    tower's stem. An export the bake cannot show is left out, and listed in the gaps.
    """
    names = parse_toml(rows.read(apk, SKIN_SET_NAMES).decode("utf-8", "replace")).get("TOWER_SKIN_SET", {})
    sets = {}
    for row in rows.csv_rows(apk, table_csv(apk.namelist(), SKIN_SETS)):
        chronos = row["UseChronosId"].lower() == "true"
        set_id = CHRONOS_SKIN_BASE + int(row["Id"]) % 1000000 if chronos else int(row["Id"])
        if set_id == DEFAULT_SKIN_SET:
            continue
        if str(set_id) in sets:
            raise Refused("two tower skin sets have the id %d" % set_id)
        sc_file = load_sc(row["SC"])
        entry = {"name": row["Name"], "sc": row["SC"][3:-3]}
        for tower, stem in SKIN_TOWERS.items():
            table = names.get(row["Name"], {}).get(tower)
            parts = {}
            for side, key, built in SKIN_NAME_KEYS:
                if side.endswith("Top") and tower not in SKIN_TOPS:
                    continue
                export = table.get(key) if table is not None else built % stem
                if not export:
                    continue
                why = sc_file.add_export(export)
                if why:
                    gaps.append({"row": row["Name"], "clip": export, "why": why})
                    continue
                parts[side] = export
            entry[tower] = parts
        sets[str(set_id)] = entry
    return dict(sorted(sets.items(), key=lambda item: int(item[0])))


def tower_ruin(rows, emitters, effect_name, load_sc):
    """The lasting particle of a tower's death effect, which must be one export on both sides."""
    found = []
    effect = rows.effects[effect_name]
    for name in (effect_name, effect.get("EnemyVersion") or effect_name):
        for component in rows.effects[name].get("RenderableComponents") or []:
            emitter = emitters.get(component.get("ParticleEmitterName"))
            if emitter and emitter.get("ParticleMinLife", 0) >= RUIN_LIFE_MS and emitter.get("ParticleCount") == 1:
                found.append((emitter["ParticleResource"][0], emitter["ParticleExportName"][0], component.get("Layer")))
    if not found:
        return None
    if len(set(found)) != 1:
        raise Refused("%s has several ruins: %s" % (effect_name, sorted(set(found))))
    sc_name, export, _ = found[0]
    why = load_sc(sc_name).add_export(export)
    if why:
        raise Refused("the ruin %s: %s" % (export, why))
    return {"sc": sc_name[3:-3], "export": export}


def bake(args):
    os.makedirs(args.out, exist_ok=True)
    os.makedirs(args.work, exist_ok=True)
    apk_path = os.path.join(args.work, INNER_APK)
    with zipfile.ZipFile(args.xapk) as package:
        size = package.getinfo(INNER_APK).file_size
        if not os.path.exists(apk_path) or os.path.getsize(apk_path) != size:
            with package.open(INNER_APK) as source, open(apk_path, "wb") as target:
                shutil.copyfileobj(source, target, 1 << 20)
    with zipfile.ZipFile(apk_path) as apk:
        run_bake(args, apk)


def run_bake(args, apk):
    rows = Rows(apk)
    fingerprint = json.loads(unpack(apk.read("assets/fingerprint.json")))
    forms = rows.forms()
    counts, roster_forms, reached_by, reached_rows = {}, [], {}, {}
    for form in forms:
        reached = rows.walk(form["row"])
        form["class"] = "3D" if reached["prefab"] else "2D"
        key = "%s-%s" % (form["form"], form["class"])
        counts[key] = counts.get(key, 0) + 1
        if form["class"] == "2D":
            roster_forms.append(form)
            reached_rows[form["row"]] = sorted(reached["rows"])
            for row in reached["rows"]:
                reached_by.setdefault(row, set()).add(form["row"])
    # A tower is no card, so no form reaches what it fires.
    towers = tower_rows(rows, apk)
    for projectile, firing in tower_projectiles(rows, towers, selection_actions(rows, apk)).items():
        reached_by.setdefault(projectile, set()).update(firing)

    sources, sc_files, gaps = {}, {}, []

    def load_sc(name):
        if name not in sc_files:
            data = apk.read("assets/" + name)
            sources["assets/" + name] = short_sha(data)
            sc_files[name] = ScFile(name, read_sc(data))
        return sc_files[name]

    roster = {}
    for name in sorted(reached_by):
        for section, key in rows.by_name[name]:
            if section in ENTITY_SECTIONS:
                row = rows.merged((section, key))
                if row.get("PrefabAsset"):
                    gaps.append({"row": name, "why": "a prefab"})
                    continue
                entry = row_art(rows, name, section, row, load_sc, gaps)
                if entry is not None:
                    if name in roster:
                        # The plugin finds a row by name and kind, and holds one row per name.
                        raise Refused("%s has art in two tables" % name)
                    entry["forms"] = sorted(reached_by[name])
                    roster[name] = entry
                else:
                    gaps.append({"row": name, "kind": section, "why": "names no art"})

    look = shadow_look(rows, apk)
    stage = arena_art(rows, apk, load_sc, gaps)
    stage["towers"] = tower_art(rows, apk, load_sc, gaps, towers)
    stage["skinSets"] = skin_sets(rows, apk, load_sc, gaps)

    sources.update(rows.read_files)
    # Every source is hashed and held to the lock before anything is written, so that a refused
    # package leaves no art of its own in the output.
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
        baked.append((name[3:-3], value, atlases))

    sources = dict(sorted(sources.items()))
    if args.write_lock:
        write_json(args.lock, {"dataVersion": DATA_VERSION, "formCounts": counts, "sources": sources}, compact=False)
    with open(args.lock, encoding="utf-8") as lock_file:
        lock = json.load(lock_file)
    if sources != lock["sources"]:
        changed = sorted(k for k in set(sources) | set(lock["sources"]) if sources.get(k) != lock["sources"].get(k))
        raise Refused("sources are not the lock's: %s" % changed[:12])
    if counts != lock["formCounts"]:
        raise Refused("forms are not the lock's: %s against %s" % (counts, lock["formCounts"]))

    sc_dir = os.path.join(args.out, "sc")
    os.makedirs(sc_dir, exist_ok=True)
    outputs, atlas_kinds = {}, {}
    for short, value, atlases in baked:
        value["atlases"] = {}
        for texture, path in atlases:
            atlas_file = "%s_%d" % (short, texture)
            image, pixel, block = read_sctx(apk.read("assets/sc/" + path))
            atlas_kinds[str(pixel)] = atlas_kinds.get(str(pixel), 0) + 1
            target = os.path.join(sc_dir, atlas_file + ".png")
            image.save(target, format="PNG", compress_level=6, optimize=False)
            with open(target, "rb") as written:
                outputs["sc/%s.png" % atlas_file] = short_sha(written.read())
            value["atlases"][str(texture)] = {"file": atlas_file + ".png", "width": image.width, "height": image.height}
        path = os.path.join(sc_dir, short + ".json")
        write_json(path, value, compact=True)
        with open(path, "rb") as written:
            outputs["sc/%s.json" % short] = short_sha(written.read())

    roster_path = os.path.join(args.out, "roster.json")
    write_json(roster_path, {"rows": roster, "forms": roster_forms, "shadowLook": look}, compact=True)
    with open(roster_path, "rb") as written:
        outputs["roster.json"] = short_sha(written.read())
    stage_path = os.path.join(args.out, "arena.json")
    write_json(stage_path, stage, compact=True)
    with open(stage_path, "rb") as written:
        outputs["arena.json"] = short_sha(written.read())
    write_json(
        os.path.join(args.out, "manifest.json"),
        {
            "dataVersionOfPackage": fingerprint.get("version"),
            "fingerprintSha": fingerprint.get("sha"),
            "package": os.path.basename(args.xapk),
            "dataVersion": lock["dataVersion"],
            "formCounts": counts,
            "forms": forms,
            "reachedRows": reached_rows,
            "rowCount": len(roster),
            "scFiles": {name[3:-3]: file.features for name, file in sorted(sc_files.items()) if file.exports},
            "astcPixelTypes": atlas_kinds,
            "gaps": gaps,
            "sources": sources,
            "outputs": dict(sorted(outputs.items())),
        },
        compact=False,
    )


def write_json(path, value, compact):
    with open(path, "w", encoding="utf-8", newline="\n") as out:
        if compact:
            json.dump(value, out, sort_keys=True, separators=(",", ":"))
        else:
            json.dump(value, out, sort_keys=True, indent=2)
        out.write("\n")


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
