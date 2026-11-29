#!/usr/bin/env python3
"""The HUD bake's font rule, its masks, its bar rows and offsets, its replay framing, its cards' deploy columns, frames and top diamonds. Usage: python -I tools/bake/test_bake_hud.py (with requirements.txt installed)."""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from bake_hud import (  # noqa: E402
    BAR_ROWS,
    BASE_FORM,
    CARD_FORMS,
    FRAME_FILES,
    HudFile,
    Refused,
    card_frame,
    deploy_overlay,
    deploy_timer,
    drag_object_alpha,
    evolved_row,
    hero_row,
    holds_overlay,
    replay_framing,
    summon_delay,
    top_diamond,
    bar_by_hitpoints,
    unit_bar,
)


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


def masked_file(frames, modifiers, nested=None):
    """A file whose clip 1 places, on each frame, the children listed by id: shapes 10 and 11, the
    modifiers given by id and kind, and clip 2, which holds shape 12 or, when nested names kinds, those
    modifiers too."""
    hud = HudFile.__new__(HudFile)
    hud.name = "sc/ui.sc"
    hud.skip = frozenset()
    children = [10, 11, 2] + sorted(modifiers)
    inner = [12] + sorted(nested or {})
    elements, frame_list = [], []
    for frame in frames:
        frame_list.append((len(frame), None))
        elements += [v for child in frame for v in (children.index(child), 0, 0)]
    offset = len(elements)
    elements += [v for slot in range(len(inner)) for v in (slot, 0, 0)]
    hud.sc = {
        "strings": [""],
        "elements": elements,
        "shapes": {10: [], 11: [], 12: []},
        "modifiers": {**modifiers, **(nested or {})},
        "clips": {
            1: {"children": children, "names": [], "offset": 0, "frames": frame_list, "grid": None, "blend": []},
            2: {"children": inner, "names": [], "offset": offset, "frames": [(len(inner), None)], "grid": None, "blend": []},
        },
    }
    hud.texts = {}
    hud.clip_ids, hud.shape_ids, hud.text_ids, hud.mask_ids = set(), set(), set(), set()
    hud.exports = {}
    return hud


