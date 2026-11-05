#!/usr/bin/env python3
"""Makes the viewable effects still from a harness run's chosen ticks.

Usage: make_effects_artifacts.py <run dir> <out dir> <tick>...   (python3 -I, with Pillow)
Writes moments.png, from <run dir>/frames/t<tick>-3.png, and copies summary.txt.
"""
import os
import shutil
import sys

from PIL import Image

CELL = (240, 427)
COLUMNS = 5


def main():
    run, out, ticks = sys.argv[1], sys.argv[2], sys.argv[3:]
    os.makedirs(out, exist_ok=True)
    rows = (len(ticks) + COLUMNS - 1) // COLUMNS
    sheet = Image.new("RGB", (COLUMNS * CELL[0], rows * CELL[1]))
    for index, tick in enumerate(ticks):
        with Image.open(os.path.join(run, "frames", "t%04d-3.png" % int(tick))) as frame:
            sheet.paste(frame.convert("RGB").resize(CELL), ((index % COLUMNS) * CELL[0], (index // COLUMNS) * CELL[1]))
    sheet.save(os.path.join(out, "moments.png"), optimize=True)
    shutil.copyfile(os.path.join(run, "summary.txt"), os.path.join(out, "summary.txt"))


if __name__ == "__main__":
    main()
