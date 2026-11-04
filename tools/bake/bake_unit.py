#!/usr/bin/env python3
"""Bake one 2D unit from the raw game package into what the renderer plugin loads.

Reads, in memory, from the XAPK (never extracts it or runs anything from it):
  assets/sc/<file>.sc        the unit's clips and shapes (SC v5, SC2 flatbuffers)
  assets/sc/<file>_0.sctx    its atlas (flatbuffer header, mip table, zstd ASTC)
  assets/csv_logic/characters/<row>.toml    the row's attack timing

Writes <out>/atlas_0.png, <out>/unit.json and <out>/manifest.json. The output is
deterministic: the same package gives the same bytes. See docs/provenance/w22-first-slice.md.

Only flat clips are accepted: a clip holding a nested clip, a mask modifier, a text field, a
scaling grid or a blend other than normal is refused, not approximated, because nested playback
and those features are not settled yet (docs/findings/sc-decode-prototype.md).

Layouts follow SupercellFlash @41e894d (MIT, sc2_schemas/) and SupercellTexture @ebd2b0e
(read for layout only). The field slots below are those schemas' declaration order.

Usage: bake_unit.py --xapk <file> --out <dir> --lock <file> [--sc chr_archer] [--row archer]
"""
import argparse
import hashlib
import json
import lzma
import os
import re
import struct
import sys
import zipfile

import texture2ddecoder
import zstandard
from PIL import Image

NO_INDEX = 0xFFFF
# ScPixel values with the square ASTC blocks the census found (SupercellTexture ScPixel.hpp): the
# block's side by pixel type. Any other type is refused.
ASTC_BLOCK = {186: 4, 190: 6, 194: 8, 204: 4, 208: 6, 212: 8}
PRECISION = {2: 20.0, 3: 1024.0}  # SC2 Precision: Twip, Optimized; others are 1
BLEND_NORMAL = (0, 1, 2)  # Normal, Normal1, Layer
ZSTD_MAGIC = b"\x28\xb5\x2f\xfd"
FLOAT_DECIMALS = 4


class Refused(Exception):
    """The input holds something this bake does not handle."""


class Table:
    """A flatbuffer table: reads a field by its schema slot."""

    def __init__(self, buf, pos):
        self.buf, self.pos = buf, pos
        self.vtable = pos - struct.unpack_from("<i", buf, pos)[0]
        self.vsize = struct.unpack_from("<H", buf, self.vtable)[0]

    @classmethod
    def root(cls, buf):
        return cls(buf, struct.unpack_from("<I", buf, 0)[0])

    def _offset(self, slot):
        entry = 4 + 2 * slot
        if entry >= self.vsize:
            return 0
        return struct.unpack_from("<H", self.buf, self.vtable + entry)[0]

    def has(self, slot):
        return self._offset(slot) != 0

    def scalar(self, slot, fmt, default=0):
        off = self._offset(slot)
        return struct.unpack_from("<" + fmt, self.buf, self.pos + off)[0] if off else default

    def _vector(self, slot):
        off = self._offset(slot)
        if not off:
            return None, 0
        at = self.pos + off
        start = at + struct.unpack_from("<I", self.buf, at)[0]
        return start + 4, struct.unpack_from("<I", self.buf, start)[0]

    def length(self, slot):
        return self._vector(slot)[1]

    def scalars(self, slot, fmt):
        start, count = self._vector(slot)
        if not count:
            return []
        return list(struct.unpack_from("<%d%s" % (count, fmt), self.buf, start))

    def tables(self, slot):
        start, count = self._vector(slot)
        result = []
        for i in range(count or 0):
            at = start + 4 * i
            result.append(Table(self.buf, at + struct.unpack_from("<I", self.buf, at)[0]))
        return result

    def structs(self, slot, size):
        start, count = self._vector(slot)
        return [start + i * size for i in range(count or 0)]

    def strings(self, slot):
        start, count = self._vector(slot)
        result = []
        for i in range(count or 0):
            at = start + 4 * i
            s = at + struct.unpack_from("<I", self.buf, at)[0]
            n = struct.unpack_from("<I", self.buf, s)[0]
            result.append(self.buf[s + 4 : s + 4 + n].decode("utf-8", "replace"))
        return result