class MaskTest(unittest.TestCase):
    MODIFIERS = {20: 38, 21: 39, 22: 40}

    def reach(self, hud):
        clips, shapes, texts, masks = set(), set(), set(), set()
        why = hud._reach(1, clips, shapes, texts, masks, False)
        return why, masks, shapes

    def test_a_mask_placed_in_order_is_kept_with_its_shapes_and_content(self):
        # The evolved frame's order: begin, the mask's shape, content begin, the masked child, end.
        why, masks, shapes = self.reach(masked_file([[20, 10, 21, 2, 22, 11]], self.MODIFIERS))
        self.assertIsNone(why)
        self.assertEqual(masks, {20, 21, 22})
        self.assertEqual(shapes, {10, 11, 12})

    def test_a_mask_out_of_order_is_refused(self):
        why, _, _ = self.reach(masked_file([[21, 10, 20, 2, 22]], self.MODIFIERS))
        self.assertEqual(why, "a mask out of order in clip 1 frame 0")

    def test_a_mask_a_frame_does_not_end_is_refused(self):
        why, _, _ = self.reach(masked_file([[20, 10, 21, 2, 22], [20, 10, 21, 2]], self.MODIFIERS))
        self.assertEqual(why, "an unended mask in clip 1 frame 1")

    def test_an_unknown_modifier_kind_is_refused(self):
        why, _, _ = self.reach(masked_file([[20, 10]], {20: 41}))
        self.assertEqual(why, "modifier kind 41 in clip 1")

    def test_a_mask_under_a_mask_is_refused(self):
        hud = masked_file([[20, 10, 21, 2, 22]], self.MODIFIERS, nested={30: 38, 31: 39, 32: 40})
        hud.sc["clips"][2]["frames"] = [(4, None)]
        hud.sc["elements"][-12:] = [1, 0, 0, 0, 0, 0, 2, 0, 0, 3, 0, 0]
        why, _, _ = self.reach(hud)
        self.assertEqual(why, "a mask under a mask in clip 2")

    def test_the_bake_writes_each_kept_modifiers_kind(self):
        hud = masked_file([[20, 10, 21, 2, 22]], self.MODIFIERS)
        hud.sc.update({"banks": [([], [])], "points": []})
        hud.sc["elements"] = [v if i % 3 == 0 else 0xFFFF for i, v in enumerate(hud.sc["elements"])]
        for clip in hud.sc["clips"].values():
            clip.update({"bank": 0, "fps": 24})
        hud.exports = {}
        clips, shapes, texts, masks = set(), set(), set(), set()
        self.assertIsNone(hud._reach(1, clips, shapes, texts, masks, False))
        hud.clip_ids, hud.shape_ids, hud.mask_ids = clips, set(), masks
        value, _ = hud.bake()
        self.assertEqual(value["masks"], {"20": 38, "21": 39, "22": 40})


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

    # health_bars.csv on 16.635.3, in its order (shortened): rows with no MinimumHitpointValue take no part.
    MINIMUMS = [
        ("Small", 0),
        ("Medium", 75),
        ("High", 150),
        ("Tower", None),
        ("Summoner", None),
        ("Small_EV1", 0),
        ("Medium_EV1", 75),
        ("High_EV1", 150),
        ("High_2_Segments", 150),
    ]

    def test_a_row_naming_no_bar_takes_the_greatest_minimum_below_its_hit_points(self):
        # The first row with a value, replaced by each later one above it and below the hit points:
        # a later row with the same value never replaces the kept one.
        self.assertEqual(bar_by_hitpoints(self.MINIMUMS, 1000), "High")
        self.assertEqual(bar_by_hitpoints(self.MINIMUMS, 151), "High")
        self.assertEqual(bar_by_hitpoints(self.MINIMUMS, 150), "Medium")
        self.assertEqual(bar_by_hitpoints(self.MINIMUMS, 76), "Medium")
        self.assertEqual(bar_by_hitpoints(self.MINIMUMS, 75), "Small")
        self.assertEqual(bar_by_hitpoints(self.MINIMUMS, 0), "Small")
        self.assertIsNone(bar_by_hitpoints([("Tower", None)], 1000))

    def test_a_character_row_naming_no_bar_takes_its_fallback(self):
        # Tesla on 16.635.3: an offset, no HealthBar, Hitpoints 450 at level index 0.
        self.assertEqual(
            unit_bar({"HealthBarOffsetY": "-15", "Hitpoints": 450}, self.MINIMUMS),
            {"bar": "High", "offsetY": -15, "offsetYBlue": 0, "offsetYRed": 0, "fallback": True},
        )
        self.assertEqual(unit_bar({"Hitpoints": 60}, self.MINIMUMS)["bar"], "Small")
        # A row naming its bar keeps it.
        self.assertEqual(unit_bar({"HealthBar": "Medium", "Hitpoints": 9000}, self.MINIMUMS)["bar"], "Medium")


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
        return deploy_timer(dict(zip(self.HEADER, row)), self.ROWS.get)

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

    def test_a_card_with_no_deploy_delay_has_no_mark(self):
        self.assertNotIn("mark", self.timer(["Knight", "Knight", "", "", ""]))

    def test_a_card_with_a_second_character_takes_the_angle_mark_by_its_first_rows_deploy_delay(self):
        self.assertEqual(
            self.timer(["Barbarians", "Barbarian", "5", "Spear", "2"])["mark"], {"angle": True, "delayMs": 400}
        )
        self.assertEqual(self.timer(["KnightGang", "Knight", "1", "Spear", "2"])["mark"], {"angle": True, "delayMs": 0})

    def test_a_tunnelling_first_row_shows_no_timer_and_takes_no_mark(self):
        self.assertIsNone(self.timer(["MinerGang", "Miner", "1", "Spear", "2"]))

    def test_a_spell_summons_nothing(self):
        self.assertIsNone(self.timer(["Zap", "", "", "", ""]))

    def test_the_own_side_reads_the_first_of_the_list_when_there_is_no_first_or_second(self):
        # As Giant_EV1's TOML override: SummonCharacter blank over the CSV's placeholder, a list of one.
        row = {"Name": "Giant_EV1", "SummonCharacter": "", "SummonCharactersList": ["Knight"]}
        self.assertEqual(deploy_timer(row, self.ROWS.get), {"player": {"row": "Knight", "ms": 1000}, "units": 1})

    def test_the_list_adds_its_length_to_the_count(self):
        row = {"Name": "X", "SummonCharacter": "Barbarian", "SummonNumber": 2, "SummonCharactersList": ["Spear", "Spear"]}
        self.assertEqual(deploy_timer(row, self.ROWS.get)["units"], 4)

    def test_a_toml_number_is_read_as_a_number(self):
        row = {"Name": "Balloon_hero", "SummonCharacter": "Knight", "SummonNumber": 1}
        self.assertEqual(deploy_timer(row, self.ROWS.get)["units"], 1)


