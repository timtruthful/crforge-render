#!/usr/bin/env python3
"""The effects bake's rules that need no package: python3 -I tools/bake/test_bake_effects.py."""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import bake_effects  # noqa: E402
from bake_effects import Bake  # noqa: E402


IDENTITY = (1.0, 0.0, 0.0, 1.0, 0.0, 0.0)


def filter_sc():
    """An .sc whose export "f" is a 3-frame filter: its first child placed with a colour on frame 0, not
    placed on frame 1, placed with no colour on frame 2; and "nofps" with no rate."""
    return {
        "exports": {"f": 1, "nofps": 2},
        "clips": {
            1: {"children": [10, 11], "frames": [(2, None), (1, None), (1, None)], "offset": 0, "bank": 0, "fps": 30},
            2: {"children": [10], "frames": [(1, None)], "offset": 0, "bank": 0, "fps": 0},
        },
        # (child, matrix, colour) triples: frame 0 places 0 and 1, frame 1 only 1, frame 2 only 0.
        "elements": [0, 1, 0, 1, 0xFFFF, 0xFFFF, 1, 0xFFFF, 0xFFFF, 0, 0xFFFF, 0xFFFF],
        "banks": [([IDENTITY, (1.0, 0.0, 0.0, 1.0, 0.0, -3.2)], [(255, 255, 255, 253, 0, 53, 163)])],
    }


class FakeSc:
    def __init__(self, refused):
        self.refused = refused
        self.sc = filter_sc()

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

    def test_prefabs_are_counted_and_a_filter_without_its_clip_is_a_gap(self):
        state = bake({"e": {"RenderableComponents": [{"Type": "Filter"}, {"Type": "Prefab"}]}})
        self.assertFalse(state.effect("e"))
        self.assertEqual(state.not_drawn, {"Prefab": 1})
        state = bake({"e": {"RenderableComponents": [{"Type": "Filter", "FileName": "sc/effects.sc", "ExportName": "nofps"}]}})
        self.assertFalse(state.effect("e"))
        self.assertEqual(state.gaps[0]["why"], "no such filter clip")

    def test_a_filter_is_its_first_child_s_colour_and_matrix_a_frame_and_keeps_the_last_where_unplaced(self):
        frames = bake_effects.filter_frames(filter_sc(), 1)
        cold = [255, 255, 255, 253, 0, 53, 163, 1.0, 0.0, 0.0, 1.0, 0.0, -3.2]
        self.assertEqual(frames, [cold, cold, [255, 255, 255, 255, 0, 0, 0, 1.0, 0.0, 0.0, 1.0, 0.0, 0.0]])

    def test_a_filter_component_is_baked_with_its_frames(self):
        state = bake({"e": {"Loop": True, "RenderableComponents": [{"Type": "Filter", "FileName": "sc/effects.sc", "ExportName": "f", "Layer": "Base"}]}})
        self.assertTrue(state.effect("e"))
        self.assertEqual(state.effects["e"]["parts"], [{"filter": "effects:f", "timeMs": 0, "layer": "Base", "scale": 100}])
        self.assertEqual(state.filters["effects:f"]["fps"], 30)
        self.assertEqual(len(state.filters["effects:f"]["frames"]), 3)

    def test_a_clip_with_a_flash_width_keeps_it(self):
        state = bake({"e": {"RenderableComponents": [{"Type": "SWF", "FileName": "sc/effects.sc", "ExportName": "a", "FlashWidth": 80}]}})
        state.effect("e")
        self.assertEqual(state.effects["e"]["parts"][0]["flashWidth"], 80)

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
            ("BUILDING", "KingTower"): {"Projectile": "KingProjectile"},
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
        original = bake_effects.roster.tower_rows, bake_effects.roster.selection_actions
        bake_effects.roster.tower_rows = lambda rows, apk: ["Cannoneer", "KingTower"]
        # A selection's SummonerAction (client 17.456's Royal Chef cooking) is reached with its tower.
        bake_effects.roster.selection_actions = lambda rows, apk: {"Cooking": "KingTower"}
        try:
            reached = bake_effects.reached_rows(rows, None)
        finally:
            bake_effects.roster.tower_rows, bake_effects.roster.selection_actions = original
        self.assertEqual(reached, ["Cannoneer", "CannoneerProjectile", "Cooking", "KingProjectile", "KingTower", "Pancake"])


    def test_a_played_spell_row_keeps_its_effect_only_where_it_draws(self):
        rows = bake_effects.Rows.__new__(bake_effects.Rows)
        rows.effects = {
            "flash": {"RenderableComponents": [{"Type": "SWF", "FileName": "sc/effects.sc", "ExportName": "a"}]},
            "sound": {"RenderableComponents": [{"Type": "SWF", "Sound": "x"}]},
        }
        rows.spells = {"Zap": {"Effect": "flash"}, "Knight": {"Effect": "sound"}, "Zap_EV1": {"Effect": "flash"}, "Rage": {}}
        rows.forms = lambda: [
            {"card": "Zap", "form": "base", "row": "Zap"},
            {"card": "Zap", "form": "evo", "row": "Zap_EV1"},
            {"card": "Knight", "form": "base", "row": "Knight"},
            {"card": "Rage", "form": "base", "row": "Rage"},
        ]
        state = Bake(rows, {}, lambda name: FakeSc(()))
        self.assertEqual(
            bake_effects.spell_rows(rows, state),
            {"Zap": {"columns": {"Effect": "flash"}}, "Zap_EV1": {"columns": {"Effect": "flash"}}},
        )


