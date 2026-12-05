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



class FakeSc:
    """An .sc file holding only the named exports, each of which can be shown."""

    def __init__(self, *exports):
        self.sc = {"exports": {name: i for i, name in enumerate(exports)}}

    def add_export(self, export):
        return None if export in self.sc["exports"] else "no such export"


class Projectiles(unittest.TestCase):
    def art(self, row, *exports):
        gaps = []
        entry = bake_roster.row_art(None, "P", "PROJECTILE", row, lambda name: FakeSc(*exports), gaps)
        return entry, gaps

    def test_each_side_takes_its_shadow_and_red_falls_back_to_the_rows(self):
        row = {"FileName": "sc/effects.sc", "ExportName": "p", "ShadowExportName": "s"}
        entry, _ = self.art(row, "p", "s")
        self.assertEqual((entry["blueShadow"], entry["redShadow"]), ("s", "s"))
        row["RedShadowExportName"] = "t"
        entry, _ = self.art(row, "p", "s", "t")
        self.assertEqual((entry["blueShadow"], entry["redShadow"]), ("s", "t"))

    def test_a_shadow_that_cannot_be_shown_is_a_gap_not_a_part(self):
        row = {"FileName": "sc/effects.sc", "ExportName": "p", "ShadowExportName": "gone"}
        entry, gaps = self.art(row, "p")
        self.assertNotIn("blueShadow", entry)
        self.assertEqual(gaps[0]["clip"], "gone")

    def test_a_flying_body_is_the_sims_test(self):
        base = {"FileName": "sc/effects.sc", "ExportName": "p", "ProjectileRadius": 1000}
        cases = [
            ({"ProjectileRange": 7000}, True),
            ({"ProjectileRange": 7000, "Homing": True}, False),
            ({"CheckCollisions": True, "Homing": True}, True),
            ({"Scatter": "Circle", "Homing": True}, True),
            ({"Scatter": "Line", "Homing": True}, False),
        ]
        for extra, flying in cases:
            entry, _ = self.art(dict(base, **extra), "p")
            self.assertEqual(entry["flyingBody"], flying, extra)
        entry, _ = self.art({"FileName": "sc/effects.sc", "ExportName": "p", "ProjectileRange": 7000}, "p")
        self.assertFalse(entry["flyingBody"])

    def test_speed_and_shadow_rotation_are_carried(self):
        row = {"FileName": "sc/effects.sc", "ExportName": "p", "Speed": 600, "ShadowDisableRotate": True}
        entry, _ = self.art(row, "p")
        self.assertEqual((entry["speed"], entry["shadowDisableRotate"]), (600, True))


class CharacterShadows(unittest.TestCase):
    """A body's silhouette (docs/findings/character-shadow.md). The bake alone keeps one shadow a
    body: the runtime draws whatever silhouette the roster carries."""

    COLUMNS = {"ShadowScaleX": 80, "ShadowScaleY": -60, "ShadowSkew": 35, "ShadowX": -5, "ShadowY": 20}

    def test_the_five_columns_are_carried_unscaled(self):
        gaps = []
        self.assertEqual(
            bake_roster.character_shadow(dict(self.COLUMNS), "K", gaps),
            {"scaleX": 80, "scaleY": -60, "skew": 35, "x": -5, "y": 20},
        )
        self.assertEqual(gaps, [])

    def test_a_row_with_no_width_draws_none_and_is_no_gap(self):
        gaps = []
        self.assertIsNone(bake_roster.character_shadow({}, "K", gaps))
        self.assertIsNone(bake_roster.character_shadow({"ShadowScaleX": 0, "ShadowScaleY": 60}, "K", gaps))
        self.assertEqual(gaps, [])

    def test_a_row_with_shadow_art_of_its_own_takes_no_silhouette_and_is_a_gap(self):
        for column in ("ShadowCustomLow", "BlueShadowExportName", "RedShadowExportName"):
            gaps = []
            row = dict(self.COLUMNS, **{column: "own_shadow"})
            self.assertIsNone(bake_roster.character_shadow(row, "B", gaps), column)
            self.assertEqual(gaps, [{"row": "B", "why": "shadow art of its own, in %s" % column}])

    def test_a_present_non_number_is_refused(self):
        with self.assertRaises(Refused):
            bake_roster.character_shadow(dict(self.COLUMNS, ShadowSkew="lean"), "K", [])