class EvolvedRowTest(unittest.TestCase):
    SPELLS = {
        "Knight": {"EvolvedSpells": ["Knight_EV1", "Knight_hero"]},
        "Giant": {"EvolvedSpells": ["Giant_hero", "Giant_EV1"]},
        "Goblins": {"EvolvedSpells": ["Goblins_hero"]},
        "Archer": {"EvolvedSpells": "Archer_EV1"},
        "Zap": {"EvolvedSpells": ""},
        "Lost": {"EvolvedSpells": ["Lost_EV1"]},
        "Knight_EV1": {},
        "Knight_hero": {"CardForm": "HeroForm"},
        "Giant_EV1": {"CardForm": ""},
        "Giant_hero": {"CardForm": "HeroForm"},
        "Goblins_hero": {"CardForm": "HeroForm"},
        "Archer_EV1": {},
    }

    def test_the_first_listed_row_not_of_the_hero_form(self):
        self.assertEqual(evolved_row(self.SPELLS, "Knight"), "Knight_EV1")
        self.assertEqual(evolved_row(self.SPELLS, "Giant"), "Giant_EV1")

    def test_a_csv_cell_is_read_as_a_list(self):
        self.assertEqual(evolved_row(self.SPELLS, "Archer"), "Archer_EV1")

    def test_a_card_listing_no_evolution_has_none(self):
        self.assertIsNone(evolved_row(self.SPELLS, "Goblins"))
        self.assertIsNone(evolved_row(self.SPELLS, "Zap"))
        self.assertIsNone(evolved_row(self.SPELLS, "Lost"))
        self.assertIsNone(evolved_row(self.SPELLS, "Nobody"))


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
        self.assertEqual(deploy_overlay(dict(zip(self.HEADER, ["Knight", "Knight", "", "", "", "", "", "", "", ""]))), {"summons": True})

    def test_a_second_row_summons_only_with_a_count(self):
        self.assertEqual(deploy_overlay(dict(zip(self.HEADER, ["X", "", "Spear", "3", "", "", "", "", "", ""]))), {"summons": True})
        self.assertEqual(deploy_overlay(dict(zip(self.HEADER, ["X", "", "Spear", "", "", "", "", "", "", ""]))), {})

    def test_only_what_is_set_is_kept(self):
        self.assertEqual(
            deploy_overlay(dict(zip(self.HEADER, ["Log", "", "", "", "0", "LogProjectile", "TRUE", "TRUE", "", ""]))),
            {"projectile": True, "spellAsDeploy": True, "enemySide": True},
        )
        self.assertEqual(
            deploy_overlay(dict(zip(self.HEADER, ["Rage", "RageBottle", "", "", "3000", "", "", "TRUE", "", ""]))),
            {"summons": True, "radius": True, "enemySide": True},
        )
        self.assertEqual(
            deploy_overlay(dict(zip(self.HEADER, ["RoyalRecruits", "RoyalRecruit", "", "", "", "", "", "", "", "TRUE"]))),
            {"summons": True, "fullLane": True},
        )

    def test_a_list_entry_summons(self):
        self.assertEqual(deploy_overlay({"Name": "Giant_EV1", "SummonCharacter": "", "SummonCharactersList": ["Giant_EV1"]}), {"summons": True})

    def test_toml_values_are_read_as_their_types(self):
        self.assertEqual(
            deploy_overlay({"Name": "Mirror_EV1", "SummonCharacter": "", "Radius": 0, "CanDeployOnEnemySide": True}),
            {"enemySide": True},
        )

    def test_a_table_without_a_column_reads_it_as_unset(self):
        self.assertEqual(deploy_overlay({"Name": "Heal", "OnlyOwnTroops": "TRUE"}), {"ownTroops": True})


class DragObjectAlphaTest(unittest.TestCase):
    HEADER = ["Name", "NumberValue", "BooleanValue"]

    def test_the_global_is_read(self):
        rows = [["MAX_MANA", "10", ""], ["SPELL_DRAG_OBJECT_ALPHA", "50", ""]]
        self.assertEqual(drag_object_alpha(self.HEADER, rows), 50)

    def test_a_table_without_it_is_refused(self):
        with self.assertRaises(Refused):
            drag_object_alpha(self.HEADER, [["MAX_MANA", "10", ""]])


class HoldsOverlayTest(unittest.TestCase):
    def test_a_row_with_both_no_deploy_sizes_holds_the_overlay(self):
        self.assertTrue(holds_overlay({"Name": "PrincessTower", "NoDeploySizeW": 11, "NoDeploySizeH": 21}))

    def test_a_row_without_one_of_them_does_not(self):
        self.assertFalse(holds_overlay({"Name": "X", "NoDeploySizeW": 11, "NoDeploySizeH": 0}))
        self.assertFalse(holds_overlay({"Name": "X", "NoDeploySizeH": 21}))
        self.assertFalse(holds_overlay({"Name": "Knight"}))