def read_sc(data):
    """The clips of an SC v5 file: the exports, shapes, points, matrix banks and clips."""
    if data[:2] != b"SC":
        raise Refused("not an SC file")
    version = struct.unpack_from("<I", data, 2)[0]
    if version != 5:
        raise Refused("SC version %d, only 5 is read" % version)
    size = struct.unpack_from("<I", data, 6)[0]
    pos = 10
    header = Table.root(data[pos : pos + size])
    pos += size
    if header.scalar(12, "I"):
        raise Refused("external matrix banks")
    compressed = header.scalar(11, "I")
    body = data[pos : pos + (compressed or len(data) - pos)]
    if body[:4] == ZSTD_MAGIC:
        body = zstandard.ZstdDecompressor().decompressobj().decompress(body)
    scale_div = PRECISION.get(header.scalar(1, "I"), 1.0)
    move_div = PRECISION.get(header.scalar(0, "I"), 1.0)

    storage_size = struct.unpack_from("<I", body, 0)[0]
    storage = Table.root(body[4 : 4 + storage_size])
    strings = storage.strings(0)
    elements = storage.scalars(4, "H")
    points_start, points_bytes = storage._vector(5)
    if points_bytes % 12:
        raise Refused("points are not 12-byte vertices")
    points = list(struct.iter_unpack("<ffHH", storage.buf[points_start : points_start + points_bytes]))
    banks = [read_bank(bank, scale_div, move_div) for bank in storage.tables(6)]

    # After the data storage, size-prefixed chunks: export names, text fields, shapes, clips,
    # modifiers, textures.
    chunks, at = [], header.scalar(8, "I")
    while at + 4 <= len(body):
        n = struct.unpack_from("<I", body, at)[0]
        chunks.append(body[at + 4 : at + 4 + n])
        at += 4 + n
    names = Table.root(chunks[0])
    exports = {strings[r]: i for r, i in zip(names.scalars(1, "I"), names.scalars(0, "H"))}

    shapes = {}
    for shape in Table.root(chunks[2]).tables(0):
        # 16 bytes: an unused word, then the texture, the point count and the point offset
        commands = [struct.unpack_from("<III", shape.buf, c + 4) for c in shape.structs(1, 16)]
        shapes[shape.scalar(0, "H")] = commands

    clips = {}
    for clip in Table.root(chunks[3]).tables(0):
        frames = [struct.unpack_from("<II", clip.buf, f) for f in clip.structs(8, 8)]
        if not frames and clip.length(12):
            raise Refused("short frames in clip %d" % clip.scalar(0, "H"))
        clips[clip.scalar(0, "H")] = {
            "children": clip.scalars(5, "H"),
            "blend": clip.scalars(7, "B"),
            "frames": frames,
            "offset": clip.scalar(9, "I"),
            "bank": clip.scalar(10, "H"),
            "fps": clip.scalar(2, "B"),
            "grid": clip.has(11),
        }
    return {
        "strings": strings,
        "elements": elements,
        "points": points,
        "banks": banks,
        "exports": exports,
        "shapes": shapes,
        "clips": clips,
    }


def read_bank(bank, scale_div, move_div):
    buf = bank.buf
    matrices = [struct.unpack_from("<6f", buf, m) for m in bank.structs(0, 24)]
    if not matrices:
        matrices = [
            tuple(v / scale_div for v in raw[:4]) + tuple(v / move_div for v in raw[4:])
            for raw in (struct.unpack_from("<6h", buf, m) for m in bank.structs(2, 12))
        ]
    colors = [struct.unpack_from("<7B", buf, c) for c in bank.structs(1, 7)]
    return matrices, colors


def round_float(value):
    rounded = round(float(value), FLOAT_DECIMALS)
    return 0.0 if rounded == 0 else rounded


