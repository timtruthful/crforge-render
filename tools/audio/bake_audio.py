#!/usr/bin/env python3
"""Bakes the renderer's battle sound from the raw game package.

Reads each trigger table, follows it to the FMOD events its effects name, walks those events through
their banks to the samples they play, decodes those samples to WAV with vgmstream (a separate program,
run and never linked) and writes the manifest the audio package loads. Nothing here plays an event:
the FMOD Engine is not used. Each part's static bus gain, its faders from its track to the master bus,
is read from the banks; modulators, snapshots, ducking and effect DSP are absent (docs/parity/audio.md).

The bank walk (docs/findings/audio-bake.md):

    strings bank: event path -> GUID
    EVNT -> timeline -> instruments placed on it (start, length, in samples at 48 kHz)
    MUIT: a playlist of instruments with weights
    WAIT: one waveform -> WAV: subsound number in the bank's FSB5 chunk

Deterministic: the same package, lock and decoder give the same bytes. Refuses a package or decoder
whose hashes are not the lock's. Run with --update-lock to write the lock after a version bump.

Run it as python3 -I, on a package treated as untrusted: it is parsed as data and nothing in it runs.
"""

import argparse
import csv
import hashlib
import io
import json
import lzma
import os
import platform
import re
import shutil
import struct
import subprocess
import sys
import urllib.request
import zipfile
from collections import Counter, OrderedDict

import zstandard

sys.path.insert(0, os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "bake"))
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


VERSION = read_version()

# The row columns whose effect a rule fires, and the kinds of row they are read from.
MOMENTS = (
    "SpawnEffect",
    "AttackStartEffect",
    "MoveEffect",
    "DeathEffect",
    "DamageEffect",
    "DamageEffectSpecial",
    "ProjectileEffect",
    "KamikazeEffect",
    "LandingEffect",
    "DestroyAtLimitEffect",
    "DashStartEffect",
    "ChargeEffect",
    "DashEffect",
)
# A row whose kamikaze attack ends it: its death told with cause KAMIKAZE sounds its
# `KamikazeEffect`, if any, and no death effect (docs/provenance/audio.md, audio-024).
KAMIKAZE = "Kamikaze"
# A row whose run shows while it pathfinds in game: client 16.402.20 takes the run's slot in logic
# state 7 only for it, else idle, so its footsteps follow (docs/findings/state-clips.md).
PATHFIND_VISIBLE = "IngamePathfindVisible"
# A row's attack clip timing columns (docs/findings/attack-clips.md, attack-clips-009): the first
# step's `VisualHitSpeed` and whether its attack sequence's mode is not `None`, as client 16.402.20's
# loader builds them. The wind-up sound follows the clip's schedule, which these change.
ATTACK_SEQUENCE_MODES = {"None": 0, "StaticLoop": 1, "HittimeLoop": 2, "Hittime": 3, "Manual": 4}
# A beam row's stage effects (the inferno beams, audio-beams): each held by the attacker from the
# tick its attack reaches that stage while its beam holds, as the effects plugin plays them
# (docs/parity/effects.md, beam-stages). A `beam` line gives the stage times, `VariableDamageTime1`
# and `VariableDamageTime2`, the battle's window walk over its attack timer.
BEAM = ("TargettedDamageEffect1", "TargettedDamageEffect2", "TargettedDamageEffect3")
BEAM_TIMES = ("VariableDamageTime1", "VariableDamageTime2")
# `DestroyAtLimitEffect` fires only on a row with `DestroyAtLimit`, as it leaves at its spawn limit
# (audio-025); a row without the flag keeps no such moment.
LIMIT = ("DestroyAtLimitEffect", "DestroyAtLimit")
# `ChargeEffect` plays as the unit takes the charge's clip slot, which it takes only where the row
# has a clip for it (audio-032): a 2D row's `charge` clip. A 3D form's slot is its ASM's, not read
# here, so its moment is a gap.
CHARGE = ("ChargeEffect", "charge")
ROW_KINDS = ("CHARACTER", "BUILDING")
# What a unit holds while it is out of deploying: an effect that lasts as long as its owner, so its
# sounds play while the owner is there (docs/provenance/audio.md, audio-018).
CONTINUOUS = "ContinuousEffect"
# An area effect's columns, each run from the area's first tick until it leaves (audio-017). Each is
# baked as `AEO.<column>`, so that no name a unit row also has can collide.
AREA_KIND = "AEO"
AREA_MOMENTS = ("ScaledEffect", "LoopingEffect", "OneShotEffect")
# An area's `HitEffect`, once on each of its hit passes (audio-037; the fork's `TickFrame.areaHitPasses`).
AREA_HIT = "HitEffect"
# A buff's columns as the 16.402.20 buff graphics object plays them (audio-019): `Effect` once as it
# appears, and the rest held until it goes. Baked as `BUFF.<column>`.
BUFF_KIND = "BUFF"
BUFF_ONCE = "Effect"
BUFF_LASTING = ("PreContinuousEffect", "ContinuousEffect", "TopEffect")
# A buff's replacement for its holder's `DeathEffect` (audio-020).
DEATH_OVERRIDE = "DeathEffectOverride"
# A buff's columns the 16.402.20 logic buff plays once (audio-028): `HitEffect` on each hit of its
# damage over time, `RemoveEffect` as an instance is removed. Baked as `BUFF.<column>`. A row whose
# `HitEffect` has a sound also gets a `hit` line with the numbers that time its hits.
BUFF_LOGIC = ("HitEffect", "RemoveEffect")
BUFF_HIT_NUMBERS = ("HitFrequency", "DamagePerSecond", "CrownTowerDamagePerHit", "HitTickFromSource")
# Client 17.456 moved a buff's damage over time and its hit's effect into a `Damage` table: each
# column of 16.635 and the `Damage` field that stands for it where the row has no such column
# (`Vines_Trap_Snare_Base`: `HitEffect`, `DamagePerSecond` 60 and `CrownTowerDamagePerHit` 14 became
# `Damage.Effect`, `Damage.BaseDamage` 60 and `Damage.TowerDamage` 14; docs/findings/version-move-17456.md).
# Believed: that client 17.456 plays `Damage.Effect` on each hit as 16.402.20 plays `HitEffect`.
BUFF_DAMAGE = {"HitEffect": "Damage.Effect", "DamagePerSecond": "Damage.BaseDamage", "CrownTowerDamagePerHit": "Damage.TowerDamage"}
# A row file's overlays: an `EXT` row names its `Base` as `<kind>.<row>`, and its columns replace
# that row's. Each is read as a row of its own name in that kind (audio-028 for buffs, audio-029 for
# the rest), so the evolved and hero forms the battle tells by their own names sound.
EXT_KIND = "EXT"
# A projectile row's one moment, as it leaves: its `DeathEffect` when it has one and sets
# `ProjectileRange` (a flying body), else its `HitEffect` (docs/provenance/audio.md, audio-012).
PROJECTILE_KIND = "PROJECTILE"
# The kinds an `EXT` row can be read as: the ones the bake walks.
OVERLAY_KINDS = ROW_KINDS + (PROJECTILE_KIND, AREA_KIND, BUFF_KIND)
IMPACT = "ProjectileImpact"
# A row drawn as a 3D form: its `PrefabAsset`. Which clip times its wind-up and footsteps in the
# client was not read, so it gets no 2D clip timing and those two moments are a gap (audio-029).
PREFAB = "PrefabAsset"
CLIP_MOMENTS = ("AttackStartEffect", "MoveEffect")
ROW_NUMBERS = ("HitSpeed", "LoadTime", "DeployTime")
# A card play's two sounds (docs/provenance/audio.md, audio-030): as the 16.402.20 battle runs a play,
# the battle graphics' play handler plays the played spell row's `CastSound`, an FMOD event named by
# its path, and the logic then spawns the row's `Effect` at the placed point. Baked as
# `SPELL.<column>` under the spell row's name, and a `play` line names the row each card's form
# resolves to. A `mirror` line names a Mirror hand card, whose play repeats its side's last card and
# then spawns its own row's `Effect` (audio-036).
SPELL_KIND = "SPELL"
SPELL_CAST = "CastSound"
SPELL_EFFECT = "Effect"
# The card tables, in the package's `csv_logic/`, and the TOML row kind that overrides each one's rows.
SPELL_TABLES = (
    ("spells_characters", "SPELL_CHARACTER"),
    ("spells_buildings", "SPELL_BUILDING"),
    ("spells_other", "SPELL_OTHER"),
    ("spells_evolved", "SPELL_EVOLVED"),
    ("spells_hero_form", "SPELL_HERO"),
)
# The tables a card in the hand comes from; the evolved and hero tables hold its forms.
HAND_TABLES = ("spells_characters", "spells_buildings", "spells_other")
SPELL_COLUMNS = (SPELL_CAST, SPELL_EFFECT, "Mirror", "CardForm")
BARE_HEADER = re.compile(r"""^\s*\[["']?([^\].'"]+)["']?\]\s*$""")
EVOLVED_SPELLS = re.compile(r"^\s*EvolvedSpells\s*=\s*\[([^\]]*)\]\s*$")
# The tables the bake reads, inside the package's asset folder.
TABLES = (
    "legacy_vfx/effects.json",
    "csv_client/sounds.csv",
    "csv_client/music.csv",
    "csv_client/client_globals.csv",
    "csv_logic/rarities.csv",
    "fingerprint.json",
)
# Sounds of the hand the client plays from paths in its code, which its tables' root loads into the
# slots its card item reads (16.402.20, docs/findings/hud.md, "Playing from the drawn hand"): its own
# select sound (`+0xa00`) and a card's arrival in a hand slot (`+0xa80`).
SELECT_SPELL = "soundbanks/ui_battle_general/ui_battle_general_select_spell"
CARD_FLY_IN = "soundbanks/ui_battle_general/ui_battle_general_card_fly_in"
STRINGS_BANK = "soundbanks/clashroyale.strings.bank"
# The master bank: the mixer's group and return buses and its master bus, which every event's input
# bus feeds (docs/findings/audio-bake.md, "The mixer"). `assets.scdb` names it the project's master bank.
MASTER_BANK = "soundbanks/clashroyale.bank"
# The kinds of bus a bank holds: an event's input bus, its master track, its tracks and the mixer's
# groups (all `GBUS`), the mixer's returns and its master bus.
BUS_KINDS = (b"IBUS", b"GBUS", b"MBUS", b"RBUS")
NO_GUID = "0" * 32
# What precedes an instrument's track bus in its `INST`: a value field of 24 bytes after the word
# 0x7fffffff, at byte 80 of all 4,437 instrument records in the 16.635 banks.
TRACK_MARK = b"\xff\xff\xff\x7f\x18\0"
# FMOD Studio timelines count in samples at this rate (arithmetic check: docs/findings/audio-bake.md).
TIMELINE_RATE = 48000
ZSTD_MAGIC = b"\x28\xb5\x2f\xfd"


