#!/usr/bin/env python3
"""The HUD bake's font rule, its bar offsets, its replay framing and its cards' deploy columns. Usage: python -I tools/bake/test_bake_hud.py (with requirements.txt installed)."""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from bake_hud import HudFile, Refused, deploy_overlay, deploy_timer, replay_framing, unit_bar


def hud_file(fields):
    """A file whose one clip places one text field per (name, font), each reached."""
    hud = HudFile.__new__(HudFile)
    hud.name = "sc/ui.sc"
    hud.skip = frozenset()
    names = [name for name, _ in fields]
    ids = [100 + slot for slot in range(len(fields))]
    hud.sc = {
        "strings": names,
        "elements": [v for slot in range(len(fields)) for v in (slot, 0, 0)],
        "clips": {1: {"children": ids, "names": list(range(len(fields))), "offset": 0, "frames": [(len(fields), None)]}},
    }
    hud.texts = {ids[slot]: {"font": font} for slot, (_, font) in enumerate(fields)}
    hud.clip_ids = {1}
    hud.text_ids = set(ids)
    return hud


class FontGaps(unittest.TestCase):
    def test_a_field_naming_a_baked_font_is_no_gap(self):
        self.assertEqual(hud_file([("timeLeft", "Supercell-Magic"), ("clan", "SC CCBackBeat")]).font_gaps(), [])

    def test_a_field_naming_any_other_font_is_listed_once_in_order(self):
        hud = hud_file([("title", "Arial"), ("cardArea", "Helvetica"), ("timeLeft", "Supercell-Magic"), ("title", "Arial")])
        self.assertEqual(
            hud.font_gaps(),
            [
                {"file": "sc/ui.sc", "field": "cardArea", "font": "Helvetica", "why": "font not baked"},
                {"file": "sc/ui.sc", "field": "title", "font": "Arial", "why": "font not baked"},
            ],
        )

    def test_a_field_not_reached_is_no_gap(self):
        hud = hud_file([("title", "Arial")])
        hud.text_ids = set()
        self.assertEqual(hud.font_gaps(), [])


class UnitBarTest(unittest.TestCase):
    def test_a_row_with_only_an_offset_keeps_it(self):
        # BombTower and Tesla on 16.635.3: an offset and no HealthBar.
        self.assertEqual(
            unit_bar({"HealthBarOffsetY": "-15"}), {"bar": "", "offsetY": -15, "offsetYBlue": 0, "offsetYRed": 0}
        )

    def test_a_row_with_a_bar_keeps_both(self):
        self.assertEqual(
            unit_bar({"HealthBar": "Small", "HealthBarOffsetY": "-10"}),
            {"bar": "Small", "offsetY": -10, "offsetYBlue": 0, "offsetYRed": 0},
        )

    def test_a_tower_row_keeps_its_offsets_for_each_side(self):
        # KingTower on 16.635.3, as the TOML reader gives it: numbers, not strings.
        row = {"HealthBar": "Summoner", "HealthBarOffsetYBlue": 170, "HealthBarOffsetYRed": -30}
        self.assertEqual(unit_bar(row), {"bar": "Summoner", "offsetY": 0, "offsetYBlue": 170, "offsetYRed": -30})

    def test_a_row_with_only_a_side_offset_is_kept(self):
        self.assertEqual(unit_bar({"HealthBarOffsetYRed": -12})["offsetYRed"], -12)

    def test_a_row_with_neither_is_left_out(self):
        self.assertIsNone(unit_bar({}))


class ReplayFramingTest(unittest.TestCase):
    HEADER = ["\" \"", "NumberValue", "BooleanValue", "TextValue"]

    def test_reads_the_two_rows_by_name(self):
        rows = [
            ["BACKGROUND_Y_SIZE", "1120", "", ""],
            ["REPLAY_BACKGROUND_Y_SIZE", "1200", "", ""],
            ["REPLAY_ENABLED", "", "TRUE", ""],
            ["REPLAY_BACKGROUND_Y_OFFSET", "250", "", ""],
        ]
        self.assertEqual(replay_framing(self.HEADER, rows), {"height": 1200, "offset": 250})

    def test_a_missing_row_refuses_the_bake(self):
        with self.assertRaises(Refused):
            replay_framing(self.HEADER, [["REPLAY_BACKGROUND_Y_SIZE", "1200", "", ""]])


