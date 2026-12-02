#!/usr/bin/env python3
"""Bakes the battle HUD from the raw game package into what the plugin loads.

Reads the asset split (`innerApk` in version.properties) out of the XAPK into a work file and never
runs anything from it. From it:

  assets/sc/ui.sc, ui_<n>.sctx      the HUD's clips, their child names and text fields, and its bars
  assets/sc/ui_card_items.sc        the card display's frames and top diamonds that sc/ui.sc does not hold
                                    (the hero form's)
  assets/sc/ui_spells.sc and others the hand's card icons, by each card row's IconSWF and IconFile
  assets/csv_logic/spells_*.csv     the card rows
  assets/csv_client/health_bars.csv which clips a health bar row uses
  assets/csv_client/client_globals.csv  how much of the battle a replay shows, and where, and the ghost's
                                    units' alpha
  assets/csv_logic/**               each entity row's HealthBar, HealthBarOffsetY and its Blue and Red
  assets/csv_logic/card_forms.toml  each card form's frame clips and battle top diamonds by rarity
  assets/csv_client/texts.csv       the labels' English text
  assets/font/supercell-magic_0.ttf and sc_ccbackbeatregular.ttf  the two fonts the HUD's fields name

Writes under <out>:

  hud.json               the bars, cards, labels and each font's glyph metrics
  sc/hud_<file>.json     a file's exports, clips, shapes, matrices and colours, in the roster's form,
                         with names, text fields and bounds added
  sc/hud_<file>_<n>.png  its atlases
  sc/hud_font_<font>.png each font's glyph atlas
  hud-manifest.json      every source's hash, every output's hash, and what was not baked, each
                         reached text field naming a font not baked among it

The output is deterministic, and the source hashes must equal the lock's, or the bake is refused.
Findings and provenance: docs/findings/hud.md and docs/provenance/hud.md.

Usage: bake_hud.py --xapk <file> --out <dir> --work <dir> --lock <file> [--write-lock]
"""
import argparse
import csv
import io
import json
import os
import shutil
import struct
import sys
import zipfile

import zstandard
from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from bake_roster import (  # noqa: E402
    blend_known,
    IDENTITY_COLOR,
    IDENTITY_MATRIX,
    NO_INDEX,
    ENTITY_SECTIONS,
    Refused,
    Rows,
    Table,
    DATA_VERSION,
    INNER_APK,
    number,
    ZSTD_MAGIC,
    parse_toml,
    read_sc,
    read_sctx,
    round_float,
    truthy,
    short_sha,
    unpack,
    write_json,
)

UI_EXPORTS = (
    "Replay_HUD_player_bottomMiddle",
    "Replay_HUD_enermy_topMiddle",
    "HUD_topRight_replay",
    "HUD_topRight_replay_overtime",
    "HUD_rightMiddle",
    "card_item_elixir_ingame",
    # The screen banners the client plays at 60 and 30 seconds left and on a new elixir rate.
    "print_60secondsLeft_overtime",
    "print_30secondsLeft",
    "print_elixir_speed",
    # The deploy timer the client shows where a troop card is played: the viewer's and the other side's.
    "troopDeployTimer_player",
    "troopDeployTimer_enemy",
    # The deploy-area overlay's base and border pieces, which the client lays on each tile a side may
    # not deploy on (docs/findings/hud.md, "The deploy-area overlay").
    "deployArea_base",
    "deployArea_side_top",
    "deployArea_side_right",
    "deployArea_side_bottom",
    "deployArea_side_left",
    "deployArea_corner_rightTop",
    "deployArea_corner_rightBottom",
    "deployArea_corner_leftBottom",
    "deployArea_corner_leftTop",
    "deployArea_innerCorner_topRight",
    "deployArea_innerCorner_bottomRight",
    "deployArea_innerCorner_bottomLeft",
    "deployArea_innerCorner_topLeft",
    # The floater the client shows at a tap on the arena with no card selected, with
    # `TID_NO_SPELL_SELECTED_TAP` (docs/findings/hud.md, "Playing from the drawn hand").
    "floater_text",
    # The deploy ghost's placement markers, one a tile size (16.402.20, the ghost's slot +0xa8,
    # FUN_009e63d0; docs/findings/hud.md, "The deploy ghost").
    "spell_placement_1x1",
    "spell_placement_2x2",
    "spell_placement_3x3",
    "spell_placement_4x4",
)
# Children with no value to show or that the client only shows for a button. Their clips are left
# out, which also keeps the scaling grids under the cheer buttons out of the bake. The elixir bar's
# `ghost` is kept: the client scales it to the elixir in hundredths (docs/findings/hud.md).
# The floater's `shadow` is a scaling grid the client stretches to its text, which the plugin does not
# draw: it is left out, a tracked gap (docs/parity/README.md, hand-input).
# The card display's image box: 16.402.20's card display (FUN_00a0bb28) fits a card's icon to the bounds
# of this export's `image` child, centred, at its width (docs/findings/hud.md, "The selected card's frame").
CARD_IMAGE = ("card_item_image", "image")
# The card forms row a card's display draws its frame clip from, and the column for each rarity: a
# Champion card's frame is its form's ChampionFrameExportName, a Legendary's its
# LegendaryFrameExportName, any other's its DefaultFrameExportName (16.402.20, FUN_00a0acc8 and
# FUN_00ed5058), by the rarity of the card the display holds. A card row with no CardForm takes the
# root's default form for its table (FUN_00f7c738): Believed BasicForm for a card's own row, EvoForm
# for an evolved row and HeroForm for a hero row.
BASE_FORM = "BasicForm"
CARD_FORMS = {"frame": BASE_FORM, "evolvedFrame": "EvoForm", "heroFrame": "HeroForm"}
# The files a card display's frame clips are taken from, the first that holds one. 16.402.20 makes every
# frame from one file (FUN_0130cc98 and FUN_0130cc50 with the string DAT_01a7f2d8), which an export it
# does not hold fails; 16.635.3 holds the hero form's frames only in sc/ui_card_items.sc, approximated.
FRAME_FILES = ("sc/ui.sc", "sc/ui_card_items.sc")
# The .sc movie clip modifiers: a mask's begin, after which the clip's children draw the mask; its
# content's begin, after which they draw only where the mask covers; and its end.
MASK_KINDS = (38, 39, 40)
FRAME_COLUMNS = {"Champion": "ChampionFrameExportName", "Legendary": "LegendaryFrameExportName"}
FRAME_DEFAULT = "DefaultFrameExportName"
# The battle top diamond a card display adds over its frame while its flag bit 9 is set, as both the hand's
# and the next card's displays have it (16.402.20, FUN_00a0b0a8; the hand item's flags 0x200 from the table
# at 0x0043c848, the next card's descriptor 0x200): the card form row of the card's slot, its
# BattleLegendaryTopDiamondExportName for a Legendary card, else its BattleTopDiamondExportName (FUN_00ed50c0
# by the rarity row's virtual +0x160, the Legendary test; a Champion takes the default). The baked key, and
# the form row: an evolution slot's card takes the evolution form's, a hero slot's the hero form's.
TOP_FORMS = {"evolvedTop": "EvoForm", "heroTop": "HeroForm"}
TOP_LEGENDARY = "BattleLegendaryTopDiamondExportName"
TOP_DEFAULT = "BattleTopDiamondExportName"
UI_SKIP = {"cheer_button_blue", "cheer_button_red", "clan_icon", "elixir_warning", "bar_refund", "shadow"}
# The bar rows the plugin draws. Summoner, a king tower's (its row's HealthBar, which 16.402.20 resolves by
# name, FUN_00edff7c through FUN_00f1a674), holds a mask the bake keeps (docs/findings/hud.md, "Health bars").
BAR_ROWS = ("Small", "Medium", "High", "Tower", "Summoner")
CARD_TABLES = ("spells_characters", "spells_buildings", "spells_other", "spells_evolved", "spells_hero_form")
ICON_DEFAULT = "sc/ui_spells.sc"
LABELS = (
    "TID_TIME_LEFT",
    "TID_OVERTIME",
    "TID_NEXT_CARD",
    # The banners' words, and the rate banner's text, whose <num> the plugin fills.
    "TID_60",
    "TID_30",
    "TID_SECONDS",
    "TID_LEFT",
    "TID_ELIXIR_MULTIPLIER",
    "TID_NO_SPELL_SELECTED_TAP",
    # A cost badge's text for a card row with Mirror or ManaCostFromSummonerMana (16.402.20, FUN_00a08170).
    "TID_MANA_UNKNOWN",
)
# The name a text field holds, its shipped file, and the atlas it bakes to.
FONTS = {
    "Supercell-Magic": ("assets/font/supercell-magic_0.ttf", "hud_font_magic.png"),
    "SC CCBackBeat": ("assets/font/sc_ccbackbeatregular.ttf", "hud_font_backbeat.png"),
}
# The client_globals rows that frame a replay, and the names the plugin reads them by.
REPLAY_FRAMING = {"REPLAY_BACKGROUND_Y_SIZE": "height", "REPLAY_BACKGROUND_Y_OFFSET": "offset"}