# The playlist modes read as a weighted random choice of one entry (Sounds._choices).
RANDOM_MODES = (1, 2)


# --- FMOD banks ------------------------------------------------------------------------------------


def chunks(data, start, end):
    """The RIFF chunks in a range: (id, list type or None, body start, body end)."""
    at = start
    while at + 8 <= end:
        cid = data[at : at + 4]
        size = struct.unpack_from("<I", data, at + 4)[0]
        if cid in (b"RIFF", b"LIST"):
            yield cid, data[at + 8 : at + 12], at + 12, at + 8 + size
        else:
            yield cid, None, at + 8, at + 8 + size
        at += 8 + size + (size & 1)


def read_strings(data):
    """The strings bank's map of GUID to path: a radix tree, then GUIDs sorted, then label text.

    The tree's records are 8 bytes, (label offset:24, first character:8) and (first child:24, child
    count:8). A record with no children is a leaf, and its first-child field is its GUID's number.
    """
    at = data.find(b"STDT")
    if at < 0:
        raise Refused("no STDT chunk in the strings bank")
    size = struct.unpack_from("<I", data, at + 4)[0]
    body = data[at + 8 : at + 8 + size]
    word = lambda pos: struct.unpack_from("<I", body, pos)[0]
    # The GUID table's place is found, not assumed: the first run that leaves every leaf in range.
    leaves = []
    labels = {}
    stack = [(0, b"")]
    guid_start, count = locate_guids(body)
    pool = guid_start + 16 * count + 4
    while stack:
        node, prefix = stack.pop()
        label, child = word(8 + 8 * node), word(12 + 8 * node)
        offset = label & 0xFFFFFF
        text = prefix
        if offset != 0xFFFFFF:
            end = body.index(b"\0", pool + offset)
            text = prefix + body[pool + offset : end]
        first, children = child & 0xFFFFFF, child >> 24
        if children == 0:
            leaves.append((first, text))
        else:
            stack.extend((c, text) for c in range(first, first + children))
    for number, text in leaves:
        if number >= count:
            raise Refused("a string leaf names GUID %d of %d" % (number, count))
        labels[body[guid_start + 16 * number : guid_start + 16 * number + 16].hex()] = text.decode("utf-8")
    return labels


def locate_guids(body):
    """Where the GUID table starts and how many it holds.

    The table lies between the tree and the label pool, a 4-byte word apart from the pool. Its place
    is tested, not assumed: at the right one, every record's first character, in lower case, is its
    label's.
    """
    word = lambda pos: struct.unpack_from("<I", body, pos)[0]
    nodes, seen, stack, leaves = 0, set(), [0], 0
    while stack:
        node = stack.pop()
        if node in seen:
            continue
        seen.add(node)
        nodes = max(nodes, node + 1)
        child = word(12 + 8 * node)
        first, children = child & 0xFFFFFF, child >> 24
        if children == 0:
            leaves += 1
        else:
            stack.extend(range(first, first + children))
    for start in range(8 + 8 * nodes, 8 + 8 * nodes + 64, 4):
        pool = start + 16 * leaves + 4
        if pool >= len(body):
            break
        if all(
            word(8 + 8 * node) & 0xFFFFFF == 0xFFFFFF
            or bytes([body[pool + (word(8 + 8 * node) & 0xFFFFFF)]]).lower()[0] == word(8 + 8 * node) >> 24
            for node in seen
        ):
            return start, leaves
    raise Refused("the strings bank's GUID table was not found")