class DeployTimerTest(unittest.TestCase):
    HEADER = ["Name", "SummonCharacter", "SummonNumber", "SummonCharacterSecond", "SummonCharacterSecondCount"]
    ROWS = {
        "Knight": {"DeployTime": 1000},
        "Archer": {"DeployTime": 1000, "DeployDelay": 400},
        "Barbarian": {"DeployTime": 1000, "DeployDelay": 400},
        "Miner": {"DeployTime": 1000, "SpawnPathfindSpeed": 650},
        "Spear": {"DeployTime": 1200},
    }

    def timer(self, row):
        return deploy_timer(self.HEADER, row, self.ROWS.get)

    def test_a_blank_number_is_one_unit(self):
        self.assertEqual(
            self.timer(["Knight", "Knight", "", "", ""]),
            {"player": {"row": "Knight", "ms": 1000}, "enemy": {"row": "Knight", "ms": 1000}, "units": 1},
        )

    def test_the_count_adds_the_second_group(self):
        self.assertEqual(self.timer(["Barbarians", "Barbarian", "5", "Spear", "2"])["units"], 7)

    def test_a_row_that_tunnels_shows_no_timer(self):
        self.assertIsNone(self.timer(["Miner", "Miner", "", "", ""]))

    def test_only_the_own_side_reads_the_second_row_when_there_is_no_first(self):
        self.assertEqual(
            self.timer(["Spears", "", "", "Spear", "3"]), {"player": {"row": "Spear", "ms": 1200}, "units": 3}
        )

    def test_a_card_of_one_character_with_a_deploy_delay_hands_its_units_a_mark(self):
        self.assertEqual(self.timer(["Archers", "Archer", "2", "", ""])["mark"], {"delayMs": 400, "ms": 1000})

    def test_a_card_with_a_second_character_or_no_deploy_delay_has_no_mark(self):
        self.assertNotIn("mark", self.timer(["Barbarians", "Barbarian", "5", "Spear", "2"]))
        self.assertNotIn("mark", self.timer(["Knight", "Knight", "", "", ""]))

    def test_a_spell_summons_nothing(self):
        self.assertIsNone(self.timer(["Zap", "", "", "", ""]))


class DeployOverlayTest(unittest.TestCase):
    HEADER = [
        "Name",
        "SummonCharacter",
        "SummonCharacterSecond",
        "SummonCharacterSecondCount",
        "Radius",
        "Projectile",
        "SpellAsDeploy",
        "CanDeployOnEnemySide",
        "OnlyOwnTroops",
        "FullLaneDeploy",
    ]

    def test_a_troop_summons(self):
        self.assertEqual(deploy_overlay(self.HEADER, ["Knight", "Knight", "", "", "", "", "", "", "", ""]), {"summons": True})

    def test_a_second_row_summons_only_with_a_count(self):
        self.assertEqual(deploy_overlay(self.HEADER, ["X", "", "Spear", "3", "", "", "", "", "", ""]), {"summons": True})
        self.assertEqual(deploy_overlay(self.HEADER, ["X", "", "Spear", "", "", "", "", "", "", ""]), {})

    def test_only_what_is_set_is_kept(self):
        self.assertEqual(
            deploy_overlay(self.HEADER, ["Log", "", "", "", "0", "LogProjectile", "TRUE", "TRUE", "", ""]),
            {"projectile": True, "spellAsDeploy": True, "enemySide": True},
        )
        self.assertEqual(
            deploy_overlay(self.HEADER, ["Rage", "RageBottle", "", "", "3000", "", "", "TRUE", "", ""]),
            {"summons": True, "radius": True, "enemySide": True},
        )
        self.assertEqual(
            deploy_overlay(self.HEADER, ["RoyalRecruits", "RoyalRecruit", "", "", "", "", "", "", "", "TRUE"]),
            {"summons": True, "fullLane": True},
        )

    def test_a_table_without_a_column_reads_it_as_unset(self):
        self.assertEqual(deploy_overlay(["Name", "OnlyOwnTroops"], ["Heal", "TRUE"]), {"ownTroops": True})


if __name__ == "__main__":
    unittest.main()