# Printable ASCII: every number and English label the HUD shows.
GLYPHS = "".join(chr(c) for c in range(0x20, 0x7F))
GLYPH_SIZE = 56
# Share of the glyph size the outline reaches. The client's rasterizer was not read
# (docs/parity/README.md, hud-text).
OUTLINE = 4
ATLAS_WIDTH = 1024
TEXT_FIELD_BYTES = 40


def text_fields(data, strings):
    """The text fields of an SC v5 file, by id: its chunk that read_sc passes over."""
    size = struct.unpack_from("<I", data, 6)[0]
    header = Table.root(data[10 : 10 + size])
    pos = 10 + size
    compressed = header.scalar(11, "I")
    body = data[pos : pos + (compressed or len(data) - pos)]
    if body[:4] == ZSTD_MAGIC:
        body = zstandard.ZstdDecompressor().decompressobj().decompress(body)
    chunks, at = [], header.scalar(8, "I")
    while at + 4 <= len(body):
        n = struct.unpack_from("<I", body, at)[0]
        chunks.append(body[at + 4 : at + 4 + n])
        at += 4 + n
    table = Table.root(chunks[1])
    start, count = table._vector(0)
    if count and (len(chunks[1]) - start) != count * TEXT_FIELD_BYTES:
        raise Refused("text fields are not %d-byte structs" % TEXT_FIELD_BYTES)
    fields = {}
    for i in range(count or 0):
        at = start + i * TEXT_FIELD_BYTES
        field_id, font, left, top, right, bottom, color, outline = struct.unpack_from(
            "<HxxIhhhhII", chunks[1], at
        )
        flags, align, size_byte = struct.unpack_from("<BBB", chunks[1], at + 32)
        fields[field_id] = {
            "font": strings[font],
            "box": [left, top, right, bottom],
            "color": color,
            "outline": outline,
            "flags": flags,
            "align": align,
            "size": size_byte,
        }
    return fields