class IngamePathfindVisible(unittest.TestCase):
    """The column by which the client shows the run in INGAME_PATHFIND (docs/findings/state-clips.md)."""

    def art(self, columns):
        row = dict({"FileName": "sc/chr_guard.sc", "BlueExportName": "guard"}, **columns)
        return bake_roster.row_art(None, "G", "CHARACTER", row, lambda name: FakeSc("guard"), [])

    def test_a_row_that_sets_it_carries_it(self):
        self.assertIs(self.art({"IngamePathfindVisible": True})["ingamePathfindVisible"], True)

    def test_a_row_without_it_carries_nothing(self):
        self.assertNotIn("ingamePathfindVisible", self.art({}))
        self.assertNotIn("ingamePathfindVisible", self.art({"IngamePathfindVisible": False}))


class CharacterDash(unittest.TestCase):
    """The columns a dash's clips are timed by (docs/findings/dash-leap.md)."""

    def test_a_dashing_row_carries_its_times_and_jump_height(self):
        row = {"DashCooldown": 900, "DashConstantTime": 800, "DashLandingTime": 300, "JumpHeight": 3000}
        self.assertEqual(
            bake_roster.character_dash(row),
            {"cooldownMs": 900, "constantTimeMs": 800, "landingTimeMs": 300, "jumpHeight": 3000},
        )
        self.assertEqual(bake_roster.character_dash({"DashCooldown": 800}), {"cooldownMs": 800})

    def test_a_row_that_does_not_dash_carries_nothing(self):
        self.assertIsNone(bake_roster.character_dash({"HitSpeed": 900}))


class CharacterHiding(unittest.TestCase):
    """The columns of a row that hides while it does not attack (docs/findings/hiding-buildings.md)."""

    def test_a_hiding_row_carries_its_two_times(self):
        row = {"HidesWhenNotAttacking": True, "HideTimeMs": 800, "UpTimeMs": 700}
        self.assertEqual(bake_roster.character_hiding(row), {"hideTimeMs": 800, "upTimeMs": 700})

    def test_a_row_that_does_not_hide_carries_nothing(self):
        self.assertIsNone(bake_roster.character_hiding({"HideTimeMs": 800, "UpTimeMs": 800}))
        self.assertIsNone(bake_roster.character_hiding({"HidesWhenNotAttacking": False}))

    def test_a_present_non_number_is_refused(self):
        with self.assertRaises(Refused):
            bake_roster.character_hiding({"HidesWhenNotAttacking": True, "HideTimeMs": "soon"})


class CharacterAttack(unittest.TestCase):
    """The columns that pick a row's attack clip (docs/findings/attack-clips.md)."""

    def attack(self, row, name="Row"):
        gaps = []
        return bake_roster.character_attack(row, name, gaps), gaps

    def test_an_order_column_keeps_its_mode_and_none_named_is_static_loop(self):
        self.assertEqual(
            self.attack({"AttackSequence": [0, 1], "AttackSequenceMode": "None"})[0],
            {"sequence": [0, 1], "sequenceMode": 0},
        )
        # The Monk names no mode: the loader takes 1, StaticLoop.
        self.assertEqual(
            self.attack({"AttackSequence": [0, 1, 2]})[0], {"sequence": [0, 1, 2], "sequenceMode": 1}
        )

    def test_variable_damage_times_make_a_hittime_order(self):
        # The Mighty Miner: two times, three steps, and its entries' visual hit speed.
        row = {"VariableDamageTime1": 2000, "VariableDamageTime2": 2000, "VisualHitSpeed": 450, "VisualHitSpeed2": 300}
        self.assertEqual(
            self.attack(row)[0], {"sequence": [0, 1, 2], "sequenceMode": 3, "visualHitSpeedMs": 450}
        )
        self.assertEqual(self.attack({"VariableDamageTime1": 2000})[0], {"sequence": [0, 1], "sequenceMode": 3})

    def test_a_list_without_an_order_is_one_step(self):
        self.assertIsNone(self.attack({"AttackSequenceList": [{"Damage": 1}, {"Damage": 2}], "VariableDamageTime1": 9})[0])

    def test_one_step_or_none_carries_nothing(self):
        self.assertIsNone(self.attack({"HitSpeed": 900})[0])
        self.assertIsNone(self.attack({"AttackSequence": [0], "AttackSequenceMode": "None"})[0])

    def test_a_list_entrys_visual_hit_speed_is_the_first_steps(self):
        row = {"AttackSequence": [1, 0], "AttackSequenceList": [{"VisualHitSpeed": 300}, {}]}
        self.assertEqual(self.attack(row)[0], {"sequence": [1, 0], "sequenceMode": 1})
        row["AttackSequence"] = [0, 1]
        self.assertEqual(self.attack(row)[0]["visualHitSpeedMs"], 300)

    def test_attack_state_count_and_reset_are_carried(self):
        self.assertEqual(
            self.attack({"AttackStateCount": 2, "AttackFinishTime": 500})[0], {"stateCount": 2, "finishTimeMs": 500}
        )
        self.assertIsNone(self.attack({"AttackStateCount": 1, "AttackFinishTime": 500})[0])
        self.assertEqual(
            self.attack({"AttackSequence": [0, 1, 2], "AttackSequenceMode": "None", "ResetHitTimerWhenNoTarget": True})[0],
            {"sequence": [0, 1, 2], "sequenceMode": 0, "resetHitTimerWhenNoTarget": True},
        )

    def test_a_step_without_frame_matching_is_a_gap_not_a_sequence(self):
        row = {"AttackSequence": [0, 1], "AttackSequenceList": [{}, {"DisableAttackAnimationFrameMatching": True}]}
        attack, gaps = self.attack(row, "Hero")
        self.assertIsNone(attack)
        self.assertEqual(gaps, [{"row": "Hero", "why": "an attack sequence step disables attack animation frame matching"}])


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


