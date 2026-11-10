# Provenance: W-22 first slice, one 2D unit on screen

Findings: [`../findings/first-slice-render.md`](../findings/first-slice-render.md). Gaps: [`../parity/README.md`](../parity/README.md). Asset hashes are the first 16 hex digits of the sha256 of the file inside `split_3.apk`. crforge paths are at fork commit `a6bf6f4f4a54212dc10ed70ee4b3fa0b00c8085c`. `libg` entries inherit W-05's limit: read on client 16.402.20 only.

### w22-bake: the Archer is baked (replaced by `roster-bake` in [`w22-roster.md`](w22-roster.md)) from the raw package by a locked, deterministic step
- decision: `tools/bake/bake_unit.py` reads the package in memory and writes a draw list, an atlas PNG and a manifest. It refuses other source hashes, other SC versions, and clips with nested clips, grids or a non-normal blend. The plugin refuses a colour transform.
- source:
    - asset: assets/sc/chr_archer.sc (`8897a7dcffc4000c`): 54 clips, 738 frames, 252 shapes used, normal blend only, no colour transform
    - asset: assets/sc/chr_archer_0.sctx (`5455b518d17b277a`): 1437×1517, ScPixel 212, ASTC 8×8
    - asset: assets/csv_logic/characters/archer.toml (`8d3e56d010641307`)
    - external: sc-workshop/SupercellFlash `41e894d` (MIT), `sc2_schemas/`, for field slots
    - external: sc-workshop/SupercellTexture `ebd2b0e`, for layout, nothing copied
    - external: PyPI `texture2ddecoder` 1.0.6, `zstandard` 0.25.0, `pillow` 13.0.0, pinned in `tools/bake/requirements.txt`
- version: 16.635.3. The package's own fingerprint says 16.635.1, and W-10 established it is 16.635.3's data byte for byte.
- method: run repeatedly from the XAPK, and the two runs of the final script gave identical hashes. Outputs: `atlas_0.png` `f58fc1e428638c9d`, `unit.json` `421c564db5bf453f` ([`bake-manifest.json`](../renders/w22-first-slice/bake-manifest.json)).
- confidence: Known for the bake's determinism and the layout; Believed for pixel accuracy (no reference decoder, W-15).
- notes: written fresh for this repo so the pipeline does not depend on `clash-royale-rl`. Field layout was checked against that repo's generated SC2 modules.

### w22-attack-clip: the attack clip is scheduled backwards from the hit
- decision: `ClipClock.attackFrame` applies W-05's rule. The timer is `LoadTime + (ticks in ATTACKING + 1) × 50`.
- source:
    - libg: W-05's attack clip timing read. Question: when does the clip's label fall? It showed the schedule that puts `action_frame` on the end of the attack period.
    - table: archer.toml `HitSpeed` = 900, `LoadTime` = 400
    - asset: `archer1_attack1_*`, 24 frames at 24 fps, `action_frame` 14
    - crforge: core/src/main/java/org/crforge/core/pathfinding/target/AttackTimerAdvance.java:107-111 and :150: the load time is credited and the timer advanced by a step in the same advance
- version: 16.635.3; `libg` 16.402.20
- method: measured. On the committed trace every arrow's first tick has a shooter on `action_frame`, 8 of 8, and arrows repeat 18 ticks apart. A first version without the `+ 1` was 2 clip frames late on all 8, which is what led to reading the sim.
- confidence: Known against the sim for a fresh attack; Believed against the client.
- notes: an arrow is matched to "a shooter on its side", since the API does not name a projectile's owner.

### w22-run-clip: the run clip loops from the state's first tick
- decision: frame = `ticks in state × 50 × 24 / 1000 mod 16`.
- source:
    - asset: `archer1_run1_*`, 16 frames at 24 fps
    - libg: W-15's root frame read shows the client sets the frame from a counter and duration that W-05 left open
- version: 16.635.3; `libg` 16.402.20
- method: chosen, so that the frame is a pure function of the tick clock (W-13).
- confidence: Believed. Approximated, see `run-clip-phase`.

### w22-clip-selection: state to clip
- decision: `MOVING`, `SPAWN_PATHFIND`, `INGAME_PATHFIND` and `ROUTE_FOLLOWING_ALTERNATE` run; `ATTACKING` attacks; everything else idles.
- source:
    - libg: W-05's clip selection table: moving is slot 0 `_run1_`, attacking slot 2 `_attack1_`, idle slot 1, deploy falls back to idle when no clip exists.
    - asset: chr_archer.sc has `idle1`, `run1` and `attack1` only
    - crforge: presentation-api/src/main/java/org/crforge/presentation/EntityState.java for the names
