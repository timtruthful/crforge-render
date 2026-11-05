#!/usr/bin/env python3
"""The bake's row rules. Usage: python -I tools/bake/test_bake_roster.py (with requirements.txt installed)."""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import bake_roster
from bake_roster import Refused, Rows, number


def rows_of(table):
    rows = Rows.__new__(Rows)
    rows.rows = table
    rows.by_name = {}
    return rows


class Operators(unittest.TestCase):
    def merged(self, column_value, inherited=None):
        base = {} if inherited is None else {"Scale": inherited}
        return rows_of(
            {
                ("CHARACTER", "Base"): base,
                ("CHARACTER", "Form"): {"Base": "CHARACTER.Base", "Scale": column_value},
            }
        ).merged(("CHARACTER", "Form"))["Scale"]

    def test_each_operator_resolves_against_the_inherited_value(self):
        self.assertEqual(self.merged(["=", 40], 100), 40)
        self.assertEqual(self.merged(["+", 40], 100), 140)
        self.assertEqual(self.merged(["-", 140], 100), -40)
        self.assertEqual(self.merged(["*", 3], 100), 300)
        self.assertEqual(self.merged(["/", 7], -100), -14)
        self.assertEqual(self.merged(["/", 0], 100), 0)
        self.assertEqual(self.merged(["%", 50], 100), 50)

    def test_a_missing_inherited_value_is_zero(self):
        self.assertEqual(self.merged(["+", 40]), 40)

    def test_an_inherited_operator_resolves_once_down_the_chain(self):
        rows = rows_of(
            {
                ("CHARACTER", "A"): {"Scale": 100},
                ("CHARACTER", "B"): {"Base": "CHARACTER.A", "Scale": ["+", 10]},
                ("CHARACTER", "C"): {"Base": "CHARACTER.B"},
                ("CHARACTER", "D"): {"Base": "CHARACTER.C", "Scale": ["*", 2]},
            }
        )
        self.assertEqual(rows.merged(("CHARACTER", "C"))["Scale"], 110)
        self.assertEqual(rows.merged(("CHARACTER", "D"))["Scale"], 220)

    def test_a_plain_two_element_list_is_kept(self):
        self.assertEqual(self.merged(["Fire", "Ice"]), ["Fire", "Ice"])

    def test_an_operand_that_is_no_number_is_refused(self):
        with self.assertRaises(Refused):
            self.merged(["=", "Fire"])


class Numbers(unittest.TestCase):
    def test_a_present_non_number_is_refused_not_defaulted(self):
        with self.assertRaises(Refused):
            number({"Scale": ["=", 40]}, "Scale", 100)
        with self.assertRaises(Refused):
            number({"Scale": "big"}, "Scale", 100)

    def test_an_absent_column_is_the_default(self):
        self.assertEqual(number({}, "Scale", 100), 100)


class Location(unittest.TestCase):
    TEXT = """"FileName",,,
,"SC","ExportName",
,"string","string",
,"sc/level_a.sc","a_bgr",
"Objects",,,
,"rock",,
,,"x","y"
,,"int","int"
,,500,-1000
,,-4000,
,"tree",,
,,"x","y"
,,"int","int"
,,,700
"Background",,,
"""

    def test_a_location_is_its_ground_and_its_objects_in_order(self):
        ground, objects = bake_roster.read_location(self.TEXT)
        self.assertEqual(ground, ("sc/level_a.sc", "a_bgr"))
        self.assertEqual(objects, [("rock", 500, -1000), ("rock", -4000, 0), ("tree", 0, 700)])

    def test_a_location_with_no_ground_is_refused(self):
        with self.assertRaises(Refused):
            bake_roster.read_location('"Objects",,,\n')


class Decos(unittest.TestCase):
    class Package:
        """As much of a package as arena_art reads: one location with one rock on it."""

        def __init__(self, layer):
            self.layer = layer

        def csv_rows(self, apk, name):
            return {
                "assets/csv_logic/arenas.csv": [{"Name": bake_roster.ARENA_ROW, "PvpLocation": "L"}],
                "assets/csv_logic/locations.csv": [{"Name": "L", "FileName": "locations/l.csv"}],
                "assets/csv_logic/decos.csv": [
                    {"Name": "rock", "FileName": "sc/d.sc", "ExportName": "rock_e", "Layer": self.layer}
                ],
            }[name]

        def read(self, apk, name):
            return Location.TEXT.split(',"tree"')[0].encode()

    class Sc:
        def add_export(self, export):
            return None

    def art(self, layer):
        return bake_roster.arena_art(self.Package(layer), None, lambda name: self.Sc(), [])

    def test_a_deco_on_any_layer_but_object_is_refused(self):
        for layer in ("Base", "Ground", "Above"):
            with self.assertRaises(Refused):
                self.art(layer)

    def test_an_object_deco_is_placed_by_depth_alone(self):
        self.assertEqual(
            self.art("Object")["decos"],
            [
                {"name": "rock", "sc": "d", "export": "rock_e", "x": 500, "y": -1000},
                {"name": "rock", "sc": "d", "export": "rock_e", "x": -4000, "y": 0},
            ],
        )


if __name__ == "__main__":
    unittest.main()
