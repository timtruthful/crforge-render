#!/usr/bin/env python3
"""Tests of the audio bake's readers, on bytes built here. Run: python3 -I tools/audio/test_bake_audio.py"""

import contextlib
import hashlib
import io
import os
import shutil
import struct
import sys
import tempfile
import unittest
import zipfile
from unittest import mock

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import bake_audio as bake  # noqa: E402


def chunk(cid, body):
    return cid + struct.pack("<I", len(body)) + body + (b"\0" if len(body) & 1 else b"")


def riff_list(kind, *parts):
    return chunk(b"LIST", kind + b"".join(parts))


def guid(n):
    return bytes([n]) * 16


def inst(owner, gain, semis, track=None):
    """An instrument record, 130 bytes as in the banks, with its track bus at byte 86 when it has one."""
    body = owner + struct.pack("<ff", gain, semis) + b"\0" * 56
    if track is not None:
        body += bake.TRACK_MARK + track
    return chunk(b"INST", body + b"\0" * (130 - len(body)))


def bus(kind, g, parent, volume):
    """A bus: its GUID and parent, then a `BUS ` of two words, two empty lists, its fader and no VCA."""
    fader = struct.pack("<HH", 1, 1) + struct.pack("<H", 8) + struct.pack("<ff", volume, 0.0) + struct.pack("<H", 1)
    return riff_list(
        kind,
        chunk(kind[:3] + b"B", g + b"\x18\0" + parent + b"\0" * 8),
        chunk(b"BUS ", struct.pack("<II", 1, 2) + fader + b"\0" * 12),
        riff_list(b"PRPS"),
    )


# The mixer the test banks route to: the master bus `bus:/` (GUID 40) above a group (GUID 41) at -5 dB.
MIXER_NAMES = {guid(40).hex(): "bus:/", guid(41).hex(): "bus:/Music"}
NONE = b"\0" * 16


def mixer_buses():
    return bus(b"MBUS", guid(40), NONE, 0.0) + bus(b"GBUS", guid(41), guid(40), -5.0)


def event_buses():
    """An event's input bus (GUID 30) into the group, its master track (31, +2 dB) and a track (32, -1 dB)."""
    return bus(b"IBUS", guid(30), guid(41), 0.0) + bus(b"MBUS", guid(31), NONE, 2.0) + bus(b"GBUS", guid(32), guid(31), -1.0)


def sounds_of(bank, names):
    sounds = bake.Sounds.__new__(bake.Sounds)
    sounds.names = dict(names, **MIXER_NAMES)
    sounds.banks = {}
    sounds.by_leaf = {}
    sounds.gaps = []
    sounds.master = None
    sounds.read_asset = lambda name: bank
    return sounds


def small_bank():
    """One event whose timeline places a two-sample playlist, and a second placing one waveform."""
    wave = lambda g, n: chunk(b"WAV ", g + struct.pack("<HIII", 12, 0, n, 0))
    wait = lambda g, w: riff_list(b"WAIT", chunk(b"WAIB", g + w), inst(b"\0" * 16, -1.0, 0.5))
    playlist = struct.pack("<IIHH", 2, 1, 5, 20) + guid(11) + struct.pack("<f", 25.0) + guid(12) + struct.pack("<f", 75.0)
    multi = riff_list(b"MUIT", chunk(b"MUIB", guid(10)), chunk(b"PLST", playlist), inst(guid(5), -6.0, 2.0, guid(32)))
    timeline = lambda g, i, n: riff_list(
        b"TMLN",
        chunk(b"TLNB", g + b"\x01\0\x03\0\x18\0" + i + struct.pack("<II", 96, n) + b"\0" * 6),
        riff_list(b"TRNS"),
        chunk(b"CTRO", b"\x01\0"),
    )
    event = lambda g, t: riff_list(b"EVNT", chunk(b"EVTB", g + b"\0" * 16 + t + guid(30) + guid(31)), riff_list(b"PRPS"))
    placed_wait = riff_list(b"WAIT", chunk(b"WAIB", guid(13) + guid(21)), inst(b"\0" * 16, -1.0, 0.5, guid(31)))
    body = b"".join(
        [
            mixer_buses(),
            event_buses(),
            event(guid(1), guid(5)),
            event(guid(2), guid(6)),
            timeline(guid(5), guid(10), 480),
            timeline(guid(6), guid(13), 240),
            multi,
            wait(guid(11), guid(21)),
            wait(guid(12), guid(22)),
            placed_wait,
            wave(guid(21), 0),
            wave(guid(22), 3),
        ]
    )
    return chunk(b"RIFF", b"FEV " + body)


def small_strings():
    """A strings bank: root -> `event:/` -> leaves `a` (GUID 0) and `b` (GUID 1)."""
    pool = b"event:/\0a\0b\0"
    record = lambda label, ch, child, n: struct.pack("<II", label | (ch << 24), child | (n << 24))
    nodes = [
        record(0xFFFFFF, 0, 1, 1),
        record(0, ord("e"), 2, 2),
        record(8, ord("a"), 0, 0),
        record(10, ord("b"), 1, 0),
    ]
    body = struct.pack("<II", 1, 0) + b"".join(nodes) + struct.pack("<I", 0) + guid(1) + guid(2)
    body += struct.pack("<I", len(pool)) + pool
    return b"\0" * 4 + chunk(b"STDT", body)