class Bank:
    """One bank's object graph, keyed by GUID hex."""

    def __init__(self, name, data):
        self.name = name
        self.data = data
        self.events = {}
        self.timelines = {}
        self.instruments = {}
        self.waves = {}
        self.buses = {}
        self.tracks = {}
        self.fsb = None
        self._walk(0, len(data))

    def _walk(self, start, end):
        for cid, kind, a, z in chunks(self.data, start, end):
            if kind is not None:
                if kind == b"EVNT":
                    head = self._first(a, z)
                    self.events[self.data[head : head + 16].hex()] = self.data[head : self._end(a, z)]
                elif kind == b"TMLN":
                    self._timeline(a, z)
                elif kind == b"MUIT":
                    self._multi(a, z)
                elif kind == b"WAIT":
                    self._wave_instrument(a, z)
                elif kind in (b"EVIT", b"PRIT", b"SLNI", b"CMDI", b"PMLO", b"PARM", b"EFIT", b"SPIT"):
                    head = self._first(a, z)
                    guid = self.data[head : head + 16].hex()
                    self.instruments[guid] = {"type": kind.decode()}
                    self._track(guid, a, z)
                elif kind in BUS_KINDS:
                    self._bus(a, z)
                else:
                    self._walk(a, z)
            elif cid == b"WAV ":
                self._wave(a, z)
            elif cid == b"SND ":
                self.fsb = (a, z)

    def _bus(self, a, z):
        """A bus: its GUID and parent from its first chunk, and its fader's volume in dB from `BUS `.

        `BUS ` is two words, then fields: a list is its count coded 2n+1 and a stride, an empty one
        no stride; a value is its size, even, then its bytes. The third field is the fader, two floats
        of which the first is the volume (W-18 and audio-033: a snapshot's levels, such as
        `All_Mute`'s -80 on `bus:/SFX` and `bus:/Music`, are in the same unit).
        """
        head = next(chunks(self.data, a, z))
        first = self.data[head[2] : head[3]]
        if len(first) < 34 or first[16:18] != b"\x18\0":
            raise Refused("%s: a bus record of %d bytes" % (self.name, len(first)))
        body = self._body(a, z, b"BUS ")
        at = 8
        volume = None
        for field in range(4):
            header = struct.unpack_from("<H", body, at)[0]
            at += 2
            if header & 1:
                count = header >> 1
                if count:
                    at += 2 + count * struct.unpack_from("<H", body, at)[0]
            else:
                if field == 2:
                    if header != 8:
                        raise Refused("%s: a bus fader of %d bytes" % (self.name, header))
                    volume = struct.unpack_from("<f", body, at)[0]
                at += header
        if volume is None:
            raise Refused("%s: a bus with no fader" % self.name)
        self.buses[first[:16].hex()] = {"parent": first[18:34].hex(), "volume": volume}

    def _first(self, a, z):
        return next(chunks(self.data, a, z))[2]

    def _end(self, a, z):
        return next(chunks(self.data, a, z))[3]

    def _body(self, a, z, wanted):
        for cid, kind, x, y in chunks(self.data, a, z):
            if cid == wanted and kind is None:
                return self.data[x:y]
        raise Refused("%s: no %s chunk" % (self.name, wanted.decode()))

    def _timeline(self, a, z):
        raw = self._body(a, z, b"TLNB")
        loops = False
        for cid, kind, x, y in chunks(self.data, a, z):
            if kind == b"TRNS" and y - x > 4:
                loops = True
        self.timelines[raw[:16].hex()] = {"raw": raw, "loops": loops}

    def _multi(self, a, z):
        guid = self._body(a, z, b"MUIB")[:16].hex()
        playlist = self._body(a, z, b"PLST")
        mode = struct.unpack_from("<I", playlist, 0)[0]
        entries = []
        # A list's header is its count coded as 2n+1, then its stride. An empty list has no stride.
        count = (struct.unpack_from("<H", playlist, 8)[0] - 1) // 2
        if count and (struct.unpack_from("<H", playlist, 10)[0] != 20 or len(playlist) != 12 + count * 20):
            raise Refused("%s: playlist of %d in %d bytes" % (self.name, count, len(playlist)))
        for i in range(count):
            at = 12 + 20 * i
            entries.append((playlist[at : at + 16].hex(), struct.unpack_from("<f", playlist, at + 16)[0]))
        gain, semis = self._instrument_fields(a, z)
        self.instruments[guid] = {"type": "MUIT", "mode": mode, "entries": entries, "gain": gain, "semis": semis}
        self._track(guid, a, z)

    def _wave_instrument(self, a, z):
        body = self._body(a, z, b"WAIB")
        gain, semis = self._instrument_fields(a, z)
        self.instruments[body[:16].hex()] = {"type": "WAIT", "wave": body[16:32].hex(), "gain": gain, "semis": semis}
        self._track(body[:16].hex(), a, z)

    def _instrument_fields(self, a, z):
        """An instrument's volume in dB and pitch in semitones, the two floats after its owner GUID."""
        return struct.unpack_from("<ff", self._body(a, z, b"INST"), 16)

    def _track(self, guid, a, z):
        for cid, kind, x, y in chunks(self.data, a, z):
            if cid == b"INST" and kind is None and y - x >= 102 and self.data[x + 80 : x + 86] == TRACK_MARK:
                self.tracks[guid] = self.data[x + 86 : x + 102].hex()

    def track(self, instrument):
        """The bus of the track an instrument is placed on: the GUID after the marker at byte 80 of
        its `INST`, which every instrument record in the 16.635 banks has there (audio-033)."""
        return self.tracks.get(instrument)

    def _wave(self, a, z):
        body = self.data[a:z]
        size = struct.unpack_from("<H", body, 16)[0]
        if size != 12:
            raise Refused("%s: waveform record of %d bytes" % (self.name, size))
        which, subsound = struct.unpack_from("<II", body, 18)
        self.waves[body[:16].hex()] = (which, subsound)

    def placements(self, timeline):
        """What a timeline places: (instrument, start, length), found by the GUIDs the bank knows."""
        raw = self.timelines[timeline]["raw"]
        placed = []
        at = 16
        while at + 24 <= len(raw):
            guid = raw[at : at + 16].hex()
            if guid in self.instruments:
                start, length = struct.unpack_from("<II", raw, at + 16)
                placed.append((guid, start, length))
                at += 24
            else:
                at += 1
        return placed

    def event_timeline(self, event):
        """The timeline an event's record names: the 16 bytes at its fixed place."""
        return self.events[event][32:48].hex()

    def event_buses(self, event):
        """The event's input bus, which feeds the mixer, and its master track, after its timeline."""
        record = self.events[event]
        return record[48:64].hex(), record[64:80].hex()


def event_key(sound):
    """The manifest's key of a bank-relative sound path: `soundbanks/<bank>/<name>` as `<bank>/<name>`."""
    if sound.startswith("event:/"):
        raise Refused("an event path, not a bank path: " + sound)
    parts = sound.split("/")
    if len(parts) != 3 or parts[0] != "soundbanks":
        raise Refused("unexpected sound path: " + sound)
    return parts[1] + "/" + parts[2]


class Sounds:
    """Finds a sound's event in its bank, and what the event plays."""

    def __init__(self, read_asset):
        self.read_asset = read_asset
        self.names = read_strings(read_asset(STRINGS_BANK))
        self.banks = {}
        self.by_leaf = {}
        self.gaps = []
        self.used_banks = OrderedDict()
        self.master = None

    def mixer(self):
        """The master bank's buses: the mixer every event's input bus feeds."""
        if self.master is None:
            self.master = Bank("clashroyale", self.read_asset(MASTER_BANK))
        return self.master.buses

    def route(self, bank, event, instrument, key):
        """An instrument's static bus gain in dB and the mixer group its event feeds, or None and a gap.

        The sum of each fader on its way to the speakers: its track, the tracks above it up to the
        event's master track, then the event's input bus and every mixer bus above that up to the
        master bus (audio-033). Only faders: effects, sends, modulators, snapshots and VCAs are not
        run (docs/parity/audio.md, `audio-bus-mix`).
        """
        source, master = bank.event_buses(event)
        at = bank.track(instrument)
        if at is None:
            self.gaps.append((key, "an instrument with no track bus"))
            return None
        gain, last = 0.0, None
        while at != NO_GUID:
            bus = bank.buses.get(at)
            if bus is None:
                self.gaps.append((key, "a track bus not in the bank"))
                return None
            gain, last, at = gain + bus["volume"], at, bus["parent"]
        if last != master:
            self.gaps.append((key, "a track that does not end at the event's master track"))
            return None
        mixer = self.mixer()
        at, group, steps = source, None, 0
        while at != NO_GUID:
            bus = bank.buses.get(at) or mixer.get(at)
            steps += 1
            if bus is None or steps > 64:
                self.gaps.append((key, "a bus on the way to the mixer is not in the bank or the master bank"))
                return None
            if group is None and self.names.get(at, "").startswith("bus:/"):
                group = self.names[at]
            gain, last, at = gain + bus["volume"], at, bus["parent"]
        if self.names.get(last) != "bus:/":
            self.gaps.append((key, "an input bus that does not reach the master bus"))
            return None
        return gain, group

    def bank(self, name):
        if name not in self.banks:
            self.banks[name] = Bank(name, self.read_asset("soundbanks/%s.bank" % name))
            leaves = {}
            for guid in self.banks[name].events:
                path = self.names.get(guid)
                if path:
                    leaves.setdefault(path.rsplit("/", 1)[1], []).append(guid)
            self.by_leaf[name] = leaves
        return self.banks[name]

    def resolve(self, key):
        """The event's plan, or None and a recorded gap. A plan is a list of parts, each a playlist."""
        bank_name, leaf = key.split("/", 1)
        bank = self.bank(bank_name)
        guids = self.by_leaf[bank_name].get(leaf, [])
        if len(guids) != 1:
            self.gaps.append((key, "%d events of that name in the bank" % len(guids)))
            return None
        timeline = bank.event_timeline(guids[0])
        if timeline not in bank.timelines:
            self.gaps.append((key, "the event's timeline is not in the bank"))
            return None
        placed = bank.placements(timeline)
        if not placed:
            self.gaps.append((key, "the timeline places no instrument (a parameter sheet or an empty event)"))
            return None
        parts = []
        for instrument, start, length in placed:
            if bank.instruments[instrument]["type"] == "CMDI":
                # A command instrument plays no sample: it acts on another event, by a command word
                # not read (audio-028). The event's sampled parts still play; the command is a gap.
                self.gaps.append((key, "a command instrument, left out: its command is not read"))
                continue
            choices = self._choices(bank, instrument, key)
            if choices is None:
                return None
            routed = self.route(bank, guids[0], instrument, key)
            if routed is None:
                return None
            parts.append({"start": start, "length": length, "choices": choices, "bus": routed[0], "group": routed[1]})
        if not parts:
            return None
        return {"path": self.names[guids[0]], "loops": bank.timelines[timeline]["loops"], "parts": parts}

    def _choices(self, bank, instrument, key):
        """An instrument's playlist as (weight, gain dB, semitones, subsound)."""
        item = bank.instruments[instrument]
        if item["type"] == "WAIT":
            wave = self._wave(bank, item, key)
            return None if wave is None else [(100.0, item["gain"], item["semis"], wave)]
        if item["type"] != "MUIT":
            self.gaps.append((key, "an instrument of type %s" % item["type"]))
            return None
        # Mode 2 on 1,375 of 1,408 lists (W-18). Mode 1 is a weighted random choice too (Believed, by
        # its weights: 6 of 17.456's 32 lists of mode 1 set unequal ones, such as 42.5/42.5/15, and a
        # weight matters only to a draw; it holds 17.456's `BattleMusic`, docs/findings/audio-bake.md).
        # A single play draws the same way under either. Other modes are not known to be a choice.
        if item["mode"] not in RANDOM_MODES and len(item["entries"]) > 1:
            self.gaps.append((key, "a playlist of mode %d" % item["mode"]))
            return None
        choices = []
        for guid, weight in item["entries"]:
            entry = bank.instruments.get(guid)
            if entry is None or entry["type"] != "WAIT":
                self.gaps.append((key, "a playlist entry that is not a waveform"))
                return None
            wave = self._wave(bank, entry, key)
            if wave is None:
                return None
            choices.append((weight, item["gain"] + entry["gain"], item["semis"] + entry["semis"], wave))
        if not choices:
            self.gaps.append((key, "an empty playlist"))
            return None
        return choices

    def _wave(self, bank, instrument, key):
        wave = bank.waves.get(instrument["wave"])
        if wave is None:
            self.gaps.append((key, "a waveform stored in another bank"))
            return None
        if wave[0] != 0:
            self.gaps.append((key, "a waveform in sample set %d" % wave[0]))
            return None
        return wave[1]