class FakeRowTable:
    def __init__(self, rows):
        self.effects = {"boom": {"RenderableComponents": [{"Type": "SWF", "FileName": "sc/effects.sc", "ExportName": "a"}]}}
        self.by_name = {name: [key] for key, name in ((key, key[1]) for key in rows)}
        self.rows = rows

    def merged(self, key):
        return self.rows[key]


class RowTest(unittest.TestCase):
    def state(self, rows):
        table = FakeRowTable(rows)
        sc = filter_sc()
        for name in ("filter_damage_down", "filter_damage_left", "filter_damage_up", "filter_damage_right", "custom"):
            sc["exports"][name] = 1
        fake = FakeSc(())
        fake.sc = sc
        return table, Bake(table, {}, lambda name: fake)

    def test_a_17_456_buffs_damage_table_gives_its_hit_effect_and_numbers(self):
        rows = {
            ("BUFF", "Snare"): {"HitFrequency": 1000, "Damage": {"BaseDamage": 60, "TowerDamage": 14, "Effect": "boom"}},
            ("BUFF", "Poison"): {"HitFrequency": 1000, "HitEffect": "boom", "Damage": {"BaseDamage": 36, "Effect": "other"}},
        }
        table, state = self.state(rows)
        snare = bake_effects.row_value(table, state, "Snare")["BUFF"]
        self.assertEqual(snare["columns"], {"HitEffect": "boom"})
        self.assertEqual(snare["numbers"], {"HitFrequency": 1000, "BaseDamage": 60, "TowerDamage": 14})
        # A row's own HitEffect stays.
        self.assertEqual(bake_effects.row_value(table, state, "Poison")["BUFF"]["columns"], {"HitEffect": "boom"})

    def test_a_unit_keeps_its_kamikaze_hit_clips_clone_look_and_beam_stages(self):
        rows = {
            ("CHARACTER", "Inferno"): {
                "Kamikaze": True,
                "KamikazeEffect": "boom",
                "TargettedDamageEffect1": "boom",
                "DamageExportName": "filter_damage",
                "CustomCloneFilter": "custom",
                "LoadTime": 1200,
                "VariableDamageTime1": 2000,
                "VariableDamageTime2": 2000,
            }
        }
        table, state = self.state(rows)
        value = bake_effects.row_value(table, state, "Inferno")["CHARACTER"]
        self.assertTrue(value["kamikaze"])
        self.assertEqual(value["hitFilter"], "filter_damage")
        self.assertEqual(value["cloneFilter"], "custom")
        self.assertEqual(value["columns"], {"KamikazeEffect": "boom", "TargettedDamageEffect1": "boom"})
        self.assertEqual(value["numbers"], {"LoadTime": 1200, "VariableDamageTime1": 2000, "VariableDamageTime2": 2000})
        self.assertIn("effects:filter_damage_right", state.filters)

    def test_a_unit_keeps_its_landing_and_its_limit_effect_only_with_destroy_at_limit(self):
        rows = {
            ("CHARACTER", "Egg"): {"DestroyAtLimit": True, "DestroyAtLimitEffect": "boom", "LandingEffect": "boom"},
            ("CHARACTER", "Other"): {"DestroyAtLimitEffect": "boom"},
        }
        table, state = self.state(rows)
        value = bake_effects.row_value(table, state, "Egg")["CHARACTER"]
        self.assertEqual(value["columns"], {"LandingEffect": "boom", "DestroyAtLimitEffect": "boom"})
        self.assertIsNone(bake_effects.row_value(table, state, "Other"))

    def test_a_unit_keeps_its_dash_start_dash_and_charge_effects(self):
        rows = {("CHARACTER", "Knight"): {"DashStartEffect": "boom", "ChargeEffect": "boom", "DashEffect": "boom"}}
        table, state = self.state(rows)
        value = bake_effects.row_value(table, state, "Knight")["CHARACTER"]
        # DashEffect is held while the unit dashes (docs/findings/dash-leap.md).
        self.assertEqual(value["columns"], {"DashStartEffect": "boom", "ChargeEffect": "boom", "DashEffect": "boom"})

    def test_a_buff_keeps_its_hit_clock_damage_and_remove_scale(self):
        rows = {
            ("BUFF", "Snare"): {
                "HitEffect": "boom",
                "RemoveEffect": "boom",
                "RemoveEffectScale": 70,
                "HitFrequency": 1000,
                "DamagePerSecond": 60,
                "CrownTowerDamagePerHit": 14,
                "HitTickFromSource": True,
            }
        }
        table, state = self.state(rows)
        value = bake_effects.row_value(table, state, "Snare")["BUFF"]
        self.assertEqual(value["columns"], {"HitEffect": "boom", "RemoveEffect": "boom"})
        self.assertEqual(
            value["numbers"],
            {
                "RemoveEffectScale": 70,
                "HitFrequency": 1000,
                "DamagePerSecond": 60,
                "CrownTowerDamagePerHit": 14,
                "HitTickFromSource": 1,
            },
        )

    def test_a_unit_keeps_its_deploy_clip_and_whether_its_chain_ends_in_an_animator(self):
        rows = {
            ("CHARACTER", "Knight"): {"DeployBaseAnimExportName": "custom"},
            ("CHARACTER", "Giant3d"): {"DeployBaseAnimExportName": "custom", "UseAnimator": True},
            ("CHARACTER", "Rider"): {"DeployBaseAnimExportName": "custom", "AttachedCharacter": "Giant3d"},
            ("BUILDING", "Hut"): {"DeployBaseAnimExportName": "missing"},
        }
        table, state = self.state(rows)
        self.assertEqual(bake_effects.row_value(table, state, "Knight"), {"CHARACTER": {"deployFilter": "custom"}})
        animator = {"CHARACTER": {"deployFilter": "custom", "useAnimator": True}}
        self.assertEqual(bake_effects.row_value(table, state, "Giant3d"), animator)
        self.assertEqual(bake_effects.row_value(table, state, "Rider"), animator)
        self.assertIsNone(bake_effects.row_value(table, state, "Hut"))
        self.assertIn({"where": "Hut", "filter": "missing", "file": "sc/effects.sc", "why": "no such filter clip"}, state.gaps)

    def test_a_row_keeps_the_clips_its_makers_name_and_its_animator_without_a_drop_clip(self):
        rows = {
            ("CHARACTER", "Ram"): {
                "DeployBaseAnimExportName": "custom",
                "SpawnDeployBaseAnim": "custom",
                "DeathSpawnDeployBaseAnim": "missing",
            },
            ("CHARACTER", "Rider"): {"UseAnimator": True},
            ("AEO", "Yard"): {"SpawnDeployBaseAnim": "custom"},
        }
        table, state = self.state(rows)
        self.assertEqual(
            bake_effects.row_value(table, state, "Ram"),
            {"CHARACTER": {"deployFilter": "custom", "spawnDeployFilter": "custom"}},
        )
        self.assertEqual(bake_effects.row_value(table, state, "Rider"), {"CHARACTER": {"useAnimator": True}})
        self.assertEqual(bake_effects.row_value(table, state, "Yard"), {"AEO": {"spawnDeployFilter": "custom"}})
        self.assertIn({"where": "Ram", "filter": "missing", "file": "sc/effects.sc", "why": "no such filter clip"}, state.gaps)

    def test_a_row_keeps_what_its_makers_mark_and_its_made_timer_read(self):
        rows = {
            ("BUILDING", "Bomb"): {"DeployTime": 3000},
            ("BUILDING", "Present"): {"DeployTime": 1000, "BoostItems": ["Boost"]},
            ("BUILDING", "Late"): {"DeployTime": 500, "DeployTimerDelay": 100},
            ("CHARACTER", "Giant"): {"DeployTime": 1000, "Hitpoints": 3000, "DeathSpawnDeployTime": 700},
            ("CHARACTER", "Miner"): {"DeployTime": 1000, "SpawnPathfindSpeed": 650},
            ("CHARACTER", "Egg"): {"Hitpoints": 100, "SpawnCharacterWithDeploy": True},
            ("CHARACTER", "Long"): {"DeployTime": 10000},
        }
        table, state = self.state(rows)
        self.assertEqual(
            bake_effects.row_value(table, state, "Bomb"), {"BUILDING": {"deployTime": 3000, "madeTimer": True}}
        )
        self.assertEqual(bake_effects.row_value(table, state, "Present"), {"BUILDING": {"deployTime": 1000}})
        self.assertEqual(bake_effects.row_value(table, state, "Late"), {"BUILDING": {"deployTime": 500}})
        self.assertEqual(state.not_drawn, {"a made unit's deploy timer with a DeployTimerDelay": 1})
        self.assertEqual(
            bake_effects.row_value(table, state, "Giant"),
            {"CHARACTER": {"deployTime": 1000, "deathSpawnDeployTime": 700}},
        )
        self.assertEqual(
            bake_effects.row_value(table, state, "Miner"), {"CHARACTER": {"deployTime": 1000, "tunnels": True}}
        )
        self.assertEqual(bake_effects.row_value(table, state, "Egg"), {"CHARACTER": {"spawnWithDeploy": True}})
        self.assertEqual(bake_effects.row_value(table, state, "Long"), {"CHARACTER": {"deployTime": 10000}})

    def test_the_makers_table_keeps_action_spawns_and_buffs_that_mark_their_death_spawn(self):
        rows = FakeRowTable(
            {
                ("ACTION", "Zap"): {"ClassType": "ActionSpawn", "UseDeploy": True, "Count": 3, "DeployTime": 400},
                ("ACTION", "Plain"): {"ClassType": "ActionSpawn"},
                ("ACTION", "Yard"): {"ClassType": "ActionSpawnToLocation", "UseDeploy": True},
                ("BUFF", "Curse"): {"DeathSpawnDeployDelay": True, "DeathSpawnCount": 5},
                ("BUFF", "Rage"): {"DeathSpawnCount": 2},
            }
        )
        self.assertEqual(
            bake_effects.maker_rows(rows),
            {
                "actionSpawns": {"Plain": {}, "Zap": {"useDeploy": True, "count": 3, "deployTime": 400}},
                "deathSpawnDeployBuffs": {"Curse": {"deathSpawnCount": 5}},
            },
        )

    def test_a_dashing_unit_keeps_its_dash_filter_and_wind_up_length(self):
        rows = {
            ("CHARACTER", "Leaper"): {"DashFilter": "custom", "DashCooldown": 900},
            ("CHARACTER", "Lost"): {"DashFilter": "missing", "DashCooldown": 900},
        }
        table, state = self.state(rows)
        self.assertEqual(
            bake_effects.row_value(table, state, "Leaper"),
            {"CHARACTER": {"dashFilter": "custom", "dashCooldownMs": 900}},
        )
        self.assertIsNone(bake_effects.row_value(table, state, "Lost"))

    def test_a_buff_with_only_a_filter_is_kept(self):
        table, state = self.state({("BUFF", "Freeze"): {"FilterFile": "sc/effects.sc", "FilterExportName": "f"}})
        self.assertEqual(bake_effects.row_value(table, state, "Freeze"), {"BUFF": {"filter": "effects:f"}})

    def test_a_buff_scales_its_carrier_unless_it_scales_through_a_filter(self):
        table = FakeRowTable(
            {
                ("BUFF", "Pulse"): {"Scale": 80, "EnableStacking": True},
                ("BUFF", "Growth"): {"Scale": 130, "FilterFile": "sc/effects.sc", "FilterExportName": "filter_growth"},
                ("BUFF", "HalfFilter"): {"Scale": 110, "FilterFile": "sc/effects.sc"},
                ("BUFF", "Plain"): {"SpeedMultiplier": 50},
                ("CHARACTER", "Giant"): {"Scale": 120},
            }
        )
        self.assertEqual(bake_effects.buff_scales(table), {"HalfFilter": 110, "Pulse": 80})

    def test_a_buff_grows_its_carrier_through_a_baked_filter_that_has_a_child_on_every_frame(self):
        rows = {
            ("BUFF", "Growth"): {"Scale": 130, "FilterFile": "sc/effects.sc", "FilterExportName": "f"},
            ("BUFF", "Gapped"): {"Scale": 110, "FilterFile": "sc/effects.sc", "FilterExportName": "gapped"},
            ("BUFF", "Unreached"): {"Scale": 120, "FilterFile": "sc/effects.sc", "FilterExportName": "other"},
            ("BUFF", "Tint"): {"FilterFile": "sc/effects.sc", "FilterExportName": "f"},
            ("BUFF", "Pulse"): {"Scale": 80},
        }
        table, state = RowTest().state(rows)
        state.load_sc("sc/effects.sc").sc["exports"]["gapped"] = 3
        state.load_sc("sc/effects.sc").sc["clips"][3] = {
            "children": [10], "frames": [(1, None), (0, None)], "offset": 0, "bank": 0, "fps": 30
        }
        for name in ("Growth", "Gapped", "Tint"):
            bake_effects.row_value(table, state, name)
        self.assertEqual(bake_effects.filter_scales(table, state), {"Growth": 130})
        self.assertIn(
            {"where": "Gapped", "filter": "gapped", "file": "sc/effects.sc", "why": "a frame with no child: the growth's gate"},
            state.gaps,
        )

    def test_a_row_without_an_animator_draws_its_body_in_its_body_node(self):
        table = FakeRowTable(
            {
                ("CHARACTER", "Prince"): {"UseAnimator": True},
                ("CHARACTER", "Rider"): {"AttachedCharacter": "Prince"},
                ("BUILDING", "Cannon"): {},
                ("BUFF", "Rage"): {},
            }
        )
        self.assertEqual(bake_effects.body_node_rows(table, ["Cannon", "Prince", "Rage", "Rider"]), ["Cannon"])


if __name__ == "__main__":
    unittest.main()
