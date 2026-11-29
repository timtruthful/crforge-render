#!/usr/bin/env python3
"""Bakes the 3D actors the renderer draws from the raw game package (ACTORS).

Reads the asset split (`innerApk` in version.properties) out of the XAPK into a work file, as the
roster's bake does, and never runs anything from it. For each actor it walks the game's own data
(docs/findings/3d-pipeline.md and docs/findings/3d-first-actor.md):

  csv_logic row            PrefabAsset
  assets.scdb prefab       the model node's place and scale, its model, its material overrides and
                           its ASM
  .rmat (FlatBuffer)       each material override through its parent chain: shader and textures
                           (docs/findings/3d-more-actors.md, "Material overrides")
  assets.scdb ASM          the states, their clips, Loop, blend times and event frames
  sc3d .glb (FLA2 + BIN)   the skinned meshes, skeleton and each clip's keyframes
  .ktx (KTX2, ASTC)        the diffuse texture each of the model's materials names
  client_globals           the actor environment (camera and light) and the AnimState remapping

The game's .glb files keep their structure in an `FLA2` FlatBuffer chunk that standard glTF readers
do not read. gltf-combiner (danila-schelkov, GPL-3.0) turns a model and a clip into a standard glTF
2.0 file. It is fetched at a pinned commit, checked against the lock's sha256, and run as its own
Python process in the work folder: this bake never imports it, nothing links it, and neither it nor
its source is in this repository or in the plugin's jar. Everything after that is read here from the
standard glTF it writes.

Writes under <out>:

  3d/<actor>.json   mesh and its parts, skeleton, each ASM state's clip as one local pose per frame,
                    the camera, the light and where each value came from
  3d/<actor>_<material>_diffuse.png   one per material the model's meshes use
  3d-manifest.json  versions, every source's hash, every output's hash, and what was not baked

The output is deterministic: the same package gives the same bytes. The source hashes and the
converter's archive must equal the lock's, or the bake is refused.

Usage: bake_3d.py --xapk <file> --out <dir> --work <dir> --lock <file> [--write-lock]
"""
import argparse
import hashlib
import json
import math
import os
import shutil
import sqlite3
import struct
import subprocess
import sys
import tarfile
import urllib.request
import zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import texture2ddecoder
from PIL import Image

from bake_roster import DATA_VERSION, INNER_APK, Refused, Rows, attack_order, number, short_sha, truthy, unpack, write_json

# The actors this bake draws: the first (docs/findings/3d-first-actor.md), then the forms that need
# nothing more than several meshes on one skin and the rest-pose face rule, then the forms whose attack
# is a Random state, then the forms whose attacks follow their row's attack sequence, then the hero
# Wizard, whose wings are effect materials, then the hero Mega Minion, whose attack is timed by its
# action_frame1, then the hero Elite Archer, whose attacks hide the arrow until the state changes,
# then the hero Knight, whose states are Selectors on EquipState, then the heroes whose material
# overrides lay a normal map over the embedded material, three of them with suffix-named sides, then
# the evolved Angry Barbarians and the hero Barbarian Barrel, whose states are Selectors on PropState,
# the value the battle sets, then the hero Electro Wizard, whose ability attacks have no release
# marker, so the client never switches to them, then the hero Dark Prince on foot and its mount,
# which its ability makes, the prince's states hiding its shield from before their clips' start,
# then the mounted hero Dark Prince, whose rhino is a rider its prefab hangs on a mount point
# (bake_riders), then the rows whose IK point holds their Root, so they never turn (ik_point), and the
# hero Wizard in flight, its model node tilted (docs/findings/3d-more-actors.md, "How the client turns
# a 3D actor"). Every other 3D form is refused by a gate here or
# is left out for a reason that page lists.
ACTORS = (
    "MinionGiant",
    "ElectroGiant_EV1",
    "IceWizardHero",
    "IceWizardHeroFloatingCube",
    "TombstoneHeroSkeleton",
    "ValkyrieHero",
    "Ronin",
    "GoblinHero",
    "GoblinHero_Base",
    "Goblin_dummy",
    "Giant_EV1",
    "BerserkerHero",
    "BerserkerHero_BearForm",
    "BowlerHero",
    "WizardHero",
    "MegaMinionHero",
    "EliteArcherHero",
    "KnightHero",
    "GiantHero",
    "MusketeerHero",
    "MiniPekkaHero",
    "IceGolemiteHero",
    "AngryBarbarian_EV1",
    "AngryBarbarian_EV1_2",
    "BarbLogBarbarianHero",
    "BarbLogBarbarianHeroNaked",
    "ElectroWizardHero",
    "DarkPrinceHero_Walking",
    "DarkPrinceHero_Mount",
    "DarkPrinceHero",
    "EliteArcherHero_Dummy",
    "IceWizardHero_IceCube",
    "WizardHero_air",
    "TombstoneHero_visual_dummy",
    "GoblinHero_Flag_Building",
)

# Rows whose prefab holds no model node (the hero Tombstone's building and its passive monster):
# the client loads the prefab and draws nothing of it, so the plugin draws no stand-in for them
# (docs/findings/3d-more-actors.md, "No model node"). Each is checked to have none.
MODELLESS = (
    "TombstoneHero",
    "TombstoneHero_Monster_Passive",
)

GLOBALS = "assets/csv_client/client_globals.csv"
SCDB = "assets/assets.scdb"
ENV_GLOBAL = "VANILLA_3D_ACTOR_ENV"
REMAP_GLOBAL = "VANILLA_3D_ACTOR_ANIMATION_REMAPPING"

# An attacking unit's AnimState slot by its row's attack sequence (docs/findings/3d-more-actors.md,
# "Attack sequences", read in client 16.402.20): the entry of AttackSequence at the battle's sequence
# index picks slot 5 + entry when it is 1 to 3 (Attack2 to Attack4), and the attack's own slot 2
# otherwise.
ATTACK_SLOT = 2
SEQUENCE_SLOTS = {1: 6, 2: 7, 3: 8}

# The animation parameters a Selector is baked on (docs/findings/3d-more-actors.md, "Selector",
# read in client 16.402.20). EquipState: the client builds, for a row with a shield, a second ASM
# whose EquipState is 1 beside the first's 0, and shows the second while the unit's shield is above
# 0. PropState: the battle's ActionSetAnimationModifier sets it, and the presentation API tells
# each entity's value (crforge fork PR #17, API 1.4).
EQUIP_PARAMETER = "EquipState"
PROP_PARAMETER = "PropState"

# Prefab components, by the objectType the census in docs/provenance/3d-pipeline.md read.
MODEL_COMPONENT = 5001
ASM_COMPONENT = 5003
LIGHT_COMPONENT = 5007
CAMERA_COMPONENT = 5011
# A model node's mount points: each names a bone and a prefab (its `Rider`) the client hangs there
# (the hero Dark Prince's rhino, the hero Berserker's bear mask; bake_riders).
MOUNT_COMPONENT = 5022
# A model node's IK points: each names a bone whose rotation the IK component sets each update
# (ik_point; docs/findings/3d-more-actors.md, "How the client turns a 3D actor").
IK_COMPONENT = 5020

# KTX2 (Khronos KTX 2.0 specification, section 3): identifier, then nine uint32 fields, then the
# index, then one (offset, length, uncompressed length) triple of uint64 per level.
KTX2_IDENTIFIER = b"\xabKTX 20\xbb\r\n\x1a\n"
# vkFormat to ASTC block size (Vulkan VkFormat): 157 to 184 run 4x4 to 12x12, UNORM then SRGB.
ASTC_FORMATS = {
    157: (4, 4), 158: (4, 4), 159: (5, 4), 160: (5, 4), 161: (5, 5), 162: (5, 5), 163: (6, 5), 164: (6, 5),
    165: (6, 6), 166: (6, 6), 167: (8, 5), 168: (8, 5), 169: (8, 6), 170: (8, 6), 171: (8, 8), 172: (8, 8),
}

GLB_MAGIC = b"glTF"
CHUNK_JSON = b"JSON"
CHUNK_BIN = b"BIN\x00"
COMPONENT = {5120: "b", 5121: "B", 5122: "h", 5123: "H", 5125: "I", 5126: "f"}
WIDTH = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT4": 16}
# glTF 2.0, "Animations": normalized integers map to [-1, 1] or [0, 1].
NORMALIZER = {5120: 127.0, 5121: 255.0, 5122: 32767.0, 5123: 65535.0}

DECIMALS = 6
# A clip's keyframes are on its frames when each time is within this of k / fps.
FRAME_TOLERANCE = 1e-4
# The rates a clip's keys are read at, the first its keys all sit on: 214 of the package's 216
# clips at 30, and the hero Barbarian Barrel's roll at 24 (docs/findings/3d-pipeline.md, W-13).
CLIP_RATES = (30, 24)
# A left and right joint pair counts towards the face when it spans at least this on the ground, in
# model units, and every pair must lie within this many degrees of their mean.
FACE_MIN_SPAN = 0.01
FACE_TOLERANCE_DEGREES = 1.0
CONVERTER_TIMEOUT = 300
# The one material blendMode drawn: every material of the baked actors has it. It is "opaque" in
# client 16.402.20's blend modes (docs/findings/3d-more-actors.md, "Several meshes"); a material with
# another is refused.
DRAWN_BLEND_MODE = 4