class Banks(unittest.TestCase):
    def test_strings_tree(self):
        names = bake.read_strings(small_strings())
        self.assertEqual(names[guid(1).hex()], "event:/a")
        self.assertEqual(names[guid(2).hex()], "event:/b")

    def test_event_to_samples(self):
        sounds = sounds_of(small_bank(), {guid(1).hex(): "event:/x/first", guid(2).hex(): "event:/x/second"})
        plan = sounds.resolve("x/first")
        self.assertEqual(sounds.gaps, [])
        self.assertEqual(plan["path"], "event:/x/first")
        self.assertFalse(plan["loops"])
        part = plan["parts"][0]
        self.assertEqual((part["start"], part["length"]), (96, 480))
        # A playlist's gain and pitch add to its entry's, and each entry names its subsound.
        self.assertEqual(part["choices"], [(25.0, -7.0, 2.5, 0), (75.0, -7.0, 2.5, 3)])
        # Its buses: track -1, master track +2, input bus 0, group -5 and master bus 0 (audio-033).
        self.assertEqual((part["bus"], part["group"]), (-4.0, "bus:/Music"))
        plan = sounds.resolve("x/second")
        self.assertEqual(plan["parts"][0]["choices"], [(100.0, -1.0, 0.5, 0)])
        # Placed on the master track itself: its +2, then the input bus and the mixer.
        self.assertEqual(plan["parts"][0]["bus"], -3.0)

    def test_an_instrument_off_the_events_buses_is_a_gap(self):
        wave = chunk(b"WAV ", guid(21) + struct.pack("<HIII", 12, 0, 4, 0))
        placed = lambda track: riff_list(b"WAIT", chunk(b"WAIB", guid(11) + guid(21)), inst(b"\0" * 16, 0.0, 0.0, track))
        timeline = riff_list(b"TMLN", chunk(b"TLNB", guid(5) + b"\x01\0\x03\0\x18\0" + guid(11) + struct.pack("<II", 0, 96) + b"\0" * 6), riff_list(b"TRNS"))
        event = riff_list(b"EVNT", chunk(b"EVTB", guid(1) + b"\0" * 16 + guid(5) + guid(30) + guid(31)), riff_list(b"PRPS"))
        for track, why in (
            (None, "an instrument with no track bus"),
            (guid(33), "a track bus not in the bank"),
            (guid(41), "a track that does not end at the event's master track"),
        ):
            bank = chunk(b"RIFF", b"FEV " + mixer_buses() + event_buses() + event + timeline + placed(track) + wave)
            sounds = sounds_of(bank, {guid(1).hex(): "event:/v/x"})
            self.assertIsNone(sounds.resolve("v/x"))
            self.assertEqual(sounds.gaps, [("v/x", why)])
        # An input bus whose way up never reaches `bus:/` is a gap too.
        orphan = bus(b"IBUS", guid(30), guid(42), 0.0) + bus(b"MBUS", guid(31), NONE, 0.0) + bus(b"GBUS", guid(42), NONE, 0.0)
        bank = chunk(b"RIFF", b"FEV " + orphan + event + timeline + placed(guid(31)) + wave)
        sounds = sounds_of(bank, {guid(1).hex(): "event:/v/x"})
        self.assertIsNone(sounds.resolve("v/x"))
        self.assertEqual(sounds.gaps, [("v/x", "an input bus that does not reach the master bus")])

    def test_a_bus_fader_is_its_third_field(self):
        # A bus with an effect listed before its fader still reads the fader's volume.
        fader = struct.pack("<HHH", 1, 3, 16) + guid(9) + struct.pack("<H", 8) + struct.pack("<ff", 1.5, 0.0) + struct.pack("<H", 1)
        listed = riff_list(b"GBUS", chunk(b"GBSB", guid(41) + b"\x18\0" + guid(40) + b"\0" * 8), chunk(b"BUS ", struct.pack("<II", 1, 3) + fader))
        self.assertEqual(bake.Bank("t", chunk(b"RIFF", b"FEV " + listed)).buses[guid(41).hex()], {"parent": guid(40).hex(), "volume": 1.5})

    def test_an_unknown_name_is_a_gap(self):
        sounds = bake.Sounds.__new__(bake.Sounds)
        sounds.names = {}
        sounds.banks = {}
        sounds.by_leaf = {}
        sounds.gaps = []
        sounds.read_asset = lambda name: small_bank()
        self.assertIsNone(sounds.resolve("x/absent"))
        self.assertEqual(len(sounds.gaps), 1)


    def test_a_command_instrument_is_left_out_and_the_event_still_plays_its_samples(self):
        wave = chunk(b"WAV ", guid(21) + struct.pack("<HIII", 12, 0, 4, 0))
        wait = riff_list(b"WAIT", chunk(b"WAIB", guid(11) + guid(21)), inst(b"\0" * 16, -2.0, 0.0, guid(32)))
        command = riff_list(b"CMDI", chunk(b"CMDB", guid(12) + b"\0" * 4 + guid(2) + b"\0" * 4), inst(b"\0" * 16, 0.0, 0.0))
        placed = guid(12) + struct.pack("<II", 0, 9600) + guid(11) + struct.pack("<II", 0, 101042)
        timeline = riff_list(b"TMLN", chunk(b"TLNB", guid(5) + b"\x01\0\x03\0\x18\0" + placed + b"\0" * 6), riff_list(b"TRNS"))
        event = riff_list(b"EVNT", chunk(b"EVTB", guid(1) + b"\0" * 16 + guid(5) + guid(30) + guid(31)), riff_list(b"PRPS"))
        only = riff_list(b"TMLN", chunk(b"TLNB", guid(6) + b"\x01\0\x03\0\x18\0" + guid(12) + struct.pack("<II", 0, 9600) + b"\0" * 6), riff_list(b"TRNS"))
        lone = riff_list(b"EVNT", chunk(b"EVTB", guid(3) + b"\0" * 16 + guid(6) + b"\0" * 16), riff_list(b"PRPS"))
        bank = chunk(b"RIFF", b"FEV " + mixer_buses() + event_buses() + event + lone + timeline + only + command + wait + wave)
        sounds = sounds_of(bank, {guid(1).hex(): "event:/v/end", guid(3).hex(): "event:/v/stop"})
        plan = sounds.resolve("v/end")
        self.assertEqual(
            plan["parts"],
            [{"start": 0, "length": 101042, "choices": [(100.0, -2.0, 0.0, 4)], "bus": -4.0, "group": "bus:/Music"}],
        )
        self.assertEqual(sounds.gaps, [("v/end", "a command instrument, left out: its command is not read")])
        # An event of commands alone plays nothing.
        self.assertIsNone(sounds.resolve("v/stop"))


