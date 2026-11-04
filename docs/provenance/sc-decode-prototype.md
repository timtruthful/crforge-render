# Provenance: W-15 `.sc`/`.sctx` decode prototype

Findings: [`../findings/sc-decode-prototype.md`](../findings/sc-decode-prototype.md). Asset hashes are the first 16 hex digits of the sha256 of the file inside `split_3.apk`. `libg` entries name behaviour only; locations stay in private notes, per the rule in the README.

Method common to all asset entries: Python scratch scripts under the task's data directory, using the prior parser `sc_render.py` with its generated SC2 modules, `zstandard`, `texture2ddecoder` 1.0.6 and Pillow. Assets were read from `Clash Royale_160635007.xapk`.

### sc-archer-art: Archer body art comes from `chr_archer.sc`
- decision: Archer clips are `archer1_{idle1,run1,attack1}_<1..9>` and `archer1_enemy_*`, drawn from one atlas.
- source:
    - asset: sc/chr_archer.sc (`8897a7dcffc4000c`), 54 exports, 54 clips, 252 shapes
    - asset: sc/chr_archer_0.sctx (`5455b518d17b277a`)
- version: 16.635.3
- method: parsed, atlas decoded, listed exports, rendered the `_5` direction clips.
- confidence: Known
- notes: clip names and labels are read from the file. Which clip plays when is not decided here.

### sc-effects-unit: Boss Bandit is the effects test unit
- decision: use Boss Bandit as W-15's unit with effects.
- source:
    - asset: sc/chr_boss_bandit.sc (`8eed1eeb0eb4045c`), 179 exports, 197 clips, 39 nested
    - asset: sc/chr_boss_bandit_0.sctx (`848ce9a59ffe5c84`)
    - table: `docs/findings/coverage-inventory.md`, BossBandit base row: 10 presentation actions
- version: 16.635.3
- method: profiled candidates from the W-11 list. Goblin Machine has no nested clips, so it was rejected.
- confidence: Known

### sctx-layout: `.sctx` is a FlatBuffer header, mip table and zstd ASTC payload
- decision: read `.sctx` by this layout, with pixel type picking the ASTC block size.
- source:
    - asset: all 2,484 `.sctx` headers in split_3.apk
    - external: sc-workshop/SupercellTexture `ebd2b0e` (`sctx_schemas/Header.fbs`, `SupercellTexture.cpp`, `ScPixel.hpp`), read only
- version: 16.635.3
- method: parsed all headers. Payload length equalled blocks × 16 on the two decoded atlases.
- confidence: Known for layout; Believed for pixel accuracy (no reference decoder).
- notes: SupercellTexture's licence was not checked. It was read for layout only, and nothing was copied.

### sc-layout: `.sc` v5 records follow SupercellFlash
- decision: read `.sc` v5 with the SupercellFlash schemas, and refuse other headers.
- source:
    - external: sc-workshop/SupercellFlash `41e894d` (MIT), `sc2_schemas/`
    - asset: all 2,423 `.sc` in split_3.apk; 2,416 parsed
- version: 16.635.3
- method: `ScFile` over every file, counting features and failures.
- confidence: Known
- notes: failures are six files with a version-4 big-endian-looking header (for example `sc/emotes_crl_20win_01_dl.sc`) and a crash on `sc/ui_puzzle_event.sc`.

### clip-root-driver: a unit's root frame is computed and set from outside
- decision: do not pace a unit's root by its clip fps. Drive it from a counter and duration, whose meaning is still open.
- source:
    - libg: unit graphics per-frame placement method. Question: how does a unit choose its frame? It showed `counter × frameCount / duration`, or a percentage path, then a call to the clip's set-frame method.
- version: libg of the prior 16.402.20-era analysed project; not this client
- method: headless Ghidra decompile on a private copy of the analysed project.
- confidence: Known for the old build; Believed for 16.635.
- notes: counter meaning is Unknown. Handed to W-05 and W-13.

### clip-instance-clock: each clip instance keeps its own clock
- decision: model nested clips as stateful instances, not as a function of the root's time, unless W-13 rules otherwise.
- source:
    - libg: MovieClip update method. Question: how do nested timelines advance (the prior `nested_clip_playback` unknown)? It showed a per-instance accumulator with `1/fps` steps, a stop state, a per-instance step mode, and a call that updates visible children on the display list even when the parent is stopped.
    - libg: MovieClip apply-frame and display-list add and remove methods. Question: what happens to a child between frames? Children sit in fixed slots, and removal does not touch frame or accumulator.
- version: libg of the prior 16.402.20-era analysed project; not this client
- method: headless Ghidra decompile on a private copy. The delta-time table in the findings comes from a small model of the accumulator, not from running the client.
- confidence: Known for the old build; Believed for 16.635.
- notes: the parent-change method and the step-mode setters were not read. This supersedes the hypothesis in prior `sc-player.js`.