# A .rmat is a FlatBuffer with no schema in the package. Its fields were read from all 1,900 of them
# and from client 16.402.20's parser, FUN_013c5bac (docs/findings/3d-more-actors.md, "Material
# overrides" and "The hero Wizard's wings"). The root table: the parent .rmat's path (the client
# builds the material over that base material), the variables, the shader (read only from a .rmat
# with no parent), and field 6, the blend mode: the client maps it through its own tables into
# the material's blend factors, and a .rmat without it is drawn with blending off.
# Each variable is a table of its name, a type byte and a value table: a float (1), a vector of 2
# to 4 floats (2 to 4), a texture (6: its path, empty where a base material only declares the slot,
# and two sampler numbers) or a bool (7). A value the table leaves out is 0.
RMAT_PARENT = 1
RMAT_VARIABLES = 2
RMAT_SHADER = 5
RMAT_BLEND = 6
# Field 7, the cull mode (client 16.402.20's parser sets it on the material, FUN_01416a74; its GL
# state code culls none for 0, front faces for 1 and back faces for 2, FUN_015786dc): unstated, 2.
RMAT_CULL = 7
RMAT_DEFAULT_CULL = 2
CULL_MODES = {0: "none", 1: "front", 2: "back"}
VARIABLE_NAME = 0
VARIABLE_TYPE = 1
VARIABLE_VALUE = 2
FLOAT_VARIABLE = 1
VECTOR_VARIABLES = {2: 2, 3: 3, 4: 4}
TEXTURE_VARIABLE = 6
BOOL_VARIABLE = 7
# A .rmat's field 6 as client 16.402.20 maps it (FUN_013c5bac, through its tables at 0x443908,
# 0x443940 and 0x443924): 5 adds the colour times its alpha over what is drawn times one minus it,
# and 6 adds the colour times its alpha onto it. These two are the blends an effect material is
# drawn with; another is refused.
EFFECT_BLENDS = {5: "alpha", 6: "additive_alpha"}
# The blends an uber_pbr material is drawn with (docs/findings/3d-more-actors.md, "Alpha uber_pbr"):
# 5 only, the one a baked row reaches (the hero Berserker's bear mask). Its shader's alpha is the
# diffuse texture's alpha, without FRESNEL (sc3d/shaders/uber_pbr.frag.shader, all 256 variants);
# with FRESNEL a Fresnel term is added to it, which is not drawn, so a blended uber_pbr material
# that sets enableFresnel is refused.
UBER_BLENDS = {5: "alpha"}
# The effect shader drawn, with its uniforms as its fragment shader declares them, each with the
# number of floats it holds, and the texture slots each of its keywords samples
# (sc3d/shaders/vfx_mask2.frag.shader; docs/findings/3d-more-actors.md, "The hero Wizard's wings").
EFFECT_SHADER = "vfx_mask2"
EFFECT_UNIFORMS = {
    "mainTex_UV": 4,
    "main_speedxy": 2,
    "mainColor": 4,
    "maskTex_UV": 4,
    "mask_speedxy_pow_mul": 4,
    "mask_rgba_selector": 4,
    "distortionTex_UV": 4,
    "dist_speedxy_wmain_wmask": 4,
    "dist_rgba_selector": 4,
    "dissolveTex_UV": 4,
    "disv_speedxy": 2,
    "disv_rgba_selector": 4,
    "disv_amount": 1,
    "disv_edge_hardness": 1,
}
EFFECT_SLOTS = {"always": ("mainTex", "maskTex"), "distortion": ("distortionTex",), "dissolve": ("dissolveTex",), "mask2Dissolve": ("maskTex2",)}
# The one shader drawn: the one the embedded materials of every baked actor name.
DRAWN_SHADER = "uber_pbr"
# Longer than any chain in the package (three .rmat files); a longer one is refused as a likely loop.
RMAT_CHAIN_LIMIT = 8


# --- Pure readers: no package, no files ------------------------------------------------------------


def read_glb(data):
    """A binary glTF's JSON and BIN chunks (glTF 2.0, "GLB File Format Specification")."""
    magic, version, length = struct.unpack_from("<4sII", data, 0)
    if magic != GLB_MAGIC or version != 2:
        raise Refused("not a glTF 2.0 binary")
    at, chunks = 12, {}
    while at < min(length, len(data)):
        size, kind = struct.unpack_from("<I4s", data, at)
        chunks[kind] = data[at + 8 : at + 8 + size]
        at += 8 + size
    if CHUNK_JSON not in chunks:
        raise Refused("a glTF binary with no JSON chunk")
    return json.loads(chunks[CHUNK_JSON]), chunks.get(CHUNK_BIN, b"")


def accessor(gltf, binary, index):
    """An accessor's elements as tuples of floats, normalized integers mapped as glTF says."""
    spec = gltf["accessors"][index]
    view = gltf["bufferViews"][spec["bufferView"]]
    kind = COMPONENT[spec["componentType"]]
    width = WIDTH[spec["type"]]
    size = struct.calcsize("<" + kind)
    stride = view.get("byteStride") or width * size
    start = view.get("byteOffset", 0) + spec.get("byteOffset", 0)
    scale = NORMALIZER.get(spec["componentType"]) if spec.get("normalized") else None
    out = []
    for element in range(spec["count"]):
        values = struct.unpack_from("<%d%s" % (width, kind), binary, start + element * stride)
        if scale is not None:
            values = tuple(max(-1.0, v / scale) for v in values)
        out.append(values)
    return out


