# Provenance: event emission

Decisions from [`../findings/event-emission.md`](../findings/event-emission.md).

**Code source for every `libg` entry.** `clash-royale-rl/captured/libg.decrypted.so`, client 16.402.20, sha256 `0319b8ec399eabd0ae3a442629850bb5a67380a8740c1589c19787f85a90fa1d`. Locations are given by stable anchors (label strings, column names, behaviour), never addresses, per the [rules](README.md). To find one again, look up the anchor string in the capture and follow its references.

**Data source.** Paths inside `split_3.apk` of `Clash Royale_160635007.xapk` under `assets/`: client 16.635.7, `assets/fingerprint.json` version 16.635.1, sha `e48cc6ab70426e9836e01bb0e0fee0c3f039e7f8`.

**Method for every `libg` entry.** Read-only queries with `clash-royale-rl/tools/ghidra/q.sh` over the project's existing Ghidra analysis (Ghidra 12.1.4, no re-analysis), plus small `python3 -I` scans of the capture: ADRP+ADD string references, the clip switch table, and the loader's name and store sequence. REA (`morluto/rea`) was cloned as a reference and not run. The working scripts are not tracked.

**Version caveat for every `libg` entry.** The rule is observed on 16.402.20 and applied to 16.635 data, which is a guide, not proof. No entry was seen running. A migration must re-check them against new data; they can only be re-read if a new capture exists.

### event-emission-001: Code evidence comes from the 16.402.20 capture, not the supplied copy
- decision: treat `libg-readable/libg.decrypted.so` as unreadable, and label all code findings 16.402.20.
- source:
    - asset: `libg-readable/libg.decrypted.so`, sha256 `8fb84151f4edb7a22a42d418c7b7ce1c09869765dee705bd1c79dd54ceb35e70`
    - asset: `clash-royale-rl/libg.decrypted.so`, same sha256
    - asset: XAPK `split_0.apk` `lib/arm64-v8a/libg.so`, sha256 `e31590aeffacf475147096bd11f30667d7f8a7218ae7bbf86926e0fd20274222`
- version: as listed.
- method: `sha256sum`, per-MiB entropy with `python3 -I`, `grep -a -c` for `ANIMATION_STATE`, `action_frame`, `soundbanks`.
- confidence: Known.
- notes: answers the open check in `events-the-sim-does-not-expose.md`. No decryption was attempted.

### event-emission-002: Attack clip frame is scheduled so `action_frame` lands at the end of the period
- decision: the renderer computes attack clip frames from the attack timer, period, label and frame count, using the table in the finding.
- source:
    - libg: the helper called from the character graphics update's `action_frame` lookup. Answered: how clip time relates to sim time (W-06 question 3)
    - table: `csv_logic/characters/*.toml`: `HitSpeed`, `LoadTime`, `VisualHitSpeed`
    - asset: `sc/chr_*.sc` `*_attack1_5`, frame counts and `action_frame`, as measured by W-02
    - crforge: `core/src/main/java/org/crforge/core/pathfinding/target/AttackTimerAdvance.java:107-112`, as read by W-02 for the first-hit timing
- version: rule 16.402.20; data 16.635.
- method: decompile read; the eight-unit table is arithmetic on the rule.
- confidence: Known for the rule on 16.402.20; Believed for 16.635.x and for the mapping of `t` to the sim's timer.
- notes: agreement with W-02's deltas follows from the rule and is not independent validation.

### event-emission-003: Direction bucket and mirror
- decision: the renderer selects directional clips with the bucket table, keeping per-entity mirror history and the facing update limit.
- source:
    - libg: the direction picker called from the character graphics update for every clip lookup, and the facing calculation next to it. Answered: W-06 question 2
    - table: `csv_logic/characters/*.toml`: `RotateAngleSpeed`
- version: 16.402.20.
- method: decompile read.
- confidence: Known on 16.402.20; Believed for 16.635.x.
- notes: initial mirror and the view-dependent angle offset are open.