# --- Tables ----------------------------------------------------------------------------------------


def unpack(data):
    """A table file: LZMA with a 32-bit size, or plain."""
    if data[:1] == b"\x5d":
        try:
            return lzma.LZMADecompressor(format=lzma.FORMAT_ALONE).decompress(data[:9] + b"\0\0\0\0" + data[9:])
        except lzma.LZMAError:
            pass
    return data


# Keys and headers may be indented: 155 of the 302 row files indent theirs, and a reader that wanted
# them at the line's start read those rows as empty, so units such as Berserker made no sound.
ROW_HEADER = re.compile(r"^\s*\[([A-Z_]+)\.([^\].]+)\]\s*$")
# A buff's `Damage` table (client 17.456: `[BUFF.<row>.Damage]`), read into its row as `Damage.<key>`.
DAMAGE_HEADER = re.compile(r"^\s*\[([A-Z_]+)\.([^\].]+)\.Damage\]\s*$")
# A boolean is read as 1 or 0: `LoopMoveEffect = true` was not read at all before.
# A scalar column: a string, double-quoted (16.635) or single-quoted (a TOML literal string, as client
# 17.456 writes every one: `AttackStartEffect='ArcherAttackStart'`), an integer, or a boolean.
SCALAR = re.compile(r"""^\s*([A-Za-z0-9_]+)\s*=\s*("([^"]*)"|'([^']*)'|-?\d+|true|false)\s*$""")
# A quoted string in a list, either quote.
QUOTED = re.compile(r""""([^"]*)"|'([^']*)'""")


def scalar_string(match):
    """A SCALAR match's string, unquoted, or None for a number or a boolean."""
    return match.group(3) if match.group(3) is not None else match.group(4)


def read_rows(text, rows):
    """A row file's scalar columns, first value kept, as W-06 read its repeated keys."""
    current, prefix = None, ""
    for line in text.splitlines():
        if line.lstrip().startswith("["):
            match = ROW_HEADER.match(line)
            current, prefix = None, ""
            if match:
                current = rows.setdefault((match.group(1), match.group(2)), {})
            match = DAMAGE_HEADER.match(line)
            if match:
                current, prefix = rows.setdefault((match.group(1), match.group(2)), {}), "Damage."
            continue
        if current is None:
            continue
        match = SCALAR.match(line)
        if match and prefix + match.group(1) not in current:
            value = match.group(2)
            if scalar_string(match) is not None:
                value = scalar_string(match)
            elif value in ("true", "false"):
                value = 1 if value == "true" else 0
            else:
                value = int(value)
            current[prefix + match.group(1)] = value


def row_value(rows, kind, name, column, depth=0):
    """A column of a row, following its `Base` chain."""
    row = rows.get((kind, name))
    if row is None or depth > 8:
        return None
    if column in row:
        return row[column]
    base = row.get("Base")
    if isinstance(base, str):
        if "." in base:
            # An overlay's parent, as `<kind>.<row>`: it may sit in another kind.
            kind, base = base.split(".", 1)
        return row_value(rows, kind, base, column, depth + 1)
    return None


def overlays(rows):
    """Each `EXT` row, read as a row of its own name over the row its `Base` names.

    Its kind is the one its `Base` names, through any `EXT.<row>` links, as the fork's decoded tables
    place it: `CHARACTER.Cannon` makes a character row, though Cannon is a building. Its parent is
    that kind's row of that name, else the overlay of that name, else a unit row of that name in the
    other unit kind. Returns the overlays over a kind the bake walks whose parent is in no row file
    read: they stay unread.
    """
    ext = {name: row for (kind, name), row in rows.items() if kind == EXT_KIND}
    placed = {}

    def place(name, depth=0):
        """(kind, parent as `<kind>.<row>`), or None."""
        if name in placed:
            return placed[name]
        placed[name] = None
        base = ext[name].get("Base")
        result = None
        if isinstance(base, str) and "." in base and depth <= 8:
            kind, parent = base.split(".", 1)
            if kind == EXT_KIND:
                above = place(parent, depth + 1) if parent in ext else None
                if above is not None:
                    result = (above[0], above[0] + "." + parent)
            elif kind in OVERLAY_KINDS:
                if (kind, parent) in rows:
                    result = (kind, kind + "." + parent)
                elif parent in ext:
                    above = place(parent, depth + 1)
                    if above is not None:
                        result = (kind, above[0] + "." + parent)
                elif kind in ROW_KINDS:
                    other = next((k for k in ROW_KINDS if (k, parent) in rows), None)
                    if other is not None:
                        result = (kind, other + "." + parent)
        placed[name] = result
        return result

    unread = []
    for name in sorted(ext):
        found = place(name)
        if found is None:
            base = ext[name].get("Base")
            if isinstance(base, str) and base.split(".", 1)[0] in OVERLAY_KINDS + (EXT_KIND,):
                unread.append((name, base))
            continue
        kind, parent = found
        row = dict(rows.get((kind, name), {}))
        row.update(ext[name])
        row["Base"] = parent
        rows[(kind, name)] = row
    return unread


def read_globals(text):
    """client_globals.csv: a name, with its values on the name's row and on the blank-named rows after."""
    values = OrderedDict()
    name = None
    for cells in csv.reader(io.StringIO(text)):
        if not cells:
            continue
        if cells[0]:
            name = cells[0]
            values.setdefault(name, [])
        if name is not None:
            cell = next((c for c in cells[1:] if c), None)
            if cell is not None:
                values[name].append(cell)
    return values


def flatten_effect(effects, name, delay, sounds, seen, repeat=0, cutoff=None, force_loop=False):
    """An effect's sounds as (delay in ms, sound, repeat in ms), on W-16's effect clock (16.402.20).

    A component starts once elapsed reaches its `Time`, a negative one at once, and a nested effect's
    components count from its own start. With `ForcedLength` the effect ends at that length, and a
    component due at or after it never starts, nor does anything nested past it. A `Loop` effect
    with `ForcedLength` restarts at that length, so its sounds come again every `ForcedLength` ms
    for as long as its owner keeps it (`repeat`); a `Loop` effect without one never restarts, so
    each sound starts once. `force_loop` is a buff's `LoopContinuousEffect`, which loops the effect
    whatever its row says. Returns False when a repeat sits inside another, which no rule here
    places: the caller makes that a gap.
    """
    if name in seen or name not in effects:
        return True
    seen = seen | {name}
    effect = effects[name]
    forced = int(effect.get("ForcedLength", 0) or 0)
    whole = True
    if forced > 0:
        end = delay + forced
        cutoff = end if cutoff is None else min(cutoff, end)
        if effect.get("Loop") or force_loop:
            if repeat:
                return False
            repeat = forced
    for component in effect.get("RenderableComponents", []):
        at = delay + max(0, int(component.get("Time", 0) or 0))
        if cutoff is not None and at >= cutoff:
            continue
        sound = component.get("Sound")
        if sound:
            sounds.append((at, sound, repeat))
        nested = component.get("Effect")
        if nested:
            whole = flatten_effect(effects, nested, at, sounds, seen, repeat, cutoff) and whole
    return whole


