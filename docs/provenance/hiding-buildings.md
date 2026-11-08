# Provenance: how a building that hides is drawn

Findings: [`../findings/hiding-buildings.md`](../findings/hiding-buildings.md). crforge paths are at fork commit `e7eecc41ca3a1419a5c776d0fefa1aa5e43165ca`.

**Version difference.** Each `libg` entry below is client 16.402.20. The art, tables and sim are 16.635.3 and client 16.635.7, whose code cannot be read. A migration must re-check them first if newer code becomes available.

Code source for every `libg` entry: the analysed Ghidra project of `clash-royale-rl/captured/libg.decrypted.so`, client 16.402.20, sha256 `0319b8ec399eabd0...`, in `~/tools/cr-ghidra-proj`, through a private copy, read-only and with no re-analysis. No addresses here, per the [rules](README.md). Ghidra holds no references to the label strings, so, as for the shadows, `adrp` and `add` pairs building each string's address were scanned for in the ELF and the code around them decompiled or disassembled. The scan and a decompile of named functions are short scripts, described here rather than committed.

### hiding-repro: the battle hides the Tesla once, and the renderer looped it
- decision: the Tesla's rising and hiding on screen is the renderer's loop, not the battle. No simulation finding.
- source:
    - crforge: desktop `ReplayPlayer` playing `traces/roster-battle.json`, `traces/sweep/sweep-14.json` and `traces/sweep/sweep-19.json` alone, with each Tesla's `EntityView` (`BattleAdapter.entity`) and `CharacterEntity.getUnit().timers().getHideCounterMs()` written after each tick
    - crforge: core/src/main/java/org/crforge/core/pathfinding/state/HideHandler.java, `visit` and `hidden`
    - asset: `sc/building_tesla.sc`, export `tesla1_red`: 56 frames, 24 fps, labels as in the findings
    - plugin: `Scene.Units.body` before this change, `ClipClock.loopFrame` from the first tick on a timeline with no turn
- version: 16.635.3
- method: a throwaway probe on the harness's classpath, outside the repository. Its counts are committed as the test fixture `plugin/src/test/resources/crforgerender/tesla-hide-counter.txt`.
- confidence: Known.

### hiding-rule: the frame of a hiding row is its hide counter's
- decision: `Hiding.frame`: within `HideTimeMs`, `hide_start` to `hide_end` by the counter's size, past it `appear_start` to `appear_end` by the rest over `UpTimeMs`, in single precision, rounded down. Used on a timeline with the four labels, for a row the bake marks as hiding. Children as long as the timeline show its frame.
- source:
    - libg: the character graphics' init, found from the strings `hide`, `appear`, `generate`, `deploy`, `_start` and `_end` built into label names next to a call of the `HidesWhenNotAttacking` getter. Question: which labels fill the frame-range table, in which slots? Deploy, hide, appear, then generate or idle.
    - libg: the character data loader, found from the column strings `HidesWhenNotAttacking`, `HideBeforeFirstHit`, `SpecialAttackWhenHidden`, `HideTimeMs` and `UpTimeMs`. It gives each column's field, and their one-line getters.
    - libg: the character graphics' update, the one caller among the graphics of the `HideTimeMs` and `UpTimeMs` getters, beside the `pump_start` and `idle_start` reads W-05 found. Question: what frame does a hiding row show? The rule above, after the deploy range and before every other path.
    - libg: a second caller of the same getters behind the `HideBeforeFirstHit` getter. Question: does the Tesla also fade? Not by this path: it is that column's, 100% to 40%.
    - asset: the four Tesla timelines' labels, in the bake's `.sc` output
    - table: `buildings.json`: `Tesla`, `Tesla_EV1` and two `Tesla_crazy` rows, `HideTimeMs` 800, `UpTimeMs` 800; `characters.json`: one `Tesla` row. No row sets `HideBeforeFirstHit`.
- version: `libg` 16.402.20. Not known to hold on 16.635.x.
- method: decompile and disassembly read. Checked against the battle's counter on three traces through the plugin's own path (`HidingTest`).
- confidence: Known against the 16.402.20 code. Believed for 16.635.x.

### hiding-counter: the plugin steps the battle's hide counter again
- decision: `Hiding.visit` is `HideHandler.visit` without its effects, at a step of 50 a tick. `Scene.Units` steps it once a told tick from the told state, holds it in `WAITING_TO_DEPLOY`, `FOLLOWING_REMOVED` and `CLONE_SETUP`, and sets it to the hide time on a tick that says hidden and not deploying.
- source:
    - crforge: core/src/main/java/org/crforge/core/pathfinding/state/HideHandler.java, `visit`
    - crforge: core/src/main/java/org/crforge/core/pathfinding/state/EntityStateVisit.java, steps 3, 10 and 11, which end the visit before the hide handler
    - crforge: core/src/main/java/org/crforge/core/battle/unit/CharacterEntity.java, `hideVisit` (step from the speed buffs) and `hidden`
    - crforge: desktop/src/main/java/org/crforge/desktop/presentation/TickFrames.java, `state`
- version: 16.635.3
- method: ported and held to the battle's own counter on every tick of the 22 Teslas on the committed traces (`HidingTest`).
- confidence: Known on those traces. Believed elsewhere: a speed buff's step is not seen. Approximated, see `hiding` in the parity list.

### hiding-bake: the bake carries the two times
- decision: `roster.json` gives a row with `HidesWhenNotAttacking` a `hiding` entry of `HideTimeMs` and `UpTimeMs`.
- source:
    - table: `HidesWhenNotAttacking`, `HideTimeMs`, `UpTimeMs` of the merged row
    - tools/bake/bake_roster.py, `character_hiding`; tools/bake/test_bake_roster.py, `CharacterHiding`
- version: 16.635.3
- method: baked. Only `Tesla` and `Tesla_EV1` take it among the roster's rows, and no other row's entry changed.
- confidence: Known.
