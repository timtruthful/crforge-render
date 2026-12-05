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
    Refused,
    accessor,
    actor_row,
    asm_states,
    attack_sequence,
    bake_riders,
    bone_reach,
    check_hides,
    check_release,
    check_override,
    decode_sctx,
    effect_material,
    overlay_textures,
    environment,
    face_direction,
    mount_points,
    normalized,
    prefab_parts,
    ik_point,
    read_clip,
    check_rates,
    read_glb,
    read_model,
    read_rmat,
    release_frame,
    remap_table,
    resolve_rmat,
    rider_states,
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


def flatbuffer(root):
    """A FlatBuffer of nested tables, each a dict of field index to (kind, value): "u32", "u8",
    "str", "table" (a dict like root) or "tables" (a list of them). Every offset points forward, as
    in the package's .rmat files."""
    out, pending = bytearray(4), []

    def align():
        out.extend(b"\0" * (-len(out) % 4))

    def place_table(fields):
        align()
        count = max(fields) + 1 if fields else 0
        slots, at = {}, 4
        for index in sorted(fields):
            slots[index], at = at, at + 4
        vtable = len(out)
        out.extend(struct.pack("<HH", 4 + 2 * count, at) + b"".join(struct.pack("<H", slots.get(i, 0)) for i in range(count)))
        align()
        table = len(out)
        out.extend(struct.pack("<i", table - vtable))
        for index in sorted(fields):
            kind, value = fields[index]
            if kind == "u32":
                out.extend(struct.pack("<I", value))
            elif kind == "u8":
                out.extend(bytes([value, 0, 0, 0]))
            else:
                pending.append((len(out), kind, value))
                out.extend(b"\0" * 4)
        return table

    def place(kind, value):
        if kind == "table":
            return place_table(value)
        align()
        at = len(out)
        if kind == "str":
            text = value.encode()
            out.extend(struct.pack("<I", len(text)) + text + b"\0")
        else:
            out.extend(struct.pack("<I", len(value)))
            for element in value:
                pending.append((len(out), "table", element))
                out.extend(b"\0" * 4)
        return at

    struct.pack_into("<I", out, 0, place_table(root))
    while pending:
        at, kind, value = pending.pop(0)
        struct.pack_into("<I", out, at, place(kind, value) - at)
    return bytes(out)


def f32(value):
    return ("u32", struct.unpack("<I", struct.pack("<f", value))[0])


def rmat(parent=None, shader=None, blend=None, textures=(), floats=(), vectors=(), bools=(), cull=None):
    """A .rmat as the package writes one: textures, floats and bools are (name, value) pairs, and
    vectors (name, {component: value}) of 4 floats, or (name, {component: value}, size), which leave
    out the components they do not state."""
    variables = [{0: ("str", name), 1: ("u8", 6), 2: ("table", {0: ("str", path)})} for name, path in textures]
    variables += [{0: ("str", name), 1: ("u8", 1), 2: ("table", {0: f32(v)})} for name, v in floats]
    variables += [{0: ("str", v[0]), 1: ("u8", v[2] if len(v) > 2 else 4), 2: ("table", {i: f32(x) for i, x in v[1].items()})} for v in vectors]
    variables += [{0: ("str", name), 1: ("u8", 7), 2: ("table", {0: ("u8", int(v))} if v else {})} for name, v in bools]
    root = {0: ("u32", 1), 2: ("tables", variables)}
    if parent is not None:
        root[1] = ("str", parent)
    if shader is not None:
        root[5] = ("str", shader)
    if blend is not None:
        root[6] = ("u32", blend)
    if cull is not None:
        root[7] = ("u32", cull)
    return flatbuffer(root)


BASE_PBR = rmat(shader="uber_pbr", textures=[("diffuseTex", ""), ("normalTex", "")], floats=[("emissiveStrength", 1.0)])


def package(files):
    """read for resolve_rmat over these files, which counts each read."""
    reads = []

    def read(path):
        reads.append(path)
        return files[path]

    return read, reads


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

    def test_a_clip_keyed_at_24_fps_is_baked_at_its_rate(self):
        # The hero Barbarian Barrel's roll is keyed on k / 24 s.
        gltf, binary = tiny_model(times=[(0.0,), (1 / 24,)])
        model, _, index = read_model(gltf, binary)
        clip = read_clip(gltf, binary, index, model["nodes"], [n["name"] for n in gltf["nodes"]])
        self.assertEqual((clip["fps"], clip["frames"]), (24, 2))

    def test_events_on_a_clip_not_at_30_fps_are_refused(self):
        clips = {"c/roll": {"fps": 24, "frames": 10}, "c/idle": {"fps": 30, "frames": 10}}
        bare = {"clip": "c/roll", "markers": {}, "hides": []}
        check_rates({"Custom1": bare, "Idle": dict(bare, clip="c/idle", markers={"action_frame": 3})}, clips)
        for state in (dict(bare, markers={"action_frame": 3}), dict(bare, hides=[{"part": "p", "from": 0, "to": 5}])):
            with self.assertRaises(Refused):
                check_rates({"Custom1": state}, clips)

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
        self.assertEqual(face_direction(model), ([0.0, -1.0], 1, "rest-pose L_ and R_ joints"))

    def test_a_rig_that_names_its_sides_by_suffix_gives_the_same_face(self):
        model, _, _ = read_model(*tiny_model())
        for node in model["nodes"]:
            if node["name"][:2] in ("L_", "R_"):
                node["name"] = node["name"][2:] + "_" + node["name"][0]
        self.assertEqual(face_direction(model), ([0.0, -1.0], 1, "rest-pose _L and _R joints"))

    def test_suffix_pairs_that_disagree_with_prefix_pairs_are_refused(self):
        model, _, _ = read_model(*tiny_model())
        model["nodes"].append({"name": "ear_L", "parent": -1, "t": [0, 0.2, 0], "r": [0, 0, 0, 1], "s": [1, 1, 1]})
        model["nodes"].append({"name": "ear_R", "parent": -1, "t": [0, -0.2, 0], "r": [0, 0, 0, 1], "s": [1, 1, 1]})
        with self.assertRaises(Refused):
            face_direction(model)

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