class HudFile:
    """One .sc file's HUD bake: chosen exports and all they hold, less the children named to skip."""

    def __init__(self, name, data, skip=frozenset()):
        self.name, self.skip = name, skip
        self.sc = read_sc(data)
        self.texts = text_fields(data, self.sc["strings"])
        self.clip_ids, self.shape_ids, self.text_ids, self.mask_ids = set(), set(), set(), set()
        self.exports = {}

    def child_name(self, clip, slot):
        names = clip["names"]
        return self.sc["strings"][names[slot]] if slot < len(names) else ""

    def add_export(self, export):
        """Takes an export if all it holds can be shown; returns why not, or None."""
        clip_id = self.sc["exports"].get(export)
        if clip_id is None:
            return "no such export"
        if clip_id not in self.sc["clips"]:
            return "not a clip"
        clips, shapes, texts, masks = set(), set(), set(), set()
        why = self._reach(clip_id, clips, shapes, texts, masks, False)
        if why:
            return why
        self.clip_ids |= clips
        self.shape_ids |= shapes
        self.text_ids |= texts
        self.mask_ids |= masks
        self.exports[export] = clip_id
        return None

    def _reach(self, clip_id, clips, shapes, texts, masks, under_mask):
        """Takes a clip and all it holds, or returns why it cannot be shown. A mask is kept when each of
        the clip's frames places its modifiers in order (begin, content, end) and no clip under a mask
        holds another, which the plugin's mask pass does not nest."""
        if under_mask and self._holds_mask(clip_id, set()):
            return "a mask under a mask in clip %d" % clip_id
        if clip_id in clips:
            return None
        clips.add(clip_id)
        clip = self.sc["clips"][clip_id]
        if clip["grid"]:
            return "a scaling grid in clip %d" % clip_id
        for blend in clip["blend"]:
            if not blend_known(blend):
                return "blend %d in clip %d" % (blend, clip_id)
        why = self._mask_order(clip_id)
        if why:
            return why
        holds = any(clip["children"][slot] in self.sc["modifiers"] for slot in self._used_slots(clip))
        for slot in self._used_slots(clip):
            if self.child_name(clip, slot) in self.skip:
                continue
            child = clip["children"][slot]
            if child in self.sc["modifiers"]:
                masks.add(child)
            elif child in self.sc["shapes"]:
                shapes.add(child)
            elif child in self.sc["clips"]:
                why = self._reach(child, clips, shapes, texts, masks, under_mask or holds)
                if why:
                    return why
            elif child in self.texts:
                texts.add(child)
        return None

    def _holds_mask(self, clip_id, seen):
        """Whether a clip, or a clip it places, places a mask's modifier."""
        if clip_id in seen:
            return False
        seen.add(clip_id)
        clip = self.sc["clips"][clip_id]
        for slot in self._used_slots(clip):
            child = clip["children"][slot]
            if child in self.sc["modifiers"]:
                return True
            if child in self.sc["clips"] and self._holds_mask(child, seen):
                return True
        return False

    def _mask_order(self, clip_id):
        """Why a clip's modifiers cannot be drawn, or None: each frame must place a known kind, as a
        mask's begin, then its content, then its end, and end every mask it begins."""
        clip = self.sc["clips"][clip_id]
        for index, (_, placed) in enumerate(self._placed(clip)):
            expected = 0
            for slot, _, _ in placed:
                child = clip["children"][slot]
                if child not in self.sc["modifiers"]:
                    continue
                kind = self.sc["modifiers"][child]
                if kind not in MASK_KINDS:
                    return "modifier kind %d in clip %d" % (kind, clip_id)
                if kind != MASK_KINDS[expected]:
                    return "a mask out of order in clip %d frame %d" % (clip_id, index)
                expected = (expected + 1) % len(MASK_KINDS)
            if expected:
                return "an unended mask in clip %d frame %d" % (clip_id, index)
        return None

    def font_gaps(self):
        """The reached text fields whose font is not baked: they stay empty, not drawn in another."""
        found = set()
        for clip_id in self.clip_ids:
            clip = self.sc["clips"][clip_id]
            for slot in self._used_slots(clip):
                child = clip["children"][slot]
                if child in self.text_ids and self.texts[child]["font"] not in FONTS:
                    found.add((self.child_name(clip, slot), self.texts[child]["font"]))
        return [
            {"file": self.name, "field": field, "font": font, "why": "font not baked"}
            for field, font in sorted(found)
        ]

    def _used_slots(self, clip):
        used, at = set(), clip["offset"]
        for count, _ in clip["frames"]:
            for i in range(count):
                used.add(self.sc["elements"][at + 3 * i])
            at += 3 * count
        return sorted(used)

    def _placed(self, clip):
        """Each frame's (slot, bank matrix index, bank colour index), less skipped children."""
        frames, at = [], clip["offset"]
        for count, label in clip["frames"]:
            placed = []
            for i in range(count):
                slot, m, c = self.sc["elements"][at + 3 * i : at + 3 * i + 3]
                if self.child_name(clip, slot) not in self.skip:
                    placed.append((slot, m, c))
            at += 3 * count
            frames.append((label, placed))
        return frames

    def bounds(self, clip_id, memo):
        """A clip's reach on its first frame, in its own units: [left, top, right, bottom] or None."""
        if clip_id in memo:
            return memo[clip_id]
        memo[clip_id] = None
        clip = self.sc["clips"][clip_id]
        matrices = self.sc["banks"][clip["bank"]][0]
        found = None
        frames = self._placed(clip)
        for slot, m, _ in frames[0][1] if frames else []:
            matrix = matrices[m] if m != NO_INDEX else IDENTITY_MATRIX
            child = clip["children"][slot]
            corners = []
            if child in self.sc["shapes"]:
                for _, count, offset in self.sc["shapes"][child]:
                    corners += [(x, y) for x, y, _, _ in self.sc["points"][offset : offset + count]]
            elif child in self.sc["clips"]:
                inner = self.bounds(child, memo)
                if inner:
                    corners = [(inner[0], inner[1]), (inner[2], inner[1]), (inner[0], inner[3]), (inner[2], inner[3])]
            for x, y in corners:
                px = matrix[0] * x + matrix[2] * y + matrix[4]
                py = matrix[1] * x + matrix[3] * y + matrix[5]
                found = [px, py, px, py] if found is None else [
                    min(found[0], px), min(found[1], py), max(found[2], px), max(found[3], py)
                ]
        memo[clip_id] = found
        return found

    def bake(self):
        """The file's JSON value, and the atlases it uses."""
        sc = self.sc
        matrices, colors = {IDENTITY_MATRIX: 0}, {IDENTITY_COLOR: 0}
        clips, memo, bounds = {}, {}, {}
        for clip_id in sorted(self.clip_ids):
            clip = sc["clips"][clip_id]
            bank_matrices, bank_colors = sc["banks"][clip["bank"]]
            frames, labels = [], {}
            for index, (label, placed) in enumerate(self._placed(clip)):
                if label is not None and sc["strings"][label]:
                    labels[sc["strings"][label]] = index
                elements = []
                for slot, m, c in placed:
                    matrix = tuple(round_float(v) for v in bank_matrices[m]) if m != NO_INDEX else IDENTITY_MATRIX
                    color = tuple(int(v) for v in bank_colors[c]) if c != NO_INDEX else IDENTITY_COLOR
                    elements += [slot, matrices.setdefault(matrix, len(matrices)), colors.setdefault(color, len(colors))]
                frames.append(elements)
            clips[str(clip_id)] = {
                "fps": clip["fps"],
                "labels": labels,
                "children": clip["children"],
                "names": [self.child_name(clip, slot) for slot in range(len(clip["children"]))],
                "blend": clip["blend"],
                "frames": frames,
            }
            reach = self.bounds(clip_id, memo)
            if reach:
                bounds[str(clip_id)] = [round_float(v) for v in reach]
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
        value = {
            "exports": dict(sorted(self.exports.items())),
            "matrices": [v for matrix in matrices for v in matrix],
            "colors": [v for color in colors for v in color],
            "clips": clips,
            "shapes": shapes,
            "bounds": bounds,
            "texts": {str(i): self.texts[i] for i in sorted(self.text_ids)},
        }
        if self.mask_ids:
            value["masks"] = {str(i): sc["modifiers"][i] for i in sorted(self.mask_ids)}
        return value, sorted(textures)


