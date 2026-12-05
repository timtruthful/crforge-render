# Pickup: fm/crv-ducking (issue #201, the bank's music ducking DSP)

State: paused on a captain decision (key `fmod-decompile`). Remove this file before the PR.

- Done (committed): the master bank's ducking routes and values, decoded from the bank alone:
  provenance `audio-040`, parity rows `audio-bus-mix`, `audio-modulators`, `audio-effects-dsp`,
  and the mixer table in `docs/findings/audio-bake.md`.
- Open decision: whether the DSP may be reproduced from a read-only decompile of the APK's own
  `libfmod.so` / `libfmodstudio.so` (split_0.apk). (A) implement the compressor and side-chain
  modulator in our own code for the offline mixdown; (B) keep the DSP a tracked gap pending the
  FMOD Engine. Firstmate's order: commit nothing derived from that decompile until the captain rules.
  The notes from that read live only outside the repo, in the task's data folder
  (`firstmate/data/crv-ducking/fmod-read-notes.md`).
- Next, either way: file `fm:` issues for what stays pending (multiband EQ modulation, three-band
  EQ, fader position among a bus's effects, ducking in the live output), close or ref #201 per the
  outcome, then the no-mistakes run with `--base-branch main`.
