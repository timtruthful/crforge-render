#!/usr/bin/env python3
"""Turns a harness run with chosen ticks into what a person looks at, and checks the towers' timing.

Usage: make_arena_artifacts.py <render dir> <output dir>

Reads <render dir>/scenes.txt, which covers every tick, and the frames that were written: a run with
-Pcrforge.ticks writes few. Writes:
  tower-alignment.txt  for each arrow a princess tower fires, its troop's clip frame on that tick
  tower-moments.txt    the tick each tower fell and each King woke, as the scenes show them
  arena.png            the first written frame
  tower-fall.png       the frames around the first tower to fall, when they were written
  king-wakes.png       the King's activation, when its frames were written
  tower-fall.gif       the fall at half size, one frame a tick, when written
"""
import os
import re
import sys

from PIL import Image, ImageDraw

# The label of chr_princess's princess_tower_attack1 clips, read from the bake.
ACTION_FRAME = 26
BG = (24, 26, 30)
FG = (235, 235, 235)
LABEL_H = 18
SPRITE = re.compile(r"Sprite\[id=(\d+), side=(\d), row=(\w+), sc=\w+, clip=(\w+), frame=(\d+), mirrored=\w+, x=([\d.]+), y=([\d.]+)")
PLACEHOLDER = re.compile(r"Placeholder\[id=(\d+), kind=PROJECTILE, name=(\w+), side=(\d)")


def read_scenes(path):
    """Per tick, the last refresh's towers' sprites; and each tower arrow's first tick."""
    towers, arrows, tick, seen = {}, [], None, set()
    with open(path, encoding="utf-8") as scenes:
        for line in scenes:
            head = re.match(r"scene tick=(\d+)", line)
            if head:
                tick = int(head[1])
                towers[tick] = []
                continue
            sprite = SPRITE.match(line)
            if sprite:
                row = sprite[3]
                if row in ("PrincessTower", "KingTower", "TowerPrincess"):
                    towers[tick].append((int(sprite[1]), int(sprite[2]), row, sprite[4], int(sprite[5])))
                if row == "TowerPrincessProjectile" and sprite[1] not in seen:
                    seen.add(sprite[1])
                    arrows.append((tick, int(sprite[2])))
                continue
            placeholder = PLACEHOLDER.match(line)
            if placeholder and placeholder[2] == "TowerPrincessProjectile" and placeholder[1] not in seen:
                seen.add(placeholder[1])
                arrows.append((tick, int(placeholder[3])))
    return towers, arrows


def frame_path(root, tick, refresh=3):
    return os.path.join(root, "frames", "t%04d-%d.png" % (tick, refresh))


def frame(root, tick, refresh=3):
    return Image.open(frame_path(root, tick, refresh)).convert("RGB")


def sheet(cells, columns, size):
    rows = (len(cells) + columns - 1) // columns
    out = Image.new("RGB", (columns * (size[0] + 4) + 4, rows * (size[1] + LABEL_H + 4) + 4), BG)
    draw = ImageDraw.Draw(out)
    for i, (image, label) in enumerate(cells):
        x = 4 + (i % columns) * (size[0] + 4)
        y = 4 + (i // columns) * (size[1] + LABEL_H + 4)
        out.paste(image.resize(size, Image.LANCZOS), (x, y + LABEL_H))
        draw.text((x + 2, y + 3), label, fill=FG)
    return out


def main():
    root, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    towers, arrows = read_scenes(os.path.join(root, "scenes.txt"))

    lines = ["tick  side  troops' clip and frame on that tick (action_frame of these clips is %d)" % ACTION_FRAME]
    aligned = 0
    for tick, side in arrows:
        troops = [s for s in towers[tick] if s[2] == "TowerPrincess" and s[1] == side]
        aligned += any("attack1" in s[3] and s[4] == ACTION_FRAME for s in troops)
        lines.append("%4d  %4d  %s" % (tick, side, {s[0]: "%s@%d" % (s[3], s[4]) for s in troops}))
    lines.append("%d of %d arrows are told on a tick a troop on their side shows action_frame" % (aligned, len(arrows)))
    with open(os.path.join(out, "tower-alignment.txt"), "w", encoding="utf-8", newline="\n") as report:
        report.write("\n".join(lines) + "\n")
    print(lines[-1])

    moments, fall, wake = [], None, None
    ruined, woken = set(), set()
    for tick in sorted(towers):
        for tower_id, side, row, clip, number in towers[tick]:
            if clip.startswith("Tower_destroyed") and tower_id not in ruined:
                ruined.add(tower_id)
                moments.append("%d: %s %d of side %d fell" % (tick, row, tower_id, side))
                fall = fall if fall is not None else tick
            if clip.startswith("KingTower") and number > 0 and tower_id not in woken:
                woken.add(tower_id)
                moments.append("%d: the King of side %d woke" % (tick, side))
                wake = wake if wake is not None else tick
    with open(os.path.join(out, "tower-moments.txt"), "w", encoding="utf-8", newline="\n") as report:
        report.write("\n".join(moments) + "\n")
    print("\n".join(moments))

    written = [t for t in sorted(towers) if os.path.exists(frame_path(root, t))]
    if not written:
        sys.exit("no frames were written")
    frame(root, written[0]).save(os.path.join(out, "arena.png"), optimize=True)
    if fall is not None:
        ticks = [t for t in range(fall - 6, fall + 18, 2) if t in written]
        if ticks:
            sheet([(frame(root, t), "tick %d" % t) for t in ticks], 6, (180, 320)).save(
                os.path.join(out, "tower-fall.png"), optimize=True
            )
        ticks = [t for t in range(fall - 20, fall + 40) if t in written]
        if ticks:
            images = [frame(root, t).resize((360, 640), Image.BILINEAR).quantize(64, dither=Image.NONE) for t in ticks]
            images[0].save(
                os.path.join(out, "tower-fall.gif"), save_all=True, append_images=images[1:], duration=50, loop=0, optimize=True
            )
    if wake is not None:
        ticks = [t for t in range(wake, wake + 72, 8) if t in written]
        if ticks:
            sheet([(frame(root, t), "tick %d" % t) for t in ticks], 5, (180, 320)).save(
                os.path.join(out, "king-wakes.png"), optimize=True
            )


if __name__ == "__main__":
    main()