def bar_by_hitpoints(minimums, hitpoints):
    """The health_bars.csv row a character row naming no HealthBar takes (16.402.20, the character loader
    FUN_00edff7c through FUN_00f1a674): over the rows in the table's order, the first with a
    MinimumHitpointValue (FUN_00f42144, -1 for none), replaced by each later one whose value is below the
    row's hit points and above the kept one's. The hit points are the row's at level index 0
    (FUN_00ee0110 through FUN_00f7e418, which gives the row's Hitpoints itself at that index). minimums is
    [(row name, MinimumHitpointValue or None)] in the table's order; None when no row has a value."""
    kept, kept_value = None, None
    for name, value in minimums:
        if value is None:
            continue
        if kept is None or (value < hitpoints and value > kept_value):
            kept, kept_value = name, value
    return kept


def unit_bar(row, minimums=None):
    """A row's bar and its offsets, or None for a row with none of them. offsetYBlue and offsetYRed are
    what the client adds for the viewer's own side and for the other (HealthBarOffsetYBlue and
    HealthBarOffsetYRed, docs/findings/hud.md). With minimums (a CHARACTER or BUILDING row, see
    bar_by_hitpoints), a row naming no HealthBar takes the row its hit points choose, marked "fallback";
    else its empty bar name stands for the plugin's Medium fallback."""
    bar = row.get("HealthBar") or ""
    offset = number(row, "HealthBarOffsetY")
    blue = number(row, "HealthBarOffsetYBlue")
    red = number(row, "HealthBarOffsetYRed")
    fallback = None
    if not bar and minimums is not None:
        fallback = bar_by_hitpoints(minimums, number(row, "Hitpoints"))
    if not bar and not fallback and not offset and not blue and not red:
        return None
    entry = {"bar": bar or fallback or "", "offsetY": offset, "offsetYBlue": blue, "offsetYRed": red}
    if fallback:
        entry["fallback"] = True
    return entry


def holds_overlay(row):
    """Whether an object of this row shows the deploy-area overlay for 3 s as it dies: its NoDeploySizeW and
    NoDeploySizeH are both above 0 (16.402.20, the object gfx's death virtual `FUN_00940c4c`, docs/findings/
    hud.md, "The hold"). row is a CHARACTER or BUILDING row merged with its TOML override."""
    return number(row, "NoDeploySizeW") > 0 and number(row, "NoDeploySizeH") > 0


def card_row(spells, name):
    """A card's row as the bake reads it: the CSV row with its TOML override over it (`Rows.spells`).

    The card tables' TOML overrides set more than their CSV rows: a hero or evolution row's CSV row is a
    placeholder (`Giant_EV1` names `Knight`), its TOML the real `SummonCharacter`, `SummonCharactersList`,
    icon and `EvolvedSpells`; the audio bake merges the same way, matching crforge's decoded tables.
    """
    return spells.get(name, {})


def listed(value):
    """A list column's entries: a TOML list, or a CSV cell of comma-separated names."""
    if isinstance(value, list):
        return [str(v) for v in value if v]
    return [v.strip() for v in str(value or "").split(",") if v.strip()]


def evolved_row(spells, name):
    """The row a card's evolved play puts down, or None: as 16.402.20's resolver [`FUN_00f7dbd8`, the spell
    row's virtual `+0x1f0`] takes a form other than the basic, the first of the card's `EvolvedSpells` that
    is a spell row of that form; an evolution row names no `CardForm = HeroForm` (docs/provenance/audio.md,
    audio-030). None where the card lists no evolution: its play reads its own row."""
    for evolved in listed(card_row(spells, name).get("EvolvedSpells")):
        if evolved in spells and spells[evolved].get("CardForm") != "HeroForm":
            return evolved
    return None


