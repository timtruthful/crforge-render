# W-15: can `.sc`/`.sctx` reproduce a unit's animation frame-exactly?

Client 16.635.7, data 16.635.3 (see [`version-migration.md`](version-migration.md)). Sources for each decision are in [`../provenance/sc-decode-prototype.md`](../provenance/sc-decode-prototype.md). The spike's code is evidence, not product, and is not committed.

## Answer

- **Is the art frame-exact? Yes for what the files define.** Archer and Boss Bandit decode, and each frame resolves to one fixed set of shapes, matrices and colours. Repeat renders hash identically. **Known.**
- **Is it frame-exact against the real client? Not proven.** No real-client recording exists (W-07 and W-08 are parked), so nothing was compared with the game. The Archer looks right by eye, and that is the only fidelity check. **Unknown.**
- **Is playback a pure function of the clip? Only for flat clips.** Archer's body clips are flat. Boss Bandit's effect clips nest, and in the client nested clips run on their own clocks. A tick-pure renderer must choose a rule for them, and W-13 owns that choice. **Known** for the code read, on an older `libg`.
- **Runtime:** nothing here needs a particular runtime. The JVM is not ruled out, but no Java or GPU path was run. Python did all the decoding and drawing.

## What was run

| Unit | Why | Atlas | ASTC block | Clips | Nested clips | Blend modes |
|---|---|---|---|---|---|---|
| Archer (`sc/chr_archer.sc`) | Named by the ticket | 1437×1517 | 8×8 | 54 clips (54 exports), all 24 fps | 0 | Normal only |
| Boss Bandit (`sc/chr_boss_bandit.sc`) | 2D base form with 10 presentation actions ([W-11](coverage-inventory.md)) | 2014×2812 | 8×8 | 197 clips (179 exports), at 30 and 60 fps | 39 | Normal, additive |

| Export | Frames | fps | Label (frame) | Distinct images | Repeat render identical |
|---|---|---|---|---|---|
| `archer1_attack1_5` | 24 | 24 | `action_frame` (14) | 6 | Yes |
| `archer1_enemy_attack1_5` | 24 | 24 | `action_frame` (14) | 6 | Yes |
| `archer1_run1_5` | 16 | 24 | `action_frame1` (5), `action_frame2` (13) | 8 | Yes |
| `archer1_idle1_5` | 1 | 24 | None | 1 | Yes |
| `BossBandit_attack1_5` | 25 | 30 | `action_frame` (14) | 19 | Yes |
| `bossbandit_super_dash_01_05` | 16 | 60 | None | 16 | Yes |

Only these six exports were rendered, out of 54 and 179 exports. Identical repeats show the spike is deterministic on one machine in software. They say nothing about GPU output.

## Known

**Decoding**

- **`.sctx` layout.** A size-prefixed FlatBuffer header, then a mip table, then a zstd payload holding ASTC blocks. Payload length matched the block count exactly for both units.
- **Census of all 2,484 `.sctx`.** Every header parsed, with one level, flags 5 and zstd. Pixel types: 2,434 ASTC 8×8, 42 ASTC 6×6, 8 ASTC 4×4. Only the Archer and Boss Bandit payloads were actually decoded and viewed, so the census is of headers only.
- **`.sc` parse rate.** 2,416 of 2,423 parse with the prior parser. Six files, such as `sc/emotes_crl_20win_01_dl.sc`, have a different header that reads as version 4 big-endian, and the parser refuses them. `sc/ui_puzzle_event.sc` crashes the parser. None is a `chr_` file: all 164 parsed.
- **Texture speed.** Archer's atlas took 0.25 s and Boss Bandit's 0.58 s to decompress and ASTC-decode, in Python with a native decoder. As RGBA they need about 8.7 MB and 22.7 MB.

**Features the renderer must handle** (all parsed `.sc`)

| Feature | Count |
|---|---|
| Clips / clips that contain a clip | 51,191 / 16,033 |
| Clip fps | 60: 29,716; 30: 19,034; 24: 2,362; 29: 66; 23: 13 |
| Child blend values, counted once per clip | 0: 48,725; 8: 7,341; 3: 589; 4: 379; 64: 4; 12: 1 |
| Files with masks / text fields | 194 / 271 |
| Clips with a scaling grid | 1,377 |

**Unit bodies across `chr_*.sc`** (selected by export name, such as `_idle` or `_attack`, so the counts are approximate)

| Measure | Count |
|---|---|
| Body clips | 13,714 |
| Contain nested clips | 2,777, in 78 of 164 files |
| Use a non-normal blend | 1,697 |
| Contain text | 198 |

So Archer's flatness does not generalise. About half the unit files need nested playback. An example is `inferno_dragon_run1_5` in `sc/chr_baby_dragon.sc`.

**How the client plays clips** (code read; see Limits)