# --- Clips -----------------------------------------------------------------------------------------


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


def read_clips(data):
    """An SC v5 file's clips by export name: frame count, rate and frame labels."""
    if data[:2] != b"SC" or struct.unpack_from("<I", data, 2)[0] != 5:
        raise Refused("not an SC v5 file")
    size = struct.unpack_from("<I", data, 6)[0]
    pos = 10
    header = Table.root(data[pos : pos + size])
    pos += size
    compressed = header.scalar(11, "I")
    body = data[pos : pos + (compressed or len(data) - pos)]
    if body[:4] == ZSTD_MAGIC:
        body = zstandard.ZstdDecompressor().decompressobj().decompress(body)
    storage_size = struct.unpack_from("<I", body, 0)[0]
    strings = Table.root(body[4 : 4 + storage_size]).strings(0)
    sections, at = [], header.scalar(8, "I")
    while at + 4 <= len(body):
        n = struct.unpack_from("<I", body, at)[0]
        sections.append(body[at + 4 : at + 4 + n])
        at += 4 + n
    if len(sections) != 6:
        raise Refused("%d chunks, 6 are read" % len(sections))
    names = Table.root(sections[0])
    exports = {strings[r]: i for r, i in zip(names.scalars(1, "I"), names.scalars(0, "H"))}
    by_id = {}
    for clip in Table.root(sections[3]).tables(0):
        frames = [struct.unpack_from("<II", clip.buf, f) for f in clip.structs(8, 8)]
        labels = {strings[label]: i for i, (_, label) in enumerate(frames) if strings[label]}
        count = len(frames) or len(clip.scalars(12, "H"))
        by_id[clip.scalar(0, "H")] = {"frames": count, "fps": clip.scalar(2, "B"), "labels": labels}
    return {name: by_id[i] for name, i in exports.items() if i in by_id}


def clip_of(clips, export, action):
    """A row's clip of an action, in the direction W-02 measured, or any if that one is absent."""
    if not export:
        return None
    preferred = "%s_%s1_5" % (export, action)
    if preferred in clips:
        return clips[preferred]
    prefix = "%s_%s1_" % (export, action)
    for name in sorted(clips):
        if name.startswith(prefix):
            return clips[name]
    return None


# --- Decoding --------------------------------------------------------------------------------------


def get_decoder(lock, work):
    """vgmstream, fetched once and checked against the lock. It runs as its own process."""
    entry = lock["decoder"]
    folder = os.path.join(work, "vgmstream-" + entry["version"])
    binary = os.path.join(folder, "vgmstream-cli")
    if not os.path.exists(binary):
        os.makedirs(folder, exist_ok=True)
        archive = os.path.join(folder, "vgmstream-linux.zip")
        fetched = archive
        if not os.path.exists(archive):
            fetched = archive + ".tmp"
            with urllib.request.urlopen(entry["url"], timeout=120) as response, open(fetched, "wb") as out:
                shutil.copyfileobj(response, out)
        with open(fetched, "rb") as f:
            digest = hashlib.sha256(f.read()).hexdigest()
        if digest != entry["sha256"]:
            os.remove(fetched)
            raise Refused(
                "the decoder downloaded from %s did not match the lock (sha256 %s, the lock says %s): "
                "it was removed, and the next bake downloads it again" % (entry["url"], digest, entry["sha256"])
            )
        os.replace(fetched, archive)
        with zipfile.ZipFile(archive) as z, z.open("vgmstream-cli") as source, open(binary + ".tmp", "wb") as out:
            shutil.copyfileobj(source, out)
        os.chmod(binary + ".tmp", 0o755)
        os.replace(binary + ".tmp", binary)
    return binary


def decode(decoder, bank_file, subsound, out):
    """Writes one subsound as a WAV. vgmstream numbers from 1 and our waveform records from 0."""
    os.makedirs(os.path.dirname(out), exist_ok=True)
    done = subprocess.run(
        [decoder, "-i", "-s", str(subsound + 1), "-o", out, bank_file],
        stdout=subprocess.DEVNULL,
        stderr=subprocess.PIPE,
        timeout=600,
        check=False,
    )
    if done.returncode != 0 or not os.path.exists(out):
        raise Refused("vgmstream failed on %s subsound %d: %s" % (bank_file, subsound, done.stderr[:200]))
    return wav_shape(out)


def wav_shape(path):
    """(channels, rate, frames) of a PCM WAV, checked to be the 16-bit form the audio package reads."""
    with open(path, "rb") as f:
        head = f.read(4096)
    if head[:4] != b"RIFF" or head[8:12] != b"WAVE":
        raise Refused(path + " is not a WAV")
    channels, rate, bits, data_size = None, None, None, None
    for cid, _, a, z in chunks(head, 12, len(head) + 8):
        if cid == b"fmt ":
            fmt, channels, rate, _, _, bits = struct.unpack_from("<HHIIHH", head, a)
            if fmt != 1:
                raise Refused("%s: WAV format %d" % (path, fmt))
        elif cid == b"data":
            data_size = z - a
            break
    if bits != 16 or data_size is None:
        raise Refused("%s: %s bits" % (path, bits))
    return channels, rate, data_size // (channels * 2)


# --- The bake --------------------------------------------------------------------------------------


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--xapk", required=True)
    parser.add_argument("--lock", required=True)
    parser.add_argument("--work", required=True, help="where the decoder and intermediate files go")
    parser.add_argument("--out", required=True, help="the folder to write the manifest and samples in")
    parser.add_argument("--update-lock", action="store_true", help="write the lock from this package")
    args = parser.parse_args()
    try:
        bake(args)
    except Refused as e:
        print("refused: %s" % e, file=sys.stderr)
        return 2
    return 0


def bake(args):
    if sys.platform != "linux" or platform.machine() != "x86_64":
        raise Refused(
            "the pinned decoder, vgmstream-cli, is built for Linux x86-64 only, and this machine is %s %s: "
            "the sound cannot be baked here (docs/parity/audio.md, audio-decoder-platform)"
            % (sys.platform, platform.machine())
        )
    with open(args.lock, encoding="utf-8") as f:
        lock = json.load(f)
    with zipfile.ZipFile(args.xapk) as xapk, xapk.open(VERSION["innerApk"]) as apk_file, zipfile.ZipFile(apk_file) as apk:
        source_hashes = {}

        def read_asset(name):
            data = apk.read("assets/" + name)
            source_hashes[name] = hashlib.sha1(data).hexdigest()
            return data

        run_bake(args, lock, apk, read_asset, source_hashes)


