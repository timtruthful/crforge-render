#!/usr/bin/env python3
"""The 3D bake's readers and rules. Usage: python -I tools/bake/test_bake_3d.py (with requirements.txt installed).

Needs no game package and no converter: every input is built here."""
import json
import math
import os
import struct
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from bake_3d import (
    KTX2_IDENTIFIER,
    Refused,
    accessor,
    asm_states,
    check_hides,
    environment,
    face_direction,
    ktx2_level0,
    normalized,
    prefab_parts,
    read_clip,
    read_glb,
    read_model,
    remap_table,
)

REMAPPING = {"AnimationStates": [{"AsmStateName": "Walk"}, {"AnimState": 1, "AsmStateName": "Idle"}, {"AnimState": 2, "AsmStateName": "Attack"}]}


def glb(gltf, binary):
    """A binary glTF of a JSON and a BIN chunk, each padded to four bytes."""
    text = json.dumps(gltf).encode()
    text += b" " * (-len(text) % 4)
    binary += b"\0" * (-len(binary) % 4)
    body = struct.pack("<I4s", len(text), b"JSON") + text + struct.pack("<I4s", len(binary), b"BIN\x00") + binary
    return b"glTF" + struct.pack("<II", 2, 12 + len(body)) + body


class Buffer:
    """Accessors appended one after another into one buffer."""

    def __init__(self):
        self.data, self.views, self.accessors = b"", [], []

    def add(self, fmt, kind, component, values, normalized=False):
        start = len(self.data)
        for value in values:
            self.data += struct.pack("<" + fmt, *value)
        self.data += b"\0" * (-len(self.data) % 4)
        self.views.append({"buffer": 0, "byteOffset": start, "byteLength": len(self.data) - start})
        spec = {"bufferView": len(self.views) - 1, "componentType": component, "count": len(values), "type": kind}
        if normalized:
            spec["normalized"] = True
        self.accessors.append(spec)
        return len(self.accessors) - 1


def tiny_model(rotations=None, times=None, second_mesh=False, shared=True):
    """A root, a bone and a left and right hip; one joint; one triangle; one clip on the bone. With
    second_mesh, an eye: a second mesh on the same skin and vertices (or not, without shared), with
    its own material."""
    buf = Buffer()
    pos = buf.add("3f", "VEC3", 5126, [(1, 0, 1), (0, 1, 1), (0, 0, 2)])
    nor = buf.add("3b", "VEC3", 5120, [(0, 0, 127)] * 3, normalized=True)
    uv = buf.add("2h", "VEC2", 5122, [(0, 0), (32767, 0), (0, 32767)], normalized=True)
    joints = buf.add("4B", "VEC4", 5121, [(0, 0, 0, 0)] * 3)
    weights = buf.add("4f", "VEC4", 5126, [(1, 0, 0, 0)] * 3)
    indices = buf.add("H", "SCALAR", 5123, [(0,), (1,), (2,)])
    eye_indices = buf.add("H", "SCALAR", 5123, [(2,), (1,), (0,)])
    eye_pos = buf.add("3f", "VEC3", 5126, [(1, 0, 1), (0, 1, 1), (0, 0, 2)])
    inverse = buf.add("16f", "MAT4", 5126, [(1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, -1, 1)])
    times = times if times is not None else [(0.0,), (1 / 30,)]
    rotations = rotations if rotations is not None else [(0, 0, 0, 1), (0, 0, 32767, 0)]
    t = buf.add("f", "SCALAR", 5126, times)
    r = buf.add("4f", "VEC4", 5126, rotations)
    gltf = {
        "asset": {"version": "2.0"},
        # Listed child before parent, so the bake must reorder them.
        # The character faces -y: its right (R_) is at -x.
        "nodes": [
            {"name": "L_hip_s", "translation": [0.2, 0, 0]},
            {"name": "CHARACTER", "children": [2]},
            {"name": "bone", "translation": [0, 0, 1], "children": [0, 3, 4]},
            {"name": "R_hip_s", "translation": [-0.2, 0, 0]},
            {"name": "main", "mesh": 0, "skin": 0},
        ],
        "meshes": [{"primitives": [{"attributes": {"POSITION": pos, "NORMAL": nor, "TEXCOORD_0": uv, "JOINTS_0": joints, "WEIGHTS_0": weights}, "indices": indices, "material": 0}]}],
        "skins": [{"joints": [2], "inverseBindMatrices": inverse}],
        "materials": [{"name": "main", "extensions": {"SC_shader": {"blendMode": 4, "shader": "uber_pbr", "variables": {"textures": {"diffuseTex": "d.ktx#repeat"}}}}}],
        "animations": [{"name": "clip", "samplers": [{"input": t, "output": r}], "channels": [{"sampler": 0, "target": {"node": 2, "path": "rotation"}}]}] * 2,
        "accessors": buf.accessors,
        "bufferViews": buf.views,
        "buffers": [{"byteLength": len(buf.data)}],
    }
    if second_mesh:
        gltf["nodes"].append({"name": "eye", "mesh": 1, "skin": 0})
        gltf["nodes"][1]["children"].append(5)
        attributes = dict(gltf["meshes"][0]["primitives"][0]["attributes"], POSITION=pos if shared else eye_pos)
        gltf["meshes"].append({"primitives": [{"attributes": attributes, "indices": eye_indices, "material": 1}]})
        gltf["materials"].append({"name": "eyes", "extensions": {"SC_shader": {"blendMode": 4, "shader": "uber_pbr", "variables": {"textures": {"diffuseTex": "e.ktx"}}}}})
    return read_glb(glb(gltf, buf.data))