def bake_clip(sc, name, shape_index):
    """One export as draws per frame: [shape index, 6 matrix values, 7 colour values]."""
    clip = sc["clips"].get(sc["exports"][name])
    if clip is None:
        raise Refused("%s is not a clip" % name)
    if clip["grid"]:
        raise Refused("%s has a scaling grid" % name)
    if any(b not in BLEND_NORMAL for b in clip["blend"]):
        raise Refused("%s uses blend %s" % (name, sorted(set(clip["blend"]))))
    matrices, colors = sc["banks"][clip["bank"]]
    frames, labels, at = [], {}, clip["offset"]
    for index, (used, label) in enumerate(clip["frames"]):
        if sc["strings"][label]:
            labels[sc["strings"][label]] = index
        draws = []
        for i in range(used):
            child, m, c = sc["elements"][at + 3 * i : at + 3 * i + 3]
            target = clip["children"][child]
            if target not in sc["shapes"]:
                raise Refused("%s holds object %d, which is not a shape" % (name, target))
            matrix = matrices[m] if m != NO_INDEX else (1, 0, 0, 1, 0, 0)
            color = colors[c] if c != NO_INDEX else (255, 255, 255, 255, 0, 0, 0)
            draws.append(
                [shape_index(target)]
                + [round_float(v) for v in matrix]
                + [int(v) for v in color]
            )
        at += 3 * used
        frames.append(draws)
    return {"fps": clip["fps"], "labels": labels, "frames": frames}


def bake_shape(sc, shape_id):
    """A shape as triangle strips: [[x, y, u, v, ...], ...], u and v from 0 to 1."""
    strips = []
    for texture, count, offset in sc["shapes"][shape_id]:
        if texture != 0:
            raise Refused("shape %d uses texture %d" % (shape_id, texture))
        strip = []
        for x, y, u, v in sc["points"][offset : offset + count]:
            strip += [round_float(x), round_float(y), round(u / 65535, 6), round(v / 65535, 6)]
        strips.append(strip)
    return strips