def deploy_timer(row, entity):
    """A card's deploy timer, as 16.402.20's play handlers make it (docs/findings/deploy.md), or None.

    The handler for the viewer's own side reads the card's first summoned row, SummonCharacter, else
    SummonCharacterSecond, else the first of SummonCharactersList, and its count, max(1, SummonNumber) for
    the first, SummonCharacterSecondCount for the second and the list's length; the other side's reads
    SummonCharacter alone. Either shows a timer only for a row whose SpawnPathfindSpeed is 0, over its
    DeployTime. row is the card's merged row (card_row); SummonCharactersList is set only by the TOML
    overrides. entity(name) is a CHARACTER or BUILDING row, or None.

    "mark" is what 16.402.20's card play construction [`FUN_00e423bc`] hands each unit's graphics as it
    makes them, for a card whose first row does not tunnel in. With no SummonCharacterSecond and a
    DeployTime, the k-th of n units starts its drop once (DeployDelay * k / n) mod DeployTime of its deploy
    time has run, the row's DeployDelay and DeployTime; none is written when DeployDelay is 0, as every
    mark is then 0. With a SummonCharacterSecond, the mark is D * angle / 360 by the unit's formation
    offset's angle (docs/findings/deploy.md): "angle" is set and "delayMs" is the first row's DeployDelay,
    the D the construction takes when the played card's own SummonDeployDelay is 0 (summon_delay).
    """
    def column(name):
        value = row.get(name, "")
        return "" if value is None else value

    def count(name):
        value = column(name)
        return int(value) if value != "" else 0

    first, second = column("SummonCharacter"), column("SummonCharacterSecond")
    members = listed(row.get("SummonCharactersList"))
    primary = max(1, count("SummonNumber")) if first else 0
    units = primary + (count("SummonCharacterSecondCount") if second else 0) + len(members)

    def timer(name):
        found = entity(name) if name else None
        if found is None or number(found, "SpawnPathfindSpeed"):
            return None
        return {"row": name, "ms": number(found, "DeployTime")}

    value = {}
    own = timer(first or second or (members[0] if members else "")) if units > 0 else None
    if own:
        value["player"] = own
    other = timer(first)
    if other:
        value["enemy"] = other
    if not value:
        return None
    value["units"] = units
    found = entity(first) if first else None
    if found is not None and not number(found, "SpawnPathfindSpeed"):
        delay, length = number(found, "DeployDelay"), number(found, "DeployTime")
        if second:
            value["mark"] = {"angle": True, "delayMs": delay}
        elif delay > 0 and length > 0:
            value["mark"] = {"delayMs": delay, "ms": length}
    return value


def summon_delay(row):
    """A card's own SummonDeployDelay, 0 when blank. 16.402.20's card play construction [`FUN_00e423bc`]
    takes it from the played card's own row (the hand card's, `FUN_00f80654`, not the form played) as the
    D of a card with a second character when it is above 0 (docs/findings/deploy.md)."""
    value = row.get("SummonDeployDelay", "")
    try:
        return int(value or 0)
    except (TypeError, ValueError):
        raise Refused("SummonDeployDelay is not a number: %r" % (value,)) from None


def hero_row(spells, name):
    """The row a card's hero play puts down, or None: as 16.402.20's resolver [`FUN_00f7dbd8`] takes a
    form other than the basic, the first of the card's `EvolvedSpells` of that form, here the first naming
    `CardForm = HeroForm` (docs/provenance/audio.md, audio-030). None where the card lists no hero row."""
    for form in listed(card_row(spells, name).get("EvolvedSpells")):
        if form in spells and spells[form].get("CardForm") == "HeroForm":
            return form
    return None


# A card's columns the client's deploy-area overlay reads (docs/findings/hud.md, "The deploy-area overlay"):
# the baked key, and its column in the card tables.
DEPLOY_FLAGS = (
    ("projectile", "Projectile"),
    ("spellAsDeploy", "SpellAsDeploy"),
    ("enemySide", "CanDeployOnEnemySide"),
    ("ownTroops", "OnlyOwnTroops"),
    ("fullLane", "FullLaneDeploy"),
)


def deploy_overlay(row):
    """What 16.402.20's deploy-area overlay reads of a card (FUN_009cb0f4, FUN_00969d44), only what is set.

    "summons": the card's first summoned row is not empty (FUN_00f7e840): a SummonCharacter, or a
    SummonCharacterSecond with a SummonCharacterSecondCount above 0, or an entry of SummonCharactersList,
    which only the TOML overrides set. "radius": its Radius is above 0. The rest are its columns
    Projectile (not empty), SpellAsDeploy, CanDeployOnEnemySide, OnlyOwnTroops and FullLaneDeploy.
    row is the card's merged row (card_row).
    """
    def column(name):
        value = row.get(name, "")
        return "" if value is None else value

    second_count = column("SummonCharacterSecondCount")
    value = {}
    if (
        column("SummonCharacter")
        or (column("SummonCharacterSecond") and second_count != "" and int(second_count) > 0)
        or listed(row.get("SummonCharactersList"))
    ):
        value["summons"] = True
    radius = column("Radius")
    if radius != "" and int(radius) > 0:
        value["radius"] = True
    for key, name in DEPLOY_FLAGS:
        if truthy(column(name)):
            value[key] = True
    return value


def card_frame(form, rarity):
    """The frame clip a card display draws for a card of a rarity in a card form row: the form's
    ChampionFrameExportName for Champion, LegendaryFrameExportName for Legendary, else its
    DefaultFrameExportName (16.402.20, FUN_00ed5058 by the rarity row's virtual tests +0x168 and +0x160,
    which compare the row with the Champion and Legendary rows). Empty when the form names none."""
    value = form.get(FRAME_COLUMNS.get(rarity, FRAME_DEFAULT), "")
    return value if isinstance(value, str) else ""


def top_diamond(form, rarity):
    """The battle top diamond a card display adds for a card of a rarity in a card form row: the form's
    BattleLegendaryTopDiamondExportName for Legendary, else its BattleTopDiamondExportName (16.402.20,
    FUN_00ed50c0). Empty when the form names none."""
    value = form.get(TOP_LEGENDARY if rarity == "Legendary" else TOP_DEFAULT, "")
    return value if isinstance(value, str) else ""


def child_reach(hud_file, export, child):
    """A child's bounds on an export's first frame through its own matrix, in the export's units:
    [left, top, right, bottom], or None."""
    sc = hud_file.sc
    clip_id = sc["exports"].get(export)
    if clip_id is None or clip_id not in sc["clips"]:
        return None
    clip = sc["clips"][clip_id]
    matrices = sc["banks"][clip["bank"]][0]
    frames = hud_file._placed(clip)
    for slot, m, _ in frames[0][1] if frames else []:
        if hud_file.child_name(clip, slot) != child:
            continue
        inner = hud_file.bounds(clip["children"][slot], {})
        if not inner:
            return None
        matrix = matrices[m] if m != NO_INDEX else IDENTITY_MATRIX
        xs, ys = [], []
        for x, y in ((inner[0], inner[1]), (inner[2], inner[1]), (inner[0], inner[3]), (inner[2], inner[3])):
            xs.append(matrix[0] * x + matrix[2] * y + matrix[4])
            ys.append(matrix[1] * x + matrix[3] * y + matrix[5])
        return [round_float(v) for v in (min(xs), min(ys), max(xs), max(ys))]
    return None