def sctx(pixel, width, height, levels, payload):
    """An .sctx file as client 17.456 writes a 3D texture: a FlatBuffer header named SCTX (pixel type,
    width, height, levels, flags, the payload's length), an empty second block, and one zstd stream
    of every level."""
    import zstandard

    fields = {1: pixel, 2: width, 3: height, 4: levels, 6: 0, 7: len(payload)}
    vtable = struct.pack("<HH", 4 + 2 * 8, 4 + 4 * len(fields)) + b"".join(
        struct.pack("<H", 4 + 4 * sorted(fields).index(i) if i in fields else 0) for i in range(8))
    table_at = 8 + len(vtable)
    head = struct.pack("<I", table_at) + b"SCTX" + vtable + struct.pack("<i", table_at - 8)
    head += b"".join(struct.pack("<I", fields[i]) for i in sorted(fields))
    return struct.pack("<I", len(head)) + head + struct.pack("<I", 0) + zstandard.ZstdCompressor().compress(payload)


class Sctx(unittest.TestCase):
    """Client 17.456's 3D textures: level 0 of a full mip chain, its colour space by pixel type."""

    def test_level_0_of_the_chain_and_srgb_by_pixel_type(self):
        from bake_roster import sctx_level0
        # 16x16 in 8x8 blocks: level 0 is 4 blocks, level 1 one, level 2 one.
        chain = b"a" * 64 + b"b" * 16 + b"c" * 16
        self.assertEqual(sctx_level0(sctx(194, 16, 16, 3, chain), mipmaps=True), (194, 16, 16, 8, b"a" * 64))
        with self.assertRaises(Refused):
            sctx_level0(sctx(194, 16, 16, 3, chain))
        with self.assertRaises(Refused):
            sctx_level0(sctx(194, 16, 16, 3, chain[:-16]), mipmaps=True)
        void = bytes.fromhex("fcfdffffffffffffffffffffffffffff")  # an ASTC void-extent block, one colour
        image, srgb = decode_sctx(sctx(194, 8, 8, 1, void))
        self.assertEqual((image.size, srgb), ((8, 8), True))
        self.assertFalse(decode_sctx(sctx(212, 8, 8, 1, void))[1])

    def test_a_pixel_type_with_no_known_colour_space_is_refused(self):
        with self.assertRaises(Refused):
            decode_sctx(sctx(186, 4, 4, 1, b"x" * 16))