- version: 16.635.3; `libg` 16.402.20
- method: mapped by each state's meaning. Only the states the trace reaches were seen.
- confidence: Known for moving, attacking and idle; Believed for the pathfind states, which W-05 does not name.

### w22-facing: heading to directional clip
- decision: W-05's bucket and mirror table with 9 directions. The angle is `450 − logic angle` with side 0 at the bottom and `270 − logic angle` with side 1 there, so it runs clockwise from straight up on screen. Blue art goes to the side at the bottom of the view.
- source:
    - libg: W-05's direction selection read: the buckets, the mirror's history, the 0.5 s limit, and that the client adds 270 or 450 degrees by an unread test
    - asset: `archer1_attack1_5` unmirrored aims right (W-15's rendered strip), so the rule's unmirrored half is the right-facing half
    - crforge: presentation-api/src/main/java/org/crforge/presentation/EntityFrame.java, `headingX`, `headingY`
- version: 16.635.3; `libg` 16.402.20
- method: a first version with the angle running the other way aimed up-right at a target up-left, seen in a rendered frame. After the change, scene text and frames were checked at ticks 330 to 372: mirrored for the unit right of its target, straight up for the unit almost below its target.
- confidence: Known for the bucket table on the old build; Believed for the angle's direction and the view pairing, which this inference fixes from the art alone.

### w22-placement: where and how big (on the standard arena, its scale and framing replaced by `arena-camera` in [`w22-arena-towers.md`](w22-arena-towers.md))
- decision: clip origin on the entity's position, 40 game units per clip unit × row `Scale`, straight-down camera.
- source:
    - table: archer.toml `Scale` = 87
- version: 16.635.3
- method: 40 was chosen by eye. Not derived from the client.
- confidence: Believed for `Scale`'s use. The rest is a tracked approximation.

### w22-effects: effects and death are not played
- decision: none drawn, each listed in the parity list.
- source:
    - table: archer.toml `AttackStartEffect`, `DeathEffect`, `MoveEffect`, `ProjectileEffect`, `SpawnEffect`
- version: 16.635.3
- method: read from the row.
- confidence: Known.

### w22-placeholders: stand-ins for what has no art (on the standard arena, the ground and the default towers replaced by `arena-layout` and `tower-art` in [`w22-arena-towers.md`](w22-arena-towers.md))
- decision: ground, towers, projectiles and other entities are visible stand-ins, and art is never borrowed. Order is depth by the arena's length, with health bars last.
- source:
    - crforge: desktop/src/main/java/org/crforge/desktop/render/BattleArenaRenderer.java:111, how a river row is found
    - table: crforge's built `tilemaps/tilemap.csv`: water on cell rows 30 to 33, bridges on cell columns 5 to 8 and their mirror, 500 units a cell
- version: 16.635.3
- method: read the tile map. The plugin holds the numbers as constants, since the API gives no tile map.
- confidence: Known for the geometry.

### w22-interpolation: time between ticks
- decision: a refresh shows the state between the last two ticks, by a share from a `SubTickClock`: fixed in the harness, wall time over 50 ms in a window. Position tweens. Clip frames do not.
- source:
    - crforge: presentation-api/src/main/java/org/crforge/presentation/PresentationPlugin.java, `present`: "The time between refreshes is not given"
    - map: W-13 ruling in the wayfinder report: interpolate as a presentation-only tween, clip phase snaps to the tick clock
- version: 16.635.3
- method: unit tests (`SceneTest`), and refresh-by-refresh frames in [`tween.png`](../renders/w22-first-slice/tween.png).
- confidence: Known for the behaviour.

### w22-gates: what was checked, on what
- decision: `:harness:renderSlice` stops if the battle differs with the plugin attached, or if the scene hash differs from the committed one. Pixels are reported only.
- source:
    - map: W-20's three gates in the wayfinder report
    - crforge: desktop/src/main/java/org/crforge/desktop/presentation/PresentationHost.java, the real host the harness drives
- version: 16.635.3
- method: fresh JVM runs of `:harness:renderSlice`; [`summary.txt`](../renders/w22-first-slice/summary.txt). In-window run: `:harness:runWindow` for about 30 s, with the log showing `Presentation plugin: crforge-render` and no fallback.
- confidence: Known, for this trace on this machine.

### w22-trace: the fixed replay
- decision: `traces/archer-duel.json`: side 0 plays Archers at tick 170 and side 1 at tick 300, in the left lane, to tick 640. The shipped `examples/replays/ladder.json` holds no Archer card.
- source:
    - crforge: desktop/src/main/java/org/crforge/desktop/replay/ExampleReplay.java, how a scripted battle is built and written
- version: 16.635.3
- method: `:harness:writeTrace`, on the battle core with crforge's built tables. No recorded battle is in it.
- confidence: Known.