def replay_framing(header, rows):
    """How much of the battle a replay shows down the screen, and how far above the arena's far edge
    it starts, in the battle's units: client_globals' REPLAY_BACKGROUND_Y_SIZE and _OFFSET."""
    value = header.index("NumberValue")
    found = {row[0]: row[value] for row in rows if row and row[0] in REPLAY_FRAMING}
    framing = {}
    for key, name in REPLAY_FRAMING.items():
        try:
            framing[name] = int(found[key])
        except (KeyError, ValueError):
            raise Refused("client_globals has no number %s" % key) from None
    return framing


def drag_object_alpha(header, rows):
    """client_globals' SPELL_DRAG_OBJECT_ALPHA: a dragged card's ghost units' alpha, in hundredths. 16.402.20's
    gfx drag set-up (`FUN_0094f538`, which the character gfx's `+0x250` calls on each ghost unit) takes the
    unit's alpha as it times 0.01, docs/findings/hud.md, "The deploy ghost"."""
    value = header.index("NumberValue")
    for row in rows:
        if row and row[0] == "SPELL_DRAG_OBJECT_ALPHA":
            try:
                return int(row[value])
            except ValueError:
                break
    raise Refused("client_globals has no number SPELL_DRAG_OBJECT_ALPHA")


def whole(value):
    """A number column's value, 0 for an empty cell or none."""
    if value is None or value == "":
        return 0
    try:
        return int(value)
    except (TypeError, ValueError):
        raise Refused("not a number: %r" % (value,)) from None


def area_radius(row, entity):
    """Whether a card's area radius is above 0: the card row's +0x180, which 16.402.20's post-load step
    FUN_00f7ee04 fills, and which the deploy ghost reads to show a placement marker (0 or less) or build an
    area indicator (above 0) (FUN_009e4eb4; docs/findings/hud.md, "The deploy ghost").

    In order: the card's Radius when not 0; else its Projectile's Radius when not 0, or that projectile's
    +0x118 row's radius (Believed its SpawnAreaEffectObject: the only area column of the projectiles); else,
    for its SummonCharacter row (its MorphCharacter row when it names one, the character's +0x1f0) with
    Speed 0 and Range above 0, Range plus CollisionRadius (which an attack row's +0x19c may lower but keeps
    above 0); else its AreaEffectObject's Radius. row is the card's merged row; entity(section, name) is an
    object row or None. Only the sign is kept: the value's last term (the +0x19c) is not identified."""
    if whole(row.get("Radius")) != 0:
        return whole(row.get("Radius")) > 0
    projectile = entity("PROJECTILE", row.get("Projectile") or "")
    if projectile:
        if whole(projectile.get("Radius")) != 0:
            return whole(projectile.get("Radius")) > 0
        spawned = entity("AEO", projectile.get("SpawnAreaEffectObject") or "")
        if spawned and whole(spawned.get("Radius")) != 0:
            return whole(spawned.get("Radius")) > 0
    summoned = entity("CHARACTER", row.get("SummonCharacter") or "")
    if summoned and summoned.get("MorphCharacter"):
        summoned = entity("CHARACTER", summoned.get("MorphCharacter"))
    if summoned and whole(summoned.get("Speed")) == 0 and whole(summoned.get("Range")) > 0:
        return True
    area = entity("AEO", row.get("AreaEffectObject") or "")
    return bool(area) and whole(area.get("Radius")) > 0


def placement_tiles(row, entity):
    """The tile size the deploy ghost's placement marker takes for a play whose first unit is of this row,
    or None for the 1x1 marker at scale 1 (16.402.20, FUN_009e4eb4): for a building (IsBuilding, +0x573), or
    a row whose SpawnPathfindMorph row is one, that building's FUN_00ee07ec: its TileSizeOverride when above
    0, else (CollisionRadius + 499) / 500 + 1. The marker is spell_placement_{c}x{c} for c the size clamped
    to 1 to 4, at scale size / c. The ghost tests the row's virtual +0x80 first, Believed true for every
    character and building row (not identified). row is a CHARACTER or BUILDING row merged with its TOML."""
    building = row
    if not truthy(row.get("IsBuilding")):
        building = entity("CHARACTER", row.get("SpawnPathfindMorph") or "")
        if not building or not truthy(building.get("IsBuilding")):
            return None
    if whole(building.get("TileSizeOverride")) > 0:
        return whole(building.get("TileSizeOverride"))
    return (whole(building.get("CollisionRadius")) + 499) // 500 + 1


def table_rows(apk, path):
    text = unpack(apk.read(path)).decode("utf-8")
    rows = list(csv.reader(io.StringIO(text)))
    return rows[0], rows[2:]


def bake_font(data, atlas_file):
    """A font's glyph atlas: each glyph's fill and outline side by side, white on clear."""
    font = ImageFont.truetype(io.BytesIO(data), GLYPH_SIZE)
    ascent, descent = font.getmetrics()
    pad = OUTLINE + 2
    cell_h = ascent + descent + 2 * pad
    x, y = 0, 0
    height = 0
    cells = []
    for char in GLYPHS:
        advance = font.getlength(char)
        cell_w = int(advance) + 2 * pad + 2
        for stroke in (0, OUTLINE):
            if x + cell_w > ATLAS_WIDTH:
                x, y = 0, y + cell_h
            cells.append((char, advance, cell_w, stroke, x, y))
            x += cell_w
        height = y + cell_h
    size = 1
    while size < height:
        size *= 2
    image = Image.new("RGBA", (ATLAS_WIDTH, size), (255, 255, 255, 0))
    draw = ImageDraw.Draw(image)
    glyphs = {}
    for char, advance, cell_w, stroke, cx, cy in cells:
        draw.text((cx + pad, cy + pad), char, font=font, fill=(255, 255, 255, 255), stroke_width=stroke,
                  stroke_fill=(255, 255, 255, 255))
        glyphs.setdefault(char, {"advance": round_float(advance), "w": cell_w, "h": cell_h})[
            "fill" if stroke == 0 else "outline"
        ] = [cx, cy]
    return image, {
        "size": GLYPH_SIZE,
        "ascent": ascent,
        "descent": descent,
        "pad": pad,
        "atlas": {"file": atlas_file, "width": ATLAS_WIDTH, "height": size},
        "glyphs": glyphs,
    }