class Materials(unittest.TestCase):
    def test_a_rmat_gives_its_parent_shader_field_6_and_texture_paths(self):
        material = read_rmat(rmat(parent="sc3d/base.rmat", blend=5, textures=[("maskTex", "m.ktx"), ("diffuseTex", "")], floats=[("fr_IOR", 1.5)]))
        self.assertEqual(
            material,
            {"parent": "sc3d/base.rmat", "shader": None, "blend": 5, "cull": None, "textures": {"diffuseTex": "", "maskTex": "m.ktx"}, "values": {"fr_IOR": 1.5}},
        )
        self.assertEqual(read_rmat(BASE_PBR)["shader"], "uber_pbr")
        # Field 7, the cull mode, as an effect material states it (0, none).
        self.assertEqual(read_rmat(rmat(shader="vfx_mask2", blend=6, cull=0))["cull"], 0)

    def test_a_rmat_gives_its_vectors_with_the_components_it_leaves_out_as_0_and_its_bools(self):
        material = read_rmat(rmat(vectors=[("mask_rgba_selector", {3: 1.0}), ("mainTex_UV", {0: 0.9, 1: 1.0, 2: 0.15, 3: 0.1})], bools=[("enableDissolve", True), ("color_as_alpha", False)]))
        self.assertEqual(
            material["values"],
            {"color_as_alpha": False, "enableDissolve": True, "mainTex_UV": [0.9, 1.0, 0.15, 0.1], "mask_rgba_selector": [0.0, 0.0, 0.0, 1.0]},
        )

    def test_bytes_that_are_not_a_rmat_are_refused(self):
        for data in (b"", b"\x40\0\0\0", rmat(shader="s")[:12]):
            with self.assertRaises(Refused):
                read_rmat(data)

    def test_the_nearest_rmat_that_declares_a_slot_gives_its_texture(self):
        read, reads = package({"assets/eyes.rmat": rmat(parent="base.rmat", textures=[("diffuseTex", "eye.ktx")]), "assets/base.rmat": BASE_PBR})
        resolved = resolve_rmat("assets/eyes.rmat", read)
        self.assertEqual(
            resolved,
            {
                "chain": ["assets/eyes.rmat", "assets/base.rmat"],
                "shader": "uber_pbr",
                "blends": [],
                "blend": None,
                "cull": 2,
                "textures": {"diffuseTex": "eye.ktx", "normalTex": ""},
                "values": {"emissiveStrength": 1.0},
            },
        )
        self.assertEqual(reads, ["assets/eyes.rmat", "assets/base.rmat"])
        check_override(resolved)

    def test_a_chain_that_loops_is_refused(self):
        read, _ = package({"assets/a.rmat": rmat(parent="b.rmat"), "assets/b.rmat": rmat(parent="a.rmat")})
        with self.assertRaises(Refused):
            resolve_rmat("assets/a.rmat", read)

    def test_an_override_with_another_shader_or_a_field_6_is_refused(self):
        files = {
            # The blend mode is the override's own field 6, not its base's: none is opaque.
            "assets/wings.rmat": rmat(parent="vfx.rmat", textures=[("mainTex", "r.ktx")]),
            "assets/vfx.rmat": rmat(shader="vfx_mask2", blend=6),
            "assets/screen.rmat": rmat(parent="vfx.rmat", blend=3),
            "assets/fresnel.rmat": rmat(shader="vfx_fresnel_simple", blend=5),
            "assets/bubble.rmat": rmat(parent="base.rmat", blend=6, textures=[("diffuseTex", "g.ktx")]),
            "assets/invisible.rmat": rmat(parent="base.rmat", blend=3),
            "assets/shine.rmat": rmat(parent="base.rmat", blend=5, bools=[("enableFresnel", True)]),
            "assets/over_glass.rmat": rmat(parent="glass.rmat"),
            "assets/glass.rmat": rmat(parent="base.rmat", blend=5, textures=[("diffuseTex", "g.ktx")]),
            "assets/normal.rmat": rmat(parent="base.rmat", textures=[("normalTex", "n.ktx")]),
            "assets/base.rmat": BASE_PBR,
        }
        read, _ = package(files)
        for path in ("assets/wings.rmat", "assets/screen.rmat", "assets/fresnel.rmat", "assets/bubble.rmat", "assets/invisible.rmat", "assets/shine.rmat", "assets/over_glass.rmat"):
            with self.assertRaises(Refused, msg=path):
                check_override(resolve_rmat(path, read))
        # No diffuse of its own is drawn: the override is laid over the embedded material.
        check_override(resolve_rmat("assets/normal.rmat", read))
        # An uber_pbr override blended by alpha (5), as the hero Berserker's bear mask is, is drawn,
        # culling back faces where it states no cull mode.
        glass = resolve_rmat("assets/glass.rmat", read)
        check_override(glass)
        self.assertEqual((glass["blend"], glass["cull"]), (5, 2))

    def test_an_override_is_laid_over_the_embedded_materials_textures(self):
        # GiantHero's mat_hero_giant_lod1: only normalTex, over base_pbr's empty slots. The client
        # keeps each slot the override gives and fills the rest from the embedded material.
        read, _ = package({"assets/normal.rmat": rmat(parent="base.rmat", textures=[("normalTex", "n.ktx")]), "assets/base.rmat": BASE_PBR})
        resolved = resolve_rmat("assets/normal.rmat", read)
        embedded = {"diffuseTex": "body.ktx#repeat", "normalTex": "body_n.ktx", "maskTex": ""}
        self.assertEqual(overlay_textures(resolved, embedded), {"diffuseTex": "body.ktx#repeat", "normalTex": "n.ktx"})
        # One with its own diffuse keeps it.
        own = {"chain": ["assets/eyes.rmat"], "shader": "uber_pbr", "blends": [], "blend": None, "textures": {"diffuseTex": "eye.ktx", "normalTex": ""}, "values": {}}
        self.assertEqual(overlay_textures(own, embedded), {"diffuseTex": "eye.ktx", "normalTex": "body_n.ktx"})

    # The hero Wizard's inner wing, mat_wizard_hero_wings_inner, over vfx_mask2_base, cut down to
    # what the tests read.
    WING_BASE = rmat(
        shader="vfx_mask2",
        textures=[(slot, "") for slot in ("mainTex", "maskTex", "distortionTex", "dissolveTex", "maskTex2")],
        vectors=[
            ("mainTex_UV", {0: 1.0, 1: 1.0}),
            ("main_speedxy", {}, 2),
            ("mainColor", {0: 1.0, 1: 1.0, 2: 1.0, 3: 1.0}),
            ("maskTex_UV", {0: 1.0, 1: 1.0}),
            ("mask_speedxy_pow_mul", {2: 1.0, 3: 1.0}),
            ("mask_rgba_selector", {0: 1.0}),
            ("distortionTex_UV", {0: 1.0, 1: 1.0}),
            ("dist_speedxy_wmain_wmask", {}),
            ("dist_rgba_selector", {0: 1.0}),
            ("dissolveTex_UV", {0: 1.0, 1: 1.0}),
            ("disv_speedxy", {}, 2),
            ("disv_rgba_selector", {0: 1.0}),
        ],
        floats=[("disv_amount", 0.0), ("disv_edge_hardness", 0.0)],
        bools=[("color_as_alpha", False), ("enableDissolve", False), ("enableBillboard", False), ("enableMask2Dissolve", False)],
    )

    def wing(self, blend=6, **extra):
        files = {
            "assets/wing.rmat": rmat(
                parent="base.rmat",
                blend=blend,
                textures=extra.get("textures", [("mainTex", "ramp.ktx"), ("maskTex", "mask.ktx"), ("dissolveTex", "noise.ktx"), ("distortionTex", "noise.ktx#repeat"), ("maskTex2", "m23.ktx")]),
                vectors=[("mask_rgba_selector", {3: 1.0}), ("dist_speedxy_wmain_wmask", {0: 0.5, 2: 0.1, 3: 0.1})],
                floats=[("disv_amount", 0.435)],
                bools=extra.get("bools", [("enableDissolve", True), ("enableMask2Dissolve", True)]),
            ),
            "assets/base.rmat": extra.get("base", self.WING_BASE),
        }
        read, _ = package(files)
        return resolve_rmat("assets/wing.rmat", read)

    def test_an_effect_override_with_a_blend_mode_drawn_passes_and_another_is_refused(self):
        for blend in (5, 6):
            resolved = self.wing(blend)
            self.assertEqual((resolved["shader"], resolved["blend"], resolved["blends"]), ("vfx_mask2", blend, [blend]))
            check_override(resolved)
        for blend in (None, 0, 3, 4):
            with self.assertRaises(Refused, msg=blend):
                check_override(self.wing(blend))

    def test_an_effect_material_takes_its_values_from_the_nearest_rmat_and_its_keywords_from_its_bools(self):
        effect = effect_material(self.wing())
        self.assertEqual(effect["blend"], "additive_alpha")
        self.assertEqual(effect["keywords"], {"colorAsAlpha": False, "distortion": True, "dissolve": True, "mask2Dissolve": True})
        # The wing states the whole vector; the base's (1, 0, 0, 0) is not mixed in.
        self.assertEqual(effect["uniforms"]["mask_rgba_selector"], [0.0, 0.0, 0.0, 1.0])
        self.assertEqual(effect["uniforms"]["mask_speedxy_pow_mul"], [0.0, 0.0, 1.0, 1.0])
        self.assertEqual(effect["uniforms"]["disv_amount"], [0.435])
        self.assertEqual(effect["uniforms"]["disv_speedxy"], [0.0, 0.0])
        self.assertEqual(
            effect["textures"],
            {"dissolveTex": "noise.ktx", "distortionTex": "noise.ktx", "mainTex": "ramp.ktx", "maskTex": "mask.ktx", "maskTex2": "m23.ktx"},
        )
        # Without enableDissolve neither DISSOLVE nor MASK_2_DISSOVE is set, and their slots are not sampled.
        plain = effect_material(self.wing(5, bools=[("enableMask2Dissolve", True)], textures=[("mainTex", "r.ktx"), ("maskTex", "m.ktx")]))
        self.assertEqual(plain["keywords"], {"colorAsAlpha": False, "distortion": False, "dissolve": False, "mask2Dissolve": False})
        self.assertEqual(sorted(plain["textures"]), ["mainTex", "maskTex"])

    def test_an_effect_that_is_a_billboard_or_lacks_a_value_or_a_texture_it_samples_is_refused(self):
        cases = [
            self.wing(bools=[("enableBillboard", True)]),
            self.wing(textures=[("mainTex", "r.ktx"), ("maskTex", "m.ktx"), ("distortionTex", "n.ktx")]),
            self.wing(base=rmat(shader="vfx_mask2")),
        ]
        for resolved in cases:
            with self.assertRaises(Refused):
                effect_material(resolved)

    def overridden(self, name="eye", index=1, material="eyes_override"):
        return {"geomIndex": index, "name": name, "material": material, "resolved": {"chain": ["assets/%s.rmat" % material]}}

    def test_an_overridden_mesh_is_drawn_with_the_override_and_the_rest_with_their_own(self):
        model, materials, _ = read_model(*tiny_model(second_mesh=True), [self.overridden()])
        self.assertEqual([p["material"] for p in model["mesh"]["parts"]], [0, 1])
        self.assertEqual(materials[0]["name"], "main")
        self.assertEqual(materials[1]["name"], "eyes_override")
        self.assertEqual(materials[1]["override"]["resolved"]["chain"], ["assets/eyes_override.rmat"])

    def test_one_rmat_over_two_embedded_materials_is_two_materials(self):
        # The override is laid over each mesh's own embedded material, so each pair is one material.
        overrides = [self.overridden("main", 0, "m"), self.overridden("eye", 1, "m")]
        model, materials, _ = read_model(*tiny_model(second_mesh=True), overrides)
        self.assertEqual([p["material"] for p in model["mesh"]["parts"]], [0, 1])
        self.assertEqual([m["name"] for m in materials], ["m", "m"])
        self.assertEqual([m["embedded"]["name"] for m in materials], ["main", "eyes"])

    def test_meshes_overridden_with_one_rmat_over_one_embedded_material_share_one_material(self):
        gltf, binary = tiny_model(second_mesh=True)
        gltf["meshes"][1]["primitives"][0]["material"] = 0
        overrides = [self.overridden("main", 0, "m"), self.overridden("eye", 1, "m")]
        model, materials, _ = read_model(gltf, binary, overrides)
        self.assertEqual([p["material"] for p in model["mesh"]["parts"]], [0, 0])
        self.assertEqual([m["name"] for m in materials], ["m"])

    def test_an_override_whose_name_is_not_its_meshs_node_is_refused(self):
        for override in (self.overridden(name="main"), self.overridden(index=2)):
            with self.assertRaises(Refused):
                read_model(*tiny_model(second_mesh=True), [override])