class TowerRows(unittest.TestCase):
    """Which towers the bake draws: those an in-use tower selection's spawn group places."""

    CARDS = b"""
[King_PrincessTowers]
SpawnGroup = "King_PrincessTowers"
NotInUse = false

[King_ChefTowers]
SpawnGroup = "King_ChefTowers"

[GoblinQueen_SpawnAbility]
SpawnGroup = "GoblinQueen_SpawnAbility"
NotInUse = true
"""

    class Package:
        def __init__(self, cards):
            self.cards = cards

        def read(self, apk, name):
            assert name == bake_roster.SUPPORT_CARDS
            return self.cards

    def rows(self, groups, buildings=("KingTower", "PrincessTower", "ChefTowerKing", "ChefTower")):
        table = {("ABILITY", name): {"Objects": [{"Data": data} for data in placed]} for name, placed in groups.items()}
        table.update({("BUILDING", name): {} for name in buildings})
        package = self.Package(self.CARDS)
        package.rows = table
        return package

    def test_each_in_use_selection_places_its_towers_once(self):
        rows = self.rows(
            {
                "King_PrincessTowers": ("KingTower", "PrincessTower", "PrincessTower"),
                "King_ChefTowers": ("ChefTowerKing", "ChefTower", "ChefTower"),
                "GoblinQueen_SpawnAbility": ("GoblinQueenSecondaryTower",),
            }
        )
        self.assertEqual(
            bake_roster.tower_rows(rows, None), ["ChefTower", "ChefTowerKing", "KingTower", "PrincessTower"]
        )

    def test_a_selection_whose_group_is_missing_is_refused(self):
        with self.assertRaises(Refused):
            bake_roster.tower_rows(self.rows({"King_PrincessTowers": ("KingTower",)}), None)

    def test_a_selection_placing_no_building_is_refused(self):
        rows = self.rows(
            {"King_PrincessTowers": ("KingTower",), "King_ChefTowers": ("ChefTower",)}, buildings=("KingTower",)
        )
        with self.assertRaises(Refused):
            bake_roster.tower_rows(rows, None)