def read_rmat(data):
    """A .rmat's parent, shader, field 6, texture variables and other values (see RMAT_PARENT): a
    float as a number, a vector as a list, a bool as a bool. A FlatBuffer that does not read as one
    is refused."""

    def u32(at):
        if at < 0:
            raise Refused("an offset before the start")
        return struct.unpack_from("<I", data, at)[0]

    def fields(table):
        vtable = table - struct.unpack_from("<i", data, table)[0]
        if vtable < 0 or table < 0:
            raise Refused("a table before the start")
        size = struct.unpack_from("<H", data, vtable)[0]
        found = {}
        for index in range((size - 4) // 2):
            offset = struct.unpack_from("<H", data, vtable + 4 + 2 * index)[0]
            if offset:
                found[index] = table + offset
        return found

    def string(at):
        start = at + u32(at)
        length = u32(start)
        if start + 4 + length > len(data):
            raise Refused("a string past the end")
        return data[start + 4 : start + 4 + length].decode("utf-8")

    def referenced(at):
        return at + u32(at)

    def f32(value, index):
        return rounded(struct.unpack_from("<f", data, value[index])[0]) if index in value else 0.0

    try:
        root = fields(u32(0))
        textures, values = {}, {}
        if RMAT_VARIABLES in root:
            vector = referenced(root[RMAT_VARIABLES])
            for element in range(u32(vector)):
                variable = fields(referenced(vector + 4 + 4 * element))
                if variable.get(VARIABLE_TYPE) is None:
                    continue
                kind = data[variable[VARIABLE_TYPE]]
                name = string(variable[VARIABLE_NAME])
                value = fields(referenced(variable[VARIABLE_VALUE])) if VARIABLE_VALUE in variable else {}
                if kind == TEXTURE_VARIABLE:
                    textures[name] = string(value[0]) if 0 in value else ""
                elif kind == FLOAT_VARIABLE:
                    values[name] = f32(value, 0)
                elif kind in VECTOR_VARIABLES:
                    values[name] = [f32(value, index) for index in range(VECTOR_VARIABLES[kind])]
                elif kind == BOOL_VARIABLE:
                    values[name] = 0 in value and data[value[0]] != 0
        return {
            "parent": string(root[RMAT_PARENT]) if RMAT_PARENT in root else None,
            "shader": string(root[RMAT_SHADER]) if RMAT_SHADER in root else None,
            "blend": u32(root[RMAT_BLEND]) if RMAT_BLEND in root else None,
            "cull": u32(root[RMAT_CULL]) if RMAT_CULL in root else None,
            "textures": dict(sorted(textures.items())),
            "values": dict(sorted(values.items())),
        }
    except (struct.error, IndexError, KeyError, UnicodeDecodeError) as error:
        raise Refused("a .rmat that does not read as a material: %s" % error) from None


def resolve_rmat(path, read):
    """A material override's .rmat through its parent chain (docs/findings/3d-pipeline.md, P-005):
    the shader the chain names, each field 6 it states, the blend mode the client draws it with (the
    first .rmat's field 6: client 16.402.20 sets it from the .rmat it parses, not from the base
    material, and none is blending off), and each texture slot's path and each other value from the
    nearest .rmat that states it. read takes a package path and gives its bytes."""
    chain, shader, blends, textures, values, blend, cull = [], None, [], {}, {}, None, None
    while path is not None:
        if path in chain or len(chain) == RMAT_CHAIN_LIMIT:
            raise Refused("the .rmat chain from %s does not end" % chain[0])
        chain.append(path)
        material = read_rmat(read(path))
        if len(chain) == 1:
            # The parser sets the blend and the cull mode from the .rmat it parses, each with its
            # default when unstated, after building over the base (FUN_013c5bac).
            blend = material["blend"]
            cull = RMAT_DEFAULT_CULL if material["cull"] is None else material["cull"]
        if material["shader"] is not None and shader is None:
            shader = material["shader"]
        if material["blend"] is not None:
            blends.append(material["blend"])
        for slot, texture in material["textures"].items():
            textures.setdefault(slot, texture)
        for name, value in material["values"].items():
            values.setdefault(name, value)
        path = "assets/" + material["parent"] if material["parent"] else None
    return {
        "chain": chain,
        "shader": shader,
        "blends": blends,
        "blend": blend,
        "cull": cull,
        "textures": dict(sorted(textures.items())),
        "values": dict(sorted(values.items())),
    }


def check_override(resolved):
    """Refuses a resolved override that would not be drawn as the game draws it. An uber_pbr
    override is laid over the mesh's embedded material (overlay_textures) and drawn opaque, or, where
    its first .rmat states field 6, blended by it, which must be one of UBER_BLENDS, without
    FRESNEL; a field 6 stated only further up the chain is not the client's blend, and is refused as
    a check on that reading (no override has one). A vfx_mask2 override is used as it is, and drawn
    with its blend mode, which must be one of EFFECT_BLENDS. Any other shader is refused."""
    source = resolved["chain"][0]
    if resolved["shader"] == EFFECT_SHADER:
        if resolved["blend"] not in EFFECT_BLENDS:
            raise Refused("the effect material override %s has blend mode %s, not one drawn" % (source, resolved["blend"]))
        return
    if resolved["shader"] != DRAWN_SHADER:
        raise Refused("the material override %s resolves to shader %s" % (source, resolved["shader"]))
    if resolved["blends"] and (resolved["blend"] not in UBER_BLENDS or len(resolved["blends"]) != 1):
        raise Refused("the material override %s states field 6, the blend mode, %s" % (source, resolved["blends"]))
    if resolved["blend"] is not None and resolved["values"].get("enableFresnel"):
        raise Refused("the blended material override %s sets enableFresnel, which adds to its alpha" % source)


def effect_material(resolved):
    """A vfx_mask2 override as the plugin draws it: its blend mode, the keywords that pick the
    shader's variant, each uniform, and the texture each slot the variant samples is drawn with.

    The keywords are taken from the material's bools by their names (believed: no mapping of the
    bools to the shader's keywords was found in the package or the client): COLOR_AS_ALPHA from
    color_as_alpha, DISSOLVE from enableDissolve, MASK_2_DISSOVE from enableMask2Dissolve, and
    DISTORTION, which no bool names, where the chain gives distortionTex a texture. A billboard
    (enableBillboard) is refused. A uniform the chain does not state, or a texture slot the variant
    samples that it gives no texture, is refused."""
    source, values, textures = resolved["chain"][0], resolved["values"], resolved["textures"]
    if values.get("enableBillboard"):
        raise Refused("the effect material override %s is a billboard" % source)
    keywords = {
        "colorAsAlpha": bool(values.get("color_as_alpha")),
        "distortion": bool(textures.get("distortionTex")),
        "dissolve": bool(values.get("enableDissolve")),
        "mask2Dissolve": bool(values.get("enableDissolve")) and bool(values.get("enableMask2Dissolve")),
    }
    uniforms = {}
    for name, size in EFFECT_UNIFORMS.items():
        value = values.get(name)
        value = [value] if isinstance(value, float) else value
        if not isinstance(value, list) or len(value) != size:
            raise Refused("the effect material override %s gives %s no value of %d floats" % (source, name, size))
        uniforms[name] = value
    slots = {}
    for keyword, needs in EFFECT_SLOTS.items():
        if keyword != "always" and not keywords[keyword]:
            continue
        for slot in needs:
            if not textures.get(slot):
                raise Refused("the effect material override %s gives %s no texture" % (source, slot))
            slots[slot] = textures[slot].split("#")[0]
    return {
        "blend": EFFECT_BLENDS[resolved["blend"]],
        "cull": CULL_MODES[resolved["cull"]],
        "keywords": keywords,
        "uniforms": uniforms,
        "textures": dict(sorted(slots.items())),
    }


def overlay_textures(resolved, embedded):
    """The texture slots of an uber_pbr override laid over the mesh's embedded material, as client
    16.402.20 does (docs/findings/3d-more-actors.md, "Material overrides"): each slot the override's
    chain gives a path keeps it, and each it leaves empty or does not declare takes the embedded
    material's. embedded is the embedded material's SC_shader texture slots."""
    slots = {slot: path for slot, path in embedded.items() if path}
    slots.update({slot: path for slot, path in resolved["textures"].items() if path})
    return dict(sorted(slots.items()))


def rounded(value):
    value = round(float(value), DECIMALS)
    return 0.0 if value == 0 else value


def normalized(quaternion):
    """A quaternion at unit length. Scaling one by a positive number leaves its rotation unchanged,
    so this is exact: the converter writes constant rotation tracks as raw int16 values, 32,767 times
    too long (docs/findings/3d-first-actor.md, "Clips")."""
    length = math.sqrt(sum(v * v for v in quaternion))
    if length == 0:
        raise Refused("a zero rotation")
    return tuple(v / length for v in quaternion)


def ktx2_level0(data):
    """A KTX2 texture's vkFormat, size and level 0 bytes; refuses supercompression."""
    if data[:12] != KTX2_IDENTIFIER:
        raise Refused("not a KTX2 file")
    vk_format, _, width, height, depth, layers, faces, levels, scheme = struct.unpack_from("<9I", data, 12)
    if scheme != 0:
        raise Refused("KTX2 supercompression %d" % scheme)
    if depth > 1 or layers > 1 or faces != 1:
        raise Refused("a KTX2 texture that is not one 2D image")
    offset, length, _ = struct.unpack_from("<QQQ", data, 80)
    return vk_format, width, height, data[offset : offset + length]


def decode_ktx2(data):
    """Level 0 of an ASTC KTX2 texture as RGBA, and whether its format is sRGB."""
    vk_format, width, height, payload = ktx2_level0(data)
    block = ASTC_FORMATS.get(vk_format)
    if block is None:
        raise Refused("vkFormat %d is not ASTC" % vk_format)
    blocks = -(-width // block[0]) * -(-height // block[1])
    if len(payload) != blocks * 16:
        raise Refused("vkFormat %d: %d bytes, %d expected" % (vk_format, len(payload), blocks * 16))
    raw = texture2ddecoder.decode_astc(payload, width, height, block[0], block[1])
    image = Image.frombuffer("RGBA", (width, height), raw, "raw", "BGRA", 0, 1).copy()
    return image, vk_format % 2 == 0


def asset_name(reference):
    """An scdb reference's path, without the " | uuid" after it."""
    return reference.split("|")[0].strip()


def geometry_overrides(model_component):
    """A model component's `Geometries`: each names a geometry (`Name`, and `GeomIndex`, absent for
    0) and the `MaterialOverride` .rmat it is drawn with (docs/findings/3d-more-actors.md, "Material
    overrides"). One override a geometry."""
    overrides = []
    for geometry in model_component.get("Geometries", []):
        if not geometry.get("Name") or not geometry.get("MaterialOverride"):
            raise Refused("a Geometries entry without a Name and a MaterialOverride")
        overrides.append(
            {
                "geomIndex": int(geometry.get("GeomIndex", 0)),
                "name": geometry["Name"],
                "material": asset_name(geometry["MaterialOverride"]),
            }
        )
    if len({o["geomIndex"] for o in overrides}) != len(overrides):
        raise Refused("two material overrides for one geometry")
    return sorted(overrides, key=lambda o: o["geomIndex"])


def prefab_parts(prefab):
    """The model node's transform, model, material overrides and ASM, from a battle prefab's node tree."""
    found = []

    def walk(node, depth=0):
        components = {c.get("objectType"): c for c in node.get("components", [])}
        if MODEL_COMPONENT in components:
            if depth != 1:
                # Only the model node's own place, turn and scale are baked, under the root.
                raise Refused("a model node that is not a child of the prefab's root")
            part = {
                "node": node.get("name"),
                "pos": [rounded(v) for v in node.get("pos", [0, 0, 0])],
                "rot": [rounded(v) for v in node.get("rot", [0, 0, 0])],
                "scl": [rounded(v) for v in node.get("scl", [1, 1, 1])],
                "model": asset_name(components[MODEL_COMPONENT]["Model"]),
                "asm": asset_name(components[ASM_COMPONENT]["AsmAsset"]) if ASM_COMPONENT in components else None,
            }
            overrides = geometry_overrides(components[MODEL_COMPONENT])
            if overrides:
                part["overrides"] = overrides
            if IK_COMPONENT in components:
                part["ikPoints"] = components[IK_COMPONENT].get("IkPoints", [])
            found.append(part)
        for child in node.get("children", []):
            walk(child, depth + 1)

    root = prefab["data"]
    if any(v != 0 for v in root.get("pos", [0, 0, 0]) + root.get("rot", [0, 0, 0])) or root.get("scl", [1, 1, 1]) != [1, 1, 1]:
        raise Refused("a prefab root that is not at the origin")
    walk(root)
    if len(found) != 1:
        raise Refused("%d model nodes in a prefab, one expected" % len(found))
    part = found[0]
    if part["asm"] is None:
        raise Refused("a model with no ASM")
    return part


def ik_point(part, model):
    """What the prefab's IK point does to the model, or None for a model node with none
    (docs/findings/3d-more-actors.md, "How the client turns a 3D actor"; client 16.402.20).

    The 3D visual object's update hands the facing turn (0, 0, -a) to the model's IK component, for
    its points of IKBone 0, in place of turning the prefab's root (FUN_00e11fe0, FUN_008d9ce4). A
    point with IkHasConstraint clamps that turn about its ConstraintCenterEuler by its pitch, roll and
    yaw limits (FUN_008d9efc), and the IK update sets the bone's rotation in the pose to the result
    each update, over the clip's (FUN_008d9b74). With every limit unstated (Believed 0, the struct's
    default) the bone is held at the centre whatever the turn, so the prefab stands as authored and
    does not turn. Drawn: one such point on a bone of the model, its centre (0, 0, 0). Any other IK
    point is refused: an unconstrained one aims its bone at the turn under its parent's world
    rotation (the hero Musketeer's turret), and limits or a centre turn are not drawn."""
    points = part.get("ikPoints")
    if points is None:
        return None
    if len(points) != 1:
        raise Refused("%d IK points on a model node, one drawn" % len(points))
    point = points[0]
    if point.get("IKBone", 0) != 0:
        raise Refused("an IK point of IKBone %s" % point.get("IKBone"))
    if not point.get("IkHasConstraint", False):
        raise Refused("an IK point with no constraint, which aims its bone at the turn")
    if any(point.get(limit, 0) != 0 for limit in ("LocalPitchLimit", "LocalRollLimit", "LocalYawLimit")):
        raise Refused("an IK point whose constraint has limits")
    if any(v != 0 for v in point.get("ConstraintCenterEuler", [0, 0, 0])):
        raise Refused("an IK point whose constraint centre is turned")
    bone = point.get("IkBoneName", "")
    if [node["name"] for node in model["nodes"]].count(bone) != 1:
        raise Refused("the model has no one bone %s for its IK point" % bone)
    return {"bone": bone, "rotation": [0.0, 0.0, 0.0, 1.0], "turns": False}


def mount_points(prefab):
    """Each mount point of a prefab's nodes: the bone it names and the prefab hung there, in tree
    order (docs/findings/3d-more-actors.md, "Mount points"; bake_riders)."""
    found = []

    def walk(node):
        for component in node.get("components", []):
            if component.get("objectType") == MOUNT_COMPONENT:
                for point in component.get("MountPoints", []):
                    found.append({"bone": point.get("BoneName", ""), "rider": asset_name(point.get("Rider", ""))})
        for child in node.get("children", []):
            walk(child)

    walk(prefab["data"])
    return found


def asm_states(asm, remapping):
    """The ASM's states the battle can reach through the remapping, by name.

    `AnimClip` states are baked, and `Random` states over `AnimClip` states, with the sub-states they
    draw from, in order and with any repeat kept: the client draws one index of the list
    (docs/findings/3d-more-actors.md, "Random, Selector and Sequence states"). A `Selector` on
    `EquipState` is baked as its switch values and the sub-state each enters, each a clip state or a
    `Random` over clips: the client builds a second ASM with `EquipState` 1 for a row with a shield,
    and shows it while the unit has one (EQUIP_PARAMETER, actor_row). A `Selector` on `PropState`
    is baked the same way, with its parameter's name and its `DefaultValue` (0 where none is given),
    the value the client gives every parameter when it makes the actor: the battle sets it by
    `ActionSetAnimationModifier`, and the presentation API tells the value set (PROP_PARAMETER). A
    `Selector` on any other parameter is refused: `MountState`, which the client's mount code sets
    to 1 while a rider is hung, no baked ASM selects on. A reachable state of any other type, a `Random` over
    one, or a `Random` with `Loop` (which the client draws again on each pass, and the plugin does
    not) is refused, so that no state is shown as another. A `HideMesh` event is baked as the
    geometries it hides and its frames (hide_events); one this bake cannot time is refused, since
    drawing the geometry would show what the game hides."""
    reachable = {entry["AsmStateName"] for entry in remapping["AnimationStates"]}
    by_name = {state["Name"]: state for state in asm["States"]}
    states = {}

    def clip_state(name):
        state = by_name.get(name)
        if state is None:
            raise Refused("ASM state %s is not in the ASM" % name)
        if state["Type"] != "AnimClip":
            raise Refused("ASM state %s is a %s" % (name, state["Type"]))
        return dict(clip=asset_name(state["Animation"]), **state_fields(name, state))

    def random_state(name, state):
        subs = state.get("SubStates", [])
        if not subs:
            raise Refused("ASM state %s is a Random with no sub-states" % name)
        if state.get("Loop"):
            raise Refused("ASM state %s is a Random with Loop" % name)
        for sub in subs:
            if sub not in states:
                states[sub] = clip_state(sub)
            if any(hide.get("held") for hide in states[sub]["hides"]):
                # Whether the client keeps a hide from one draw of a Random to the next is not read.
                raise Refused("ASM state %s draws %s, which holds a hide until the state changes" % (name, sub))
        return dict(random=list(subs), **state_fields(name, state))

    def entered_state(name):
        """A state a Selector enters: a clip state, or a Random over clips."""
        state = by_name.get(name)
        if state is not None and state["Type"] == "Random":
            return random_state(name, state)
        return clip_state(name)

    params = remapping.get("AnimationParams", [])
    for state in asm["States"]:
        name = state["Name"]
        if name not in reachable and name != asm.get("DefaultState"):
            continue
        if state["Type"] == "Random":
            states[name] = random_state(name, state)
        elif state["Type"] == "Selector":
            index = state.get("Parameter", 0)
            known = isinstance(index, int) and not isinstance(index, bool) and 0 <= index < len(params)
            param = params[index].get("Name") if known else None
            if param not in (EQUIP_PARAMETER, PROP_PARAMETER):
                raise Refused("ASM state %s is a Selector on %s, which is not drawn" % (name, param or index))
            subs, values = state.get("SubStates", []), state.get("SwitchValues")
            if not subs or not isinstance(values, list) or len(values) != len(subs):
                raise Refused("ASM state %s is a Selector whose switch values do not match its sub-states" % name)
            if not all(isinstance(v, int) and not isinstance(v, bool) for v in values):
                raise Refused("ASM state %s is a Selector with switch values %r" % (name, values))
            for sub in subs:
                if sub not in states:
                    states[sub] = entered_state(sub)
                if any(hide.get("held") for hide in states[sub]["hides"]):
                    # Whether the client keeps a hide when the entry shown changes is not read.
                    raise Refused("ASM state %s enters %s, which holds a hide until the state changes" % (name, sub))
            states[name] = dict(
                selector=[{"value": v, "state": sub} for v, sub in zip(values, subs)], **state_fields(name, state)
            )
            if param == PROP_PARAMETER:
                # Written only on a Selector on PropState, so the EquipState actors' bytes stay.
                default = params[index].get("DefaultValue", 0)
                if not isinstance(default, int) or isinstance(default, bool):
                    raise Refused("ASM state %s is a Selector on %s, whose DefaultValue is %r" % (name, param, default))
                states[name]["parameter"] = {"name": param, "default": default}
        elif name not in states:
            states[name] = clip_state(name)
    if asm.get("DefaultState") not in states:
        raise Refused("the ASM's default state is not baked")
    return states


def state_fields(name, state):
    """What any baked ASM state carries besides its clip or sub-states."""
    markers, unbaked, hides = {}, [], []
    for event in state.get("Events", []):
        if event["Event"] == "HideMesh":
            hides.extend(hide_events(name, event, state.get("StartFrame", 0)))
        elif event["Event"] == "Marker" and "Frame" in event:
            markers[event["Name"]] = event["Frame"]
        elif event["Event"] == "Marker":
            # MegaMinionHero's Warp has one; what a marker with no frame marks is not read.
            unbaked.append("Marker with no Frame")
        else:
            unbaked.append(event["Event"])
    return {
        "loop": bool(state.get("Loop", False)),
        "transInS": rounded(state.get("TransInTime", 0)),
        "transOutS": rounded(state.get("TransOutTime", 0)),
        "baseSpeed": rounded(state.get("BaseSpeed", 1)),
        "markers": dict(sorted(markers.items())),
        "hides": sorted(hides, key=lambda h: (h["part"], h["from"], h["to"] is None, h["to"] or 0)),
        "unbakedEvents": sorted(set(unbaked)),
    }


def hide_events(state, event, start_frame=0):
    """A `HideMesh` event as one hide of each geometry it names: the part, hidden on the clip's
    frames `from` up to, not including, `to` (docs/findings/3d-more-actors.md, "Hidden meshes").

    The client's rule, read in 16.402.20 (so approximated for 16.635): the event hides its parts
    when the clip's frame reaches `Frame` (0 where the data leaves it out), and shows them again when
    it reaches `EndFrame`, which counts only with `HasEndFrame`. A part still hidden when the actor
    changes state is shown again then, but not when the same state is entered again. So an event
    with an end frame hides from `Frame` to `EndFrame`; one without, at the clip's first frame, hides
    for the whole state (`to` None, filled by check_hides with the clip's frame count), as on the
    hero Balloon's skeleton's `Deploy`. One without an end frame that hides later in the clip (the
    hero Elite Archer's attacks) is `held`: hidden from `Frame` to the clip's end and, once the
    frame has reached `Frame`, through the state's next entries until the actor shows another state,
    which the plugin carries from entry to entry. One with no end frame before its clip's `StartFrame`
    (the Dark Prince's `Skill_NoShield` and mounted `Dash` states) also hides for the whole state:
    the client fires it on the first update of an entry at frame 0, as the plugin enters every state,
    and on an entry further in only where the seek's flag is set. A held hide in a clip with a
    `StartFrame` (none in the data) is refused, as is an event whose `HideMesh` is not true (it
    shows its parts) or that names no geometry."""
    names = event.get("GeometryNames") or []
    if event.get("HideMesh") is not True:
        raise Refused("ASM state %s has a HideMesh event that does not hide" % state)
    if not names:
        raise Refused("ASM state %s has a HideMesh event that names no geometry" % state)
    start = event.get("Frame", 0)
    if start != int(start) or start < 0:
        raise Refused("ASM state %s hides %s from frame %s" % (state, names, start))
    if event.get("HasEndFrame"):
        end = event.get("EndFrame", 0)
        if end != int(end) or not start < end:
            raise Refused("ASM state %s hides %s over frames %s to %s" % (state, names, start, end))
        end = int(end)
    elif start <= start_frame:
        # At the clip's first frame, or before it (the Dark Prince's Skill_NoShield and mounted Dash
        # states): an entry at frame 0, as the plugin enters every state, fires it on the ASM
        # player's first update whatever the seek's flag (findings, "How a state is entered").
        end = None
    elif start > start_frame == 0:
        # Written only on such a hide, so the other actors' bytes stay. In a clip with a StartFrame
        # (which the plugin does not start the clip at) no held hide is in the data; it is refused.
        return [{"part": name, "from": int(start), "to": None, "held": True} for name in names]
    else:
        raise Refused("ASM state %s hides %s from frame %s, with no EndFrame, in a clip with StartFrame %s" % (state, names, start, start_frame))
    return [{"part": name, "from": int(start) if end is not None else 0, "to": end} for name in names]


def check_rates(states, clips):
    """Refuses a state with markers or hides on a clip not at 30 fps: the ASM's event frames are
    read as the clip's frames at 30 (every timed clip so far), and at what rate the client counts
    them on a clip at another rate is not read."""
    for name, state in sorted(states.items()):
        clip = clips.get(state.get("clip"))
        if clip is not None and clip["fps"] != 30 and (state["markers"] or state["hides"]):
            raise Refused("ASM state %s times events on a clip at %d fps" % (name, clip["fps"]))


def check_hides(states, model, clips):
    """Each hide names exactly one of the model's parts, and ends within its state's clip. A hide
    for the whole state or a held one (`to` None, hide_events) is given the clip's frame count as its
    end; a held one must start within the clip, or the client would never reach its frame."""
    names = [part["name"] for part in model["mesh"]["parts"]]
    for name, state in sorted(states.items()):
        for hide in state["hides"]:
            if names.count(hide["part"]) != 1:
                raise Refused("ASM state %s hides %s, which is %d of the model's parts" % (name, hide["part"], names.count(hide["part"])))
            if "clip" not in state:
                raise Refused("ASM state %s hides %s with no clip of its own" % (name, hide["part"]))
            frames = clips[state["clip"]]["frames"]
            if hide["to"] is None:
                hide["to"] = frames
            if hide["from"] >= hide["to"]:
                raise Refused("ASM state %s hides %s from frame %d of a clip of %d" % (name, hide["part"], hide["from"], frames))
            if hide["to"] > frames:
                raise Refused("ASM state %s hides %s until frame %d of a clip of %d" % (name, hide["part"], hide["to"], frames))


def actor_row(row, prefab_path, states, remap):
    """The row's columns an actor carries."""
    fields = {
        "prefab": prefab_path,
        "flyingHeight": int(number(row, "FlyingHeight")),
        "hitSpeedMs": int(number(row, "HitSpeed")),
        "loadTimeMs": int(number(row, "LoadTime")),
        "deployTimeMs": int(number(row, "DeployTime")),
    }
    sequence = attack_sequence(row, states, remap)
    if sequence is not None:
        # Written only for a row the client draws by its sequence, so the other actors' bytes stay.
        fields["attackSequence"] = sequence
    if number(row, "ShieldHitpoints") > 0:
        # The client builds the second ASM, EquipState 1, only for such a row (EQUIP_PARAMETER).
        # Written only where set: no other baked actor's row has a shield, so their bytes stay.
        fields["equipShield"] = True
    if truthy(row.get("IngamePathfindVisible")):
        # The client shows the run in INGAME_PATHFIND only for such a row (docs/findings/state-clips.md).
        # Written only where set: no baked actor's row sets it, so their bytes stay.
        fields["ingamePathfindVisible"] = True
    return fields


def attack_sequence(row, states, remap):
    """The row's AttackSequence when the client picks the attack's ASM state by it, or None.

    The client does so only for a row with more than one entry, an `AttackStateCount` under 2 and an
    animation at slot 6 or 7 (docs/findings/3d-more-actors.md, "Attack sequences"). A row the client
    times by `AttackStateCount`, or that sets `ResetHitTimerWhenNoTarget` (another branch of the
    switch, not read in full), is refused rather than drawn by the wrong rule; so is a step whose
    state is not baked or is a `Random`. A step whose state is a `Selector` (the evolved Angry
    Barbarians' `Attack`, on `PropState`) is timed by the entry its parameter enters, so each of its
    entries must be a clip state with a release marker.

    A later step whose clip state has no release marker at all (marked; the hero Electro Wizard's
    ability attacks) is kept: the client's switch times the step's clip with no label, which gives
    frame 0 within the cycle, so it never takes the step (docs/findings/3d-more-actors.md, "Attack
    sequences", read in client 16.402.20). The first step must have one, as it is shown in such a
    step's place. A row whose first step sets a `VisualHitSpeed` other than its `HitSpeed` is refused:
    that period, and its letting go of the step on every update, are not drawn."""
    order = row.get("AttackSequence") or []
    if not isinstance(order, list) or not all(isinstance(v, int) and not isinstance(v, bool) and v >= 0 for v in order):
        raise Refused("AttackSequence is not a list of entries: %r" % (order,))
    if len(order) < 2 or (remap.get("6") not in states and remap.get("7") not in states):
        return None
    if number(row, "AttackStateCount") >= 2:
        raise Refused("the attack states follow AttackStateCount, which is not drawn")
    if row.get("ResetHitTimerWhenNoTarget"):
        raise Refused("ResetHitTimerWhenNoTarget changes the attack sequence's switch, which is not drawn")
    _, _, entries = attack_order(row)
    visual = number(entries[order[0]], "VisualHitSpeed") if order[0] < len(entries) else 0
    if visual > 0 and visual != number(row, "HitSpeed"):
        raise Refused("the first attack step's VisualHitSpeed %d is not the row's HitSpeed, which is not drawn" % visual)
    for step, entry in enumerate(order):
        name = remap.get(str(SEQUENCE_SLOTS.get(entry, ATTACK_SLOT)))
        state = states.get(name)
        if state is None:
            raise Refused("attack sequence entry %d's ASM state %s is not baked" % (entry, name))
        entered = [states[e["state"]] for e in state["selector"]] if "selector" in state else [state]
        for shown in entered:
            if "random" in shown:
                raise Refused("attack sequence entry %d's ASM state %s is or enters a Random" % (entry, name))
            if release_frame(shown["markers"]) <= 0 and (step == 0 or "selector" in state or marked(shown["markers"])):
                raise Refused("attack sequence entry %d's ASM state %s has no release marker" % (entry, name))
    return list(order)


def marked(markers):
    """Whether a state names a release marker at all: the client's label lookup finds `action_frame`
    or `action_frame1`, even at frame 0, where an unmarked clip gives -1."""
    return "action_frame" in markers or "action_frame1" in markers


def release_frame(markers):
    """The marker frame the client times an attack by: `action_frame`, else `action_frame1`, else 0.

    Read in client 16.402.20's attack frame routine (docs/findings/3d-more-actors.md, "The Mega
    Minion's attack marker"; so approximated): with no `action_frame` it takes `action_frame1`, except
    for a `Kamikaze` row under a second test not identified, which check_release refuses."""
    return markers.get("action_frame", markers.get("action_frame1", 0))


def check_release(row, states, remap):
    """Refuses a `Kamikaze` row whose attack state has no `action_frame`: for it the client may time
    no hit at all, by a test of the row not identified (docs/findings/3d-more-actors.md)."""
    if not row.get("Kamikaze"):
        return
    for slot in (str(ATTACK_SLOT),) + tuple(str(s) for s in SEQUENCE_SLOTS.values()):
        state = states.get(remap.get(slot))
        if state is not None and "action_frame" not in state.get("markers", {}):
            raise Refused("a Kamikaze row whose attack state %s has no action_frame" % remap.get(slot))


def remap_table(remapping):
    """AnimState slot to ASM state name. The entry with no AnimState is slot 0."""
    return {str(entry.get("AnimState", 0)): entry["AsmStateName"] for entry in remapping["AnimationStates"]}


def euler_matrix(degrees):
    """Rotation by x, y and z degrees as R = Rx * Ry * Rz, a 3x3 row-major list: z is applied first.

    The engine's order is not read from code. This one is chosen because it is the one under which
    the actor environment's camera, at its node's place, looks straight at the actor's origin, and
    its main light points down (docs/findings/3d-first-actor.md, "Camera and light"); the bake
    refuses an environment for which that no longer holds."""
    x, y, z = (math.radians(v) for v in degrees)
    cx, sx, cy, sy, cz, sz = math.cos(x), math.sin(x), math.cos(y), math.sin(y), math.cos(z), math.sin(z)
    rx = [[1, 0, 0], [0, cx, -sx], [0, sx, cx]]
    ry = [[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]]
    rz = [[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]]
    return mat3(rx, mat3(ry, rz))


def apply3(m, v):
    return [sum(m[i][k] * v[k] for k in range(3)) for i in range(3)]


# A camera or light node looks along its +y and has +z up, in the prefab's z-up space (Believed,
# with euler_matrix's order).
FORWARD = (0, 1, 0)
UP = (0, 0, 1)
# How far from the origin the camera may aim, in model units, and the light's least downward slope.
AIM_TOLERANCE = 0.01


def mat3(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]


# --- Skeleton math, for the face direction and bounds ----------------------------------------------


def trs_matrix(t, r, s):
    """A column-major 4x4 matrix from translation, unit quaternion (x, y, z, w) and scale."""
    x, y, z, w = r
    m = [
        1 - 2 * (y * y + z * z), 2 * (x * y + z * w), 2 * (x * z - y * w), 0,
        2 * (x * y - z * w), 1 - 2 * (x * x + z * z), 2 * (y * z + x * w), 0,
        2 * (x * z + y * w), 2 * (y * z - x * w), 1 - 2 * (x * x + y * y), 0,
        t[0], t[1], t[2], 1,
    ]
    for column in range(3):
        for row in range(3):
            m[column * 4 + row] *= s[column]
    return m


def mat4(a, b):
    """a times b, both column-major."""
    return [sum(a[k * 4 + row] * b[column * 4 + k] for k in range(4)) for column in range(4) for row in range(4)]


def apply4(m, p):
    return [m[row] * p[0] + m[4 + row] * p[1] + m[8 + row] * p[2] + m[12 + row] for row in range(3)]


def world_matrices(nodes, local):
    """Each node's matrix in the model's space; parents come before children."""
    world = []
    for index, node in enumerate(nodes):
        matrix = trs_matrix(*local[index])
        world.append(matrix if node["parent"] < 0 else mat4(world[node["parent"]], matrix))
    return world


# --- The model and its clips, from the converter's standard glTF ----------------------------------


def ordered_nodes(gltf):
    """The nodes in an order with each parent before its children, and the old index of each."""
    parent = {}
    for index, node in enumerate(gltf["nodes"]):
        for child in node.get("children", []):
            parent[child] = index
    order, seen = [], set()

    def visit(index):
        if index in seen:
            return
        if index in parent:
            visit(parent[index])
        seen.add(index)
        order.append(index)

    for index in range(len(gltf["nodes"])):
        visit(index)
    return order, parent


def rest_pose(node):
    return (
        tuple(node.get("translation", (0.0, 0.0, 0.0))),
        normalized(node.get("rotation", (0.0, 0.0, 0.0, 1.0))),
        tuple(node.get("scale", (1.0, 1.0, 1.0))),
    )


def read_model(gltf, binary, overrides=()):
    """The skinned meshes, nodes and skin of a converted model, and each part's material.

    The game's models put each mesh of a character (body, eyes, a weapon) on one skin over one vertex
    set, each with its own material (docs/findings/3d-more-actors.md, "Several meshes"). So the
    vertices are read once, and each mesh's triangles are one part, drawn with its material. A model
    whose meshes do not share one vertex set and one skin is refused.

    overrides are the prefab's material overrides (geometry_overrides), each with its resolved .rmat
    as "resolved". An override's GeomIndex is a mesh index, and its Name must be that mesh's node's,
    or it is refused. Its mesh's part is drawn with the override laid over the embedded material,
    so a part's material is the pair of the two (keyed "embedded" in the material)."""
    mesh_nodes = sorted((node["mesh"], node) for node in gltf["nodes"] if "mesh" in node)
    if len(gltf.get("skins", [])) != 1 or not mesh_nodes:
        raise Refused("one skin and at least one mesh are expected")
    if [index for index, _ in mesh_nodes] != list(range(len(gltf.get("meshes", [])))):
        raise Refused("each mesh is expected on exactly one node")
    if any(node.get("skin") != 0 for _, node in mesh_nodes):
        raise Refused("a mesh that is not on the skin")
    by_mesh = {}
    for override in overrides:
        index = override["geomIndex"]
        if index >= len(mesh_nodes) or mesh_nodes[index][1].get("name") != override["name"]:
            raise Refused("the override for geometry %d names %s, which is not that mesh's node" % (index, override["name"]))
        if len(gltf["meshes"][index]["primitives"]) != 1:
            raise Refused("a material override on a mesh of several primitives")
        by_mesh[index] = override
    primitives = []
    for index, node in mesh_nodes:
        for primitive in gltf["meshes"][index]["primitives"]:
            if primitive.get("mode", 4) != 4:
                raise Refused("a mesh that is not a triangle list")
            primitives.append((node.get("name", ""), primitive, by_mesh.get(index)))
    attributes = primitives[0][1]["attributes"]
    for needed in ("POSITION", "NORMAL", "TEXCOORD_0", "JOINTS_0", "WEIGHTS_0"):
        if needed not in attributes:
            raise Refused("the mesh has no %s" % needed)
    shared = {key: attributes[key] for key in ("POSITION", "NORMAL", "TEXCOORD_0", "JOINTS_0", "WEIGHTS_0")}
    if any({key: p["attributes"].get(key) for key in shared} != shared for _, p, _ in primitives):
        raise Refused("meshes that do not share one vertex set")
    order, parent = ordered_nodes(gltf)
    new_index = {old: new for new, old in enumerate(order)}
    nodes = []
    for old in order:
        node = gltf["nodes"][old]
        t, r, s = rest_pose(node)
        nodes.append(
            {
                "name": node.get("name", ""),
                "parent": new_index[parent[old]] if old in parent else -1,
                "t": [rounded(v) for v in t],
                "r": [rounded(v) for v in r],
                "s": [rounded(v) for v in s],
            }
        )
    skin = gltf["skins"][0]
    joints = [new_index[j] for j in skin["joints"]]
    inverse = [rounded(v) for m in accessor(gltf, binary, skin["inverseBindMatrices"]) for v in m]
    weights = accessor(gltf, binary, attributes["WEIGHTS_0"])
    indices, parts, used, materials = [], [], [], []
    for name, primitive, override in primitives:
        embedded_index = primitive.get("material", 0)
        embedded = gltf.get("materials", [{}] * (embedded_index + 1))[embedded_index]
        if override is None:
            key = ("embedded", embedded_index)
        else:
            key = ("override", override["material"], embedded_index)
        if key not in used:
            used.append(key)
            if override is None:
                materials.append(embedded)
            else:
                materials.append({"name": override["material"].rsplit("/", 1)[-1], "override": override, "embedded": embedded})
        part = [int(i[0]) for i in accessor(gltf, binary, primitive["indices"])]
        parts.append({"name": name, "first": len(indices), "count": len(part), "material": used.index(key)})
        indices.extend(part)
    mesh = {
        "positions": [rounded(v) for p in accessor(gltf, binary, attributes["POSITION"]) for v in p],
        "normals": [rounded(v) for p in accessor(gltf, binary, attributes["NORMAL"]) for v in p],
        "uvs": [rounded(v) for p in accessor(gltf, binary, attributes["TEXCOORD_0"]) for v in p],
        "joints": [int(v) for p in accessor(gltf, binary, attributes["JOINTS_0"]) for v in p],
        "weights": [rounded(v) for p in weights for v in p],
        "indices": indices,
        "parts": parts,
    }
    if any(i >= len(mesh["positions"]) // 3 for i in indices):
        raise Refused("a triangle names a vertex the mesh lacks")
    if any(j >= len(joints) for j in mesh["joints"]):
        raise Refused("a vertex names a joint the skin lacks")
    if any(abs(sum(w) - 1) > 0.01 for w in weights):
        raise Refused("vertex weights that do not sum to 1")
    return {"nodes": nodes, "joints": joints, "inverseBind": inverse, "mesh": mesh}, materials, new_index


def read_clip(gltf, binary, new_index, nodes, model_names):
    """A converted clip as one local pose per frame, for each node a channel moves.

    Keyframes must sit on the clip's frames at one rate, 30 fps as all but one sampled clip does,
    or 24 as the hero Barbarian Barrel's roll does (docs/findings/3d-pipeline.md, W-13 note;
    CLIP_RATES), so no frame between keys is made up. Every channel must sit on the same rate."""
    animations = gltf.get("animations", [])
    if not animations:
        raise Refused("a clip with no animation")
    # The converter repeats the clip's one animation; any two that differ are refused.
    if any(a != animations[0] for a in animations[1:]):
        raise Refused("a clip with two different animations")
    names = [node.get("name", "") for node in gltf["nodes"]]
    if names != model_names:
        raise Refused("a clip whose nodes are not its model's")
    animation = animations[0]
    rates = set(CLIP_RATES)
    tracks, frames = {}, None
    for channel in animation["channels"]:
        sampler = animation["samplers"][channel["sampler"]]
        if sampler.get("interpolation", "LINEAR") != "LINEAR":
            raise Refused("a %s sampler" % sampler["interpolation"])
        times = [t[0] for t in accessor(gltf, binary, sampler["input"])]
        values = accessor(gltf, binary, sampler["output"])
        rates &= {rate for rate in CLIP_RATES if all(abs(time * rate - k) <= FRAME_TOLERANCE * rate for k, time in enumerate(times))}
        if not rates:
            raise Refused("a keyframe off the clip's frames: %s" % times[:3])
        if frames is None:
            frames = len(times)
        elif frames != len(times):
            raise Refused("channels of one clip with different lengths")
        path = channel["target"]["path"]
        if path not in ("translation", "rotation", "scale"):
            raise Refused("a %s channel" % path)
        node = new_index[channel["target"]["node"]]
        tracks.setdefault(node, {})[path] = [normalized(v) if path == "rotation" else v for v in values]
    fps = next(rate for rate in CLIP_RATES if rate in rates)
    poses = []
    for node in sorted(tracks):
        rest = nodes[node]
        track = tracks[node]
        flat = []
        for frame in range(frames):
            t = track.get("translation", [rest["t"]] * frames)[frame]
            r = track.get("rotation", [rest["r"]] * frames)[frame]
            s = track.get("scale", [rest["s"]] * frames)[frame]
            flat.extend(rounded(v) for v in (*t, *r, *s))
        poses.append({"node": node, "trs": flat})
    return {"fps": fps, "frames": frames, "nodes": poses}


def pose_at(model, clip, frame):
    """Every node's local transform at a clip's frame."""
    local = [(n["t"], n["r"], n["s"]) for n in model["nodes"]]
    for track in clip["nodes"]:
        v = track["trs"][frame * 10 : frame * 10 + 10]
        local[track["node"]] = (v[0:3], v[3:7], v[7:10])
    return local


def side_pairs(names):
    """The rig's left and right joints, as (left, right) index pairs, and the naming they were read by.

    A rig names a side by a prefix (`L_x` with `R_x`) or by a suffix (`x_L` with `x_R`, the one the
    hero Giant's, Musketeer's and Mini P.E.K.K.A's rigs use, each with `_M` for the middle); both are
    read, each taken to name the character's own left and right (Believed)."""
    pairs, kinds = [], []
    for index, name in enumerate(names):
        if name.startswith("L_") and "R_" + name[2:] in names:
            pairs.append((index, names.index("R_" + name[2:])))
            if "L_ and R_" not in kinds:
                kinds.append("L_ and R_")
    for index, name in enumerate(names):
        if name.endswith("_L") and name[:-2] + "_R" in names:
            pairs.append((index, names.index(name[:-2] + "_R")))
            if "_L and _R" not in kinds:
                kinds.append("_L and _R")
    return pairs, "rest-pose %s joints" % ", and ".join(kinds) if kinds else None


def face_direction(model):
    """The way the model faces in its own space, on the ground plane, how many joint pairs gave it and
    the naming they were read by.

    Read from the rest pose's left and right joints (`side_pairs`). The character's right is the mean
    of right minus left, and its front is up (z) times its right. The rig is taken to name the
    character's own left and right (Believed); on MinionGiant this gives the same front as its head
    and upper lip (docs/findings/3d-more-actors.md, "Facing"). A rig with no pair, or with a pair off
    the others' line, is refused."""
    names = [n["name"] for n in model["nodes"]]
    world = world_matrices(model["nodes"], [(n["t"], n["r"], n["s"]) for n in model["nodes"]])
    pairs, source = side_pairs(names)
    lateral = []
    for left_index, right_index in pairs:
        left = apply4(world[left_index], (0, 0, 0))
        right = apply4(world[right_index], (0, 0, 0))
        dx, dy = right[0] - left[0], right[1] - left[1]
        if math.hypot(dx, dy) > FACE_MIN_SPAN:
            lateral.append((dx, dy))
    if not lateral:
        raise Refused("no left and right joints to read the face from")
    sx, sy = sum(v[0] for v in lateral), sum(v[1] for v in lateral)
    span = math.hypot(sx, sy)
    for dx, dy in lateral:
        if (dx * sx + dy * sy) / (math.hypot(dx, dy) * span) < math.cos(math.radians(FACE_TOLERANCE_DEGREES)):
            raise Refused("left and right joints that do not agree on the face")
    return [rounded(-sy / span), rounded(sx / span)], len(lateral), source


def skinned_bounds(model, clips):
    """The largest distance of any skinned vertex from the model's vertical axis, and its height
    range, over every frame of every clip: the box an offscreen image must hold."""
    positions = model["mesh"]["positions"]
    joints, weights = model["mesh"]["joints"], model["mesh"]["weights"]
    reach, low, high = 0.0, float("inf"), float("-inf")
    for clip in clips:
        for frame in range(clip["frames"]):
            world = world_matrices(model["nodes"], pose_at(model, clip, frame))
            skin = [
                mat4(world[node], model["inverseBind"][16 * j : 16 * j + 16]) for j, node in enumerate(model["joints"])
            ]
            for v in range(len(positions) // 3):
                p = positions[3 * v : 3 * v + 3]
                out = [0.0, 0.0, 0.0]
                for k in range(4):
                    w = weights[4 * v + k]
                    if w:
                        q = apply4(skin[joints[4 * v + k]], p)
                        out = [out[i] + w * q[i] for i in range(3)]
                reach = max(reach, math.hypot(out[0], out[1]))
                low, high = min(low, out[2]), max(high, out[2])
    return reach, low, high


# --- The package -----------------------------------------------------------------------------------


def globals_table(data):
    """client_globals.csv's string and number cells by name: the first non-empty one after the name."""
    out = {}
    for line in unpack(data).decode("utf-8", "replace").splitlines():
        cells = line.split(",")
        values = [c for c in cells[1:] if c.strip()]
        if cells and values:
            out[cells[0]] = values[0]
    return out


def get_converter(lock, work):
    """gltf-combiner's source at its pinned commit, fetched once and checked against the lock."""
    entry = lock["converter"]
    folder = os.path.join(work, "gltf-combiner-" + entry["commit"])
    source = os.path.join(folder, "src")
    if not os.path.isdir(source):
        os.makedirs(work, exist_ok=True)
        archive = folder + ".tar.gz"
        if not os.path.exists(archive):
            with urllib.request.urlopen(entry["url"], timeout=120) as response, open(archive + ".tmp", "wb") as out:
                shutil.copyfileobj(response, out)
            os.replace(archive + ".tmp", archive)
        with open(archive, "rb") as f:
            digest = hashlib.sha256(f.read()).hexdigest()
        if digest != entry["sha256"]:
            os.remove(archive)
            raise Refused(
                "the converter downloaded from %s did not match the lock (sha256 %s, the lock says %s): it was "
                "removed, and the next bake downloads it again" % (entry["url"], digest, entry["sha256"])
            )
        staging = folder + ".tmp"
        shutil.rmtree(staging, ignore_errors=True)
        with tarfile.open(archive) as tar:
            tar.extractall(staging, filter="data")
        os.replace(os.path.join(staging, os.listdir(staging)[0]), folder)
        shutil.rmtree(staging, ignore_errors=True)
    return source


# Run as its own process, with the converter's source on its path and nothing of this bake's.
CONVERT = (
    "import sys\n"
    "sys.path.insert(0, sys.argv[1])\n"
    "from gltf_combiner import build_combined_gltf\n"
    "build_combined_gltf(sys.argv[2], sys.argv[3], fix_texcoords=False).write(sys.argv[4])\n"
)


def check_converter_python(python):
    """Refuses, saying what to install, when the converter's Python lacks the modules it imports."""
    done = subprocess.run(
        [python, "-I", "-c", "import flatbuffers, numpy, orjson"], capture_output=True, timeout=CONVERTER_TIMEOUT
    )
    if done.returncode != 0:
        raise Refused(
            "%s cannot import the converter's modules: install them with %s -m pip install -r "
            "tools/bake/requirements-3d.txt, or name another Python with -Pcrforge.python" % (python, python)
        )


def convert(python, source, model_file, clip_file, out_file):
    """A model and a clip as one standard glTF, by gltf-combiner in a separate process. Its texture
    coordinate rewrite is off: it overflows on this model, and the coordinates read as glTF's
    normalized int16 already lie in [0, 1] (docs/findings/3d-first-actor.md, "Converter")."""
    done = subprocess.run(
        [python, "-I", "-c", CONVERT, source, model_file, clip_file, out_file],
        capture_output=True,
        timeout=CONVERTER_TIMEOUT,
        cwd=os.path.dirname(out_file),
    )
    if done.returncode != 0:
        raise Refused("the converter failed on %s: %s" % (os.path.basename(clip_file), done.stderr[-400:]))
    with open(out_file, "rb") as f:
        return f.read()


def bake(args):
    os.makedirs(args.out, exist_ok=True)
    os.makedirs(args.work, exist_ok=True)
    apk_path = os.path.join(args.work, INNER_APK)
    with zipfile.ZipFile(args.xapk) as package:
        size = package.getinfo(INNER_APK).file_size
        if not os.path.exists(apk_path) or os.path.getsize(apk_path) != size:
            with package.open(INNER_APK) as source, open(apk_path, "wb") as target:
                shutil.copyfileobj(source, target, 1 << 20)
    with zipfile.ZipFile(apk_path) as apk:
        run_bake(args, apk)


def run_bake(args, apk):
    sources = {}

    def read(path):
        data = apk.read(path)
        sources[path] = short_sha(data)
        return data

    with open(args.lock, encoding="utf-8") as lock_file:
        lock = json.load(lock_file)
    rows = Rows(apk)
    table = globals_table(read(GLOBALS))
    scdb_path = os.path.join(args.work, "assets.scdb")
    scdb_bytes = read(SCDB)
    with open(scdb_path + ".tmp", "wb") as out:
        out.write(scdb_bytes)
    os.replace(scdb_path + ".tmp", scdb_path)
    scdb = sqlite3.connect("file:%s?mode=ro" % scdb_path, uri=True)

    def scene(path):
        found = scdb.execute("select data from asset where path = ?", (path,)).fetchone()
        if found is None or found[0] is None:
            raise Refused("no scene %s in assets.scdb" % path)
        return json.loads(found[0])

    def file_of(path):
        found = scdb.execute("select extref from asset where path = ?", (path,)).fetchone()
        if found is None or not found[0]:
            raise Refused("no file for %s in assets.scdb" % path)
        return "assets/" + found[0]

    env_path, remap_path = table.get(ENV_GLOBAL), table.get(REMAP_GLOBAL)
    if not env_path or not remap_path:
        raise Refused("client_globals names no actor environment or remapping")
    env = scene(env_path)
    remapping = scene(remap_path)
    camera, light = environment(env)

    converter = get_converter(lock, args.work)
    check_converter_python(args.python)
    convert_dir = os.path.join(args.work, "3d-convert")
    shutil.rmtree(convert_dir, ignore_errors=True)
    os.makedirs(convert_dir)

    baked, gaps = [], []
    context = Context(rows, scene, file_of, read, remapping, camera, light, convert_dir, args.python, converter)
    for name in ACTORS:
        actor, images = bake_actor(context, name, gaps)
        baked.append((name, actor, images))
    for name in MODELLESS:
        check_modelless(context, name)

    sources.update(rows.read_files)
    if args.write_lock:
        lock = dict(lock, sources=dict(sorted(sources.items())), dataVersion=DATA_VERSION)
        write_json(args.lock, lock, compact=False)
    if sources != lock.get("sources"):
        changed = sorted(k for k in set(sources) | set(lock.get("sources", {})) if sources.get(k) != lock["sources"].get(k))
        raise Refused("sources are not the lock's: %s" % changed[:12])

    out_dir = os.path.join(args.out, "3d")
    os.makedirs(out_dir, exist_ok=True)
    outputs = {}
    for name, actor, images in baked:
        for file, image in images:
            image.save(os.path.join(out_dir, file), optimize=False)
        write_json(os.path.join(out_dir, name + ".json"), actor, compact=True)
        for relative in [file for file, _ in images] + [name + ".json"]:
            with open(os.path.join(out_dir, relative), "rb") as written:
                outputs["3d/" + relative] = short_sha(written.read())
    write_json(
        os.path.join(args.out, "3d-manifest.json"),
        {
            "dataVersion": DATA_VERSION,
            "actors": list(ACTORS),
            "noModel": list(MODELLESS),
            "converter": lock["converter"],
            "gaps": gaps,
            "sources": dict(sorted(sources.items())),
            "outputs": dict(sorted(outputs.items())),
        },
        compact=False,
    )


class Context:
    """What baking one actor reads: the package's rows and scenes, the environment and the converter."""

    def __init__(self, rows, scene, file_of, read, remapping, camera, light, convert_dir, python, converter):
        self.rows, self.scene, self.file_of, self.read = rows, scene, file_of, read
        self.remapping, self.camera, self.light = remapping, camera, light
        self.convert_dir, self.python, self.converter = convert_dir, python, converter


def check_modelless(context, name):
    """Refuses a MODELLESS row unless its prefab holds no model node."""
    row = context.rows.merged(("CHARACTER", name)) or context.rows.merged(("BUILDING", name))
    if not row.get("PrefabAsset"):
        raise Refused("%s has no PrefabAsset" % name)
    found = []

    def walk(node):
        if any(c.get("objectType") == MODEL_COMPONENT for c in node.get("components", [])):
            found.append(node.get("name"))
        for child in node.get("children", []):
            walk(child)

    walk(context.scene(row["PrefabAsset"])["data"])
    if found:
        raise Refused("%s's prefab holds a model node, %s" % (name, found[0]))


def bake_actor(context, name, gaps):
    """One actor from its row: its baked data and its diffuse image. Appends what is not baked to gaps."""
    rows, scene = context.rows, context.scene
    remapping, camera, light = context.remapping, context.camera, context.light
    # A building row with a prefab (the hero Balloon's bomb) is read from its own table.
    row = rows.merged(("CHARACTER", name)) or rows.merged(("BUILDING", name))
    if not row.get("PrefabAsset"):
        raise Refused("%s has no PrefabAsset" % name)
    prefab_path = row["PrefabAsset"]
    prefab = scene(prefab_path)
    part = prefab_parts(prefab)
    asm = scene(part["asm"])
    states = asm_states(asm, remapping)
    model, clips, textures, images = bake_model(context, name, part, states, gaps, {"actor": name})
    riders = bake_riders(context, name, prefab, part, model, clips, gaps, images)
    check_rates(states, clips)
    check_hides(states, model, clips)
    ik = ik_point(part, model)
    if ik is None:
        forward, pairs, face_source = face_direction(model)
        face = {"from": face_source, "pairs": pairs, "forward": forward}
    else:
        # The IK point holds the turn, so the rig's own front is not read (docs/findings/
        # 3d-more-actors.md, "How the client turns a 3D actor").
        face = {"from": "none: the IK point on %s holds the turn" % ik["bone"]}
    reach, low, high = skinned_bounds(model, list(clips.values()))
    remap = remap_table(remapping)
    check_release(row, states, remap)
    row_fields = actor_row(row, prefab_path, states, remap)
    actor = {
        "name": name,
        "row": row_fields,
        "prefab": part,
        "textures": textures,
        "asm": {"default": asm["DefaultState"], "states": states},
        "remap": remap,
        "clips": {path: clips[path] for path in sorted(clips)},
        "face": face,
        "bounds": {"reach": rounded(reach), "low": rounded(low), "high": rounded(high)},
        "camera": camera,
        "light": light,
        **model,
    }
    if riders:
        # Written only for an actor with a rider drawn, so every other actor's bytes stay.
        actor["riders"] = riders
    if ik is not None:
        # Written only for an actor with an IK point, so every other actor's bytes stay.
        actor["ik"] = ik
    return actor, images


def bake_model(context, label, part, states, gaps, gap):
    """A prefab part's model, its states' clips and its materials' textures, with the images to write,
    each file named from label. Appends what is not baked to gaps, each entry starting with gap."""
    file_of, read, convert_dir = context.file_of, context.read, context.convert_dir
    overrides = []
    for override in part.get("overrides", []):
        resolved = resolve_rmat(file_of(override["material"]), read)
        check_override(resolved)
        overrides.append(dict(override, resolved=resolved))
    model_file = os.path.join(convert_dir, label + "_geo.glb")
    with open(model_file, "wb") as out:
        out.write(read(file_of(part["model"])))
    model = materials = new_index = model_names = None
    clips = {}
    for state in sorted(states):
        clip_path = states[state].get("clip")
        if clip_path is None or clip_path in clips:
            continue
        clip_file = os.path.join(convert_dir, "%s_%d.glb" % (label, len(clips)))
        with open(clip_file, "wb") as out:
            out.write(read(file_of(clip_path)))
        gltf, binary = read_glb(convert(context.python, context.converter, model_file, clip_file, clip_file + ".gltf.glb"))
        if model is None:
            model, materials, new_index = read_model(gltf, binary, overrides)
            model_names = [node.get("name", "") for node in gltf["nodes"]]
        clips[clip_path] = read_clip(gltf, binary, new_index, model["nodes"], model_names)
    textures, images = [], []
    for index, material in enumerate(materials):
        override = material.get("override")
        if override is not None and override["resolved"]["shader"] == EFFECT_SHADER:
            # check_override has refused any blend mode not drawn. The client uses an effect
            # material as it is, with nothing taken from the embedded one.
            effect = effect_material(override["resolved"])
            files = {}
            for slot, path in effect["textures"].items():
                image, _ = decode_ktx2(read("assets/" + path))
                files[slot] = "%s_%d_%s.png" % (label, index, slot)
                images.append((files[slot], image))
            effect["textures"] = {slot: {"source": effect["textures"][slot], "file": files[slot]} for slot in sorted(files)}
            textures.append(
                {
                    "material": material.get("name", ""),
                    "shader": EFFECT_SHADER,
                    "override": override["resolved"]["chain"],
                    "file": files["mainTex"],
                    "srgb": False,
                    "effect": effect,
                }
            )
            continue
        if override is None:
            shader = material.get("extensions", {}).get("SC_shader", {})
            slots = shader.get("variables", {}).get("textures", {})
            if "diffuseTex" not in slots:
                raise Refused("%s's material %s names no diffuse texture" % (label, material.get("name")))
            if shader.get("blendMode") != DRAWN_BLEND_MODE:
                raise Refused("%s's material %s has blendMode %s" % (label, material.get("name"), shader.get("blendMode")))
            shader_name = shader.get("shader")
        else:
            # check_override has refused any other shader and a stated field 6.
            embedded = material["embedded"].get("extensions", {}).get("SC_shader", {}).get("variables", {}).get("textures", {})
            slots = overlay_textures(override["resolved"], embedded)
            if "diffuseTex" not in slots:
                raise Refused("%s's material override %s and its embedded material give no diffuse texture" % (label, material.get("name")))
            shader_name = override["resolved"]["shader"]
        image, srgb = decode_ktx2(read("assets/" + slots["diffuseTex"].split("#")[0]))
        texture = {
            "material": material.get("name", ""),
            "shader": shader_name,
            "diffuse": slots["diffuseTex"].split("#")[0],
            "srgb": srgb,
            "file": "%s_%d_diffuse.png" % (label, index),
        }
        if override is not None:
            texture["override"] = override["resolved"]["chain"]
            if override["resolved"]["blend"] is not None:
                # Written only for a blended material, so every other texture's bytes stay.
                texture["blend"] = UBER_BLENDS[override["resolved"]["blend"]]
                texture["cull"] = CULL_MODES[override["resolved"]["cull"]]
        textures.append(texture)
        images.append((texture["file"], image))
        for slot in sorted(slots):
            if slot != "diffuseTex":
                gaps.append(dict(gap, material=material.get("name", ""), texture=slot, why="not drawn: the shading is approximated"))
    for state in sorted(states):
        for event in states[state]["unbakedEvents"]:
            gaps.append(dict(gap, state=state, event=event, why="not drawn or played from the ASM"))
    return model, clips, textures, images


def rider_states(states):
    """Refuses a rider's ASM state this bake does not pose a rider in. The carrier's controller gives
    a rider's ASM the carrier's state by name, and its parameters (docs/findings/3d-more-actors.md,
    "Mount points"); a `Random`'s draws and a `Selector`'s parameter in a rider's ASM are not
    followed, nor a held hide, so only clip states with hides that end are drawn."""
    for name, state in sorted(states.items()):
        if "clip" not in state:
            raise Refused("the rider's ASM state %s is a %s" % (name, "Random" if "random" in state else "Selector"))
        if any(hide.get("held") for hide in state["hides"]):
            raise Refused("the rider's ASM state %s holds a hide until the state changes" % name)


def bone_reach(model, clips, bone, part):
    """The furthest a bone's origin goes from the prefab's origin over every frame of its clips, where
    the model node (part, not turned: prefab_parts) places and scales it, as the client's bone
    matrices hold it (docs/findings/3d-more-actors.md, "Mount points")."""
    reach = 0.0
    for clip in clips.values():
        for frame in range(clip["frames"]):
            world = world_matrices(model["nodes"], pose_at(model, clip, frame))
            origin = apply4(world[bone], (0, 0, 0))
            placed = [o * s + p for o, s, p in zip(origin, part["scl"], part["pos"])]
            reach = max(reach, math.sqrt(sum(v * v for v in placed)))
    return reach


def bake_riders(context, name, prefab, part, model, clips, gaps, images):
    """The riders the carrier's mount points hang at their bones, each baked as an actor of its own
    prefab, its images added to images (docs/findings/3d-more-actors.md, "Mount points"). The client's
    mount component sets a rider's place to its bone's translation and rotation in the carrier's
    model, each update, leaving out the bone's scale; the carrier's controller gives the rider's ASM
    the carrier's state by name and frame. A rider this bake cannot draw is listed among the gaps,
    and the carrier is drawn without it."""
    riders = []
    names = [node["name"] for node in model["nodes"]]
    for index, point in enumerate(mount_points(prefab)):
        label = "%s_rider%d" % (name, index)
        gap = {"actor": name, "mountPoint": point["bone"], "rider": point["rider"]}
        reasons = []
        try:
            if part["rot"] != [0.0, 0.0, 0.0]:
                raise Refused("a carrier whose model node is turned")
            if names.count(point["bone"]) != 1:
                raise Refused("the carrier's model has no one bone %s" % point["bone"])
            rider_prefab = context.scene(point["rider"])
            rider_part = prefab_parts(rider_prefab)
            if mount_points(rider_prefab):
                raise Refused("a rider with mount points of its own")
            if rider_part["rot"] != [0.0, 0.0, 0.0] or "ikPoints" in rider_part:
                raise Refused("a rider whose model node is turned or holds an IK point")
            rider_asm = context.scene(rider_part["asm"])
            states = asm_states(rider_asm, context.remapping)
            rider_states(states)
            rider_gaps = []
            rider_model, rider_clips, textures, rider_images = bake_model(context, label, rider_part, states, rider_gaps, gap)
            check_rates(states, rider_clips)
            check_hides(states, rider_model, rider_clips)
            reach, low, high = skinned_bounds(rider_model, list(rider_clips.values()))
        except Refused as refused:
            reasons.append(str(refused))
        if reasons:
            gaps.append(dict(gap, why="not drawn: %s" % "; ".join(reasons)))
            continue
        gaps.extend(rider_gaps)
        images.extend(rider_images)
        bone = names.index(point["bone"])
        riders.append(
            {
                "bone": point["bone"],
                "node": bone,
                "boneReach": rounded(bone_reach(model, clips, bone, part)),
                "rider": point["rider"],
                "prefab": rider_part,
                "textures": textures,
                "asm": {"default": rider_asm["DefaultState"], "states": states},
                "clips": {path: rider_clips[path] for path in sorted(rider_clips)},
                "bounds": {"reach": rounded(reach), "low": rounded(low), "high": rounded(high)},
                **rider_model,
            }
        )
    return riders


def environment(env):
    """The actor environment's orthographic camera and main light, in the prefab's z-up space."""
    cameras, lights = [], []

    def walk(node, matrix, position):
        local = euler_matrix(node.get("rot", [0, 0, 0]))
        placed = [p + q for p, q in zip(position, apply3(matrix, node.get("pos", [0, 0, 0])))]
        turned = mat3(matrix, local)
        for component in node.get("components", []):
            if component.get("objectType") == CAMERA_COMPONENT:
                cameras.append((node, component, turned, placed))
            if component.get("objectType") == LIGHT_COMPONENT and component.get("MainLight"):
                lights.append((node, component, turned))
        for child in node.get("children", []):
            walk(child, turned, placed)

    root = env["data"]
    walk(root, [[1, 0, 0], [0, 1, 0], [0, 0, 1]], [0, 0, 0])
    if len(cameras) != 1 or not cameras[0][1].get("IsOrtho"):
        raise Refused("the actor environment has %d cameras, one orthographic expected" % len(cameras))
    if len(lights) != 1:
        raise Refused("the actor environment has %d main lights, one expected" % len(lights))
    node, component, turned, placed = cameras[0]
    forward, up = apply3(turned, FORWARD), apply3(turned, UP)
    distance = sum(p * p for p in placed) ** 0.5
    aim = [p + distance * f for p, f in zip(placed, forward)]
    if distance == 0 or max(abs(v) for v in aim) > AIM_TOLERANCE:
        raise Refused("the environment camera does not look at the actor's origin: %s" % aim)
    camera = {
        "node": node.get("name"),
        "orthoWidth": rounded(component.get("OrthoWidth", 0)),
        "orthoHeight": rounded(component.get("OrthoHeight", 0)),
        "position": [rounded(v) for v in placed],
        "forward": [rounded(v) for v in forward],
        "up": [rounded(v) for v in up],
        "tiltDegrees": rounded(math.degrees(math.acos(min(1.0, -forward[2])))),
    }
    node, component, turned = lights[0]
    direction = apply3(turned, FORWARD)
    if direction[2] > -AIM_TOLERANCE:
        raise Refused("the environment's main light does not point down: %s" % direction)
    light = {
        "node": node.get("name"),
        "rot": [rounded(v) for v in node.get("rot", [0, 0, 0])],
        "direction": [rounded(v) for v in direction],
        "intensity": rounded(component.get("Intensity", 1)),
        "color": [component["Color"][c] for c in "rgb"],
        "ambient": [component["Ambient"][c] for c in "rgb"],
    }
    return camera, light


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--xapk", required=True)
    parser.add_argument("--out", required=True)
    parser.add_argument("--work", required=True, help="where the inner package is unpacked; not output")
    parser.add_argument("--lock", required=True)
    parser.add_argument("--python", default=sys.executable, help="the Python that runs the converter")
    parser.add_argument("--write-lock", action="store_true")
    args = parser.parse_args()
    try:
        bake(args)
    except Refused as refused:
        sys.exit("refused: %s" % refused)


if __name__ == "__main__":
    main()