class Glb(unittest.TestCase):
    def test_a_binary_gltf_gives_its_json_and_bin(self):
        gltf, binary = read_glb(glb({"asset": {"version": "2.0"}}, b"\1\2\3\4"))
        self.assertEqual(gltf["asset"]["version"], "2.0")
        self.assertEqual(binary, b"\1\2\3\4")

    def test_anything_but_gltf_2_is_refused(self):
        with self.assertRaises(Refused):
            read_glb(b"glTF" + struct.pack("<II", 1, 12))

    def test_normalized_integers_map_as_gltf_says(self):
        gltf, binary = tiny_model()
        uv = accessor(gltf, binary, gltf["meshes"][0]["primitives"][0]["attributes"]["TEXCOORD_0"])
        self.assertEqual(uv, [(0.0, 0.0), (1.0, 0.0), (0.0, 1.0)])


class Model(unittest.TestCase):
    def test_nodes_are_ordered_parents_first_and_the_skin_follows(self):
        model, materials, _ = read_model(*tiny_model())
        names = [n["name"] for n in model["nodes"]]
        for node in model["nodes"]:
            if node["parent"] >= 0:
                self.assertLess(node["parent"], names.index(node["name"]))
        self.assertEqual(names[model["joints"][0]], "bone")
        self.assertEqual([m["extensions"]["SC_shader"]["shader"] for m in materials], ["uber_pbr"])
        self.assertEqual(model["mesh"]["parts"], [{"name": "main", "first": 0, "count": 3, "material": 0}])

    def test_meshes_on_one_skin_and_vertex_set_are_parts_each_with_its_material(self):
        model, materials, _ = read_model(*tiny_model(second_mesh=True))
        self.assertEqual(model["mesh"]["indices"], [0, 1, 2, 2, 1, 0])
        self.assertEqual(
            model["mesh"]["parts"],
            [{"name": "main", "first": 0, "count": 3, "material": 0}, {"name": "eye", "first": 3, "count": 3, "material": 1}],
        )
        self.assertEqual([m["name"] for m in materials], ["main", "eyes"])
        self.assertEqual(len(model["mesh"]["positions"]), 9)

    def test_meshes_that_do_not_share_their_vertices_are_refused(self):
        with self.assertRaises(Refused):
            read_model(*tiny_model(second_mesh=True, shared=False))

    def test_a_mesh_off_the_skin_is_refused(self):
        gltf, binary = tiny_model(second_mesh=True)
        del gltf["nodes"][5]["skin"]
        with self.assertRaises(Refused):
            read_model(gltf, binary)

    def test_vertex_weights_that_do_not_sum_to_one_are_refused(self):
        gltf, binary = tiny_model()
        spec = gltf["accessors"][gltf["meshes"][0]["primitives"][0]["attributes"]["WEIGHTS_0"]]
        start = gltf["bufferViews"][spec["bufferView"]]["byteOffset"]
        binary = binary[:start] + struct.pack("<4f", 0.5, 0, 0, 0) + binary[start + 16 :]
        with self.assertRaises(Refused):
            read_model(gltf, binary)