class Scenes(unittest.TestCase):
    def prefab(self, **model):
        node = {"name": "model", "pos": [0, 0.25, 0], "rot": [0, 0, 0], "scl": [0.75, 0.75, 0.75], "components": [{"objectType": 5001, "Model": "m | u"}, {"objectType": 5003, "AsmAsset": "a | u"}]}
        node.update(model)
        return {"data": {"name": "root", "pos": [0, 0, 0], "rot": [0, 0, 0], "scl": [1, 1, 1], "children": [node]}}

    def test_the_model_node_gives_its_place_scale_model_and_asm(self):
        part = prefab_parts(self.prefab())
        self.assertEqual((part["model"], part["asm"], part["pos"], part["scl"]), ("m", "a", [0.0, 0.25, 0.0], [0.75, 0.75, 0.75]))

    def test_a_model_with_no_geometries_lists_no_overrides(self):
        self.assertNotIn("overrides", prefab_parts(self.prefab()))

    def test_material_overrides_are_listed_by_geometry_and_an_absent_index_is_0(self):
        prefab = self.prefab()
        prefab["data"]["children"][0]["components"][0]["Geometries"] = [
            {"Name": "eye_LOD1", "MaterialOverride": "e | u", "GeomIndex": 3},
            {"Name": "main_LOD1", "MaterialOverride": "m | u"},
        ]
        self.assertEqual(
            prefab_parts(prefab)["overrides"],
            [{"geomIndex": 0, "name": "main_LOD1", "material": "m"}, {"geomIndex": 3, "name": "eye_LOD1", "material": "e"}],
        )

    def test_a_geometry_with_no_override_or_two_are_refused(self):
        for geometries in ([{"Name": "main_LOD1"}], [{"Name": "a", "MaterialOverride": "m | u"}, {"Name": "b", "MaterialOverride": "n | u", "GeomIndex": 0}]):
            prefab = self.prefab()
            prefab["data"]["children"][0]["components"][0]["Geometries"] = geometries
            with self.assertRaises(Refused):
                prefab_parts(prefab)

    def test_a_turned_model_node_gives_its_turn(self):
        # The client builds a node's turn as Rz(z)Rx(x)Ry(-y) under T.R.S; the plugin applies it.
        self.assertEqual(prefab_parts(self.prefab(rot=[0, 0, 90]))["rot"], [0.0, 0.0, 90.0])

    def test_a_model_node_under_another_node_is_refused(self):
        prefab = self.prefab()
        model = prefab["data"]["children"].pop()
        prefab["data"]["children"].append({"name": "pos", "pos": [0, 0.3, 0.5], "rot": [18.9, 0, 0], "scl": [1, 1, 1], "children": [model]})
        with self.assertRaises(Refused):
            prefab_parts(prefab)

    def ik_prefab(self, **point):
        prefab = self.prefab(rot=[0, 0, -179.9999])
        entry = {"IkBoneName": "Root", "IkHasConstraint": True, "ConstraintCenterEuler": [0, 0, 0]}
        entry.update(point)
        prefab["data"]["children"][0]["components"].append({"objectType": 5020, "IkPoints": [entry]})
        return prefab

    ROOTED = {"nodes": [{"name": "Root", "parent": -1, "t": [0, 0, 0], "r": [0, 0, 0, 1], "s": [1, 1, 1]}]}

    def test_a_constrained_ik_point_with_no_limits_holds_its_bone_and_the_actor_does_not_turn(self):
        # The hero Tombstone's tomb, the hero Elite Archer's decoy and the hero Balloon: the IK
        # component takes the facing turn and its constraint holds Root at the centre.
        self.assertIsNone(ik_point(prefab_parts(self.prefab()), self.ROOTED))
        self.assertEqual(
            ik_point(prefab_parts(self.ik_prefab()), self.ROOTED),
            {"bone": "Root", "rotation": [0.0, 0.0, 0.0, 1.0], "turns": False},
        )

    def test_other_ik_points_are_refused(self):
        for point in (
            {"IkHasConstraint": False},
            {"LocalYawLimit": 10},
            {"ConstraintCenterEuler": [0, 0, -180]},
            {"IKBone": 1},
            {"IkBoneName": "AimBone"},
        ):
            with self.assertRaises(Refused):
                ik_point(prefab_parts(self.ik_prefab(**point)), self.ROOTED)

    def test_a_rider_is_not_hung_on_a_turned_carrier(self):
        prefab = self.prefab(rot=[0, 0, 90])
        prefab["data"]["children"][0]["components"].append(
            {"objectType": 5022, "MountPoints": [{"BoneName": "Root", "Rider": "sc3d/rhino_battle | u"}]}
        )
        gaps = []
        self.assertEqual(bake_riders(None, "Carrier", prefab, prefab_parts(prefab), self.ROOTED, {}, gaps, []), [])
        self.assertIn("turned", gaps[0]["why"])

    def test_mount_points_name_their_bone_and_rider(self):
        # The mounted hero Dark Prince's model node hangs the rhino on mountbone_s (component 5022).
        self.assertEqual(mount_points(self.prefab()), [])
        prefab = self.prefab()
        prefab["data"]["children"][0]["components"].append(
            {"objectType": 5022, "MountPoints": [{"BoneName": "mountbone_s", "Rider": "sc3d/rhino_battle | u"}]}
        )
        self.assertEqual(mount_points(prefab), [{"bone": "mountbone_s", "rider": "sc3d/rhino_battle"}])
        # The model node is read as before; the rider is baked apart (bake_riders).
        self.assertEqual(prefab_parts(prefab)["model"], "m")

    def test_a_riders_states_must_be_clip_states_with_hides_that_end(self):
        clip = {"clip": "c", "hides": [{"part": "p", "from": 0, "to": 3}]}
        rider_states({"Idle": clip, "Walk": dict(clip, hides=[])})
        for state in ({"random": ["Idle"], "hides": []}, {"selector": [], "hides": []}, dict(clip, hides=[{"part": "p", "from": 2, "to": 9, "held": True}])):
            with self.assertRaises(Refused):
                rider_states({"Idle": clip, "Odd": state})

    def test_a_rider_is_not_drawn_on_a_bone_its_model_lacks(self):
        prefab = self.prefab()
        prefab["data"]["children"][0]["components"].append(
            {"objectType": 5022, "MountPoints": [{"BoneName": "mountbone_s", "Rider": "sc3d/rhino_battle | u"}]}
        )
        part = prefab_parts(prefab)
        model = {"nodes": [{"name": "root", "parent": -1, "t": [0, 0, 0], "r": [0, 0, 0, 1], "s": [1, 1, 1]}]}
        gaps, images = [], []
        # The reason needs no rider's prefab read, so no context is given. The carrier's model node is
        # placed and scaled, which no longer stops a rider: the client's bone matrices hold it.
        self.assertEqual(bake_riders(None, "Carrier", prefab, part, model, {}, gaps, images), [])
        self.assertEqual(
            gaps,
            [
                {
                    "actor": "Carrier",
                    "mountPoint": "mountbone_s",
                    "rider": "sc3d/rhino_battle",
                    "why": "not drawn: the carrier's model has no one bone mountbone_s",
                }
            ],
        )
        self.assertEqual(images, [])

    def test_a_bones_reach_is_the_furthest_its_origin_goes_in_any_frame(self):
        model = {
            "nodes": [
                {"name": "root", "parent": -1, "t": [0, 0, 0], "r": [0, 0, 0, 1], "s": [2, 2, 2]},
                {"name": "mountbone_s", "parent": 0, "t": [0, 0, 0], "r": [0, 0, 0, 1], "s": [1, 1, 1]},
            ]
        }
        # The bone moves to (1.5, 2, 0) on frame 1, (3, 4, 0) under its parent's scale of 2: 5 from the origin.
        clip = {"fps": 30, "frames": 2, "nodes": [{"node": 1, "trs": [0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 1.5, 2, 0, 0, 0, 0, 1, 1, 1, 1]}]}
        still = {"pos": [0.0, 0.0, 0.0], "scl": [1.0, 1.0, 1.0]}
        self.assertAlmostEqual(bone_reach(model, {"c": clip}, 1, still), 5.0)
        self.assertAlmostEqual(bone_reach(model, {"c": clip}, 0, still), 0.0)
        # A model node scaled by 2 and placed 4 down y takes (3, 4, 0) to (6, 4, 0): about 7.21.
        placed = {"pos": [0.0, -4.0, 0.0], "scl": [2.0, 2.0, 2.0]}
        self.assertAlmostEqual(bone_reach(model, {"c": clip}, 1, placed), math.sqrt(52.0), places=5)
        self.assertAlmostEqual(bone_reach(model, {"c": clip}, 0, placed), 4.0)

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

    def test_a_hide_mesh_event_with_no_end_frame_at_the_clips_first_frame_hides_for_the_whole_state(self):
        # SkeletonTrooper's Deploy: no Frame, no EndFrame. The client hides the part at frame 0 and
        # shows it again only when the actor changes state, so it is hidden on every frame.
        event = {"Event": "HideMesh", "GeometryNames": ["skydiver_wings_lod1"], "HideMesh": True}
        states = asm_states(self.hiding(event), REMAPPING)
        self.assertEqual(states["Attack"]["hides"], [{"part": "skydiver_wings_lod1", "from": 0, "to": None}])
        check_hides(states, {"mesh": {"parts": [{"name": "skydiver_wings_lod1"}]}}, {"i": {"frames": 60}, "a": {"frames": 25}})
        self.assertEqual(states["Attack"]["hides"], [{"part": "skydiver_wings_lod1", "from": 0, "to": 25}])
        # An EndFrame without HasEndFrame does not count, as in the client.
        states = asm_states(self.hiding(dict(event, EndFrame=12)), REMAPPING)
        self.assertEqual(states["Attack"]["hides"], [{"part": "skydiver_wings_lod1", "from": 0, "to": None}])

    def test_a_hide_mesh_event_with_no_frame_starts_at_frame_0(self):
        # The data leaves Frame out where it is 0, as the hero Tombstone's collection Intro does.
        event = {"Event": "HideMesh", "GeometryNames": ["weapon_lod0"], "HideMesh": True, "HasEndFrame": True, "EndFrame": 127}
        states = asm_states(self.hiding(event), REMAPPING)
        self.assertEqual(states["Attack"]["hides"], [{"part": "weapon_lod0", "from": 0, "to": 127}])

    def test_a_whole_state_hide_in_a_clip_with_a_start_frame_hides_from_frame_0(self):
        # The Dark Prince's mounted Charge_NoShield: Frame 9 in a clip that starts at frame 9.
        event = {"Event": "HideMesh", "GeometryNames": ["Weapon2_LOD1"], "HideMesh": True, "Frame": 9}
        asm = self.hiding(event)
        asm["States"][1]["StartFrame"] = 9
        states = asm_states(asm, REMAPPING)
        self.assertEqual(states["Attack"]["hides"], [{"part": "Weapon2_LOD1", "from": 0, "to": None}])

    def test_a_hide_mesh_event_with_no_end_frame_later_in_the_clip_is_held(self):
        # EliteArcherHero's Attack: from frame 17, no EndFrame. The client keeps the arrow hidden
        # until the actor changes state, into the state's next entries, which the plugin carries.
        event = {"Event": "HideMesh", "GeometryNames": ["WeaponArrow1_LOD1"], "HideMesh": True, "Frame": 17}
        states = asm_states(self.hiding(event), REMAPPING)
        self.assertEqual(states["Attack"]["hides"], [{"part": "WeaponArrow1_LOD1", "from": 17, "to": None, "held": True}])
        check_hides(states, {"mesh": {"parts": [{"name": "WeaponArrow1_LOD1"}]}}, {"i": {"frames": 60}, "a": {"frames": 30}})
        self.assertEqual(states["Attack"]["hides"], [{"part": "WeaponArrow1_LOD1", "from": 17, "to": 30, "held": True}])
        # A held hide from past its clip's end would never fire.
        states = asm_states(self.hiding(event), REMAPPING)
        with self.assertRaises(Refused):
            check_hides(states, {"mesh": {"parts": [{"name": "WeaponArrow1_LOD1"}]}}, {"i": {"frames": 60}, "a": {"frames": 17}})

    def test_a_random_drawing_a_state_with_a_held_hide_is_refused(self):
        # Whether the client keeps a hide from one draw of a Random to the next is not read.
        held = {"Event": "HideMesh", "GeometryNames": ["WeaponArrow1_LOD1"], "HideMesh": True, "Frame": 17}
        asm = {"DefaultState": "Idle", "States": [
            {"Type": "AnimClip", "Name": "Idle", "Animation": "i"},
            {"Type": "Random", "Name": "Attack", "SubStates": ["Shot"]},
            {"Type": "AnimClip", "Name": "Shot", "Animation": "a", "Events": [held]}]}
        with self.assertRaises(Refused):
            asm_states(asm, REMAPPING)

    def test_a_hide_mesh_event_with_no_end_frame_before_its_clips_start_frame_hides_the_whole_state(self):
        # The Dark Prince's Skill_NoShield: no Frame in a clip that starts at frame 10. An entry at
        # frame 0, as the plugin enters every state, fires it on the player's first update whatever
        # the seek's flag, as an event at the clip's first frame.
        event = {"Event": "HideMesh", "GeometryNames": ["Weapon2_LOD1"], "HideMesh": True}
        asm = self.hiding(event)
        asm["States"][1]["StartFrame"] = 10
        states = asm_states(asm, REMAPPING)
        self.assertEqual(states["Attack"]["hides"], [{"part": "Weapon2_LOD1", "from": 0, "to": None}])
        check_hides(states, {"mesh": {"parts": [{"name": "Weapon2_LOD1"}]}}, {"i": {"frames": 60}, "a": {"frames": 30}})
        self.assertEqual(states["Attack"]["hides"], [{"part": "Weapon2_LOD1", "from": 0, "to": 30}])

    def test_a_held_hide_in_a_clip_with_a_start_frame_is_refused(self):
        # No held hide in a clip with a StartFrame is in the data; the plugin does not start there.
        event = {"Event": "HideMesh", "GeometryNames": ["Weapon2_LOD1"], "HideMesh": True, "Frame": 20}
        asm = self.hiding(event)
        asm["States"][1]["StartFrame"] = 10
        with self.assertRaises(Refused):
            asm_states(asm, REMAPPING)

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

    def test_a_reachable_sequence_is_refused(self):
        asm = {"DefaultState": "Idle", "States": [{"Type": "AnimClip", "Name": "Idle", "Animation": "i"}, {"Type": "Sequence", "Name": "Attack", "SubStates": ["Idle"]}]}
        with self.assertRaises(Refused):
            asm_states(asm, REMAPPING)

    # The hero Knight's ASM, cut down: each Selector on EquipState (parameter 0, left out as the data
    # leaves out a default) enters a clip or a Random over clips.
    KNIGHT = {
        "DefaultState": "Idle",
        "States": [
            {"Type": "AnimClip", "Name": "IdleBasic", "Loop": True, "Animation": "idle_noshield"},
            {"Type": "AnimClip", "Name": "Idle_shield", "Loop": True, "Animation": "idle"},
            {"Type": "AnimClip", "Name": "Attack1", "Animation": "a1_noshield"},
            {"Type": "AnimClip", "Name": "Attack2", "Animation": "a2_noshield"},
            {"Type": "AnimClip", "Name": "Attack1_shield", "Animation": "a1"},
            {"Type": "Random", "Name": "AttackBasic", "SubStates": ["Attack1", "Attack2"]},
            {"Type": "Selector", "Name": "Attack", "SubStates": ["AttackBasic", "Attack1_shield"], "SwitchValues": [0, 1]},
            {"Type": "Selector", "Name": "Idle", "Loop": True, "SubStates": ["IdleBasic", "Idle_shield"], "SwitchValues": [0, 1]},
        ],
    }
    PARAMS = dict(REMAPPING, AnimationParams=[{"Name": "EquipState"}, {"Name": "MountState"}, {"Name": "PropState"}])

    def test_a_selector_on_equip_state_keeps_each_switch_value_and_bakes_what_it_enters(self):
        states = asm_states(self.KNIGHT, self.PARAMS)
        self.assertEqual(states["Attack"]["selector"], [{"value": 0, "state": "AttackBasic"}, {"value": 1, "state": "Attack1_shield"}])
        self.assertEqual(states["Idle"]["selector"], [{"value": 0, "state": "IdleBasic"}, {"value": 1, "state": "Idle_shield"}])
        self.assertNotIn("clip", states["Attack"])
        self.assertEqual(states["AttackBasic"]["random"], ["Attack1", "Attack2"])
        self.assertEqual(states["Attack1"]["clip"], "a1_noshield")
        self.assertEqual(states["Idle_shield"]["clip"], "idle")
        self.assertTrue(states["IdleBasic"]["loop"])

    def test_a_selector_on_prop_state_carries_its_parameter_and_default(self):
        asm = json.loads(json.dumps(self.KNIGHT))
        asm["States"][-1].update(Parameter=2, SubStates=["Idle_shield", "IdleBasic"], SwitchValues=[1, 0])
        states = asm_states(asm, self.PARAMS)
        self.assertEqual(states["Idle"]["parameter"], {"name": "PropState", "default": 0})
        self.assertEqual(states["Idle"]["selector"], [{"value": 1, "state": "Idle_shield"}, {"value": 0, "state": "IdleBasic"}])
        # A Selector on EquipState carries none, so the hero Knight's bytes stay.
        self.assertNotIn("parameter", states["Attack"])
        defaulted = dict(self.PARAMS, AnimationParams=[{"Name": "EquipState"}, {"Name": "MountState"}, {"Name": "PropState", "DefaultValue": 3}])
        self.assertEqual(asm_states(asm, defaulted)["Idle"]["parameter"], {"name": "PropState", "default": 3})
        for wrong in ("1", True, None):
            params = dict(self.PARAMS, AnimationParams=[{"Name": "EquipState"}, {"Name": "MountState"}, {"Name": "PropState", "DefaultValue": wrong}])
            with self.assertRaises(Refused):
                asm_states(asm, params)

    def test_a_selector_on_another_parameter_or_with_unmatched_values_is_refused(self):
        for change in (
            {"Parameter": True},
            {"Parameter": 1},
            {"Parameter": 3},
            {"SwitchValues": [0]},
            {"SwitchValues": [0, True]},
            {"SwitchValues": None},
        ):
            asm = json.loads(json.dumps(self.KNIGHT))
            asm["States"][-1].update(change)
            with self.assertRaises(Refused):
                asm_states(asm, self.PARAMS)
        with self.assertRaises(Refused):
            asm_states(self.KNIGHT, REMAPPING)

    def test_a_selector_over_a_selector_or_sequence_is_refused(self):
        for kind in ("Selector", "Sequence"):
            asm = json.loads(json.dumps(self.KNIGHT))
            asm["States"].append({"Type": kind, "Name": "Inner", "SubStates": ["IdleBasic"], "SwitchValues": [0]})
            asm["States"][-2]["SubStates"] = ["IdleBasic", "Inner"]
            with self.assertRaises(Refused):
                asm_states(asm, self.PARAMS)

    def test_a_random_state_keeps_its_sub_states_in_order_with_repeats_and_bakes_each(self):
        asm = {
            "DefaultState": "Idle",
            "States": [
                {"Type": "AnimClip", "Name": "Idle", "Animation": "i"},
                {"Type": "AnimClip", "Name": "Attack_02", "Animation": "a2", "Events": [{"Event": "Marker", "Name": "action_frame", "Frame": 10}]},
                {"Type": "AnimClip", "Name": "Attack_01", "Animation": "a1 | u", "BaseSpeed": 1.3},
                {"Type": "Random", "Name": "Attack", "SubStates": ["Attack_01", "Attack_02", "Attack_01"]},
            ],
        }
        states = asm_states(asm, REMAPPING)
        self.assertEqual(sorted(states), ["Attack", "Attack_01", "Attack_02", "Idle"])
        self.assertEqual(states["Attack"]["random"], ["Attack_01", "Attack_02", "Attack_01"])
        self.assertNotIn("clip", states["Attack"])
        self.assertEqual(states["Attack_01"]["clip"], "a1")
        self.assertEqual(states["Attack_01"]["baseSpeed"], 1.3)
        self.assertEqual(states["Attack_02"]["markers"], {"action_frame": 10})

    def test_a_random_state_over_anything_but_clips_is_refused(self):
        asm = {
            "DefaultState": "Idle",
            "States": [
                {"Type": "AnimClip", "Name": "Idle", "Animation": "i"},
                {"Type": "Sequence", "Name": "Combo", "SubStates": ["Idle"]},
                {"Type": "Random", "Name": "Attack", "SubStates": ["Idle", "Combo"]},
            ],
        }
        with self.assertRaises(Refused):
            asm_states(asm, REMAPPING)

    def test_a_looping_random_state_is_refused(self):
        asm = {"DefaultState": "Idle", "States": [{"Type": "AnimClip", "Name": "Idle", "Animation": "i"}, {"Type": "Random", "Name": "Attack", "Loop": True, "SubStates": ["Idle"]}]}
        with self.assertRaises(Refused):
            asm_states(asm, REMAPPING)

    def test_a_random_state_with_no_sub_states_or_a_missing_one_is_refused(self):
        for subs in ([], ["Gone"]):
            asm = {"DefaultState": "Idle", "States": [{"Type": "AnimClip", "Name": "Idle", "Animation": "i"}, {"Type": "Random", "Name": "Attack", "SubStates": subs}]}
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