class Tables(unittest.TestCase):
    def test_rows_inherit_and_keep_the_first_value(self):
        rows = {}
        bake.read_rows('[CHARACTER.A]\nHitSpeed = 900\nHitSpeed = 1\nName = "x"\n[CHARACTER.B]\nBase = "A"\n', rows)
        self.assertEqual(rows[("CHARACTER", "A")]["HitSpeed"], 900)
        self.assertEqual(bake.row_value(rows, "CHARACTER", "B", "HitSpeed"), 900)
        self.assertIsNone(bake.row_value(rows, "CHARACTER", "B", "Absent"))

    def test_globals_run_across_blank_named_rows(self):
        table = bake.read_globals("SOUND_START_TIMES,,,,,180,,\n,,,,,60,,\nOTHER,x,,,,,,\n")
        self.assertEqual(table["SOUND_START_TIMES"], ["180", "60"])

    def test_the_deploy_timers_sounds_are_globals_by_side(self):
        rows = {
            name: "ui/" + name.replace(" ", "_")
            for name in (
                "sound_get_star_player",
                "sound_get_star_enemy",
                "sound_extra_time_jingle",
                "Gameend Horn",
                "deploy timer tick",
                "enemy deploy timer tick",
                "deploy timer ding",
                "enemy deploy timer ding",
            )
        }
        keys = set()
        lines = bake.walk_globals({}, {"Sudden_death": "m/sd"}, rows, keys)
        self.assertIn("global\tdeploy_timer_tick:player\tui/deploy_timer_tick", lines)
        self.assertIn("global\tdeploy_timer_tick:enemy\tui/enemy_deploy_timer_tick", lines)
        self.assertIn("global\tdeploy_timer_ding:player\tui/deploy_timer_ding", lines)
        self.assertIn("global\tdeploy_timer_ding:enemy\tui/enemy_deploy_timer_ding", lines)
        self.assertIn("ui/enemy_deploy_timer_ding", keys)

    def test_the_hands_sounds_are_globals(self):
        rows = {
            name: "ui/x"
            for name in (
                "sound_get_star_player",
                "sound_get_star_enemy",
                "sound_extra_time_jingle",
                "Gameend Horn",
                "deploy timer tick",
                "enemy deploy timer tick",
                "deploy timer ding",
                "enemy deploy timer ding",
            )
        }
        rarities = bake.rarity_sounds(
            'Name,SpellSelectedSound,BuySound\nstring,string,string\nCommon,,soundbanks/b/buy\n'
            "Legendary,soundbanks/ui_battle_general/ui_battle_general_select_legendary_spell,\n"
        )
        self.assertEqual(
            rarities, {"Legendary": "soundbanks/ui_battle_general/ui_battle_general_select_legendary_spell"}
        )
        keys = set()
        lines = bake.walk_globals({}, {"Sudden_death": "m/sd"}, rows, keys, rarities)
        self.assertIn("global\tselect_spell\tui_battle_general/ui_battle_general_select_spell", lines)
        self.assertIn("global\tcard_fly_in\tui_battle_general/ui_battle_general_card_fly_in", lines)
        self.assertIn(
            "global\tselect_spell:Legendary\tui_battle_general/ui_battle_general_select_legendary_spell", lines
        )
        self.assertFalse(any(line.startswith("global\tselect_spell:Common") for line in lines))
        self.assertIn("ui_battle_general/ui_battle_general_card_fly_in", keys)

    def test_indented_keys_and_headers_are_read(self):
        rows = {}
        bake.read_rows(
            '  [CHARACTER.A]\n    DeathEffect = "boom"\n    HitSpeed = 900\n    LoopMoveEffect = true\n    Air = false\n'
            '[[ACTION.A.Sub]]\n    Effect = "no"\n',
            rows,
        )
        self.assertEqual(rows[("CHARACTER", "A")], {"DeathEffect": "boom", "HitSpeed": 900, "LoopMoveEffect": 1, "Air": 0})

    def test_effects_flatten_with_nested_times(self):
        effects = {
            "A": {"RenderableComponents": [{"Sound": "soundbanks/b/s1", "Time": 50}, {"Effect": "B", "Time": 100}]},
            "B": {"RenderableComponents": [{"Sound": "soundbanks/b/s2", "Time": 25}, {"Effect": "A"}]},
        }
        found = []
        self.assertTrue(bake.flatten_effect(effects, "A", 0, found, frozenset()))
        self.assertEqual(sorted(found), [(50, "soundbanks/b/s1", 0), (125, "soundbanks/b/s2", 0)])

    def test_a_negative_time_starts_at_once(self):
        found = []
        bake.flatten_effect({"A": {"RenderableComponents": [{"Sound": "soundbanks/b/s", "Time": -40}]}}, "A", 0, found, frozenset())
        self.assertEqual(found, [(0, "soundbanks/b/s", 0)])

    def test_a_loop_without_a_forced_length_starts_each_sound_once(self):
        found = []
        effects = {"L": {"Loop": True, "RenderableComponents": [{"Sound": "soundbanks/b/s", "Time": 30}]}}
        bake.flatten_effect(effects, "L", 0, found, frozenset())
        self.assertEqual(found, [(30, "soundbanks/b/s", 0)])

    def test_a_loop_with_a_forced_length_repeats_and_what_is_past_it_never_starts(self):
        effects = {
            "L": {
                "Loop": True,
                "ForcedLength": 400,
                "RenderableComponents": [
                    {"Sound": "soundbanks/b/s", "Time": 100},
                    {"Sound": "soundbanks/b/late", "Time": 400},
                    {"Effect": "N", "Time": 300},
                ],
            },
            "N": {"RenderableComponents": [{"Sound": "soundbanks/b/n1"}, {"Sound": "soundbanks/b/n2", "Time": 150}]},
        }
        found = []
        self.assertTrue(bake.flatten_effect(effects, "L", 0, found, frozenset()))
        self.assertEqual(sorted(found), [(100, "soundbanks/b/s", 400), (300, "soundbanks/b/n1", 400)])

    def test_a_forced_length_without_a_loop_ends_it_once(self):
        effects = {"F": {"ForcedLength": 200, "RenderableComponents": [{"Sound": "soundbanks/b/a"}, {"Sound": "soundbanks/b/b", "Time": 200}]}}
        found = []
        bake.flatten_effect(effects, "F", 0, found, frozenset())
        self.assertEqual(found, [(0, "soundbanks/b/a", 0)])

    def test_a_buff_loop_flag_loops_its_effect_and_a_repeat_inside_a_repeat_is_refused(self):
        effects = {
            "C": {"ForcedLength": 500, "RenderableComponents": [{"Sound": "soundbanks/b/c"}]},
            "O": {"Loop": True, "ForcedLength": 900, "RenderableComponents": [{"Effect": "I"}]},
            "I": {"Loop": True, "ForcedLength": 300, "RenderableComponents": [{"Sound": "soundbanks/b/i"}]},
        }
        found = []
        bake.flatten_effect(effects, "C", 0, found, frozenset(), force_loop=True)
        self.assertEqual(found, [(0, "soundbanks/b/c", 500)])
        self.assertFalse(bake.flatten_effect(effects, "O", 0, [], frozenset()))

    def test_a_flying_body_impacts_with_its_death_effect_and_others_with_their_hit(self):
        rows = {}
        bake.read_rows(
            '[PROJECTILE.Arrow]\nHitEffect = "hit"\n'
            '[PROJECTILE.Log]\nHitEffect = "hit"\nDeathEffect = "roll_end"\nProjectileRange = 1000\n'
            '[PROJECTILE.Bomb]\nHitEffect = "hit"\nDeathEffect = "boom"\n'
            '[PROJECTILE.Plain]\nSpeed = 1\n',
            rows,
        )
        self.assertEqual(bake.impact_effect(rows, "Arrow"), ("HitEffect", "hit"))
        self.assertEqual(bake.impact_effect(rows, "Log"), ("DeathEffect", "roll_end"))
        self.assertEqual(bake.impact_effect(rows, "Bomb"), ("HitEffect", "hit"))
        self.assertIsNone(bake.impact_effect(rows, "Plain"))

    def test_a_moment_takes_the_enemy_version(self):
        effects = {"A": {"EnemyVersion": "A_enemy"}, "A_enemy": {}}
        gaps = []
        self.assertEqual(
            bake.moment_effects(effects, "Row", "DeathEffect", "A", gaps),
            [("DeathEffect", 0, "A"), ("DeathEffect", 1, "A_enemy")],
        )
        self.assertEqual(bake.moment_effects(effects, "Row", "DeathEffect", "absent", gaps), [])
        self.assertEqual([g[1] for g in gaps], ["Row DeathEffect"])

    def test_a_repeating_sound_plays_only_on_a_lasting_moment(self):
        effects = {"R": {"Loop": True, "ForcedLength": 400, "RenderableComponents": [{"Sound": "soundbanks/b/r"}]}}
        found = [("MoveEffect", 0, "R")]
        keys, moments, gaps = set(), [], []
        bake.add_moments(effects, "Row", found, keys, moments, gaps)
        self.assertEqual(moments, [])
        self.assertEqual([g[1] for g in gaps], ["Row MoveEffect"])
        bake.add_moments(effects, "Row", [("ContinuousEffect", 0, "R")], keys, moments, gaps, lasting=True)
        self.assertEqual(moments, ["moment\tRow\tContinuousEffect\t0\t0\tb/r\t400"])

    def test_a_kamikaze_row_is_listed_even_when_its_effect_is_silent(self):
        rows = {}
        bake.read_rows(
            '[CHARACTER.Balloon]\nKamikaze = true\nKamikazeEffect = "boom"\n'
            '[CHARACTER.Spirit]\n  Kamikaze = true\n  DeathEffect = "silent"\n'
            '[CHARACTER.Knight]\nKamikaze = false\nKamikazeEffect = "boom"\n',
            rows,
        )
        effects = {"boom": {"RenderableComponents": [{"Sound": "soundbanks/b/boom"}]}, "silent": {}}
        with mock.patch.object(bake, "clips_of", return_value=("-", "-")):
            keys, moments, row_lines, gaps = bake.walk_rows(rows, effects, None)
        side0 = [m for m in moments if m.startswith("kamikaze") or m.split("\t")[3] == "0"]
        self.assertEqual(
            side0,
            [
                "kamikaze\tBalloon",
                "moment\tBalloon\tKamikazeEffect\t0\t0\tb/boom\t0",
                "moment\tKnight\tKamikazeEffect\t0\t0\tb/boom\t0",
                "kamikaze\tSpirit",
            ],
        )

    def test_a_row_running_while_it_pathfinds_is_listed(self):
        rows = {}
        bake.read_rows(
            '[CHARACTER.Guard]\nIngamePathfindVisible = true\nMoveEffect = "step"\n'
            '[CHARACTER.Miner]\nIngamePathfindVisible = false\nMoveEffect = "step"\n',
            rows,
        )
        effects = {"step": {"RenderableComponents": [{"Sound": "soundbanks/b/step"}]}}
        with mock.patch.object(bake, "clips_of", return_value=("-", "-")):
            keys, moments, row_lines, gaps = bake.walk_rows(rows, effects, None)
        self.assertEqual([m for m in moments if m.startswith("pathfindvisible")], ["pathfindvisible\tGuard"])

    def test_a_dashers_wind_up_and_dash_effect_and_a_visual_hit_speed_are_listed(self):
        rows = {}
        bake.read_rows(
            '[CHARACTER.Leaper]\nDashCooldown = 900\nDashEffect = "dashing"\n'
            '[CHARACTER.Inferno]\nVisualHitSpeed = 1200\nVariableDamageTime1 = 2000\nAttackStartEffect = "start"\n'
            '[CHARACTER.Plain]\nVisualHitSpeed = 1200\nAttackStartEffect = "start"\n',
            rows,
        )
        effects = {
            "dashing": {"RenderableComponents": [{"Sound": "soundbanks/b/dashing"}]},
            "start": {"RenderableComponents": [{"Sound": "soundbanks/b/start"}]},
        }
        with mock.patch.object(bake, "clips_of", return_value=("-", "-")):
            keys, moments, row_lines, gaps = bake.walk_rows(rows, effects, None)
        # The wind-up's length is not listed: the battle tells the wind-up timer (fork PR #23).
        self.assertFalse(any(m.startswith("dash\t") for m in moments))
        self.assertTrue(any(m.startswith("moment\tLeaper\tDashEffect\t") for m in moments))
        # A one-step row is not timed by its VisualHitSpeed; the variable damage makes two steps, Hittime.
        self.assertEqual([m for m in moments if m.startswith("attacktiming")], ["attacktiming\tInferno\t1200\t1"])

    def test_a_beam_rows_stage_effects_are_held_moments_with_its_stage_times(self):
        rows = {}
        bake.read_rows(
            '[CHARACTER.Inferno]\nVariableDamageTime1 = 2000\nVariableDamageTime2 = 2000\n'
            'TargettedDamageEffect1 = "beam1"\nTargettedDamageEffect2 = "beam2"\nTargettedDamageEffect3 = "silent"\n',
            rows,
        )
        effects = {
            "beam1": {"Loop": True, "RenderableComponents": [{"Sound": "soundbanks/b/beam1"}]},
            "beam2": {"Loop": True, "RenderableComponents": [{"Sound": "soundbanks/b/beam2"}]},
            "silent": {"Loop": True, "RenderableComponents": []},
        }
        with mock.patch.object(bake, "clips_of", return_value=("-", "-")):
            keys, moments, row_lines, gaps = bake.walk_rows(rows, effects, None)
        self.assertIn("beam\tInferno\t2000\t2000", moments)
        # A Loop effect without ForcedLength starts its sound once: no repeat.
        self.assertIn("moment\tInferno\tTargettedDamageEffect1\t0\t0\tb/beam1\t0", moments)
        self.assertIn("moment\tInferno\tTargettedDamageEffect2\t1\t0\tb/beam2\t0", moments)
        self.assertFalse(any("TargettedDamageEffect3" in m for m in moments))
        self.assertEqual(len([r for r in row_lines if r.startswith("row\tInferno\t")]), 1)

    def test_a_step_that_disables_frame_matching_leaves_the_row_untimed(self):
        rows = {
            ("CHARACTER", "Timed"): {
                "AttackSequence": [0, 1],
                "AttackSequenceMode": "HittimeLoop",
                "AttackSequenceList": [{"VisualHitSpeed": 700}, {"VisualHitSpeed": 900}],
            },
            ("CHARACTER", "Off"): {
                "AttackSequence": [0, 1],
                "AttackSequenceMode": "None",
                "AttackSequenceList": [
                    {"VisualHitSpeed": 1800, "DisableAttackAnimationFrameMatching": True},
                    {"VisualHitSpeed": 900},
                ],
            },
        }
        self.assertEqual(bake.attack_timing(rows, "CHARACTER", "Timed"), (700, 1))
        self.assertEqual(bake.attack_timing(rows, "CHARACTER", "Off"), (0, 0))

    def test_a_limit_effect_needs_destroy_at_limit_and_landing_is_kept(self):
        rows = {}
        bake.read_rows(
            '[CHARACTER.Egg]\nDestroyAtLimit = true\nDestroyAtLimitEffect = "crack"\n'
            '[CHARACTER.Hut]\nDestroyAtLimitEffect = "crack"\n'
            '[CHARACTER.Hog]\nLandingEffect = "land"\n',
            rows,
        )
        effects = {
            "crack": {"RenderableComponents": [{"Sound": "soundbanks/b/crack"}]},
            "land": {"RenderableComponents": [{"Sound": "soundbanks/b/land"}]},
        }
        with mock.patch.object(bake, "clips_of", return_value=("-", "-")):
            keys, moments, row_lines, gaps = bake.walk_rows(rows, effects, None)
        self.assertEqual(
            [m for m in moments if m.split("\t")[3] == "0"],
            [
                "moment\tEgg\tDestroyAtLimitEffect\t0\t0\tb/crack\t0",
                "moment\tHog\tLandingEffect\t0\t0\tb/land\t0",
            ],
        )
        self.assertEqual([r.split("\t")[1] for r in row_lines], ["Egg", "Hog"])

    def test_a_charge_effect_needs_a_charge_clip_and_a_dash_start_is_kept(self):
        rows = {}
        bake.read_rows(
            '[CHARACTER.Prince]\nFileName = "sc/chr_prince.sc"\nBlueExportName = "Prince"\nChargeEffect = "charge"\n'
            '[CHARACTER.Plain]\nFileName = "sc/chr_plain.sc"\nBlueExportName = "plain"\nChargeEffect = "charge"\n'
            '[CHARACTER.Mount]\nPrefabAsset = "sc3d/mount"\nChargeEffect = "charge"\n'
            '[CHARACTER.Knight]\nDashStartEffect = "dash"\n',
            rows,
        )
        effects = {
            "charge": {"RenderableComponents": [{"Sound": "soundbanks/b/charge"}]},
            "dash": {"RenderableComponents": [{"Sound": "soundbanks/b/dash"}]},
        }
        clips = {
            "sc/chr_prince.sc": {"Prince_charge1_3": {"frames": 8, "fps": 24, "labels": {}}},
            "sc/chr_plain.sc": {"plain_run1_5": {"frames": 8, "fps": 24, "labels": {}}},
        }
        with mock.patch.object(bake, "read_clips", side_effect=lambda data: clips[data]), mock.patch.object(
            bake, "clips_of", return_value=("-", "-")
        ):
            keys, moments, row_lines, gaps = bake.walk_rows(rows, effects, lambda name: name)
        self.assertEqual(
            [m for m in moments if m.split("\t")[3] == "0"],
            [
                "moment\tKnight\tDashStartEffect\t0\t0\tb/dash\t0",
                "moment\tPrince\tChargeEffect\t0\t0\tb/charge\t0",
            ],
        )
        self.assertIn(("moment", "Mount ChargeEffect", "a 3D form: whether its ASM has the charge's state is not read"), gaps)

    def test_area_buff_and_unit_rows_give_their_moments(self):
        rows = {}
        bake.read_rows(
            '[AEO.Quake]\nLoopingEffect = "loop"\nOneShotEffect = "pulse"\nHitEffect = "hit"\n'
            '[BUFF.Curse]\nDeathEffectOverride = "silent"\nContinuousEffect = "aura"\nLoopContinuousEffect = true\n'
            '[BUFF.Pre]\nPreContinuousEffect = "pre"\nContinuousEffect = "aura"\n'
            '[CHARACTER.Hut]\nContinuousEffect = "aura"\n',
            rows,
        )
        effects = {
            "loop": {"Loop": True, "ForcedLength": 3800, "RenderableComponents": [{"Sound": "soundbanks/q/deploy"}]},
            "pulse": {"RenderableComponents": [{"Sound": "soundbanks/q/pulse", "Time": 1000}]},
            "hit": {"RenderableComponents": [{"Sound": "soundbanks/q/hit"}]},
            "silent": {"RenderableComponents": [{"SWF": "x"}]},
            "aura": {"RenderableComponents": [{"Sound": "soundbanks/a/aura", "Time": 500}]},
            "pre": {"RenderableComponents": [{"SWF": "y"}]},
        }
        with mock.patch.object(bake, "clips_of", return_value=("-", "-")):
            keys, moments, row_lines, gaps = bake.walk_rows(rows, effects, None)
        side0 = [m for m in moments if m.startswith("override") or m.split("\t")[3] == "0"]
        self.assertEqual(
            side0,
            [
                "moment\tQuake\tAEO.LoopingEffect\t0\t0\tq/deploy\t3800",
                "moment\tQuake\tAEO.OneShotEffect\t0\t1000\tq/pulse\t0",
                "moment\tQuake\tAEO.HitEffect\t0\t0\tq/hit\t0",
                "moment\tCurse\tBUFF.ContinuousEffect\t0\t500\ta/aura\t0",
                "override\tCurse",
                "moment\tHut\tContinuousEffect\t0\t500\ta/aura\t0",
            ],
        )
        self.assertEqual([r.split("\t")[1] for r in row_lines], ["Hut"])
        self.assertIn(("moment", "Pre ContinuousEffect", "it follows a PreContinuousEffect, whose end is its art's"), gaps)
        self.assertIn("q/hit", keys)

    def test_a_buffs_hit_and_removal_and_its_ext_overlays(self):
        rows = {}
        bake.read_rows(
            '[BUFF.Snare_Base]\nHitEffect = "quiet_hit"\nHitFrequency = 1000\nDamagePerSecond = 60\n'
            '[BUFF.Sting]\nHitEffect = "hit"\nHitFrequency = 100\nDamagePerSecond = 60\n'
            '[EXT.Snare_Small]\nBase = "BUFF.Snare_Base"\nRemoveEffect = "end"\n'
            '[EXT.Snare_Tiny]\nBase = "EXT.Snare_Small"\n'
            '[EXT.Knight_EV1]\nBase = "CHARACTER.Knight"\nDeathEffect = "end"\n',
            rows,
        )
        unread = bake.overlays(rows)
        self.assertEqual(rows[("BUFF", "Snare_Small")]["Base"], "BUFF.Snare_Base")
        self.assertEqual(rows[("BUFF", "Snare_Tiny")]["Base"], "BUFF.Snare_Small")
        # An overlay whose parent is in no row file stays unread, and is listed.
        self.assertEqual(unread, [("Knight_EV1", "CHARACTER.Knight")])
        self.assertNotIn(("CHARACTER", "Knight_EV1"), rows)
        self.assertNotIn(("BUFF", "Knight_EV1"), rows)
        effects = {
            "quiet_hit": {"RenderableComponents": [{"SWF": "x"}]},
            "hit": {"RenderableComponents": [{"Sound": "soundbanks/s/hit"}]},
            "end": {"RenderableComponents": [{"Sound": "soundbanks/v/end"}]},
        }
        keys, moments, row_lines, gaps = bake.walk_rows(rows, effects, None)
        side0 = [m for m in moments if not m.startswith("moment") or m.split("\t")[3] == "0"]
        self.assertEqual(
            side0,
            [
                "moment\tSnare_Small\tBUFF.RemoveEffect\t0\t0\tv/end\t0",
                "moment\tSnare_Tiny\tBUFF.RemoveEffect\t0\t0\tv/end\t0",
                "hit\tSting\t100\t60\t0\t0",
                "moment\tSting\tBUFF.HitEffect\t0\t0\ts/hit\t0",
            ],
        )
        self.assertEqual(keys, {"s/hit", "v/end"})

    def test_a_playlist_of_mode_1_or_2_is_a_weighted_choice_and_others_a_gap(self):
        sounds = bake.Sounds.__new__(bake.Sounds)
        sounds.gaps = []

        class FakeBank:
            waves = {"w1": (0, 1), "w2": (0, 5)}
            instruments = {
                "a": {"type": "WAIT", "wave": "w1", "gain": 0.0, "semis": 0.0},
                "b": {"type": "WAIT", "wave": "w2", "gain": -1.0, "semis": 0.0},
            }

        bank = FakeBank()
        for mode in (1, 2, 0, 3):
            bank.instruments["m%d" % mode] = {"type": "MUIT", "mode": mode, "entries": [("a", 60.0), ("b", 40.0)], "gain": -3.0, "semis": 0.0}
        # 17.456.261206's BattleMusic: one playlist of mode 1 over three 120 s tracks.
        self.assertEqual(bake.Sounds._choices(sounds, bank, "m1", "k"), [(60.0, -3.0, 0.0, 1), (40.0, -4.0, 0.0, 5)])
        self.assertEqual(bake.Sounds._choices(sounds, bank, "m2", "k"), [(60.0, -3.0, 0.0, 1), (40.0, -4.0, 0.0, 5)])
        self.assertIsNone(bake.Sounds._choices(sounds, bank, "m0", "k"))
        self.assertIsNone(bake.Sounds._choices(sounds, bank, "m3", "k"))
        self.assertEqual(sounds.gaps, [("k", "a playlist of mode 0"), ("k", "a playlist of mode 3")])

    def test_a_17_456_buffs_damage_table_times_its_hit(self):
        rows = {}
        bake.read_rows(
            "[BUFF]\n\n [BUFF.Snare]\n  HitFrequency=1000\n\n  [BUFF.Snare.Damage]\n   BaseDamage=60\n"
            "   TowerDamage=14\n   Effect='hit'\n\n  [BUFF.Snare.StatsTags]\n   Damage='buff_damage'\n",
            rows,
        )
        self.assertEqual(rows[("BUFF", "Snare")], {"HitFrequency": 1000, "Damage.BaseDamage": 60, "Damage.TowerDamage": 14, "Damage.Effect": "hit"})
        effects = {"hit": {"RenderableComponents": [{"Sound": "soundbanks/s/hit"}]}}
        _, moments, _, _ = bake.walk_rows(rows, effects, None)
        self.assertIn("hit\tSnare\t1000\t60\t14\t0", moments)
        self.assertIn("moment\tSnare\tBUFF.HitEffect\t0\t0\ts/hit\t0", moments)

    def test_hero_and_evolved_overlays_are_rows_of_their_own_name(self):
        rows = {}
        bake.read_rows(
            '[CHARACTER.Berserker]\nSpawnEffect = "plain_deploy"\nDamageEffect = "hit"\nMoveEffect = "steps"\n'
            'DeathEffect = "plain_die"\nHitSpeed = 600\n'
            '[EXT.BerserkerHero]\nBase = "CHARACTER.Berserker"\nSpawnEffect = "hero_deploy"\nMoveEffect = ""\n'
            'DeathEffect = "hero_die"\n'
            '[EXT.BerserkerHero_BearForm]\nBase = "CHARACTER.BerserkerHero"\nDamageEffect = "claw"\n'
            '[BUILDING.Cannon]\nDeathEffect = "plain_die"\nHitSpeed = 900\n'
            '[EXT.Cannon_EV1]\nBase = "CHARACTER.Cannon"\n'
            '[PROJECTILE.Ball]\nHitEffect = "hit"\n'
            '[EXT.HeroBall]\nBase = "PROJECTILE.Ball"\nHitEffect = "claw"\n'
            '[EXT.Graveyard_Spawn]\nBase = "ACTION.Graveyard_Spawn_Base"\n',
            rows,
        )
        self.assertEqual(bake.overlays(rows), [])
        # The kind is the one the Base names, and a parent in the other unit kind is followed.
        self.assertEqual(rows[("CHARACTER", "Cannon_EV1")]["Base"], "BUILDING.Cannon")
        self.assertEqual(bake.row_value(rows, "CHARACTER", "Cannon_EV1", "HitSpeed"), 900)
        # A form over a form takes both overlays, and an empty value replaces its parent's.
        self.assertEqual(bake.row_value(rows, "CHARACTER", "BerserkerHero_BearForm", "SpawnEffect"), "hero_deploy")
        self.assertEqual(bake.row_value(rows, "CHARACTER", "BerserkerHero_BearForm", "HitSpeed"), 600)
        self.assertEqual(bake.row_value(rows, "CHARACTER", "BerserkerHero", "MoveEffect"), "")
        self.assertEqual(bake.row_value(rows, "PROJECTILE", "HeroBall", "HitEffect"), "claw")
        # An action overlay is no kind the bake walks.
        self.assertNotIn(("ACTION", "Graveyard_Spawn"), rows)
        effects = {
            name: {"RenderableComponents": [{"Sound": "soundbanks/b/" + name}]}
            for name in ("plain_deploy", "hit", "steps", "plain_die", "hero_deploy", "hero_die", "claw")
        }
        with mock.patch.object(bake, "clips_of", return_value=("-", "-")):
            keys, moments, row_lines, gaps = bake.walk_rows(rows, effects, None)
        side0 = [m for m in moments if m.split("\t")[3] == "0" and m.split("\t")[1].startswith("BerserkerHero")]
        self.assertEqual(
            side0,
            [
                "moment\tBerserkerHero\tSpawnEffect\t0\t0\tb/hero_deploy\t0",
                "moment\tBerserkerHero\tDeathEffect\t0\t0\tb/hero_die\t0",
                "moment\tBerserkerHero\tDamageEffect\t0\t0\tb/hit\t0",
                "moment\tBerserkerHero_BearForm\tSpawnEffect\t0\t0\tb/hero_deploy\t0",
                "moment\tBerserkerHero_BearForm\tDeathEffect\t0\t0\tb/hero_die\t0",
                "moment\tBerserkerHero_BearForm\tDamageEffect\t0\t0\tb/claw\t0",
            ],
        )
        self.assertIn("moment\tHeroBall\tProjectileImpact\t0\t0\tb/claw\t0", moments)
        self.assertIn("Cannon_EV1", [r.split("\t")[1] for r in row_lines])

    def test_a_3d_form_has_no_2d_clip_timing(self):
        rows = {}
        bake.read_rows(
            '[CHARACTER.Bowler]\nFileName = "sc/chr_bowler.sc"\nBlueExportName = "bowler_blue"\n'
            'MoveEffect = "steps"\nAttackStartEffect = "windup"\nSpawnEffect = "deploy"\n'
            '[EXT.BowlerHero]\nBase = "CHARACTER.Bowler"\nPrefabAsset = "sc3d/bowler"\nSpawnEffect = "hero_deploy"\n',
            rows,
        )
        bake.overlays(rows)
        effects = {
            name: {"RenderableComponents": [{"Sound": "soundbanks/b/" + name}]}
            for name in ("steps", "windup", "deploy", "hero_deploy")
        }
        with mock.patch.object(bake, "clips_of", return_value=("10,5,30", "20,4,12,30")) as clips:
            keys, moments, row_lines, gaps = bake.walk_rows(rows, effects, None)
        # The 2D row keeps its clips and moments; the 3D form gets neither clip nor clip moments.
        self.assertEqual(clips.call_count, 1)
        self.assertEqual(
            [r.split("\t")[1:2] + r.split("\t")[6:8] for r in row_lines],
            [["Bowler", "10,5,30", "20,4,12,30"], ["BowlerHero", "-", "-"]],
        )
        hero = [m.split("\t")[2] for m in moments if m.split("\t")[1] == "BowlerHero" and m.split("\t")[3] == "0"]
        self.assertEqual(hero, ["SpawnEffect"])
        self.assertIn(("moment", "BowlerHero AttackStartEffect", "a 3D form: which clip times it is not read"), gaps)
        self.assertIn(("moment", "BowlerHero MoveEffect", "a 3D form: which clip times it is not read"), gaps)

    def test_card_tables_merge_their_toml_rows_as_crforge_does(self):
        def table(*rows):
            head = "Name,Effect,CastSound,Mirror,CardForm,EvolvedSpells\nstring,string,string,boolean,string,string\n"
            return (head + "".join(",".join(r) + "\n" for r in rows)).encode()

        files = {
            "csv_logic/spells_characters.csv": table(("Knight", "CharacterDeploy", "", "", "", ""), ("Knight", "dup", "", "", "", "")),
            "csv_logic/spells_buildings.csv": table(("Elixir Collector", "", "soundbanks/b/cast", "", "", "")),
            "csv_logic/spells_other.csv": table(("Mirror", "deploy_mirror", "soundbanks/b/cast", "TRUE", "", "")),
            "csv_logic/spells_evolved.csv": table(("Knight_EV1", "CharacterDeploy", "", "", "", ""), ("Mirror_EV1", "CharacterDeploy", "", "", "", "")),
            "csv_logic/spells_hero_form.csv": table(("Knight_hero", "CharacterDeploy", "", "", "HeroForm", "")),
        }
        toml = {
            "assets/csv_logic/characters/knight_hero_spell.toml": '[SPELL_HERO.Knight_hero]\nCardForm = "HeroForm"\n'
            '[SPELL_CHARACTER.Knight]\nEvolvedSpells = ["Knight_EV1", "Knight_hero"]\n',
            "assets/csv_logic/characters/mirror_ev1_spell.toml": '[SPELL_EVOLVED.Mirror_EV1]\nEffect = "vfx_mirror"\n  Mirror = true\n',
            "assets/csv_logic/spells_other.toml": '[Mirror]\n\tEvolvedSpells = ["Mirror_EV1"]\n',
            "assets/csv_logic/spells_buildings.toml": '["Elixir Collector"]\n\tCastSound = "soundbanks/b/other"\n',
            "assets/csv_logic/buffs.toml": '[Knight]\nEffect = "not_a_spell"\n',
        }

        class Apk:
            def namelist(self):
                return sorted(toml) + ["assets/" + name for name in files]

            def read(self, name):
                return toml[name].encode()

        spells = bake.read_spells(Apk(), lambda name: files[name])
        self.assertEqual(spells["Knight"], ("spells_characters", {
            "CastSound": "", "Effect": "CharacterDeploy", "Mirror": 0, "CardForm": "", "EvolvedSpells": ["Knight_EV1", "Knight_hero"]}))
        self.assertEqual(spells["Mirror_EV1"][1]["Effect"], "vfx_mirror")
        self.assertEqual(spells["Mirror_EV1"][1]["Mirror"], 1)
        self.assertEqual(spells["Mirror"][1]["EvolvedSpells"], ["Mirror_EV1"])
        self.assertEqual(spells["Elixir Collector"][1]["CastSound"], "soundbanks/b/other")
        self.assertEqual(
            [(f, bake.play_row(spells, "Knight", f)) for f in ("BASIC", "EVOLVED", "HERO")],
            [("BASIC", "Knight"), ("EVOLVED", "Knight_EV1"), ("HERO", "Knight_hero")],
        )
        self.assertEqual(bake.play_row(spells, "Elixir Collector", "HERO"), "Elixir Collector")
        self.assertIsNone(bake.play_row(spells, "Nothing", "BASIC"))

    def test_client_17_456_rows_single_quoted_and_base_tables(self):
        # Client 17.456 writes every TOML string single-quoted (a literal string) and names a card
        # table's CSV `<table>_base.csv`; the chaos mode's row files are not read.
        rows = {}
        bake.read_rows("[CHARACTER.Archer]\n  AttackStartEffect='ArcherAttackStart'\n  Speed=60\n  Fly=false\n", rows)
        self.assertEqual(rows[("CHARACTER", "Archer")], {"AttackStartEffect": "ArcherAttackStart", "Speed": 60, "Fly": 0})

        def table(*rows):
            head = "Name,Effect,CastSound,Mirror,CardForm,EvolvedSpells\nstring,string,string,boolean,string,string\n"
            return (head + "".join(",".join(r) + "\n" for r in rows)).encode()

        files = {"csv_logic/%s_base.csv" % t: table() for t in ("spells_characters", "spells_buildings", "spells_other", "spells_evolved")}
        files["csv_logic/spells_characters_base.csv"] = table(("Knight", "CharacterDeploy", "", "", "", ""))
        files["csv_logic/spells_hero_form.csv"] = table(("Knight_hero", "", "", "", "", ""))
        toml = {
            "assets/csv_logic/characters/hero_form/knight_hero_spell.toml": "[SPELL_HERO]\n\n [SPELL_HERO.Knight_hero]\n"
            "  CardForm='HeroForm'\n  Effect='CharacterDeploy'\n\n[SPELL_CHARACTER]\n\n [SPELL_CHARACTER.Knight]\n"
            "  EvolvedSpells=['Knight_EV1','Knight_hero']\n",
            "assets/csv_logic/chaos/content/spells/knight_spells.toml": "[SPELL_CHARACTER.Knight]\n  Effect='chaos'\n",
        }

        class Apk:
            def namelist(self):
                return sorted(toml) + ["assets/" + name for name in files]

            def read(self, name):
                return toml[name].encode()

        spells = bake.read_spells(Apk(), lambda name: files[name])
        self.assertEqual(spells["Knight"][1]["EvolvedSpells"], ["Knight_EV1", "Knight_hero"])
        self.assertEqual(spells["Knight"][1]["Effect"], "CharacterDeploy")
        self.assertEqual(spells["Knight_hero"][1]["CardForm"], "HeroForm")
        self.assertEqual(bake.row_tomls(Apk().namelist()), ["assets/csv_logic/characters/hero_form/knight_hero_spell.toml"])

    def test_a_play_names_its_rows_and_their_sounds_and_a_mirror_its_own_effect(self):
        blank = {"CastSound": "", "Effect": "", "Mirror": 0, "CardForm": "", "EvolvedSpells": []}
        spells = {
            "Knight": ("spells_characters", dict(blank, Effect="Deploy", EvolvedSpells=["Knight_hero"])),
            "Fireball": ("spells_other", dict(blank, CastSound="soundbanks/f/cast")),
            "Mirror": ("spells_other", dict(blank, CastSound="soundbanks/f/cast", Effect="Glass", Mirror=1)),
            "Odd": ("spells_other", dict(blank, EvolvedSpells=["Odd_EV1"])),
            "Odd_EV1": ("spells_evolved", dict(blank, Mirror=1)),
            "Knight_hero": ("spells_hero_form", dict(blank, Effect="Deploy", CardForm="HeroForm")),
        }
        effects = {
            "Deploy": {"RenderableComponents": [{"Sound": "soundbanks/u/deploy"}]},
            "Glass": {"RenderableComponents": [{"Sound": "soundbanks/m/glass"}]},
        }
        keys, gaps = set(), []
        moments = bake.walk_plays(spells, effects, keys, gaps)
        self.assertEqual(
            moments,
            [
                "play\tKnight\tBASIC\tKnight",
                "play\tKnight\tHERO\tKnight_hero",
                "play\tFireball\tBASIC\tFireball",
                "mirror\tMirror",
                "play\tOdd\tBASIC\tOdd",
                "moment\tFireball\tSPELL.CastSound\t0\t0\tf/cast\t0",
                "moment\tFireball\tSPELL.CastSound\t1\t0\tf/cast\t0",
                "moment\tKnight\tSPELL.Effect\t0\t0\tu/deploy\t0",
                "moment\tKnight\tSPELL.Effect\t1\t0\tu/deploy\t0",
                "moment\tKnight_hero\tSPELL.Effect\t0\t0\tu/deploy\t0",
                "moment\tKnight_hero\tSPELL.Effect\t1\t0\tu/deploy\t0",
                # The Mirror's own row: its Effect, never its CastSound (audio-036).
                "moment\tMirror\tSPELL.Effect\t0\t0\tm/glass\t0",
                "moment\tMirror\tSPELL.Effect\t1\t0\tm/glass\t0",
            ],
        )
        self.assertEqual(keys, {"f/cast", "u/deploy", "m/glass"})
        self.assertEqual([g[:2] for g in gaps], [("play", "Odd EVOLVED")])

    def test_event_keys(self):
        self.assertEqual(bake.event_key("soundbanks/card/card_x"), "card/card_x")
        with self.assertRaises(bake.Refused):
            bake.event_key("event:/Main/x")