class TowerProjectiles(unittest.TestCase):
    def test_what_a_tower_or_its_actions_fire_is_reached_by_that_tower(self):
        table = {
            ("BUILDING", "ChefTowerKing"): {"Projectile": "KingProjectile", "OnStartingAction": "Cooking"},
            ("BUILDING", "KingTower"): {"Projectile": "KingProjectile"},
            ("BUILDING", "ChefTower"): {"Projectile": "Spatula", "AttachedCharacter": "Chef"},
            ("CHARACTER", "Chef"): {"Projectile": "Spatula"},
            ("ACTION", "Cooking"): {"BuffProjectile": "Pancake"},
            ("PROJECTILE", "KingProjectile"): {},
            ("PROJECTILE", "Spatula"): {},
            ("PROJECTILE", "Pancake"): {},
        }
        rows = rows_of(table)
        for key in table:
            rows.by_name.setdefault(key[1], []).append(key)
        rows.effects, rows.spells = {}, {}
        fired = bake_roster.tower_projectiles(rows, ["ChefTower", "ChefTowerKing", "KingTower"])
        self.assertEqual(
            fired,
            {
                "KingProjectile": {"ChefTowerKing", "KingTower"},
                "Pancake": {"ChefTowerKing"},
                "Spatula": {"ChefTower"},
            },
        )


    def test_a_selections_summoner_action_fires_for_its_stat_character(self):
        # Client 17.456: the Royal Chef's cooking is its selection's SummonerAction, not a king row's.
        table = {
            ("BUILDING", "KingTower"): {"Projectile": "KingProjectile"},
            ("BUILDING", "ChefTower"): {"Projectile": "Spatula"},
            ("ACTION", "Cooking"): {"BuffProjectile": "Pancake"},
            ("PROJECTILE", "KingProjectile"): {},
            ("PROJECTILE", "Spatula"): {},
            ("PROJECTILE", "Pancake"): {},
        }
        rows = rows_of(table)
        for key in table:
            rows.by_name.setdefault(key[1], []).append(key)
        rows.effects, rows.spells = {}, {}
        cards = b"[King_ChefTowers]\nSpawnGroup='King_ChefTowers'\nSummonerAction='Cooking'\nStatCharacter='ChefTower'\n"
        rows.read = lambda apk, name: cards
        actions = bake_roster.selection_actions(rows, None)
        self.assertEqual(actions, {"Cooking": "ChefTower"})
        fired = bake_roster.tower_projectiles(rows, ["ChefTower", "KingTower"], actions)
        self.assertEqual(fired, {"KingProjectile": {"KingTower"}, "Pancake": {"ChefTower"}, "Spatula": {"ChefTower"}})
        rows.read = lambda apk, name: b"[X]\nSummonerAction='Cooking'\nStatCharacter='Nobody'\n"
        with self.assertRaises(Refused):
            bake_roster.selection_actions(rows, None)


class TowerTroop(unittest.TestCase):
    """A tower's troop carries the part its own row draws over it, as a unit's top."""

    class Sc:
        def __init__(self):
            self.sc = {"exports": {}}
            self.added = []

        def add_export(self, export):
            self.added.append(export)
            return None

    class Package:
        def read(self, apk, name):
            return b"{}"

    def art(self, troop_columns):
        rows = rows_of(
            {
                ("BUILDING", "Cannoneer"): {
                    "FileName": "sc/building_tower.sc",
                    "BlueExportName": "base_blue",
                    "RedExportName": "base_red",
                    "AttachedCharacter": "TowerCannoneer",
                    "AttachedCharacterHeight": 2200,
                    "DeathEffect": "TowerExplode",
                },
                ("CHARACTER", "TowerCannoneer"): dict(
                    {"FileName": "sc/chr_cannoneer_troop.sc", "BlueExportName": "top_blue", "RedExportName": "top"},
                    **troop_columns,
                ),
            }
        )
        rows.effects = {"TowerExplode": {}}
        rows.read = self.Package().read
        files = {}
        load_sc = lambda name: files.setdefault(name, self.Sc())
        towers = bake_roster.tower_art(rows, None, load_sc, [], ["Cannoneer"])
        return towers["Cannoneer"]["troop"], files["sc/chr_cannoneer_troop.sc"]

    def test_the_troops_top_columns_are_carried_and_baked(self):
        troop, sc_file = self.art({"BlueTopExportName": "Cannoneer_Bottom", "RedTopExportName": "Cannoneer_Bottom"})
        self.assertEqual((troop["blueTop"], troop["redTop"]), ("Cannoneer_Bottom", "Cannoneer_Bottom"))
        self.assertIn("Cannoneer_Bottom", sc_file.added)

    def test_a_troop_with_no_top_carries_none(self):
        troop, _ = self.art({})
        self.assertNotIn("blueTop", troop)
        self.assertNotIn("redTop", troop)