def run_bake(args, lock, apk, read_asset, source_hashes):
    effects = json.loads(unpack(read_asset("legacy_vfx/effects.json")))
    globals_table = read_globals(unpack(read_asset("csv_client/client_globals.csv")).decode("utf-8"))
    music = music_rows(unpack(read_asset("csv_client/music.csv")).decode("utf-8"))
    sound_rows = music_rows(unpack(read_asset("csv_client/sounds.csv")).decode("utf-8"))
    rarities = rarity_sounds(unpack(read_asset("csv_logic/rarities.csv")).decode("utf-8"))
    fingerprint = json.loads(unpack(read_asset("fingerprint.json")))

    rows = {}
    for name in row_tomls(apk.namelist()):
        read_rows(unpack(apk.read(name)).decode("utf-8"), rows)
    unread = overlays(rows)

    spells = read_spells(apk, read_asset)

    sounds = Sounds(read_asset)
    keys, moments, row_lines, gaps = walk_rows(rows, effects, read_asset)
    gaps.extend(("row", name, "an EXT row whose Base %s is in no row file read" % base) for name, base in unread)
    moments.extend(walk_plays(spells, effects, keys, gaps))
    global_lines = walk_globals(globals_table, music, sound_rows, keys, rarities)

    plans = OrderedDict()
    for key in sorted(keys):
        plan = sounds.resolve(key)
        if plan is not None:
            plans[key] = plan
    gaps.extend(("event", key, why) for key, why in sounds.gaps)

    # Every source is read by now. It is held to the lock before anything is written, and the output
    # is made aside and moved into place only once it is the lock's, so a refused package or a
    # failed decode leaves the last good bake as it was.
    sources = dict(sorted(source_hashes.items()))
    if not args.update_lock:
        check_sources(lock, sources)
    staging = os.path.join(args.work, "out")
    if os.path.isdir(staging):
        shutil.rmtree(staging)
    os.makedirs(staging)
    decoder = get_decoder(lock, args.work)
    bank_dir = os.path.join(args.work, "banks")
    if os.path.isdir(bank_dir):
        shutil.rmtree(bank_dir)
    os.makedirs(bank_dir)

    event_lines = []
    samples = {}
    for key, plan in plans.items():
        bank_name = key.split("/", 1)[0]
        bank_file = os.path.join(bank_dir, bank_name + ".bank")
        if not os.path.exists(bank_file):
            with open(bank_file, "wb") as f:
                f.write(sounds.banks[bank_name].data)
        event_lines.append("event\t%s\t%d\t%s" % (key, 1 if plan["loops"] else 0, plan["path"]))
        for index, part in enumerate(plan["parts"]):
            for weight, gain, semis, subsound in part["choices"]:
                file_name = "samples/%s/%d.wav" % (bank_name, subsound)
                if file_name not in samples:
                    samples[file_name] = decode(decoder, bank_file, subsound, os.path.join(staging, file_name))
                channels, rate, frames = samples[file_name]
                event_lines.append(
                    "choice\t%s\t%d\t%d\t%d\t%s\t%s\t%s\t%s\t%d\t%d\t%d"
                    % (key, index, part["start"], part["length"], fmt(weight), fmt(gain), fmt(semis), file_name, channels, rate, frames)
                )
            event_lines.append("mix\t%s\t%d\t%s\t%s" % (key, index, fmt(part["bus"]), part["group"]))
    shutil.rmtree(bank_dir, ignore_errors=True)

    moment_lines = [
        m
        for m in moments
        if m.startswith(("override\t", "kamikaze\t", "pathfindvisible\t", "attacktiming\t", "beam\t", "hit\t", "play\t", "mirror\t"))
        or m.split("\t")[5] in plans
    ]
    for m in moments:
        fields = m.split("\t")
        if fields[0] == "moment" and fields[5] not in plans:
            gaps.append(("moment", fields[1] + " " + fields[2], "its sound %s has no plan" % fields[5]))
    global_lines = [g for g in global_lines if g.split("\t")[2] in plans or g.split("\t")[2] == "-"]

    version = "%s %s" % (fingerprint.get("version", "?"), fingerprint.get("sha", "?"))
    manifest = ["version\t" + version] + row_lines + moment_lines + global_lines + event_lines
    manifest_bytes = ("\n".join(manifest) + "\n").encode("utf-8")
    with open(os.path.join(staging, "audio-manifest.tsv"), "wb") as f:
        f.write(manifest_bytes)
    gap_text = "".join("%s\t%s\t%s\n" % g for g in sorted(set(gaps)))
    with open(os.path.join(staging, "audio-gaps.tsv"), "w", encoding="utf-8") as f:
        f.write(gap_text)

    digest = hashlib.sha256(manifest_bytes)
    digest.update(gap_text.encode("utf-8"))
    for file_name in sorted(samples):
        with open(os.path.join(staging, file_name), "rb") as f:
            digest.update(file_name.encode())
            digest.update(hashlib.sha256(f.read()).digest())
    output_sha = digest.hexdigest()

    if args.update_lock:
        lock.update({"dataVersion": VERSION["dataVersion"], "sources": sources, "output_sha256": output_sha})
        with open(args.lock, "w", encoding="utf-8") as f:
            json.dump(lock, f, indent=1, sort_keys=True)
            f.write("\n")
    elif lock.get("output_sha256") != output_sha:
        raise Refused("the output hashes to %s, the lock says %s" % (output_sha, lock.get("output_sha256")))
    if os.path.isdir(args.out):
        shutil.rmtree(args.out)
    os.makedirs(os.path.dirname(os.path.abspath(args.out)), exist_ok=True)
    shutil.move(staging, args.out)
    print(
        "baked %d events, %d samples, %d moments, %d gaps; output %s"
        % (len(plans), len(samples), sum(1 for m in moment_lines if m.startswith("moment\t")), len(set(gaps)), output_sha)
    )


def check_sources(lock, sources):
    for name, sha in sources.items():
        expected = lock.get("sources", {}).get(name)
        if expected != sha:
            raise Refused("%s hashes to %s, the lock says %s" % (name, sha, expected))


def fmt(value):
    """A float as the shortest text that is the same on every run."""
    return ("%.4f" % value).rstrip("0").rstrip(".") or "0"


def music_rows(text):
    """sounds.csv or music.csv: name to (bank stem, event leaf)."""
    table = {}
    for cells in csv.reader(io.StringIO(text)):
        if len(cells) >= 3 and cells[1].startswith("soundbanks/"):
            stem = cells[1][len("soundbanks/") : -len(".bank")]
            table[cells[0]] = stem + "/" + cells[2].rsplit("/", 1)[1]
    return table


def walk_rows(rows, effects, read_asset):
    """Every unit row's numbers, clip timing and moment sounds, and the area and buff rows' sounds."""
    keys = set()
    moments = []
    row_lines = []
    gaps = []
    clip_files = {}
    for (kind, name) in sorted(rows):
        if kind == PROJECTILE_KIND:
            impact = impact_effect(rows, name)
            if impact is not None:
                found = moment_effects(effects, name, IMPACT, impact[1], gaps, impact[0])
                add_moments(effects, name, found, keys, moments, gaps)
            continue
        if kind == AREA_KIND:
            for column in AREA_MOMENTS:
                effect = row_value(rows, kind, name, column)
                if isinstance(effect, str) and effect:
                    found = moment_effects(effects, name, kind + "." + column, effect, gaps)
                    add_moments(effects, name, found, keys, moments, gaps, lasting=True)
            effect = row_value(rows, kind, name, AREA_HIT)
            if isinstance(effect, str) and effect:
                found = moment_effects(effects, name, kind + "." + AREA_HIT, effect, gaps)
                add_moments(effects, name, found, keys, moments, gaps)
            continue
        if kind == BUFF_KIND:
            walk_buff(rows, effects, name, keys, moments, gaps)
            continue
        if kind not in ROW_KINDS:
            continue
        found = []
        prefab = row_value(rows, kind, name, PREFAB)
        three_d = isinstance(prefab, str) and bool(prefab)
        for column in MOMENTS:
            effect = row_value(rows, kind, name, column)
            if not isinstance(effect, str) or not effect:
                continue
            if column == LIMIT[0] and not row_value(rows, kind, name, LIMIT[1]):
                continue
            if three_d and column in CLIP_MOMENTS:
                if effect in effects and has_sound(effects, effect):
                    gaps.append(("moment", name + " " + column, "a 3D form: which clip times it is not read"))
                continue
            if column == CHARGE[0]:
                if three_d:
                    if effect in effects and has_sound(effects, effect):
                        gaps.append(("moment", name + " " + column, "a 3D form: whether its ASM has the charge's state is not read"))
                    continue
                if not has_clip(rows, kind, name, read_asset, clip_files, gaps, CHARGE[1]):
                    continue
            found.extend(moment_effects(effects, name, column, effect, gaps))
        continuous = row_value(rows, kind, name, CONTINUOUS)
        held = []
        if isinstance(continuous, str) and continuous:
            held = moment_effects(effects, name, CONTINUOUS, continuous, gaps)
        beam = row_value(rows, kind, name, BEAM[0])
        for column in BEAM:
            effect = row_value(rows, kind, name, column)
            if isinstance(effect, str) and effect:
                held.extend(moment_effects(effects, name, column, effect, gaps))
        if row_value(rows, kind, name, KAMIKAZE):
            # Listed even when silent: a kamikaze's end sounds no death effect.
            moments.append("kamikaze\t%s" % name)
        if not found and not held:
            continue
        hit, load, deploy = (row_value(rows, kind, name, c) for c in ROW_NUMBERS)
        attack, run = "-", "-"
        if not three_d:
            attack, run = clips_of(rows, kind, name, read_asset, clip_files, gaps)
        projectile = row_value(rows, kind, name, "Projectile")
        row_lines.append(
            "row\t%s\t%s\t%d\t%d\t%d\t%s\t%s\t%d\t%s"
            % (
                name,
                kind,
                hit if isinstance(hit, int) else -1,
                load if isinstance(load, int) else 0,
                deploy if isinstance(deploy, int) else 0,
                attack,
                run,
                1 if row_value(rows, kind, name, "LoopMoveEffect") else 0,
                projectile if isinstance(projectile, str) and projectile else "-",
            )
        )
        if row_value(rows, kind, name, PATHFIND_VISIBLE):
            # The run, and so its footsteps, shows in INGAME_PATHFIND only for such a row.
            moments.append("pathfindvisible\t%s" % name)
        visual, moded = attack_timing(rows, kind, name)
        if visual > 0:
            moments.append("attacktiming\t%s\t%d\t%d" % (name, visual, moded))
        if isinstance(beam, str) and beam:
            times = [row_value(rows, kind, name, c) for c in BEAM_TIMES]
            moments.append("beam\t%s\t%d\t%d" % ((name,) + tuple(t if isinstance(t, int) else 0 for t in times)))
        add_moments(effects, name, found, keys, moments, gaps)
        add_moments(effects, name, held, keys, moments, gaps, lasting=True)
    return keys, moments, row_lines, gaps