class Clip(unittest.TestCase):
    def test_a_rotation_written_long_is_the_same_rotation_at_unit_length(self):
        # The converter's constant tracks come out 32,767 times too long: (0, 0, 32767, 0) is a half turn.
        self.assertEqual(normalized((0, 0, 32767, 0)), (0.0, 0.0, 1.0, 0.0))
        self.assertAlmostEqual(math.hypot(*normalized((10509.0, 0.0, 0.0, 31036.0))), 1.0)

    def test_a_zero_rotation_is_refused(self):
        with self.assertRaises(Refused):
            normalized((0, 0, 0, 0))

    def test_a_clip_is_one_pose_a_frame_for_the_nodes_it_moves(self):
        gltf, binary = tiny_model()
        model, _, index = read_model(gltf, binary)
        clip = read_clip(gltf, binary, index, model["nodes"], [n["name"] for n in gltf["nodes"]])
        self.assertEqual((clip["fps"], clip["frames"]), (30, 2))
        self.assertEqual(len(clip["nodes"]), 1)
        trs = clip["nodes"][0]["trs"]
        self.assertEqual(trs[10:20], [0.0, 0.0, 1.0, 0.0, 0.0, 1.0, 0.0, 1.0, 1.0, 1.0])

    def test_a_keyframe_between_frames_is_refused(self):
        gltf, binary = tiny_model(times=[(0.0,), (0.05,)])
        model, _, index = read_model(gltf, binary)
        with self.assertRaises(Refused):
            read_clip(gltf, binary, index, model["nodes"], [n["name"] for n in gltf["nodes"]])

    def test_two_different_animations_in_one_clip_are_refused(self):
        gltf, binary = tiny_model()
        gltf["animations"][1] = dict(gltf["animations"][1], name="other")
        model, _, index = read_model(gltf, binary)
        with self.assertRaises(Refused):
            read_clip(gltf, binary, index, model["nodes"], [n["name"] for n in gltf["nodes"]])

    def test_the_face_is_up_times_the_right_from_the_rest_poses_left_and_right_joints(self):
        model, _, _ = read_model(*tiny_model())
        self.assertEqual(face_direction(model), ([0.0, -1.0], 1))

    def test_a_rig_with_no_left_and_right_joints_is_refused(self):
        model, _, _ = read_model(*tiny_model())
        for node in model["nodes"]:
            node["name"] = node["name"].replace("L_", "left_")
        with self.assertRaises(Refused):
            face_direction(model)

    def test_left_and_right_joints_that_disagree_are_refused(self):
        model, _, _ = read_model(*tiny_model())
        model["nodes"].append({"name": "L_ear_s", "parent": -1, "t": [0, 0.2, 0], "r": [0, 0, 0, 1], "s": [1, 1, 1]})
        model["nodes"].append({"name": "R_ear_s", "parent": -1, "t": [0, -0.2, 0], "r": [0, 0, 0, 1], "s": [1, 1, 1]})
        with self.assertRaises(Refused):
            face_direction(model)


class Ktx2(unittest.TestCase):
    def ktx(self, vk_format, width, height, payload, scheme=0):
        head = KTX2_IDENTIFIER + struct.pack("<9I", vk_format, 1, width, height, 0, 0, 1, 1, scheme)
        index = struct.pack("<IIIIQQ", 0, 0, 0, 0, 0, 0)
        offset = len(head) + len(index) + 24
        return head + index + struct.pack("<QQQ", offset, len(payload), len(payload)) + payload

    def test_level_0_and_the_format_are_read(self):
        vk, w, h, data = ktx2_level0(self.ktx(172, 8, 8, b"x" * 16))
        self.assertEqual((vk, w, h, data), (172, 8, 8, b"x" * 16))

    def test_supercompression_is_refused(self):
        with self.assertRaises(Refused):
            ktx2_level0(self.ktx(172, 8, 8, b"x" * 16, scheme=2))

    def test_anything_but_ktx2_is_refused(self):
        with self.assertRaises(Refused):
            ktx2_level0(b"\0" * 100)


