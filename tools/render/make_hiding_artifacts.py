#!/usr/bin/env python3
"""Turns a harness run with a Tesla into what a person looks at: the Tesla, tick by tick, with the
frame of its timeline each tick shows (docs/findings/hiding-buildings.md).

Usage: make_hiding_artifacts.py <render dir> <entity id> <first tick> <last tick> <every> <out.png>

Reads the run's scenes.txt and frames/, and writes a sheet of the entity's square at each tick
asked for, labelled with the tick and the frame its body shows, and prints the frame of every tick
of the range, as runs.
"""
import os
import re
import sys

from PIL import Image, ImageDraw

BG = (24, 26, 30)
FG = (235, 235, 235)
LABEL_H = 14
HALF = 70

BODY = re.compile(
    r"Sprite\[id=(\d+), side=\d, row=(Tesla\w*), sc=\w+, clip=(\w+), frame=(\d+), mirrored=\w+, x=([\d.]+), y=([\d.]+)"
)


def bodies(path, entity):
    """Per tick, the entity's body sprite: its frame and place. The first sprite of a scene with its
    id and row is the body; a silhouette is not a sprite."""
    found, tick = {}, None
    with open(path, encoding="utf-8") as scenes:
        for line in scenes:
            head = re.match(r"scene tick=(\d+)", line)
            if head:
                tick = int(head[1])
                continue
            match = BODY.match(line)
            if match and int(match[1]) == entity and tick not in found:
                found[tick] = (int(match[4]), float(match[5]), float(match[6]))
    return found


def crop(root, tick, x, y):
    """A square of the 720x1280 frame around a point in game units, side 0 at the bottom. The arena
    is framed by the replay camera (ArenaCamera, ArenaCameraTest.arenaInsideTheView): x 72 to 648
    across, its far edge 266.7 pixels from the top and its near edge 1085.9."""
    image = Image.open(os.path.join(root, "frames", "t%04d-3.png" % tick)).convert("RGB")
    px, py = 72 + x * 576 / 18000, 1280 * 250 / 1200 + (32000 - y) * 819.2 / 32000
    return image.crop((int(px - HALF), int(py - HALF * 1.4), int(px + HALF), int(py + HALF * 0.6)))


def main():
    root, entity, first, last, every, out = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4]), int(sys.argv[5]), sys.argv[6]
    found = bodies(os.path.join(root, "scenes.txt"), entity)
    ticks = [t for t in range(first, last + 1) if t in found]
    runs = []
    for t in ticks:
        if runs and runs[-1][2] == found[t][0] and runs[-1][1] == t - 1:
            runs[-1][1] = t
        else:
            runs.append([t, t, found[t][0]])
    for start, end, frame in runs:
        print("ticks %d-%d frame %d" % (start, end, frame))
    shown = [t for t in ticks if (t - first) % every == 0]
    columns = 10
    size = 2 * HALF
    rows = (len(shown) + columns - 1) // columns
    sheet = Image.new("RGB", (columns * (size + 4) + 4, rows * (size + LABEL_H + 4) + 4), BG)
    draw = ImageDraw.Draw(sheet)
    for i, t in enumerate(shown):
        frame, x, y = found[t]
        cx, cy = 4 + (i % columns) * (size + 4), 4 + (i // columns) * (size + LABEL_H + 4)
        sheet.paste(crop(root, t, x, y), (cx, cy + LABEL_H))
        draw.text((cx + 2, cy + 2), "t%d f%d" % (t, frame), fill=FG)
    sheet.save(out, optimize=True)


if __name__ == "__main__":
    main()