class HeroRowTest(unittest.TestCase):
    SPELLS = EvolvedRowTest.SPELLS

    def test_the_first_listed_row_of_the_hero_form(self):
        self.assertEqual(hero_row(self.SPELLS, "Knight"), "Knight_hero")
        self.assertEqual(hero_row(self.SPELLS, "Giant"), "Giant_hero")
        self.assertEqual(hero_row(self.SPELLS, "Goblins"), "Goblins_hero")

    def test_a_card_listing_no_hero_row_has_none(self):
        self.assertIsNone(hero_row(self.SPELLS, "Archer"))
        self.assertIsNone(hero_row(self.SPELLS, "Zap"))
        self.assertIsNone(hero_row(self.SPELLS, "Nobody"))


class SummonDelayTest(unittest.TestCase):
    def test_a_blank_or_missing_delay_is_zero(self):
        self.assertEqual(summon_delay({"SummonDeployDelay": ""}), 0)
        self.assertEqual(summon_delay({}), 0)
        self.assertEqual(summon_delay({"SummonDeployDelay": None}), 0)

    def test_a_delay_is_read_as_a_number(self):
        self.assertEqual(summon_delay({"SummonDeployDelay": "100"}), 100)
        self.assertEqual(summon_delay({"SummonDeployDelay": 200}), 200)

    def test_a_delay_that_is_not_a_number_refuses_the_bake(self):
        with self.assertRaises(Refused):
            summon_delay({"SummonDeployDelay": "soon"})


class CardFrameTest(unittest.TestCase):
    FORM = {
        "DefaultFrameExportName": "card_item_frame",
        "LegendaryFrameExportName": "card_item_frame_legendary",
        "ChampionFrameExportName": "card_item_frame_champion",
    }

    def test_the_frame_is_the_forms_by_rarity(self):
        # 16.402.20's FUN_00ed5058: the Champion test first, then the Legendary, else the default.
        self.assertEqual(card_frame(self.FORM, "Champion"), "card_item_frame_champion")
        self.assertEqual(card_frame(self.FORM, "Legendary"), "card_item_frame_legendary")
        for rarity in ("Common", "Rare", "Epic", "Experimental", ""):
            self.assertEqual(card_frame(self.FORM, rarity), "card_item_frame")

    def test_a_form_naming_no_frame_has_none(self):
        self.assertEqual(card_frame({}, "Legendary"), "")
        self.assertEqual(BASE_FORM, "BasicForm")

    def test_each_form_takes_its_card_forms_row(self):
        # A display draws its next play's form's frame: the base, evolved and hero rows' (FUN_00a0acc8).
        self.assertEqual(CARD_FORMS, {"frame": "BasicForm", "evolvedFrame": "EvoForm", "heroFrame": "HeroForm"})
        hero = {"DefaultFrameExportName": "card_item_frame_hero", "LegendaryFrameExportName": "card_item_frame_hero_legendary"}
        self.assertEqual(card_frame(hero, "Legendary"), "card_item_frame_hero_legendary")
        self.assertEqual(card_frame(hero, "Rare"), "card_item_frame_hero")

    def test_a_frame_is_taken_from_the_hud_file_first(self):
        self.assertEqual(FRAME_FILES, ("sc/ui.sc", "sc/ui_card_items.sc"))


class TopDiamondTest(unittest.TestCase):
    EVO = {
        "BattleTopDiamondExportName": "card_item_evolution_cycle",
        "BattleLegendaryTopDiamondExportName": "card_item_evolution_cycle_legendary",
    }

    def test_a_legendary_card_takes_the_legendary_diamond(self):
        self.assertEqual(top_diamond(self.EVO, "Legendary"), "card_item_evolution_cycle_legendary")

    def test_any_other_rarity_takes_the_default_champion_too(self):
        # FUN_00ed50c0 asks only the rarity row's Legendary test.
        for rarity in ("Common", "Rare", "Epic", "Champion", ""):
            self.assertEqual(top_diamond(self.EVO, rarity), "card_item_evolution_cycle")

    def test_a_form_naming_none_has_none(self):
        self.assertEqual(top_diamond({}, "Common"), "")


class BarRowsTest(unittest.TestCase):
    def test_the_king_towers_summoner_row_is_baked(self):
        self.assertIn("Summoner", BAR_ROWS)
        self.assertIn("Tower", BAR_ROWS)


if __name__ == "__main__":
    unittest.main()