def bake(args):
    os.makedirs(args.work, exist_ok=True)
    inner = os.path.join(args.work, INNER_APK)
    if not os.path.exists(inner):
        with zipfile.ZipFile(args.xapk) as xapk, xapk.open(INNER_APK) as source, open(inner + ".tmp", "wb") as out:
            shutil.copyfileobj(source, out, 1 << 20)
        os.replace(inner + ".tmp", inner)
    with zipfile.ZipFile(inner) as apk:
        run_bake(args, apk)


def run_bake(args, apk):
    sources, gaps = {}, []

    def read(path):
        data = apk.read(path)
        sources[path] = short_sha(data)
        return data

    files = {"sc/ui.sc": HudFile("sc/ui.sc", read("assets/sc/ui.sc"), frozenset(UI_SKIP))}
    for export in UI_EXPORTS:
        why = files["sc/ui.sc"].add_export(export)
        if why:
            raise Refused("%s: %s" % (export, why))

    forms = parse_toml(unpack(read("assets/csv_logic/card_forms.toml")).decode("utf-8", "replace"))
    form_rows = {}
    for key, form_name in CARD_FORMS.items():
        form_rows[key] = forms.get(form_name)
        if not isinstance(form_rows[key], dict):
            raise Refused("card_forms has no row %s" % form_name)
    top_rows = {}
    for key, form_name in TOP_FORMS.items():
        top_rows[key] = forms.get(form_name)
        if not isinstance(top_rows[key], dict):
            raise Refused("card_forms has no row %s" % form_name)
    frames = sorted(
        (
            {card_frame(row, rarity) for row in form_rows.values() for rarity in list(FRAME_COLUMNS) + [""]}
            | {top_diamond(row, rarity) for row in top_rows.values() for rarity in ("Legendary", "")}
        )
        - {""}
    )
    frame_files = {}
    for export in frames:
        for path in FRAME_FILES:
            if path not in files:
                files[path] = HudFile(path, read("assets/" + path), frozenset(UI_SKIP))
            if export in files[path].sc["exports"]:
                why = files[path].add_export(export)
                if why:
                    raise Refused("%s: %s" % (export, why))
                frame_files[export] = "hud_" + path[3:-3]
                break
        else:
            raise Refused("no frame file holds %s" % export)
    card_image = child_reach(files["sc/ui.sc"], *CARD_IMAGE)
    if card_image is None:
        raise Refused("%s has no %s child with bounds" % CARD_IMAGE)

    header, rows = table_rows(apk, "assets/csv_client/health_bars.csv")
    sources["assets/csv_client/health_bars.csv"] = short_sha(apk.read("assets/csv_client/health_bars.csv"))
    columns = {name: header.index(name) for name in header}
    bars = {}
    minimums = []
    for row in rows:
        name = row[columns["Name"]]
        value = row[columns["MinimumHitpointValue"]].strip()
        minimums.append((name, int(value) if value else None))
        if name in BAR_ROWS:
            exports = {
                "player": row[columns["PlayerExportName"]],
                "enemy": row[columns["EnemyExportName"]],
                "playerNumber": row[columns["NoDamagePlayerExportName"]],
                "enemyNumber": row[columns["NoDamageEnemyExportName"]],
            }
            for export in exports.values():
                why = files["sc/ui.sc"].add_export(export)
                if why:
                    raise Refused("%s: %s" % (export, why))
            bars[name] = exports

    header, rows = table_rows(apk, "assets/csv_client/client_globals.csv")
    sources["assets/csv_client/client_globals.csv"] = short_sha(apk.read("assets/csv_client/client_globals.csv"))
    framing = replay_framing(header, rows)
    drag_alpha = drag_object_alpha(header, rows)

    rows_by_name = Rows(apk)
    units = {}
    holds = set()
    for name in sorted(rows_by_name.by_name):
        for section, key in rows_by_name.by_name[name]:
            if section in ENTITY_SECTIONS:
                characters = section in ("CHARACTER", "BUILDING")
                entry = unit_bar(rows_by_name.merged((section, key)), minimums if characters else None)
                if entry:
                    units[name] = entry
            if section in ("CHARACTER", "BUILDING") and holds_overlay(rows_by_name.merged((section, key))):
                holds.add(name)
    sources.update(rows_by_name.read_files)

    def entity(section, name):
        """An object row by section, CHARACTER taking a BUILDING row of the name too, or None."""
        sections = ("CHARACTER", "BUILDING") if section == "CHARACTER" else (section,)
        for found, key in rows_by_name.by_name.get(name, ()) if name else ():
            if found in sections:
                return rows_by_name.merged((found, key))
        return None

    tiles = {}
    for name in sorted(rows_by_name.by_name):
        row = entity("CHARACTER", name)
        size = placement_tiles(row, entity) if row else None
        if size is not None:
            tiles[name] = size

    def summoned(name):
        for section, key in rows_by_name.by_name.get(name, ()):
            if section in ("CHARACTER", "BUILDING"):
                return rows_by_name.merged((section, key))
        return None

    cards = {}
    for table in CARD_TABLES:
        path = "assets/csv_logic/%s.csv" % table
        if path not in apk.namelist():
            gaps.append({"table": table, "why": "no such table"})
            continue
        sources[path] = short_sha(apk.read(path))
        header, rows = table_rows(apk, path)
        name_at = header.index("Name")
        for csv_row in rows:
            name = csv_row[name_at]
            if not name or name in cards:
                continue
            row = card_row(rows_by_name.spells, name)
            icon = row.get("IconFile") or ""
            if not icon:
                continue
            swf = row.get("IconSWF") or ICON_DEFAULT
            if swf not in files:
                files[swf] = HudFile(swf, read("assets/" + swf))
            why = files[swf].add_export(icon)
            if why:
                gaps.append({"card": name, "icon": icon, "file": swf, "why": why})
                continue
            cards[name] = {"sc": "hud_" + swf[3:-3], "export": icon}
            timer = deploy_timer(row, summoned)
            if timer:
                cards[name]["deployTimer"] = timer
            evolved = evolved_row(rows_by_name.spells, name)
            if evolved:
                cards[name]["evolved"] = evolved
            hero = hero_row(rows_by_name.spells, name)
            if hero:
                cards[name]["hero"] = hero
            delay = summon_delay(row)
            if delay > 0:
                cards[name]["summonDelayMs"] = delay
            if truthy(row.get("Mirror", "")):
                cards[name]["mirror"] = True
            # The cost badge shows TID_MANA_UNKNOWN for such a row, else its ManaCost (16.402.20,
            # FUN_00a08170 with FUN_00f7ede4: the spell loader's Mirror and ManaCostFromSummonerMana).
            if truthy(row.get("Mirror", "")) or truthy(row.get("ManaCostFromSummonerMana", "")):
                cards[name]["manaUnknown"] = True
            deploy = deploy_overlay(row)
            if deploy:
                cards[name]["deploy"] = deploy
            # The deploy ghost shows a placement marker only for a card whose area radius is 0 or less.
            if area_radius(row, entity):
                cards[name]["area"] = True
            # The card's rarity row, whose `SpellSelectedSound` the client plays as it is selected.
            rarity = row.get("Rarity") or ""
            if rarity:
                cards[name]["rarity"] = rarity
            # The frame clip of the card's base form, by its rarity, and of its evolved and hero forms
            # where it has those rows: a display holding the card draws its next play's form's frame.
            for key, form_row in form_rows.items():
                if key == "evolvedFrame" and "evolved" not in cards[name]:
                    continue
                if key == "heroFrame" and "hero" not in cards[name]:
                    continue
                frame = card_frame(form_row, rarity)
                if frame:
                    cards[name][key] = frame
            # The battle top diamond of the card's evolution and hero forms where it has those rows: a
            # display adds its slot's form's, the evolution form's before the hero's (FUN_00ed4c2c).
            for key, top_row in top_rows.items():
                if (key == "evolvedTop" and "evolved" not in cards[name]) or (
                    key == "heroTop" and "hero" not in cards[name]
                ):
                    continue
                top = top_diamond(top_row, rarity)
                if top:
                    cards[name][key] = top

    header, rows = table_rows(apk, "assets/csv_client/texts.csv")
    sources["assets/csv_client/texts.csv"] = short_sha(apk.read("assets/csv_client/texts.csv"))
    english = header.index("EN")
    labels = {row[0]: row[english] for row in rows if row and row[0] in LABELS}
    if len(labels) != len(LABELS):
        raise Refused("labels missing: %s" % sorted(set(LABELS) - set(labels)))

    font_data = {name: read(path) for name, (path, _) in FONTS.items()}

    baked = []
    for path in sorted(files):
        hud_file = files[path]
        if not hud_file.exports:
            continue
        gaps += hud_file.font_gaps()
        value, textures = hud_file.bake()
        atlases = []
        for texture in textures:
            atlas = hud_file.sc["atlases"][texture]
            if not atlas:
                raise Refused("%s: texture %d is not external" % (path, texture))
            sources["assets/sc/" + atlas] = short_sha(apk.read("assets/sc/" + atlas))
            atlases.append((texture, atlas))
        baked.append(("hud_" + path[3:-3], value, atlases))

    sources = dict(sorted(sources.items()))
    if args.write_lock:
        write_json(args.lock, {"dataVersion": DATA_VERSION, "sources": sources}, compact=False)
    with open(args.lock, encoding="utf-8") as lock_file:
        lock = json.load(lock_file)
    if sources != lock["sources"]:
        changed = sorted(k for k in set(sources) | set(lock["sources"]) if sources.get(k) != lock["sources"].get(k))
        raise Refused("sources are not the lock's: %s" % changed[:12])

    sc_dir = os.path.join(args.out, "sc")
    os.makedirs(sc_dir, exist_ok=True)
    outputs = {}

    def record(relative):
        with open(os.path.join(args.out, relative), "rb") as written:
            outputs[relative] = short_sha(written.read())

    for short, value, atlases in baked:
        value["atlases"] = {}
        for texture, path in atlases:
            atlas_file = "%s_%d" % (short, texture)
            image = read_sctx(apk.read("assets/sc/" + path))[0]
            image.save(os.path.join(sc_dir, atlas_file + ".png"), format="PNG", compress_level=6, optimize=False)
            record("sc/%s.png" % atlas_file)
            value["atlases"][str(texture)] = {"file": atlas_file + ".png", "width": image.width, "height": image.height}
        write_json(os.path.join(sc_dir, short + ".json"), value, compact=True)
        record("sc/%s.json" % short)

    fonts = {}
    for name, (_, atlas_file) in FONTS.items():
        image, fonts[name] = bake_font(font_data[name], atlas_file)
        image.save(os.path.join(sc_dir, atlas_file), format="PNG", compress_level=6, optimize=False)
        record("sc/" + atlas_file)
    write_json(
        os.path.join(args.out, "hud.json"),
        {
            "bars": bars,
            "units": units,
            "holdsOverlay": sorted(holds),
            "cards": dict(sorted(cards.items())),
            "labels": labels,
            "fonts": fonts,
            "replayFraming": framing,
            "dragObjectAlpha": drag_alpha,
            "placementTiles": dict(sorted(tiles.items())),
            "cardImage": card_image,
            "frameFiles": dict(sorted(frame_files.items())),
        },
        compact=True,
    )
    record("hud.json")
    write_json(
        os.path.join(args.out, "hud-manifest.json"),
        {"gaps": gaps, "sources": sources, "outputs": dict(sorted(outputs.items()))},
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
