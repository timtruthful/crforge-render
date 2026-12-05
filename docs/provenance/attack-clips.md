# Provenance: which attack clip a 2D row shows

Findings: [`../findings/attack-clips.md`](../findings/attack-clips.md) (issue #105). Code source: the 16.402.20 capture's analysed Ghidra project (`~/tools/cr-ghidra-proj`), read-only through a private working copy with `clash-royale-rl/tools/ghidra/q.sh`, no re-analysis; some functions were decompiled for #63 (`actor3d-118`, `actor3d-119`) and are re-read here in full. Same version caveat as [`event-emission.md`](event-emission.md): every code rule is 16.402.20, approximated for 16.635. Addresses are Ghidra's, the ELF address plus `0x100000`. Row offsets are the character row loader's, as `actor3d-118` found them by its string-to-store scan.

### attack-clips-001: the attacking branch's three ways to a clip slot
- decision: an attacking character counts its clips at slots 2, 6 and 7 (slot 2 always), and with two or more: a row with `AttackStateCount` 2 or more shows slot 2, 6 or 7 by `max(0, timer - AttackFinishTime) / HitSpeed` modulo that count; otherwise a row whose order has more than one step shows the step it holds, slot 5 + the entry for 1 to 3 and slot 2 otherwise, taking the battle's step once its clip, timed on `timer - cycles * HitSpeed` as a first attack, shows a frame past 0. Any other attack shows slot 2.
- source:
    - libg: the character graphics update `FUN_00940d44`, attacking branch (logic state 2): with row `AttackStateCount` (`+0x33c`) 2 or more and an attack component, the count of the per-slot table's entries at slots 6 and 7 (`+0x30`, `+0x38`, each counted when `FUN_0094a9c4` gives one or more), the current attack timer (`FUN_010c9408`, component `+0x24`) less `AttackFinishTime` (`+0x6b4`), floored at 0 by a sign mask, over `HitSpeed` (`FUN_010c3fec`, row `+0x418`), modulo the count: 1 slot 6, 2 slot 7, else 2. Below 2 clips this path falls to the next
    - libg: the same branch with `AttackStateCount` under 2: the same count, an attack component, and the order's length (`+0x3d4`) over 1; the entry at the battle's index (`FUN_00ee0fe0`, the order at `+0x3c8`, bounds-checked only above); the held step at graphics `+0x4cc`; `FUN_0094a9cc` (W-05's schedule) with its flag clear on the in-cycle interpolated timer, the clip's `action_frame` (else `action_frame1` under a row test); a frame above 0 stores the index as held and adds the whole cycles to an offset (`+0xa90`). Otherwise the held step's entry picks the slot: 1 slot 6, 3 slot 8, 2 slot 7, else 2. With no clip at 6 or 7, or one step, the slot is 2, or 9 when the attacker's target field is set and `FUN_010c21d8` (a scan of the targeting list) is false
    - table: `characters` rows of the 14 with an `attack2` clip, merged through `Base`: `AttackStateCount` 2 and `AttackFinishTime` 500 on `GoblinBrawler`, `GoblinCage_EV1_GoblinBrawler` (by `Base`) and `GoblinMachine`; `AttackSequence` on `Archer_EV1`, `Berserker`, `MegaKnight_EV1`, `Monk`, `Musketeer_EV1`, `ThreeMusketeer_Rework_Character_1` to `_3`, `LittlePrince`; none of these on `BabyDragon_EV1` or `MightyMiner`
    - asset: the roster bake's clip tokens: the 14 rows with `attack2`, the 4 with `attack3` (`Berserker`, `LittlePrince`, `MightyMiner`, `Monk`); every drawn row's attack clips mark `action_frame` past 0 in every direction
- version: 16.402.20; data 16.635.3
- method: Ghidra 12.1.4 headless decompile, read-only; `python3 -I` over the bake's `Rows` and the committed roster's art; `AttackClipsTest`.
- confidence: Known (code) for the rule, approximated for 16.635. Believed that the per-slot table's entries at 6 and 7 are the row's `attack2` and `attack3` clips (W-05's slot table names their suffixes).

### attack-clips-002: ResetHitTimerWhenNoTarget's switch
- decision: a sequence row with `ResetHitTimerWhenNoTarget` shows the held step's slot (5 + entry for 1 to 3, else 2), and takes the battle's step, showing slot 6 for entry 1, 7 for entry 2, else 2 on that update, once either the battle's step's clip shows a frame past 0 within its cycle, or the held step's clip on the whole timer shows a frame below the last frame shown at its slot, that last frame being its last.
- source:
    - libg: `FUN_00940d44`, the attacking branch with row `+0x83c` (`ResetHitTimerWhenNoTarget`, a byte) set, on the first of its layers: the two frames by `FUN_0094a9cc`, the last frame shown per slot at graphics `+0x4ec + slot * 8` (written at the end of the update), the clip's frame count by its virtual at `+0x110`
    - table: `LittlePrince` (`AttackSequence` 0, 1, 2, `AttackSequenceMode` `None`, `ResetHitTimerWhenNoTarget`, `AttackFinishTime` 0 with `OverrideAttackFinishTime`)
- version: 16.402.20; data 16.635.3
- method: as `attack-clips-001`.
- confidence: Known (code), approximated. The renderer compares with the frame it drew the tick before, only when that tick showed the same clip; the client keeps the last frame of each slot.

### attack-clips-003: when the held step is let go
- decision: the held step is set to none (-1) on every update outside an attack; a row whose mode is not `None` also lets it go when its attack clip has played to its frame count, and a row whose first step has a `VisualHitSpeed` on every update.
- source:
    - libg: `FUN_00940d44`: on the path of a state other than attacking, unless its slot is 2 or the row finishes its attack (`TryToFinishAttackAnimationBeforeNextAttack`, row `+0x842`, while the last state was attacking), the held step is set to -1 and the offset to 0; at the end of the update, when the frame routine's done flag is set, the held step is set to -1 and, without a first-step `VisualHitSpeed`, the whole cycles are added to the offset
    - libg: the frame routine `FUN_00945244`: without a first-step `VisualHitSpeed`, the done flag is set when the mode is not 0 (`FUN_00ee0be8`, row `+0x3d8`) and the frame reaches the clip's count; with one, it is always set
    - libg: the attacking setup: with a mode other than 0, the timer is taken less the offset while the offset is not past it, else the held step is set to the index and the offset to 0
- version: 16.402.20
- method: as `attack-clips-001`.
- confidence: Known (code), approximated. This corrects `actor3d-119`, which had the step kept across states.

### attack-clips-004: no step held
- decision: while no step is held, the renderer draws the battle's step (the first step's when the battle tells none); the client's slot there is not established.
- source:
    - libg: `FUN_00940d44` reads the held step's entry by `FUN_00ee0fe0`, which checks the index only against the order's length, so -1 reads the four bytes before the order's storage
- version: 16.402.20
- method: as `attack-clips-001`.
- confidence: Known that the read is out of bounds; what it gives is not established. In a first cycle the frame is the rest frame, 0, until the battle's step's wind-up takes it.

### attack-clips-005: the order the index counts in
- decision: the roster bake writes a character row's order, as the client's loader builds it: the `AttackSequence` column with the mode `AttackSequenceMode` names (1, `StaticLoop`, where it names none); else 0, extended for a row without an `AttackSequenceList` by 1 while `VariableDamageTime1` is 1 or more (mode 3, `Hittime`) and by 2 while `VariableDamageTime2` is too.
- source:
    - libg: the character row loader's attack sequence part (`FUN_00ededd8` and its continuation; #63's capture): the order list at `+0x3c8` and its length `+0x3d4`, filled from the column; the mode at `+0x3d8` from `FUN_00edfdfc` (`None` 0, `StaticLoop` 1, `HittimeLoop` 2, `Hittime` 3, `Manual` 4), 1 where the name is empty; without the column, entries made from the row's columns, each joining the order while the last one's variable damage time (`+0xa0`) is 1 or more, the second setting the mode to 3
    - libg: an `AttackSequenceList` entry's loader `FUN_00eca0ac`: `VariableDamageTime` `+0xa0`, `VisualHitSpeed` `+0xa4`, `DisableAttackAnimationFrameMatching` `+0x128`; `FUN_00ee0c98` reads the `VisualHitSpeed` of the entry at an index of the order
    - crforge: `core/src/main/java/org/crforge/core/battle/data/UnitRecords.java` `attackSequence` @ `a8877a5f` (the same order and modes)
    - table: the 16 roster rows the bake writes: the 12 drawn, `MightyMiner` (0, 1, 2, `Hittime`, `VisualHitSpeed` 450), `InfernoDragon` (0, 1, 2, `Hittime`, 1200), `InfernoDragon_EV1` (0 to 3, `Manual`, 1200), `Princess_EV1` (0, 1, `None`)
- version: 16.402.20; data 16.635.3
- method: decompile; the bake over the package into scratch space, its output compared with the committed roster (only the 16 rows' `attack` and the manifest's hash changed); `test_bake_roster.py`.
- confidence: Known (code and data). Believed that a row-built entry's `VisualHitSpeed` is the row's `VisualHitSpeed`, `VisualHitSpeed2` and `VisualHitSpeed3` in turn (the loader reads them by column index, not by name).

### attack-clips-006: frame rules not drawn
- decision: none: read and tracked (`attack-sequences`). In a mode other than `None` the schedule is not wrapped per cycle; with a first-step `VisualHitSpeed` the period is the held step's `VisualHitSpeed` and, in a mode other than `None`, the clip runs linearly over it; a held step with `DisableAttackAnimationFrameMatching` plays its clip at its own rate from the time its slot was entered.
- source:
    - libg: `FUN_0094a9cc` with its flag set (the mode not 0): past the first cycle, `(timer - (P - lead)) * label / lead` with no modulo
    - libg: `FUN_00945244`: with a first-step `VisualHitSpeed`, `P` is the held step's (mode not 0 and an attack component) or the first step's; with a mode not 0, `(timer mod P) * frames / P`, except for the row named `InfernoDragon_EV1`
    - libg: `FUN_00940d44`, an attack slot with a step held whose entry has `DisableAttackAnimationFrameMatching` (`FUN_00ee1024`): the frame is the time since the slot was entered over the clip's frame time
    - table: `DisableAttackAnimationFrameMatching` only in `ElectroWizardHero`'s `AttackSequenceList` (steps 1 and 2)
- version: 16.402.20; data 16.635.3
- method: as `attack-clips-001`.
- confidence: Known (code), approximated; not drawn.

### attack-clips-007: the evolved Baby Dragon shows attack1
- decision: `BabyDragon_EV1` keeps `attack1` for every hit (rule `ONE`); its `attack2` clip is not shown by client 16.402.20's rules.
- source:
    - libg: `FUN_00940d44`, every assignment of the slot it draws (the variable passed to the per-slot table at `+0x61`): slot 6 is set only in the attacking branch, by the `AttackStateCount` rule and the sequence rule (`attack-clips-001`, `attack-clips-002`), which the attacking branch enters only from slot 2. The other slots come from the logic state, the movement and status tests, and the forced custom state at graphics `+0xc6c` (1 slot 24, 2 slot 26, above 2 slot 28, overriding the rest); the later uses of that variable compute frames for the clip already fetched
    - libg: the frame routine `FUN_00945244` reads the slot it is given (`param_4[1]`) and does not write it
    - fork: `ForcedAnimationFrame` on `EntityFrame` (crforge fork `e2d3f512`, https://github.com/timtruthful/crforge/pull/14) reports `ActionRunForcedAnimationOnce`'s custom state, which is the client's slots 24 to 28
    - table: `characters` `BabyDragon_EV1` (16.635.3): no `AttackSequence`, `AttackSequenceList`, `VariableDamageTime1` or `AttackStateCount`; `OnAttackAction` `baby_dragon_evo_wind_action` (`ActionSpawnResetableAeO` of `BabyDragon_EV1_wind_aeo`). The actions reachable from its character, evolved-spell, area effect and buff rows are 8, and none is `ActionRunForcedAnimationOnce` or `ActionStopForcedAnimation`
    - asset: the committed roster's `BabyDragon_EV1` has `attack1`, `attack2`, `idle1`, `run1` in each colour; the CDN fingerprints give `sc/chr_baby_dragon_evolution.sc` a different sha in 16.426.25 than in 16.635.3 and 16.635.8
- version: 16.402.20; data 16.635.3
- method: Ghidra 12.1.4 headless decompile, read-only (`q.sh` over a private copy of `~/tools/cr-ghidra-proj`); `python3 -I` over the 16.635.3 tables' action references; `AttackClipsTest.committedRosterRules` over the committed roster.
- confidence: Known (code and data), approximated for 16.635: the art changed after 16.426.25, and a later client may show `attack2` by a rule 16.402.20 does not have.

### attack-clips-008: what the Mighty Miner's out-of-bounds read reads
- decision: none: `MightyMiner` stays on `attack1`, a tracked gap (`attack-sequences`).
- source:
    - libg: `FUN_00ee0fe0` checks the index only against the order's length (`+0x3d4`) and returns the 4 bytes at `+0x3c8`'s pointer plus 4 times the index; the order's storage is grown by `FUN_0088f4d4`, which allocates it with `operator new[]` of 4-byte entries and copies the old ones, so nothing of the array sits before its first entry and index -1 reads the allocator's memory
    - libg: the schedule `FUN_0094a9cc`: the lead is `min(L, HitSpeed) * label / frames`, at least 1, where `L` is the clip's virtual `+0x120` (Believed its length in ms), so a label on frame 0 gives a lead of 1 and a frame of 0 within a first cycle (`param_5 / HitSpeed` 0); past a whole cycle (the start-delay term `param_8` added to the timer can carry it there), a timer below `HitSpeed - lead` and past the clip gives the clip's last frame when the slot entry's byte at `+0x34` is set, else 0
    - table: `MightyMiner` (0, 1, 2, `Hittime`, `VisualHitSpeed` 450, every attack clip's `action_frame` on frame 0)
- version: 16.402.20; data 16.635.3
- method: as `attack-clips-007`.
- confidence: Known that the value read is the allocator's, so it is not established by code; not read what the slot entry's `+0x34` byte is, nor when the start-delay term carries the timer past a cycle. This corrects the finding's earlier statement that the Mighty Miner's step never tests as winding up: that holds only within a first cycle or where that byte is clear.

### attack-clips-009: a first-step VisualHitSpeed, drawn for the Inferno Dragons
- decision: a row whose first step has a `VisualHitSpeed` times its attack clip on it: linearly, `(timer mod P) * frames / P`, in a mode other than `None`, with no wind-up; the row named `InfernoDragon_EV1` on W-05's schedule over it without the wrap past its first cycle, with its wind-up only in that cycle; the mode `None` on the schedule over it. `AttackStartEffect` and its sound follow the wind-up. The Mighty Miner stays on `attack1`'s clock (`attack-clips-008`).
- source:
    - libg: `FUN_00945244`: `FUN_00ee0c98(row, 0)` (the first entry's `+0xa4`, `VisualHitSpeed`) non-zero sets the done flag, takes `P = FUN_00ee0c98(row, idx)` with `idx` the held step (`+0x4cc`) when an attack component is given and the mode `FUN_00ee0be8` (row `+0x3d8`) is not 0, else 0; then, unless the row's name equals `InfernoDragon_EV1` (`FUN_01530770`), returns `FUN_0094a9cc(…, 0, P, …)` for mode 0 and `((t - (t / P) * P) * frames) / P` otherwise; for `InfernoDragon_EV1`, `FUN_0094a9cc(…, mode != 0, P, …)`. The wind-up flag `param_4 + 4` is zeroed on entry and only `FUN_0094a9cc` sets it
    - libg: `FUN_0094a9cc` with its flag set: past the first cycle `((t - (P - u)) * L) / u`, the wind-up flag left unset
    - libg: `FUN_00940d44` keeps the flag (`local_ac[0]`) at graphics `+0xa15` at the end of each update; on the update where it is set and `+0xa15` is not, it calls `FUN_0093e524`, which takes the step's (`FUN_00ee0e0c`) or the row's `AttackStartEffect` (`FUN_00ee05a8`) and spawns it through the graphics' hook `+0xc0`
    - libg: `FUN_00ee0c98` reports an index outside `0` to the list's count (`+0x3d4`) and reads on
    - table: `InfernoDragon` (`HitSpeed` 400, `VisualHitSpeed` 1200, `VariableDamageTime1` and `2` 2000: steps 0, 1, 2 in `Hittime`; `FileName` `sc/chr_baby_dragon.sc`, `BlueExportName` `inferno_dragon`), `InfernoDragon_EV1` (`AttackSequenceList` of four entries, each `VisualHitSpeed` 1200; `Manual`)
    - asset: `legacy_vfx/effects.json` `inferno_dragon_attack_start`: a sound alone
    - replay: a scratch Inferno Dragon replay (not committed): 24 `AttackStartEffect` cues in its first attack before, none after
- version: 16.402.20; data and art 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: decompile reads; `AttackClipsTest`, `ClipClockTest`, `CueRulesTest`.
- confidence: Known (code). **Believed**: that the out-of-bounds index lands on a step with 1200; that the clip holds its last frame past it.
