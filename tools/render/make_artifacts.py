#!/usr/bin/env python3
"""Turns a harness run's frames into what a person looks at, and checks the attack alignment.

Usage: make_artifacts.py <render dir> <output dir>

Writes:
  overview.png     the whole arena at moments of the battle, labelled by tick
  attack-cycle.png one Archer's attack, tick by tick, with the tick the arrow is told marked
  tween.png        one Archer walking, refresh by refresh: frames between ticks
  archer-duel.gif  the fight in real time at 10 frames a second, at 270x480
  alignment.txt    for each arrow the battle fires, the shooter's clip frame on that tick
"""
import os
import re
import sys

from PIL import Image, ImageDraw

LABEL_H = 18
BG = (24, 26, 30)
FG = (235, 235, 235)
MARK = (255, 210, 70)


def frame(root, tick, refresh=3):
    return Image.open(os.path.join(root, "frames", "t%04d-%d.png" % (tick, refresh))).convert("RGB")


def read_scenes(path):
    """Per tick, the last refresh's sprites and each arrow's first tick."""
    sprites, arrows, tick = {}, [], None
    seen = set()
    sprite = re.compile(
        r"Sprite\[id=(\d+), side=(\d), row=Archer, sc=\w+, clip=(\w+), frame=(\d+), mirrored=(\w+), x=([\d.]+), y=([\d.]+)"
    )
    arrow = re.compile(r"Sprite\[id=(\d+), side=(\d), row=ArcherArrow,")
    with open(path, encoding="utf-8") as scenes:
        for line in scenes:
            head = re.match(r"scene tick=(\d+)", line)
            if head:
                tick = int(head[1])
                sprites[tick] = {}
                continue
            found = sprite.match(line)
            if found:
                sprites[tick][int(found[1])] = (found[3], int(found[4]), float(found[6]), float(found[7]), int(found[2]))
                continue
            found = arrow.match(line)
            if found and found[1] not in seen:
                seen.add(found[1])
                arrows.append((tick, int(found[2])))
    return sprites, arrows


def sheet(cells, columns, cell_size):
    """A grid of (image, label, marked) cells."""
    rows = (len(cells) + columns - 1) // columns
    width, height = cell_size
    out = Image.new("RGB", (columns * (width + 4) + 4, rows * (height + LABEL_H + 4) + 4), BG)
    draw = ImageDraw.Draw(out)
    for i, (image, label, marked) in enumerate(cells):
        x = 4 + (i % columns) * (width + 4)
        y = 4 + (i // columns) * (height + LABEL_H + 4)
        out.paste(image, (x, y + LABEL_H))
        draw.text((x + 2, y + 3), label, fill=MARK if marked else FG)
        if marked:
            draw.rectangle((x, y + LABEL_H, x + width - 1, y + LABEL_H + height - 1), outline=MARK, width=2)
    return out


def crop_around(image, x, y, half=90):
    """A square of the 720x1280 frame around a point in game units, with side 0 at the bottom."""
    # The renderer's camera at this size (ArenaCamera): the replay framing shows 1200 art units down
    # the view from 250 above the arena's far edge, at the client's 0.03 and 0.024 art units a game
    # unit, with the arena centred across.
    pixels_per_art = 1280 / 1200
    px = 360 + (x - 9000) * 0.03 * pixels_per_art
    py = (250 + (32000 - y) * 0.024) * pixels_per_art - 20
    box = (int(px - half), int(py - half), int(px + half), int(py + half))
    return image.crop(box)


def main():
    root, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    sprites, arrows = read_scenes(os.path.join(root, "scenes.txt"))
    last = max(sprites)

    lines = ["tick  side  shooters' clip and frame on that tick (action_frame of this clip is 14)"]
    aligned = shots = 0
    for tick, side in arrows:
        on_side = {i: s for i, s in sprites[tick].items() if s[4] == side and "attack1" in s[0]}
        shots += 1
        if any(s[1] == 14 for s in on_side.values()):
            aligned += 1
        lines.append("%4d  %4d  %s" % (tick, side, {i: "%s@%d" % (s[0], s[1]) for i, s in sorted(on_side.items())}))
    lines.append("%d of %d arrows are told on a tick a shooter on their side shows action_frame" % (aligned, shots))
    with open(os.path.join(out, "alignment.txt"), "w", encoding="utf-8", newline="\n") as report:
        report.write("\n".join(lines) + "\n")
    print(lines[-1])
    if aligned != shots:
        sys.exit("the attack clip has drifted from the arrows: see alignment.txt")

    # The whole arena at moments: before any play, walking, the first shots, the duel, the end.
    first_shot = arrows[0][0]
    moments = sorted({0, 195, 260, first_shot, first_shot + 25, arrows[-1][0], last})
    size = (270, 480)
    cells = [(frame(root, t).resize(size, Image.LANCZOS), "tick %d" % t, False) for t in moments]
    sheet(cells, 4, size).quantize(128, dither=Image.NONE).save(os.path.join(out, "overview.png"), optimize=True)

    # One Archer's first attack cycle, every tick, marking the arrow's tick.
    shooter = next(i for i, s in sprites[first_shot].items() if s[4] == 0 and "attack1" in s[0])
    x, y = sprites[first_shot][shooter][2:4]
    fired = {t for t, side in arrows if side == 0}
    cells = []
    for t in range(first_shot - 9, first_shot + 11):
        if shooter in sprites[t]:
            clip, number, *_ = sprites[t][shooter]
            cells.append((crop_around(frame(root, t), x, y), "t%d f%d" % (t, number), t in fired))
    sheet(cells, 5, (180, 180)).save(os.path.join(out, "attack-cycle.png"), optimize=True)

    # A walking Archer, every refresh for four ticks: the position moves between ticks, the clip
    # frame holds.
    walker = next(i for i, s in sprites[260].items())
    x, y = sprites[260][walker][2:4]
    cells = []
    for t in range(260, 264):
        for refresh in (1, 2, 3):
            image = crop_around(frame(root, t, refresh), x, y, 60)
            cells.append((image, "t%d %d/3 f%d" % (t, refresh, sprites[t][walker][1]), False))
    sheet(cells, 6, (120, 120)).save(os.path.join(out, "tween.png"), optimize=True)

    # The fight at real time: one frame every second tick, 100 ms each. The arena's art is too rich
    # for a small file at more.
    gif_ticks = range(max(0, first_shot - 40), min(last, arrows[-1][0] + 40) + 1, 2)
    images = [frame(root, t).resize((270, 480), Image.BILINEAR).quantize(48, dither=Image.NONE) for t in gif_ticks]
    images[0].save(
        os.path.join(out, "archer-duel.gif"),
        save_all=True,
        append_images=images[1:],
        duration=100,
        loop=0,
        optimize=True,
    )


if __name__ == "__main__":
    main()