class TowerTurret(unittest.TestCase):
    """A tower whose row turns its turret child carries how far a shot pushes it, and what it fires."""

    class Sc:
        def add_export(self, export):
            return None

    def art(self, columns):
        rows = rows_of(
            {
                ("BUILDING", "KingTower"): dict(
                    {
                        "FileName": "sc/building_tower.sc",
                        "BlueExportName": "KingTower_blue",
                        "RedExportName": "KingTower_red",
                        "DeathEffect": "TowerExplode",
                    },
                    **columns,
                ),
            }
        )
        rows.effects = {"TowerExplode": {}}
        rows.read = TowerTroop.Package().read
        return bake_roster.tower_art(rows, None, lambda name: self.Sc(), [], ["KingTower"])["KingTower"]

    def test_a_row_turning_on_its_timeline_carries_its_turret_movement_and_projectile(self):
        tower = self.art({"HasRotationOnTimeline": True, "TurretMovement": 5, "Projectile": "KingProjectile"})
        self.assertEqual((tower["turretMovement"], tower["projectile"]), (5, "KingProjectile"))

    def test_a_row_that_does_not_turn_on_its_timeline_carries_no_turret_movement(self):
        tower = self.art({"TurretMovement": 5})
        self.assertNotIn("turretMovement", tower)
        self.assertNotIn("projectile", tower)

    def test_a_blank_turret_movement_is_none(self):
        self.assertEqual(self.art({"HasRotationOnTimeline": True})["turretMovement"], 0)


class TowerSkinColumns(unittest.TestCase):
    """A tower carries which names a skin set gives it, and whether those move its bar (hud-021)."""

    def test_a_princess_tower_takes_the_sets_bar_and_the_king_only_its_body(self):
        princess = TowerTurret.art(TowerTurret(), {"SkinType": "PrincessTower", "IsSummonerTower": True})
        self.assertEqual((princess["skinType"], princess.get("skinBar")), ("PrincessTower", True))
        king = TowerTurret.art(TowerTurret(), {"SkinType": "KingTower", "IsSummoner": True})
        self.assertEqual((king["skinType"], king.get("skinBar")), ("KingTower", None))

    def test_no_skin_carries_no_type(self):
        self.assertNotIn("skinType", TowerTurret.art(TowerTurret(), {"SkinType": "NoSkin"}))

    def test_a_summoner_tower_of_the_king_type_is_refused(self):
        with self.assertRaises(Refused):
            TowerTurret.art(TowerTurret(), {"SkinType": "KingTower", "IsSummonerTower": True})


class SkinSets(unittest.TestCase):
    """The tower skin sets: by the client's id, a plain set's toml names, a chronos set's built names."""

    SETS = (
        "Name,SC,UseChronosId,Id\n"
        "string,string,boolean,int\n"
        "Default,sc/building_tower.sc,False,87000001\n"
        "GoldRush,sc/building_tower.sc,False,87000002\n"
        "TowerSkin1,sc/towerskin_season_01_dl.sc,True,1\n"
        "TowerSkin1001,sc/towerskin_season_1001.sc,True,1001\n"
    )
    NAMES = (
        "[TOWER_SKIN_SET.GoldRush.KingTower]\n"
        'ExportName = "kingtower_goldrush_01"\n'
        'ExportNameRed = "kingtower_goldrush_02"\n'
        "[TOWER_SKIN_SET.GoldRush.PrincessTower]\n"
        'ExportName = "princesstower_goldrush_01"\n'
        'ExportNameRed = "princesstower_goldrush_02"\n'
    )

    class Package:
        def read(self, apk, name):
            return SkinSets.NAMES.encode()

        def csv_rows(self, apk, name):
            import csv, io
            rows = list(csv.DictReader(io.StringIO(SkinSets.SETS)))
            return rows[1:]

    def sets(self, files, gaps):
        rows = rows_of({})
        package = self.Package()
        rows.read, rows.csv_rows = package.read, package.csv_rows
        return bake_roster.skin_sets(rows, self.Apk(), lambda name: files.setdefault(name, files.get("*")), gaps)

    class Apk:
        def namelist(self):
            return ["assets/csv_logic/tower_skin_sets_base.csv", "assets/csv_logic/tower_skin_sets.toml"]

    def test_each_set_but_default_by_the_clients_id(self):
        chronos = ("kingtower_blue", "kingtower_red", "princesstower_blue", "princesstower_red",
                   "princesstower_blue_top", "princesstower_red_top")
        files = {"*": FakeSc(*chronos, "kingtower_goldrush_01", "kingtower_goldrush_02",
                             "princesstower_goldrush_01", "princesstower_goldrush_02")}
        gaps = []
        sets = self.sets(files, gaps)
        self.assertEqual(list(sets), ["87000002", "94000001", "94001001"])
        self.assertEqual(sets["87000002"]["PrincessTower"],
                         {"blue": "princesstower_goldrush_01", "red": "princesstower_goldrush_02"})
        self.assertEqual(sets["94000001"]["sc"], "towerskin_season_01_dl")
        self.assertEqual(sets["94000001"]["KingTower"], {"blue": "kingtower_blue", "red": "kingtower_red"})
        self.assertEqual(sets["94000001"]["PrincessTower"]["redTop"], "princesstower_red_top")
        self.assertEqual(gaps, [])

    def test_an_export_that_cannot_be_shown_is_a_gap_not_a_name(self):
        files = {"*": FakeSc("kingtower_blue", "kingtower_red", "princesstower_blue")}
        gaps = []
        sets = self.sets(files, gaps)
        self.assertEqual(sets["94000001"]["PrincessTower"], {"blue": "princesstower_blue"})
        self.assertIn({"row": "TowerSkin1", "clip": "princesstower_red", "why": "no such export"}, gaps)


