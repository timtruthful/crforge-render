#!/usr/bin/env python3
"""The effects bake's rules that need no package: python3 -I tools/bake/test_bake_effects.py."""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import bake_effects  # noqa: E402
from bake_effects import Bake  # noqa: E402


class FakeSc:
    def __init__(self, refused):
        self.refused = refused

    def add_export(self, export):
        return "a mask" if export in self.refused else None


class FakeRows:
    def __init__(self, effects):
        self.effects = effects


def bake(effects, emitters=None, refused=()):
    return Bake(FakeRows(effects), emitters or {}, lambda name: FakeSc(refused))


class BakeTest(unittest.TestCase):
    def test_a_sound_only_effect_is_not_taken(self):
        state = bake({"s": {"RenderableComponents": [{"Type": "SWF", "Sound": "x", "Layer": "Object"}]}})
        self.assertFalse(state.effect("s"))

    def test_a_clip_keeps_its_time_layer_and_scale(self):
        state = bake(
            {
                "e": {
                    "Scale": 50,
                    "Loop": True,
                    "RenderableComponents": [
                        {"Type": "SWF", "FileName": "sc/effects.sc", "ExportName": "a", "Time": 300, "RenderableScale": 70, "Layer": "Above"}
                    ],
                }
            }
        )
        self.assertTrue(state.effect("e"))
        self.assertEqual(state.effects["e"]["parts"], [{"sc": "fx_effects", "export": "a", "timeMs": 300, "layer": "Above", "scale": 70}])
        self.assertEqual(state.effects["e"]["scale"], 50)
        self.assertTrue(state.effects["e"]["loop"])

    def test_a_blank_layer_falls_back_to_ground(self):
        state = bake({"e": {"RenderableComponents": [{"Type": "SWF", "FileName": "sc/effects.sc", "ExportName": "a"}]}})
        state.effect("e")
        self.assertEqual(state.effects["e"]["parts"][0]["layer"], "Ground")

    def test_a_clip_that_cannot_be_drawn_is_a_gap_not_art(self):
        state = bake({"e": {"RenderableComponents": [{"Type": "SWF", "FileName": "sc/effects.sc", "ExportName": "a"}]}}, refused=("a",))
        self.assertFalse(state.effect("e"))
        self.assertEqual(state.gaps[0]["why"], "a mask")

    def test_filters_and_prefabs_are_counted(self):
        state = bake({"e": {"RenderableComponents": [{"Type": "Filter"}, {"Type": "Prefab"}]}})
        self.assertFalse(state.effect("e"))
        self.assertEqual(state.not_drawn, {"Filter": 1, "Prefab": 1})

    def test_an_emitter_takes_what_it_reads_and_counts_what_it_does_not(self):
        emitters = {"p": {"ParticleResource": ["sc/effects.sc"], "ParticleExportName": ["d1"], "ParticleCount": 12, "Inertia": 100, "Shadow": True, "NoBounce": True}}
        state = bake({"e": {"RenderableComponents": [{"Type": "ParticleEmitter", "ParticleEmitterName": "p"}]}}, emitters)
        self.assertTrue(state.effect("e"))
        self.assertEqual(state.emitters["p"], {"clips": [["fx_effects", "d1"]], "ParticleCount": 12, "Inertia": 100, "NoBounce": True})
        self.assertEqual(state.not_drawn, {"emitter Shadow": 1})

    def test_a_nested_effect_and_an_enemy_version_are_followed(self):
        clip = {"Type": "SWF", "FileName": "sc/effects.sc", "ExportName": "a"}
        state = bake(
            {
                "outer": {"EnemyVersion": "red", "RenderableComponents": [{"Type": "Effect", "Effect": "inner", "Layer": "Base"}]},
                "inner": {"RenderableComponents": [clip]},
                "red": {"RenderableComponents": [clip]},
            }
        )
        self.assertTrue(state.effect("outer"))
        self.assertEqual(state.effects["outer"]["enemy"], "red")
        self.assertIn("inner", state.effects)

    def test_a_lasting_single_particle_is_a_ruin(self):
        self.assertTrue(bake_effects.is_ruin({"ParticleMinLife": 800000, "ParticleCount": 1}))
        self.assertFalse(bake_effects.is_ruin({"ParticleMinLife": 800000, "ParticleCount": 5}))
        self.assertFalse(bake_effects.is_ruin({"ParticleMinLife": 900, "ParticleCount": 1}))


class ReachedRowsTest(unittest.TestCase):
    def test_every_tower_and_what_it_fires_is_reached(self):
        rows = bake_effects.Rows.__new__(bake_effects.Rows)
        rows.rows = {
            ("BUILDING", "KingTower"): {"Projectile": "KingProjectile", "OnStartingAction": "Cooking"},
            ("BUILDING", "Cannoneer"): {"Projectile": "CannoneerProjectile"},
            ("ACTION", "Cooking"): {"BuffProjectile": "Pancake"},
            ("PROJECTILE", "KingProjectile"): {},
            ("PROJECTILE", "CannoneerProjectile"): {},
            ("PROJECTILE", "Pancake"): {},
        }
        rows.by_name = {}
        for key in rows.rows:
            rows.by_name.setdefault(key[1], []).append(key)
        rows.effects, rows.spells = {}, {}
        rows.forms = lambda: []
        original = bake_effects.roster.tower_rows
        bake_effects.roster.tower_rows = lambda rows, apk: ["Cannoneer", "KingTower"]
        try:
            reached = bake_effects.reached_rows(rows, None)
        finally:
            bake_effects.roster.tower_rows = original
        self.assertEqual(reached, ["Cannoneer", "CannoneerProjectile", "KingProjectile", "KingTower", "Pancake"])


if __name__ == "__main__":
    unittest.main()
