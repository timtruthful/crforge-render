#!/usr/bin/env python3
"""The HUD bake's font rule. Usage: python -I tools/bake/test_bake_hud.py (with requirements.txt installed)."""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from bake_hud import HudFile, unit_bar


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
        self.assertEqual(unit_bar({"HealthBarOffsetY": "-15"}), {"bar": "", "offsetY": -15})

    def test_a_row_with_a_bar_keeps_both(self):
        self.assertEqual(unit_bar({"HealthBar": "Small", "HealthBarOffsetY": "-10"}), {"bar": "Small", "offsetY": -10})

    def test_a_row_with_neither_is_left_out(self):
        self.assertIsNone(unit_bar({}))


if __name__ == "__main__":
    unittest.main()