def attack_timing(rows, kind, name):
    """A row's first attack step's `VisualHitSpeed`, and 1 where its sequence's mode is not `None`.

    As client 16.402.20's loader builds the sequence (the roster bake's `attack_order`): the order is
    `AttackSequence`, its mode `AttackSequenceMode`'s, `StaticLoop` for none named; without it, a row
    with no `AttackSequenceList` whose `VariableDamageTime1` is set takes the steps of its variable
    damage in mode `Hittime`. The first step's `VisualHitSpeed` is its list entry's, or the row's own.
    Only a sequence of two or more steps is timed by it, and none with a step that disables attack
    animation frame matching (the roster bake leaves that row's sequence out).
    """
    order = row_value(rows, kind, name, "AttackSequence")
    order = [order] if isinstance(order, int) else list(order or [])
    listed = row_value(rows, kind, name, "AttackSequenceList") or []
    if order:
        mode = ATTACK_SEQUENCE_MODES.get(row_value(rows, kind, name, "AttackSequenceMode") or "StaticLoop", 0)
    else:
        order, mode = [0], 0
        variable = row_value(rows, kind, name, "VariableDamageTime1")
        if not listed and isinstance(variable, int) and variable >= 1:
            order, mode = [0, 1], 3
    if len(order) < 2:
        return 0, 0
    first = int(order[0])
    if listed:
        steps = [listed[step] if 0 <= step < len(listed) and isinstance(listed[step], dict) else {} for step in map(int, order)]
        if any(step.get("DisableAttackAnimationFrameMatching") not in (None, "", False, "false", "FALSE", 0, "0") for step in steps):
            return 0, 0
        entry = listed[first] if 0 <= first < len(listed) and isinstance(listed[first], dict) else {}
        visual = entry.get("VisualHitSpeed")
    else:
        visual = row_value(rows, kind, name, "VisualHitSpeed" if first == 0 else "VisualHitSpeed%d" % (first + 1))
    return (visual if isinstance(visual, int) else 0), (1 if mode != 0 else 0)


def walk_buff(rows, effects, name, keys, moments, gaps):
    """A buff's sounds: `Effect` once, the lasting columns held, a death override's, and its hits' and removal's."""
    once = row_value(rows, BUFF_KIND, name, BUFF_ONCE)
    if isinstance(once, str) and once:
        found = moment_effects(effects, name, BUFF_KIND + "." + BUFF_ONCE, once, gaps)
        add_moments(effects, name, found, keys, moments, gaps)
    before = row_value(rows, BUFF_KIND, name, "PreContinuousEffect")
    for column in BUFF_LASTING:
        effect = row_value(rows, BUFF_KIND, name, column)
        if not isinstance(effect, str) or not effect:
            continue
        found = moment_effects(effects, name, BUFF_KIND + "." + column, effect, gaps)
        if column == "ContinuousEffect" and isinstance(before, str) and before and has_sound(effects, effect):
            # It follows the PreContinuousEffect once that effect's art ends, which the audio does
            # not know; no reached buff has both with a sound in the second.
            gaps.append(("moment", name + " " + column, "it follows a PreContinuousEffect, whose end is its art's"))
            continue
        loop = column == "ContinuousEffect" and bool(row_value(rows, BUFF_KIND, name, "LoopContinuousEffect"))
        add_moments(effects, name, found, keys, moments, gaps, lasting=True, force_loop=loop)
    override = row_value(rows, BUFF_KIND, name, DEATH_OVERRIDE)
    if isinstance(override, str) and override:
        # Listed even when silent: the override replaces the holder's death sound with its own.
        moments.append("override\t%s" % name)
        found = moment_effects(effects, name, BUFF_KIND + "." + DEATH_OVERRIDE, override, gaps)
        add_moments(effects, name, found, keys, moments, gaps)
    def buff_value(column):
        value = row_value(rows, BUFF_KIND, name, column)
        if value is None and column in BUFF_DAMAGE:
            value = row_value(rows, BUFF_KIND, name, BUFF_DAMAGE[column])
        return value

    for column in BUFF_LOGIC:
        effect = buff_value(column)
        if not isinstance(effect, str) or not effect:
            continue
        if column == "HitEffect" and has_sound(effects, effect):
            numbers = [buff_value(n) for n in BUFF_HIT_NUMBERS]
            moments.append("hit\t%s\t" % name + "\t".join(str(n if isinstance(n, int) else 0) for n in numbers))
        found = moment_effects(effects, name, BUFF_KIND + "." + column, effect, gaps)
        add_moments(effects, name, found, keys, moments, gaps)


def has_sound(effects, effect):
    sounds = []
    flatten_effect(effects, effect, 0, sounds, frozenset())
    return bool(sounds)


def impact_effect(rows, name):
    """A projectile row's impact column and effect, or None."""
    death = row_value(rows, PROJECTILE_KIND, name, "DeathEffect")
    if row_value(rows, PROJECTILE_KIND, name, "ProjectileRange") and isinstance(death, str) and death:
        return "DeathEffect", death
    hit = row_value(rows, PROJECTILE_KIND, name, "HitEffect")
    if isinstance(hit, str) and hit:
        return "HitEffect", hit
    return None


def moment_effects(effects, name, moment, effect, gaps, column=None):
    """The (moment, side, effect) a row's effect gives each viewing side, or none with a gap."""
    label = name + " " + (column or moment)
    if effect not in effects:
        gaps.append(("moment", label, "the effect %s is not in effects.json" % effect))
        return []
    enemy = effects[effect].get("EnemyVersion") or effect
    return [(moment, 0, effect), (moment, 1, enemy if enemy in effects else effect)]


def add_moments(effects, name, found, keys, moments, gaps, lasting=False, force_loop=False):
    """Moment lines: `moment, row, moment, side, delay, event, repeat`.

    A sound that repeats needs an owner whose leaving stops it. A one-off moment has none the
    client's code was read for, so its repeating sounds are a gap rather than a guess.
    """
    for column, side, effect in found:
        sounds = []
        if not flatten_effect(effects, effect, 0, sounds, frozenset(), force_loop=force_loop):
            gaps.append(("moment", name + " " + column, "the effect %s repeats inside a repeat" % effect))
            continue
        for delay, sound, repeat in sorted(set(sounds)):
            if repeat and not lasting:
                gaps.append(
                    ("moment", name + " " + column, "the effect %s repeats, and when the moment's effect stops is not read" % effect)
                )
                continue
            key = event_key(sound)
            keys.add(key)
            moments.append("moment\t%s\t%s\t%d\t%d\t%s\t%d" % (name, column, side, delay, key, repeat))


def row_clips(rows, kind, name, read_asset, clip_files, gaps):
    """A 2D row's clips by export name and its export, or None for a row with no SC file."""
    sc_name = row_value(rows, kind, name, "FileName")
    export = row_value(rows, kind, name, "BlueExportName")
    if not isinstance(sc_name, str) or not sc_name.endswith(".sc") or not isinstance(export, str):
        return None
    if sc_name not in clip_files:
        try:
            clip_files[sc_name] = read_clips(read_asset(sc_name))
        except (KeyError, Refused, struct.error) as e:
            gaps.append(("clip", sc_name, "unread: %s" % e))
            clip_files[sc_name] = {}
    return clip_files[sc_name], export


def has_clip(rows, kind, name, read_asset, clip_files, gaps, action):
    """Whether a 2D row has a clip of an action, in any direction."""
    found = row_clips(rows, kind, name, read_asset, clip_files, gaps)
    return found is not None and clip_of(found[0], found[1], action) is not None