class TableFiles(unittest.TestCase):
    """Client 17.456 names a table's CSV `<table>_base.csv`; the chaos mode's row files are skipped."""

    def test_a_table_is_its_base_csv_or_its_csv_never_both(self):
        self.assertEqual(bake_roster.table_csv(["assets/csv_logic/spells_other_base.csv"], "spells_other"),
                         "assets/csv_logic/spells_other_base.csv")
        self.assertEqual(bake_roster.table_csv(["assets/csv_logic/spells_other.csv"], "spells_other"),
                         "assets/csv_logic/spells_other.csv")
        with self.assertRaises(Refused):
            bake_roster.table_csv(["assets/csv_logic/spells_other.csv", "assets/csv_logic/spells_other_base.csv"], "spells_other")
        with self.assertRaises(Refused):
            bake_roster.table_csv(["assets/csv_logic/spells_other.toml"], "spells_other")

    def test_the_chaos_rows_are_not_read(self):
        names = ["assets/csv_logic/chaos/chaos_manifest.toml", "assets/csv_logic/chaos/content/spells/knight_spells.toml",
                 "assets/csv_logic/characters_base.toml", "assets/csv_logic/characters/knight.toml", "assets/csv_logic/a.csv"]
        self.assertEqual(bake_roster.row_tomls(names),
                         ["assets/csv_logic/characters/knight.toml", "assets/csv_logic/characters_base.toml"])

    def test_single_quoted_rows_parse(self):
        self.assertEqual(bake_roster.parse_toml("[CHARACTER]\n\n [CHARACTER.Archer]\n  AttackStartEffect='ArcherAttackStart'\n"
                                                "  Tribe=['Kingdom']\n"),
                         {"CHARACTER": {"Archer": {"AttackStartEffect": "ArcherAttackStart", "Tribe": ["Kingdom"]}}})


class UnitTurret(unittest.TestCase):
    """A unit whose turret child the client poses carries how far a shot pushes it, and what it fires:
    a row turning on its timeline, unless UseAnimator gives its graphics a set of directional clips."""

    def art(self, columns):
        row = dict({"FileName": "sc/building_basic_cannon.sc", "BlueExportName": "building_cannon"}, **columns)
        return bake_roster.row_art(None, "Cannon", "BUILDING", row, lambda name: FakeSc("building_cannon"), [])

    def test_a_row_turning_on_its_timeline_carries_its_turret_movement_and_projectile(self):
        entry = self.art({"HasRotationOnTimeline": True, "TurretMovement": 15, "Projectile": "TowerCannonball"})
        self.assertEqual((entry["turretMovement"], entry["projectile"]), (15, "TowerCannonball"))

    def test_a_row_with_use_animator_carries_none(self):
        entry = self.art(
            {"HasRotationOnTimeline": True, "UseAnimator": True, "TurretMovement": 15, "Projectile": "TowerCannonball"}
        )
        self.assertTrue(entry["rotationOnTimeline"])
        self.assertNotIn("turretMovement", entry)
        self.assertNotIn("projectile", entry)

    def test_a_row_that_does_not_turn_on_its_timeline_carries_none(self):
        entry = self.art({"TurretMovement": 15, "Projectile": "TowerCannonball"})
        self.assertNotIn("turretMovement", entry)
        self.assertNotIn("projectile", entry)


class Blends(unittest.TestCase):
    def test_a_value_is_drawn_when_its_low_six_bits_are_in_the_clients_table(self):
        for value in (0, 1, 3, 4, 8, 12, 15, 64, 64 | 8, 128 | 3):
            self.assertTrue(bake_roster.blend_known(value), value)

    def test_a_value_past_the_table_is_left_out(self):
        for value in (16, 63, 64 | 16, 255):
            self.assertFalse(bake_roster.blend_known(value), value)


if __name__ == "__main__":
    unittest.main()
