#!/usr/bin/env python3
"""Turns the roster's harness runs into what a person looks at, and the parity table.

Usage: make_roster_artifacts.py <battle render> <sheet render> <sweep render> <manifest.json>
         <roster.json> <artifacts dir> <parity table file>

Writes into the artifacts dir:
  roster-battle.gif  the multi-unit battle's last 300 ticks in real time: every second tick, 10 frames a
                     second, at 216x384
  overview.png       the whole arena at moments of that battle, labelled by tick
  roster-*.png       every row of the roster drawn alone, labelled
and the parity table: one line per form and per row, saying what shows and what is missing.
"""
import csv
import json
import os
import re
import sys

from PIL import Image, ImageDraw

BG = (24, 26, 30)
FG = (235, 235, 235)
BAD = (255, 90, 90)
LABEL_H = 14
TOWER_SHOTS = ("KingProjectile", "TowerPrincessProjectile")


def frame(root, tick, refresh=3):
    return Image.open(os.path.join(root, "frames", "t%04d-%d.png" % (tick, refresh))).convert("RGB")


def sheet(cells, columns, size, path):
    rows = (len(cells) + columns - 1) // columns
    out = Image.new("RGB", (columns * (size + 2), rows * (size + LABEL_H + 2)), BG)
    draw = ImageDraw.Draw(out)
    for i, (file, label, good) in enumerate(cells):
        x, y = (i % columns) * (size + 2), (i // columns) * (size + LABEL_H + 2)
        out.paste(Image.open(file).convert("RGB").resize((size, size), Image.LANCZOS), (x, y + LABEL_H))
        draw.text((x + 1, y + 1), label[:int(size / 6)], fill=FG if good else BAD)
    out.save(path, optimize=True)


def main():
    battle, sheet_dir, sweep, manifest_path, roster_path, out, table_path = sys.argv[1:8]
    os.makedirs(out, exist_ok=True)
    with open(manifest_path, encoding="utf-8") as file:
        manifest = json.load(file)
    with open(roster_path, encoding="utf-8") as file:
        roster = json.load(file)
    with open(os.path.join(sheet_dir, "cells.tsv"), encoding="utf-8") as file:
        cells = list(csv.DictReader(file, delimiter="\t"))

    # Every row alone.
    for name, pose, kinds, columns in (
        ("units-attack-red", "attack-red", ("CHARACTER",), 16),
        ("units-run-blue", "run-blue", ("CHARACTER",), 16),
        ("buildings", "idle-blue", ("BUILDING",), 8),
        ("projectiles", "blue", ("PROJECTILE",), 14),
        ("area-effects", "blue", ("AEO",), 8),
    ):
        chosen = [c for c in cells if c["pose"] == pose and c["kind"] in kinds]
        sheet(
            [(os.path.join(sheet_dir, "cells", c["cell"]), c["row"], c["drew"] == "true") for c in chosen],
            columns,
            100,
            os.path.join(out, "roster-%s.png" % name),
        )

    # The battle.
    ticks = sorted(
        int(m[1]) for m in (re.match(r"t(\d+)-3\.png", f) for f in os.listdir(os.path.join(battle, "frames"))) if m
    )
    last = ticks[-1]
    moments = [t for t in range(100, last, max(1, (last - 100) // 7))][:8]
    width, height = 270, 480
    overview = Image.new("RGB", (4 * (width + 4) + 4, 2 * (height + 22) + 4), BG)
    draw = ImageDraw.Draw(overview)
    for i, t in enumerate(moments):
        x, y = 4 + (i % 4) * (width + 4), 4 + (i // 4) * (height + 22)
        overview.paste(frame(battle, t).resize((width, height), Image.LANCZOS), (x, y + 18))
        draw.text((x + 2, y + 3), "tick %d" % t, fill=FG)
    overview.save(os.path.join(out, "overview.png"), optimize=True)

    # Every second tick of the part with most on it, kept small. A tower falls in it.
    start = max(0, last - 300)
    images = [
        frame(battle, t).resize((216, 384), Image.BILINEAR).quantize(48, dither=Image.NONE)
        for t in range(start, last, 2)
    ]
    images[0].save(
        os.path.join(out, "roster-battle.gif"),
        save_all=True,
        append_images=images[1:],
        duration=100,
        loop=0,
        optimize=True,
    )

    # The table, from what the bake reached, what each row drew alone and what the sweep showed.
    shown, stand_ins = {}, {}
    with open(os.path.join(sweep, "coverage.tsv"), encoding="utf-8") as file:
        for line in file.read().splitlines():
            parts = line.split("\t")
            if parts[0] == "art":
                shown[parts[1]] = parts[3].split(",")
            else:
                stand_ins[parts[2]] = (parts[1], int(parts[3]))
    # The battle counts as well: the sweep's decks leave out what it already showed.
    with open(os.path.join(battle, "scenes.txt"), encoding="utf-8") as file:
        for line in file:
            found = re.match(r"Sprite\[id=\d+, side=\d, row=([^,]+), sc=[^,]+, clip=([^,]+),", line)
            if found and found[2] not in shown.setdefault(found[1], []):
                shown[found[1]].append(found[2])
    drew = {}
    for cell in cells:
        drew[cell["row"]] = drew.get(cell["row"], True) and cell["drew"] == "true"
    rows = roster["rows"]
    no_art = {g["row"]: g["why"] for g in manifest["gaps"]}
    lines = [
        "# 2D roster: per form and per row",
        "",
        "Generated by `tools/render/make_roster_artifacts.py` from the bake's manifest, `:harness:rosterSheet`",
        "and `:harness:rosterSweep`. Do not edit by hand. Subjects and states are in [`README.md`](README.md).",
        "",
        "Nothing here is compared with the real game: \"seen\" means the row's art was on screen in the multi-unit",
        "battle or a sweep battle, and \"drew alone\" that its own art, not a stand-in, put pixels on an empty arena.",
        "",
    ]
    lines.append("## Forms\n")
    lines.append("| Card | Form | Class | Rows with art seen in a battle | Rows with art not seen | Rows with no art of their own |")
    lines.append("|---|---|---|--:|---|---|")
    for form in manifest["forms"]:
        if form["class"] != "2D":
            lines.append("| %s | %s | needs 3D | - | not in this increment | - |" % (form["card"], form["form"]))
            continue
        mine = [r for r, v in rows.items() if form["row"] in v["forms"]]
        seen = [r for r in mine if r in shown]
        unseen = sorted(set(mine) - set(seen))
        missing = sorted(
            r for r, why in no_art.items() if why == "names no art" and r in reached(manifest, form["row"])
        )
        lines.append(
            "| %s | %s | 2D | %d of %d | %s | %s |"
            % (form["card"], form["form"], len(seen), len(mine), ", ".join(unseen) or "-", ", ".join(missing) or "-")
        )
    lines.append("\n## Rows\n")
    lines.append("| Row | Kind | Art | Drew alone | Clips the sweep showed |")
    lines.append("|---|---|---|---|---|")
    for name in sorted(rows):
        value = rows[name]
        art = value.get("sc") or "effects only"
        clips = shown.get(name)
        lines.append(
            "| %s | %s | %s | %s | %s |"
            % (name, value["kind"], art, "yes" if drew.get(name) else "**no**", summary(clips) if clips else "not reached")
        )
    lines.append("\n## Entities the sweep showed as stand-ins\n")
    lines.append("| Name | Kind | Refreshes | Why |")
    lines.append("|---|---|--:|---|")
    for name in sorted(stand_ins):
        kind, count = stand_ins[name]
        lines.append("| %s | %s | %d | %s |" % (name, kind, count, why_stand_in(name, kind, no_art, rows)))
    with open(table_path, "w", encoding="utf-8", newline="\n") as file:
        file.write("\n".join(lines) + "\n")
    print("rows", len(rows), "shown in a battle", sum(1 for r in rows if r in shown), "drew alone", sum(1 for r in rows if drew.get(r)))
    print("not reached", sorted(r for r in rows if r not in shown))
    print("drew nothing", sorted(r for r in rows if not drew.get(r)))


def reached(manifest, form):
    return manifest.get("reachedRows", {}).get(form, ())


def summary(clips):
    tokens = sorted({re.sub(r"_\d+$", "", clip).rsplit("_", 1)[-1] for clip in clips})
    return ", ".join(tokens[:8]) + (" ..." if len(tokens) > 8 else "")


def why_stand_in(name, kind, no_art, rows):
    if kind == "TOWER":
        return "a tower troop whose art is not baked (docs/parity/README.md, tower-troops)"
    if name in TOWER_SHOTS:
        return "a tower's shot, whose art is not baked (docs/parity/README.md, tower-shots)"
    if name in no_art:
        return no_art[name] + (" (particle emitters or nothing)" if kind == "AREA_EFFECT" else "")
    if name in rows:
        return "row baked, but with nothing drawn"
    return "not reached by a 2D form: a 3D form's"


if __name__ == "__main__":
    main()