def clips_of(rows, kind, name, read_asset, clip_files, gaps):
    """A row's attack clip as `frames,label,fps` and its run clip as `frames,label1,label2,fps`, or `-`."""
    attack, run = "-", "-"
    found = row_clips(rows, kind, name, read_asset, clip_files, gaps)
    if found is None:
        return attack, run
    clips, export = found
    clip = clip_of(clips, export, "attack")
    if clip and clip["labels"].get("action_frame") is not None:
        attack = "%d,%d,%d" % (clip["frames"], clip["labels"]["action_frame"], clip["fps"])
    clip = clip_of(clips, export, "run")
    if clip and "action_frame1" in clip["labels"]:
        run = "%d,%d,%d,%d" % (clip["frames"], clip["labels"]["action_frame1"], clip["labels"].get("action_frame2", -1), clip["fps"])
    return attack, run


def read_spells(apk, read_asset):
    """The card tables' rows: `{name: (table, {column: value})}`, as crforge's decoded tables merge them.

    Each `csv_logic/spells_*.csv` row is read first; then a TOML row of the table's kind, or one
    under a bare `[name]` header in the table's own `csv_logic/spells_*.toml`, replaces the columns
    it sets, its `EvolvedSpells` list among them (`Mirror_EV1` takes its TOML `Effect` and
    `CastSound`, `Knight` its hero form, `Mirror` its evolution). A boolean is 1 or 0,
    `EvolvedSpells` a list.
    """
    spells = OrderedDict()
    kinds = {}
    for table, kind in SPELL_TABLES:
        kinds[kind] = table
        header, *body = list(csv.reader(io.StringIO(unpack(read_asset(table_csv(apk.namelist(), table).removeprefix("assets/"))).decode("utf-8"))))
        for cells in body[1:]:
            row = dict(zip(header, cells))
            name = row.get("Name")
            if not name or name in spells:
                continue
            columns = {c: row.get(c, "") for c in SPELL_COLUMNS}
            columns["Mirror"] = 1 if columns["Mirror"].upper() == "TRUE" else 0
            evolved = row.get("EvolvedSpells", "")
            columns["EvolvedSpells"] = [e.strip() for e in evolved.split(",") if e.strip()]
            spells[name] = (table, columns)
    for name in row_tomls(apk.namelist()):
        own = os.path.basename(name)[: -len(".toml")]
        own = own if own in kinds.values() else None
        current = None
        for line in unpack(apk.read(name)).decode("utf-8").splitlines():
            if line.lstrip().startswith("["):
                current = None
                match = ROW_HEADER.match(line)
                if match and match.group(1) in kinds:
                    table, row = kinds[match.group(1)], match.group(2)
                elif own and BARE_HEADER.match(line):
                    table, row = own, BARE_HEADER.match(line).group(1)
                else:
                    continue
                blank = {c: "" for c in SPELL_COLUMNS}
                blank.update({"Mirror": 0, "EvolvedSpells": []})
                current = spells.setdefault(row, (table, blank))[1]
                continue
            if current is None:
                continue
            match = EVOLVED_SPELLS.match(line)
            if match:
                current["EvolvedSpells"] = [a or b for a, b in QUOTED.findall(match.group(1))]
                continue
            match = SCALAR.match(line)
            if match and match.group(1) in SPELL_COLUMNS:
                value = scalar_string(match) if scalar_string(match) is not None else match.group(2)
                if value in ("true", "false"):
                    value = 1 if value == "true" else 0
                current[match.group(1)] = value
    return spells


def play_row(spells, card, form):
    """The spell row a card's play puts down in a form, as 16.402.20 resolves it, or None.

    The resolver [`FUN_00f7dbd8`, the spell row's virtual `+0x1f0`] takes the card's own row for
    the basic form, and for another form the first of its `EvolvedSpells` of that form, or the card's
    row when none is. A hero row names `CardForm = HeroForm`; an evolution row names none.
    """
    if card not in spells:
        return None
    if form == "BASIC":
        return card
    for name in spells[card][1]["EvolvedSpells"]:
        if name in spells and (spells[name][1]["CardForm"] == "HeroForm") == (form == "HERO"):
            return name
    return card


def walk_plays(spells, effects, keys, gaps):
    """`play` lines naming the spell row each hand card's form puts down, and those rows' moments.

    A Mirror hand card gets a `mirror` line instead of `play` lines (audio-036): 16.402.20's play
    caller [`FUN_0109ea68`] runs the play of the card the Mirror repeats, whose row's `CastSound`
    and `Effect` sound as that card's play, and then spawns the Mirror's own row's `Effect`. Nothing
    plays the Mirror row's own `CastSound`, so only its `Effect` is baked. A card whose form's row
    alone is a Mirror stays a gap: the client's rule for it was not read, and no row is one.
    """
    moments = []
    played = set()
    mirrors = set()
    for card, (table, columns) in spells.items():
        if table not in HAND_TABLES:
            continue
        if columns["Mirror"]:
            moments.append("mirror\t%s" % card)
            mirrors.add(card)
            continue
        for form in ("BASIC", "EVOLVED", "HERO"):
            name = play_row(spells, card, form)
            if form != "BASIC" and name == card:
                continue
            if spells[name][1]["Mirror"]:
                gaps.append(("play", "%s %s" % (card, form), "a form whose row alone is a Mirror"))
                continue
            moments.append("play\t%s\t%s\t%s" % (card, form, name))
            played.add(name)
    for name in sorted(played | mirrors):
        columns = spells[name][1]
        cast = columns[SPELL_CAST]
        if cast and name not in mirrors:
            key = event_key(cast)
            keys.add(key)
            for side in (0, 1):
                moments.append("moment\t%s\t%s.%s\t%d\t0\t%s\t0" % (name, SPELL_KIND, SPELL_CAST, side, key))
        effect = columns[SPELL_EFFECT]
        if effect:
            found = moment_effects(effects, name, SPELL_KIND + "." + SPELL_EFFECT, effect, gaps)
            add_moments(effects, name, found, keys, moments, gaps)
    return moments


def rarity_sounds(text):
    """rarities.csv: each rarity's `SpellSelectedSound`, a bank path, where it names one."""
    header, *body = list(csv.reader(io.StringIO(text)))
    name_at, sound_at = header.index("Name"), header.index("SpellSelectedSound")
    return {
        cells[name_at]: cells[sound_at]
        for cells in body[1:]
        if len(cells) > sound_at and cells[name_at] and cells[sound_at]
    }


def walk_globals(globals_table, music, sound_rows, keys, rarities=None):
    """The match clock's sounds and music. Times and paths pair from the end, as W-06 read them.

    Then the hand's: the client's select sound and each rarity's `SpellSelectedSound`, which the
    card item plays as a card is selected, the rarity's first, and a card's arrival in a hand slot.
    """
    lines = []
    times = [int(t) for t in globals_table.get("SOUND_START_TIMES", [])]
    paths = globals_table.get("SOUNDS_PVP", [])
    for at, path in zip(times[len(times) - len(paths) :], paths):
        key = event_key(path)
        keys.add(key)
        lines.append("global\twarn:%d\t%s" % (at, key))
    music_times = [int(t) for t in globals_table.get("MUSIC_START_TIMES", [])]
    for at, name in zip(music_times, globals_table.get("MUSICS_PVP", [])):
        keys.add(music[name])
        lines.append("global\tmusic:%d\t%s" % (at, music[name]))
    named = {
        "star:player": sound_rows["sound_get_star_player"],
        "star:enemy": sound_rows["sound_get_star_enemy"],
        "extra_time": sound_rows["sound_extra_time_jingle"],
        "end_horn": sound_rows["Gameend Horn"],
        # The deploy timer's tick and ding, which its 16.402.20 update plays from the client's sound
        # registry, the player's or the enemy's by the handler that made it (docs/findings/deploy.md).
        "deploy_timer_tick:player": sound_rows["deploy timer tick"],
        "deploy_timer_tick:enemy": sound_rows["enemy deploy timer tick"],
        "deploy_timer_ding:player": sound_rows["deploy timer ding"],
        "deploy_timer_ding:enemy": sound_rows["enemy deploy timer ding"],
        "music:extra_time": music["Sudden_death"],
        "select_spell": event_key(SELECT_SPELL),
        "card_fly_in": event_key(CARD_FLY_IN),
    }
    for rarity, path in sorted((rarities or {}).items()):
        named["select_spell:" + rarity] = event_key(path)
    for name in sorted(named):
        keys.add(named[name])
        lines.append("global\t%s\t%s" % (name, named[name]))
    return lines


if __name__ == "__main__":
    sys.exit(main())