### event-emission-004: Clip slot table and state selection
- decision: slot-to-suffix follows the table in the finding; state meanings are provisional.
- source:
    - libg: the suffix switch anchored by `_idle1_`, `_attack1_`, `_run%d_`, and the selection branches in the character graphics update. Answered: W-06 question 1
    - asset: `.sc` clip tokens as measured by W-06
- version: 16.402.20 for slots; 16.635 tokens from W-06.
- method: byte-table decode of the switch, following each arm to its string load.
- confidence: Known for decoded slots; Believed for slots 3 and 5 and all logic state meanings.
- notes: slots 9, 11, 24, 26, 28 were not decoded. `dash`, `jump`, `reborn` need a mapping on this build.

### event-emission-005: `AnimState` integer is the clip slot number
- decision: treat the remapping integer as the slot number when building W-13 and W-17 inputs, pending confirmation.
- source:
    - libg: the forced-custom selection in the character graphics update (three stored values to slots 24, 26, 28)
    - table: `sc3d/vanilla/animation_states_remapping` in `assets.scdb`, as read by W-06
- version: 16.402.20 and 16.635.
- method: comparison of four shared values.
- confidence: Believed.

### event-emission-006: `MoveEffect` fires on run clip labels
- decision: footstep effects fire when run clip progress crosses `action_frame1` or `action_frame2`.
- source:
    - libg: the run branch of the character graphics update, anchored by `action_frame1` and `action_frame2`; the loader's `MoveEffect` store
    - asset: `sc/chr_archer.sc` `archer1_run1_1`, labels at 5 and 13, as measured by W-06
- version: 16.402.20; asset 16.635.
- method: decompile read; field identity from the loader sequence.
- confidence: Known on 16.402.20; Believed for 16.635.x.
- notes: looping variant flag not confirmed.

### event-emission-007: `AttackStartEffect` fires at clip wind-up
- decision: wind-up effects fire when the attack rule enters its wind-up stretch.
- source:
    - libg: the `AttackStartEffect` accessor (loader store confirmed) and its single caller in the character graphics update
- version: 16.402.20.
- method: decompile read.
- confidence: Known for the trigger path on 16.402.20; Unknown for repeat behaviour per cycle.

### event-emission-008: Some presentation choices are client-random or client-timed
- decision: W-13 must rule on idle breaks, run variants, attack shake and the facing limit; they cannot be matched exactly from a trace.
- source:
    - libg: the shared generator called by idle break and variant selection; libc `rand` in the `AttackShakeTime` branch; frame-time counters in the update
    - table: `csv_logic/characters/*.toml`: `AttackShakeTime`
- version: 16.402.20.
- method: decompile read.
- confidence: Known on 16.402.20.
- notes: seed unknown.

### event-emission-009: Crown and timer sound triggers stay open
- decision: no trigger is assumed. W-14 tracks these as gaps.
- source:
    - libg: the static sound registry anchored by `soundbanks/ui_battle_general/ui_battle_general_first_crown`
    - table: `csv_client/sounds.csv`, unreferenced rows listed by W-06
- version: 16.402.20; 16.635 for rows.
- method: decompile of the registry, direct and indirect reference scans.
- confidence: Known that the paths are registered; triggers Unknown.

### event-emission-010: Relevant columns exist on this build
- decision: rules that use these columns can be applied to 16.635 rows.
- source:
    - table: `csv_logic/*.toml`, assignment lines: `VisualHitSpeed` 8, `AttackFinishTime` 10, `TryToFinishAttackAnimation` 9, `TryToFinishAttackAnimationBeforeNextAttack` 2, `DisableAttackAnimationFrameMatching` 2, `AttackShakeTime` 2, `RotateAngleSpeed` 7, `AttackStateCount` 5, `DontStopMoveAnim` 4, `LoopMoveEffect` 4, `CustomAnimationPostfix` 4, `UseAnimator` 173, `HasRotationOnTimeline` 14
- version: 16.635.
- method: `python3 -I` with `zipfile` and `lzma`, regex count over 302 files.
- confidence: Known for the counts.
- notes: presence does not prove the meaning is unchanged. These count lines in `csv_logic` only, so they differ from W-06's row counts (for example `UseAnimator`), which use a different population.