class Scenes(unittest.TestCase):
    def prefab(self, **model):
        node = {"name": "model", "pos": [0, 0.25, 0], "rot": [0, 0, 0], "scl": [0.75, 0.75, 0.75], "components": [{"objectType": 5001, "Model": "m | u"}, {"objectType": 5003, "AsmAsset": "a | u"}]}
        node.update(model)
        return {"data": {"name": "root", "pos": [0, 0, 0], "rot": [0, 0, 0], "scl": [1, 1, 1], "children": [node]}}

    def test_the_model_node_gives_its_place_scale_model_and_asm(self):
        part = prefab_parts(self.prefab())
        self.assertEqual((part["model"], part["asm"], part["pos"], part["scl"]), ("m", "a", [0.0, 0.25, 0.0], [0.75, 0.75, 0.75]))

    def test_a_model_with_material_overrides_is_refused(self):
        prefab = self.prefab()
        prefab["data"]["children"][0]["components"][0]["Geometries"] = [{"Name": "main_LOD1", "MaterialOverride": "m.rmat | u"}]
        with self.assertRaises(Refused):
            prefab_parts(prefab)

    def test_a_turned_model_node_is_refused(self):
        with self.assertRaises(Refused):
            prefab_parts(self.prefab(rot=[0, 0, 90]))

    def test_reachable_states_are_baked_with_their_loop_and_markers(self):
        asm = {
            "DefaultState": "Idle",
            "States": [
                {"Type": "AnimClip", "Name": "Idle", "Animation": "i | u", "TransInTime": 0.1},
                {"Type": "AnimClip", "Name": "Walk", "Animation": "w | u", "Loop": True, "Events": [{"Event": "Marker", "Name": "action_frame1", "Frame": 1}, {"Event": "Audio", "Sound": "s"}]},
                {"Type": "AnimClip", "Name": "Victory", "Animation": "v | u"},
            ],
        }
        states = asm_states(asm, REMAPPING)
        self.assertEqual(sorted(states), ["Idle", "Walk"])
        self.assertTrue(states["Walk"]["loop"])
        self.assertFalse(states["Idle"]["loop"])
        self.assertEqual(states["Walk"]["markers"], {"action_frame1": 1})
        self.assertEqual(states["Walk"]["unbakedEvents"], ["Audio"])

    def test_a_marker_with_no_frame_is_not_baked_but_listed(self):
        asm = {"DefaultState": "Idle", "States": [{"Type": "AnimClip", "Name": "Idle", "Animation": "i", "Events": [{"Event": "Marker", "Name": "action_frame1"}]}]}
        states = asm_states(asm, REMAPPING)
        self.assertEqual(states["Idle"]["markers"], {})
        self.assertEqual(states["Idle"]["unbakedEvents"], ["Marker with no Frame"])

    BOWLER_ATTACK = {"Event": "HideMesh", "GeometryNames": ["Weapon_LOD1"], "HideMesh": True, "HasEndFrame": True, "EndFrame": 35, "Frame": 19}

    def hiding(self, event):
        return {"DefaultState": "Idle", "States": [{"Type": "AnimClip", "Name": "Idle", "Animation": "i"}, {"Type": "AnimClip", "Name": "Attack", "Animation": "a", "Events": [event]}]}

    def test_a_hide_mesh_event_is_baked_as_its_geometries_and_frames(self):
        # BowlerHero's Attack, as the package has it.
        states = asm_states(self.hiding(self.BOWLER_ATTACK), REMAPPING)
        self.assertEqual(states["Attack"]["hides"], [{"part": "Weapon_LOD1", "from": 19, "to": 35}])
        self.assertEqual(states["Attack"]["unbakedEvents"], [])
        self.assertEqual(states["Idle"]["hides"], [])

    def test_each_geometry_an_event_names_is_one_hide(self):
        event = dict(self.BOWLER_ATTACK, GeometryNames=["weapon_lod1", "weapon_fx_s"])
        states = asm_states(self.hiding(event), REMAPPING)
        self.assertEqual([h["part"] for h in states["Attack"]["hides"]], ["weapon_fx_s", "weapon_lod1"])

    def test_a_hide_mesh_event_without_both_frames_is_refused(self):
        # SkeletonTrooper's Deploy has neither; EliteArcherHero's Attack has no EndFrame.
        for event in (
            {"Event": "HideMesh", "GeometryNames": ["skydiver_wings_lod1"], "HideMesh": True},
            {"Event": "HideMesh", "GeometryNames": ["WeaponArrow1_LOD1"], "HideMesh": True, "Frame": 17},
            {"Event": "HideMesh", "GeometryNames": ["weapon_lod0"], "HideMesh": True, "HasEndFrame": True, "EndFrame": 127},
        ):
            with self.assertRaises(Refused):
                asm_states(self.hiding(event), REMAPPING)

    def test_a_hide_mesh_event_that_does_not_hide_or_runs_backwards_is_refused(self):
        for event in (
            {k: v for k, v in self.BOWLER_ATTACK.items() if k != "HideMesh"},
            dict(self.BOWLER_ATTACK, EndFrame=19),
            dict(self.BOWLER_ATTACK, Frame=18.5),
            dict(self.BOWLER_ATTACK, GeometryNames=[]),
        ):
            with self.assertRaises(Refused):
                asm_states(self.hiding(event), REMAPPING)

    def test_a_hide_mesh_event_in_a_state_the_battle_cannot_reach_is_left_alone(self):
        asm = self.hiding(self.BOWLER_ATTACK)
        asm["States"].append({"Type": "AnimClip", "Name": "Walk_NoShield", "Animation": "w", "Events": [{"Event": "HideMesh", "GeometryNames": ["Weapon2_LOD1"], "HideMesh": True}]})
        self.assertNotIn("Walk_NoShield", asm_states(asm, REMAPPING))

    def test_a_hide_must_name_one_part_and_end_within_its_clip(self):
        states = asm_states(self.hiding(self.BOWLER_ATTACK), REMAPPING)
        clips = {"i": {"frames": 60}, "a": {"frames": 41}}
        parts = [{"name": "Weapon_LOD1"}, {"name": "Eye_LOD1"}, {"name": "Bowler_LOD1"}]
        check_hides(states, {"mesh": {"parts": parts}}, clips)
        for wrong_parts, wrong_clips in (
            ([{"name": "Eye_LOD1"}], clips),
            ([{"name": "Weapon_LOD1"}, {"name": "Weapon_LOD1"}], clips),
            (parts, {"i": {"frames": 60}, "a": {"frames": 34}}),
        ):
            with self.assertRaises(Refused):
                check_hides(states, {"mesh": {"parts": wrong_parts}}, wrong_clips)

    def test_a_reachable_state_that_is_not_a_clip_is_refused(self):
        asm = {"DefaultState": "Idle", "States": [{"Type": "AnimClip", "Name": "Idle", "Animation": "i"}, {"Type": "Random", "Name": "Attack"}]}
        with self.assertRaises(Refused):
            asm_states(asm, REMAPPING)

    def test_the_entry_with_no_anim_state_is_slot_0(self):
        self.assertEqual(remap_table(REMAPPING), {"0": "Walk", "1": "Idle", "2": "Attack"})

    def env(self, light_rot=(-60.000004, -179.9999, -40.999992), camera_pos=(0, 0, 20)):
        return {
            "data": {
                "name": "root",
                "children": [
                    {"name": "camera_root", "pos": [0, 0, 0], "rot": [-36.8, 0, 0], "children": [{"name": "camera", "pos": list(camera_pos), "rot": [-90, -179.9999, 0], "components": [{"objectType": 5011, "IsOrtho": True, "OrthoWidth": 27.8, "OrthoHeight": 49.39}]}]},
                    {"name": "light", "pos": [0, 0, 0], "rot": list(light_rot), "components": [{"objectType": 5007, "MainLight": True, "Intensity": 2, "Color": {"r": 255, "g": 255, "b": 255}, "Ambient": {"r": 132, "g": 115, "b": 106}}]},
                ],
            }
        }

    def test_the_package_environment_camera_looks_at_the_origin_tilted_36_8(self):
        camera, light = environment(self.env())
        self.assertEqual(camera["tiltDegrees"], 36.8)
        self.assertAlmostEqual(camera["position"][1], 11.98, places=2)
        self.assertLess(camera["forward"][2], 0)
        self.assertLess(light["direction"][2], 0)

    def test_a_camera_that_does_not_look_at_the_origin_is_refused(self):
        with self.assertRaises(Refused):
            environment(self.env(camera_pos=(3, 0, 20)))

    def test_a_light_that_points_up_is_refused(self):
        with self.assertRaises(Refused):
            environment(self.env(light_rot=(60, 0, 0)))


if __name__ == "__main__":
    unittest.main()