class Platform(unittest.TestCase):
    def test_another_machine_is_refused_plainly_and_nothing_is_written(self):
        lock = os.path.join(os.path.dirname(os.path.abspath(__file__)), "audio.lock.json")
        with tempfile.TemporaryDirectory() as folder:
            out = os.path.join(folder, "out")
            work = os.path.join(folder, "work")
            argv = ["bake_audio.py", "--xapk", os.path.join(folder, "package.xapk"), "--lock", lock, "--work", work, "--out", out]
            told = io.StringIO()
            with mock.patch.object(sys, "argv", argv), mock.patch.object(sys, "platform", "linux"), mock.patch.object(
                bake.platform, "machine", return_value="aarch64"
            ):
                with contextlib.redirect_stderr(told):
                    self.assertEqual(bake.main(), 2)
            self.assertIn("Linux x86-64 only, and this machine is linux aarch64", told.getvalue())
            self.assertFalse(os.path.exists(out))
            self.assertFalse(os.path.exists(work))


class Decoder(unittest.TestCase):
    def setUp(self):
        self.work = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, self.work)
        self.folder = os.path.join(self.work, "vgmstream-test")
        archive = io.BytesIO()
        with zipfile.ZipFile(archive, "w") as z:
            z.writestr("vgmstream-cli", b"#!/bin/sh\n")
        self.archive = archive.getvalue()
        self.lock = {
            "decoder": {
                "version": "test",
                "url": "https://example.invalid/vgmstream-linux.zip",
                "sha256": hashlib.sha256(self.archive).hexdigest(),
            }
        }

    def served(self, response):
        return mock.patch.object(bake.urllib.request, "urlopen", return_value=response)

    def assert_fetched_whole(self):
        with self.served(io.BytesIO(self.archive)):
            binary = bake.get_decoder(self.lock, self.work)
        self.assertTrue(os.access(binary, os.X_OK))
        with open(binary, "rb") as f:
            self.assertEqual(f.read(), b"#!/bin/sh\n")
        self.assertEqual(sorted(os.listdir(self.folder)), ["vgmstream-cli", "vgmstream-linux.zip"])

    def test_a_download_that_does_not_match_is_removed_and_the_next_bake_downloads_again(self):
        with self.served(io.BytesIO(self.archive[:40])):
            with self.assertRaisesRegex(bake.Refused, r"did not match the lock \(sha256 .*\): it was removed, and the next bake downloads it again"):
                bake.get_decoder(self.lock, self.work)
        self.assertEqual(os.listdir(self.folder), [])
        self.assert_fetched_whole()

    def test_a_download_cut_off_leaves_nothing_in_place(self):
        part = self.archive[:40]

        class CutOff(io.BytesIO):
            def read(self, size=-1):
                if self.tell() >= len(part):
                    raise TimeoutError("the network dropped")
                return super().read(len(part))

        with self.served(CutOff(self.archive)):
            with self.assertRaises(TimeoutError):
                bake.get_decoder(self.lock, self.work)
        self.assertNotIn("vgmstream-linux.zip", os.listdir(self.folder))
        self.assert_fetched_whole()

    def test_an_unpack_cut_off_before_its_execute_bit_leaves_no_binary(self):
        with self.served(io.BytesIO(self.archive)), mock.patch.object(bake.os, "chmod", side_effect=KeyboardInterrupt):
            with self.assertRaises(KeyboardInterrupt):
                bake.get_decoder(self.lock, self.work)
        self.assertNotIn("vgmstream-cli", os.listdir(self.folder))
        self.assert_fetched_whole()


if __name__ == "__main__":
    unittest.main()