class ActorRow(unittest.TestCase):
    """The row's columns an actor carries; IngamePathfindVisible only where set
    (docs/findings/state-clips.md)."""

    def test_ingame_pathfind_visible_is_carried_only_where_set(self):
        self.assertIs(actor_row({"IngamePathfindVisible": True}, "p", {}, {})["ingamePathfindVisible"], True)
        self.assertNotIn("ingamePathfindVisible", actor_row({}, "p", {}, {}))
        self.assertNotIn("ingamePathfindVisible", actor_row({"IngamePathfindVisible": False}, "p", {}, {}))

    def test_a_row_with_a_shield_is_marked_for_the_equip_state_asm(self):
        self.assertIs(actor_row({"ShieldHitpoints": 200}, "p", {}, {})["equipShield"], True)
        self.assertNotIn("equipShield", actor_row({"ShieldHitpoints": 0}, "p", {}, {}))
        self.assertNotIn("equipShield", actor_row({}, "p", {}, {}))

    def test_the_timing_columns_are_carried(self):
        row = {"FlyingHeight": 2000, "HitSpeed": 1200, "LoadTime": 700, "DeployTime": 1000}
        self.assertEqual(
            actor_row(row, "p", {}, {}),
            {"prefab": "p", "flyingHeight": 2000, "hitSpeedMs": 1200, "loadTimeMs": 700, "deployTimeMs": 1000},
        )


