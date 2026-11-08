#!/usr/bin/env python3
"""Makes a small listening copy of a mix from `:harness:audioReplay -Pcrforge.mixdown=<dir>`.

Usage: make_sample.py <stereo 48 kHz WAV> <output WAV>

Averages to mono at 24 kHz, which is a quarter of the bytes. Only for listening: the gates hold the
cues, and the harness reports the full mix's hash.
"""

import array
import sys
import wave


def main():
    with wave.open(sys.argv[1], "rb") as source:
        if (source.getnchannels(), source.getframerate(), source.getsampwidth()) != (2, 48000, 2):
            sys.exit("expected stereo 16-bit 48 kHz")
        pcm = array.array("h", source.readframes(source.getnframes()))
    if sys.byteorder != "little":
        pcm.byteswap()
    out = array.array("h", (sum(pcm[i : i + 4]) // 4 for i in range(0, len(pcm) - 3, 4)))
    if sys.byteorder != "little":
        out.byteswap()
    with wave.open(sys.argv[2], "wb") as target:
        target.setnchannels(1)
        target.setsampwidth(2)
        target.setframerate(24000)
        target.writeframes(out.tobytes())


if __name__ == "__main__":
    main()