def read_sctx(data):
    """The atlas of an .sctx file as a PIL image."""
    n = struct.unpack_from("<I", data, 0)[0]
    head = data[4 : 4 + n]
    if head[4:8] != b"SCTX":
        raise Refused("not an SCTX header")
    table = Table.root(head)
    pixel, width, height = table.scalar(1, "I"), table.scalar(2, "H"), table.scalar(3, "H")
    levels, flags, length = table.scalar(4, "B", 1), table.scalar(6, "I"), table.scalar(7, "i")
    if levels != 1:
        raise Refused("%d mip levels" % levels)
    block = ASTC_BLOCK.get(pixel)
    if block is None:
        raise Refused("pixel type %d" % pixel)
    at = 4 + n
    at += 4 + struct.unpack_from("<I", data, at)[0]
    if flags & 8:
        at = (at + 15) & ~15
    if data[at : at + 4] != ZSTD_MAGIC:
        raise Refused("payload is not zstd")
    payload = zstandard.ZstdDecompressor().stream_reader(data[at:]).read(length)
    expected = ((width + block - 1) // block) * ((height + block - 1) // block) * 16
    if len(payload) != expected:
        raise Refused("payload is %d bytes, %d expected" % (len(payload), expected))
    raw = texture2ddecoder.decode_astc(payload, width, height, block, block)
    return Image.frombuffer("RGBA", (width, height), raw, "raw", "BGRA", 0, 1).copy(), pixel, block


def read_row(data, row):
    """The values the plugin takes from a row's .toml: LZMA with a 32-bit size, then plain text."""
    alone = data[:9] + b"\0\0\0\0" + data[9:]
    text = lzma.LZMADecompressor(format=lzma.FORMAT_ALONE).decompress(alone).decode("utf-8")
    values = {}
    for key, pattern in (
        ("HitSpeed", r"(\d+)"),
        ("LoadTime", r"(\d+)"),
        ("Scale", r"(\d+)"),
        ("BlueExportName", r'"(\w+)"'),
        ("RedExportName", r'"(\w+)"'),
    ):
        found = re.findall(r"^\s*%s\s*=\s*%s\s*$" % (key, pattern), text, re.M)
        if len(found) != 1:
            raise Refused("row %s: %d values of %s" % (row, len(found), key))
        values[key] = int(found[0]) if pattern == r"(\d+)" else found[0]
    return values


def short_sha(data):
    return hashlib.sha256(data).hexdigest()[:16]


def bake(args):
    with zipfile.ZipFile(args.xapk) as package:
        # Streamed, not read whole: the inner package is most of a gigabyte.
        with package.open(args.apk) as apk_stream, zipfile.ZipFile(apk_stream) as apk:
            sc_path = "assets/sc/%s.sc" % args.sc
            sctx_path = "assets/sc/%s_0.sctx" % args.sc
            row_path = "assets/csv_logic/characters/%s.toml" % args.row
            sc_bytes, sctx_bytes = apk.read(sc_path), apk.read(sctx_path)
            row_bytes = apk.read(row_path)
            fingerprint = json.loads(apk.read("assets/fingerprint.json"))

    # The renderer's version lock: another package's art is refused, never presented as this one's.
    with open(args.lock, encoding="utf-8") as lock_file:
        lock = json.load(lock_file)
    sources = {
        sc_path: short_sha(sc_bytes),
        sctx_path: short_sha(sctx_bytes),
        row_path: short_sha(row_bytes),
    }
    if sources != lock["sources"]:
        raise Refused("sources are not the lock's: %s against %s" % (sources, lock["sources"]))

    sc = read_sc(sc_bytes)
    shape_ids = []

    def shape_index(shape_id):
        if shape_id not in shape_ids:
            shape_ids.append(shape_id)
        return shape_ids.index(shape_id)

    timing = read_row(row_bytes, args.row)
    prefixes = (timing["BlueExportName"] + "_", timing["RedExportName"] + "_")
    names = sorted(n for n in sc["exports"] if n.startswith(prefixes))
    if not names:
        raise Refused("no export starts with %s" % (prefixes,))
    clips = {name: bake_clip(sc, name, shape_index) for name in names}
    atlas, pixel, block = read_sctx(sctx_bytes)

    os.makedirs(args.out, exist_ok=True)
    atlas_path = os.path.join(args.out, "atlas_0.png")
    atlas.save(atlas_path, format="PNG", compress_level=9, optimize=False)
    unit = {
        "atlas": {"file": "atlas_0.png", "width": atlas.width, "height": atlas.height},
        "hitSpeedMs": timing["HitSpeed"],
        "loadTimeMs": timing["LoadTime"],
        "scalePercent": timing["Scale"],
        "blueExport": timing["BlueExportName"],
        "redExport": timing["RedExportName"],
        "shapes": [bake_shape(sc, shape_id) for shape_id in shape_ids],
        "clips": clips,
    }
    write_json(os.path.join(args.out, "unit.json"), unit, compact=True)
    write_json(
        os.path.join(args.out, "manifest.json"),
        {
            "dataVersionOfPackage": fingerprint.get("version"),
            "fingerprintSha": fingerprint.get("sha"),
            "package": os.path.basename(args.xapk),
            "dataVersion": lock["dataVersion"],
            "sources": sources,
            "astc": {"pixelType": pixel, "block": block},
            "clipCount": len(clips),
            "frameCount": sum(len(c["frames"]) for c in clips.values()),
            "shapeCount": len(shape_ids),
            "outputs": {
                "atlas_0.png": short_sha(open(atlas_path, "rb").read()),
                "unit.json": short_sha(open(os.path.join(args.out, "unit.json"), "rb").read()),
            },
        },
        compact=False,
    )


def write_json(path, value, compact):
    with open(path, "w", encoding="utf-8", newline="\n") as out:
        if compact:
            json.dump(value, out, sort_keys=True, separators=(",", ":"))
        else:
            json.dump(value, out, sort_keys=True, indent=2)
        out.write("\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--xapk", required=True)
    parser.add_argument("--apk", default="split_3.apk")
    parser.add_argument("--out", required=True)
    parser.add_argument("--sc", default="chr_archer")
    parser.add_argument("--row", default="archer")
    parser.add_argument("--lock", required=True)
    args = parser.parse_args()
    try:
        bake(args)
    except Refused as refused:
        sys.exit("refused: %s" % refused)


if __name__ == "__main__":
    main()