class AttackSequences(unittest.TestCase):
    REMAP = {"0": "Walk", "1": "Idle", "2": "Attack", "6": "Attack2", "7": "Attack3", "8": "Attack4"}

    def states(self, *names, frame=13):
        return {name: {"clip": "c/" + name, "markers": {"action_frame": frame}} for name in names}

    def test_a_row_drawn_by_its_sequence_keeps_its_entries_in_order(self):
        row = {"AttackSequence": [0, 1, 2, 3]}
        states = self.states("Attack", "Attack2", "Attack3", "Attack4")
        self.assertEqual(attack_sequence(row, states, self.REMAP), [0, 1, 2, 3])

    def test_no_sequence_one_entry_or_no_slot_6_or_7_state_is_not_drawn_by_it(self):
        states = self.states("Attack", "Attack2")
        self.assertIsNone(attack_sequence({}, states, self.REMAP))
        self.assertIsNone(attack_sequence({"AttackSequence": [1]}, states, self.REMAP))
        self.assertIsNone(attack_sequence({"AttackSequence": [0, 3]}, self.states("Attack", "Attack4"), self.REMAP))

    def test_an_entry_past_3_picks_the_attacks_own_slot(self):
        states = self.states("Attack", "Attack2")
        self.assertEqual(attack_sequence({"AttackSequence": [1, 4]}, states, self.REMAP), [1, 4])

    def test_a_step_whose_state_is_missing_random_or_untimed_is_refused(self):
        row = {"AttackSequence": [0, 1, 2]}
        missing = self.states("Attack", "Attack2")
        random = dict(self.states("Attack", "Attack2"), Attack3={"random": ["Attack"], "markers": {}})
        untimed = dict(self.states("Attack", "Attack2"), **self.states("Attack3", frame=0))
        for states in (missing, random, untimed):
            with self.assertRaises(Refused):
                attack_sequence(row, states, self.REMAP)

    def test_a_later_step_with_no_marker_at_all_is_kept_and_a_first_one_refused(self):
        # The hero Electro Wizard's ability attacks: the client never switches to such a step.
        unmarked = dict(self.states("Attack"), Attack2={"clip": "c/Attack2", "markers": {}}, Attack3={"clip": "c/Attack2", "markers": {}})
        self.assertEqual(attack_sequence({"AttackSequence": [0, 1, 2]}, unmarked, self.REMAP), [0, 1, 2])
        with self.assertRaises(Refused):
            attack_sequence({"AttackSequence": [1, 0]}, unmarked, self.REMAP)

    def test_a_first_step_visual_hit_speed_other_than_the_hit_speed_is_refused(self):
        states = dict(self.states("Attack"), Attack2={"clip": "c/Attack2", "markers": {}})
        row = {"AttackSequence": [0, 1], "HitSpeed": 1800, "AttackSequenceList": [{"VisualHitSpeed": 1800}, {}]}
        self.assertEqual(attack_sequence(row, states, self.REMAP), [0, 1])
        with self.assertRaises(Refused):
            attack_sequence(dict(row, AttackSequenceList=[{"VisualHitSpeed": 1200}, {}]), states, self.REMAP)

    def test_a_step_that_is_a_selector_is_drawn_when_each_entry_is_a_timed_clip(self):
        # The evolved Angry Barbarians': Attack is a Selector on PropState over two timed clips.
        row = {"AttackSequence": [0, 1]}
        timed = self.states("Attack_Origin", "Attack_Prop", "Attack2")
        selector = {"selector": [{"value": 0, "state": "Attack_Origin"}, {"value": 1, "state": "Attack_Prop"}], "markers": {}}
        self.assertEqual(attack_sequence(row, dict(timed, Attack=selector), self.REMAP), [0, 1])
        untimed = dict(timed, Attack=selector, **self.states("Attack_Prop", frame=0))
        entering_random = dict(timed, Attack=selector, Attack_Prop={"random": ["Attack2"], "markers": {}})
        for states in (untimed, entering_random):
            with self.assertRaises(Refused):
                attack_sequence(row, states, self.REMAP)

    def test_a_row_timed_by_attack_state_count_or_resetting_its_timer_is_refused(self):
        states = self.states("Attack", "Attack2")
        for extra in ({"AttackStateCount": 2}, {"ResetHitTimerWhenNoTarget": True}):
            with self.assertRaises(Refused):
                attack_sequence(dict({"AttackSequence": [0, 1]}, **extra), states, self.REMAP)

    def test_a_sequence_that_is_not_a_list_of_entries_is_refused(self):
        for order in ([0, -1], [0, "1"], [True, 1], "0,1"):
            with self.assertRaises(Refused):
                attack_sequence({"AttackSequence": order}, self.states("Attack", "Attack2"), self.REMAP)