1. **A unit's root frame is set from outside.** The unit graphics code computes `frame = counter × frameCount / duration` and sets that frame on the clip, which stops the clip's own playback. A second path uses a percentage instead. So the clip's fps does not pace the root in this path.
2. **Every clip instance has its own clock.** Each update adds the frame's delta time to the instance's accumulator and steps when it reaches `1/fps`.
3. **Children update even when the root is stopped.** So nested effects keep moving at their own fps while the root is held at a set frame.
4. **Only children on the display list update, and only if visible.** Each frame's element list adds, reorders and removes children. The instances stay in fixed per-clip slots. Removal does not touch the child's frame or accumulator.
5. **A step depends on a per-instance mode.** In one mode a clip advances at most one frame per update. In the other it advances by as many frames as elapsed. Game code sets the mode at several sites, and these were not read.

**Consequence: a nested clip's frame depends on the history of delta times.** Modelling rules 2 and 5 for a 60 fps child over 0.5 s:

| Update interval | Frame reached, one-step mode | Frame reached, skip mode |
|---|---|---|
| 16.7 ms | 29 | 29 |
| 33.3 ms | 14 | 28 |
| 50 ms (one sim tick) | 9 | 27 |

The test also matters directly: on `bossbandit_super_dash_01_05`, 14 of 16 frames differ between a static child and a child synced to the root.

## Believed

- **The 24 fps versus 20 ticks/s gap may matter less for unit bodies than the map assumed.** Rule 1 stretches the root over a duration, so the question becomes what `counter` and `duration` are. It remains live for nested clips, which do use fps.
- **A child that leaves and rejoins the display list resumes where it stopped.** Removal does not reset it, but the parent-change method it calls was not read.
- **`action_frame` is the sync point for the attack,** as prior notes suggest. Nothing here shows what reads it.
- **Desktop GPUs often lack ASTC,** so a JVM renderer would decode to RGBA ahead of time. This is general knowledge, not tested here.

## Unknown

- **Fidelity against the client.** Needs a reference capture (W-07, W-08) or another scoring method (W-14).
- **What `counter` and `duration` are** in rule 1, and what increments the counter. This decides how ticks map to root frames, and W-13 and W-05 need it.
- **Delta time in the real client,** and which nested clips use which step mode.
- **Blend values 3, 4, 12 and 64.** The prior tools treat 3 as multiply, 4 as screen and 8 as add, from SupercellFlash names. These were not checked against the client. Values 12 and 64 are unexplained. **Since read from client 16.402.20 (#179):** 3 multiply, 4 screen, 8 additive and 12 opaque, by the stage's own table and factors, with colour premultiplied; 64 sets bit `0x40`, which clears a flag on the child, with a normal blend ("How the client blends 2D art" in [`effects-colour.md`](effects-colour.md)).
- **`filter_*` clips,** such as `filter_champion_boss_bandit`. They were not rendered, and how they apply is for W-16.
- **Pixel accuracy of the ASTC decode.** No reference decoder was available. The embedded low-res proxy agrees only loosely (alpha correlation about 0.91, mean alpha difference about 22 of 255), which supports the atlas layout and does not prove the pixels. The visual check is the main evidence.
- **Filtering and rasterisation.** The spike samples nearest-neighbour in software. The client's filtering was not read.

## What must be rebuilt in Java

| Piece | Work | Note |
|---|---|---|
| `.sc` v5 reader | FlatBuffers plus zstd, using the SupercellFlash schemas | Refuse what it cannot read, including the six older-header files |
| `.sctx` reader and ASTC decode | Header, zstd, ASTC to RGBA, or a build-time bake | A bake could also live outside the JVM. W-19 decides |
| Clip tree and draw list | Matrix and colour composition, triangle strips | Small, and flat clips need nothing more |
| Clip instance state | Per-instance frame, accumulator, mode and display list | Needs W-13's rule. The client's model is history-dependent |
| Root frame driver | Tick and state to frame | Needs the counter and duration answer |
| Blend, masks, scaling grids, text | Needed by the wider pool | Archer and Boss Bandit's bodies need only normal and additive |

Archer alone needs only the first three rows, plus a root driver.

**Prior tools are starting points only.** `sc_render.py` draws nested children at frame 0, and `sc-player.js` assumes they all start with the root and loop. Neither matches the client's per-instance clocks.

## Handoffs

- **W-13:** decide nested clip time. Two candidates are replaying the client model with a fixed delta derived from ticks, or a closed form. Both must also choose a step mode. Step back must rebuild instance state, since it depends on history.
- **W-19:** ASTC bake or runtime decode, and stencil and blend needs.
- **W-16:** `filter_*` clips and effect composition.
- **W-05:** the counter and duration source, and the step-mode sites.
- **W-14:** track nested playback and ASTC pixel accuracy as open parity items.

## Limits

- **`libg` is older than these assets.** The analysed project is the prior 16.402.20-era build, not this client, and rules 1 to 5 were not re-checked on this build. The project path in the brief held only a 52 KB stub, so a private copy of `~/tools/cr-ghidra-proj` was queried instead.
- **Effects were not composed.** Boss Bandit's effect clips were played alone, and how they attach to a unit is W-16's question.
- **Not run:** any Java, GPU or WebGL path, including `sc-player.js`. Audio and crforge were not touched.