class ReleaseMarker(unittest.TestCase):
    REMAP = {"0": "Walk", "1": "Idle", "2": "Attack"}

    def test_the_release_is_action_frame_else_action_frame1(self):
        self.assertEqual(release_frame({"action_frame": 13, "action_frame1": 10}), 13)
        self.assertEqual(release_frame({"action_frame1": 10}), 10)
        self.assertEqual(release_frame({"action_frame2": 7}), 0)

    def test_a_sequence_step_timed_by_action_frame1_passes(self):
        states = {"Attack": {"clip": "a", "markers": {"action_frame": 13}}, "Attack2": {"clip": "b", "markers": {"action_frame1": 10}}}
        remap = dict(self.REMAP, **{"6": "Attack2"})
        self.assertEqual(attack_sequence({"AttackSequence": [0, 1]}, states, remap), [0, 1])

    def test_a_kamikaze_row_whose_attack_has_no_action_frame_is_refused(self):
        states = {"Attack": {"clip": "a", "markers": {"action_frame1": 10}}}
        check_release({}, states, self.REMAP)
        check_release({"Kamikaze": True}, {"Attack": {"clip": "a", "markers": {"action_frame": 10}}}, self.REMAP)
        with self.assertRaises(Refused):
            check_release({"Kamikaze": True}, states, self.REMAP)


if __name__ == "__main__":
    unittest.main()
