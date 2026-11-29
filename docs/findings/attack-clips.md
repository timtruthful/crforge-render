# Attack clips: which of a 2D row's attack clips shows

Issue [#105](https://github.com/timtruthful/crforge-render/issues/105). The client's code is 16.402.20, read in the analysed Ghidra project (`~/tools/cr-ghidra-proj`, read-only), so every rule from it is **approximated** for 16.635. Data 16.635.3, crforge fork `a8877a5f` (the sequence index since `02f70e6e`; the forced animation since `e2d3f512`). Sources: [`../provenance/attack-clips.md`](../provenance/attack-clips.md), cited as `attack-clips-0nn`. Parity: `attack-sequences` in [`../parity/README.md`](../parity/README.md).

## Answer

Before this, every hit of the 2D roster showed `attack1`. The client picks the attack clip in the attacking branch of its character graphics update, the one W-05 read for the attack schedule ([`event-emission.md`](event-emission.md), "Clip selection") and #63 read for the 3D actors ([`3d-more-actors.md`](3d-more-actors.md#attack-sequences)). That branch is now read in full for the 2D rows (`attack-clips-001`). It has three ways of picking a clip. 12 of the 14 rows with an `attack2` clip take one of them, and the renderer now draws those 12. The evolved Baby Dragon takes none of them, and no other path of the update shows its `attack2`: it shows `attack1`, as the renderer draws it (`attack-clips-007`). The Mighty Miner still shows `attack1`; it is a tracked gap.

| Row | Clips past `attack1` | Columns | Rule | Now |
|---|---|---|---|---|
| `Archer_EV1` | `attack2` | `AttackSequence` 0, 1; mode `None` | Sequence | Drawn |
| `Berserker` | `attack2`, `attack3` | 0, 1, 2; `None` | Sequence | Drawn |
| `MegaKnight_EV1` | `attack2` | 0, 1; `None` | Sequence | Drawn |
| `Monk` | `attack2`, `attack3` | 0, 1, 2; no mode named, so `StaticLoop` | Sequence | Drawn |
| `Musketeer_EV1` | `attack2` | 0, 1; `None` | Sequence | Drawn |
| `ThreeMusketeer_Rework_Character_1` to `_3` | `attack2` | 0, 1; `None` | Sequence | Drawn |
| `GoblinBrawler`, `GoblinCage_EV1_GoblinBrawler`, `GoblinMachine` | `attack2` | `AttackStateCount` 2, `AttackFinishTime` 500 | By hits | Drawn |
| `LittlePrince` | `attack2`, `attack3` | 0, 1, 2; `None`; `ResetHitTimerWhenNoTarget` | Sequence, with its own switch | Drawn |
| `MightyMiner` | `attack2`, `attack3` | No `AttackSequence`. `VariableDamageTime1` and `2` make 0, 1, 2 in mode `Hittime`. `VisualHitSpeed` 450 | Sequence, with a `VisualHitSpeed` | **Not drawn**: `attack1` |
| `BabyDragon_EV1` | `attack2` | None of these | `attack1`: no path of the update reaches slot 6 for it | Drawn (`attack1`); its `attack2` is not shown by this client |

The 4 rows with `attack3` are the Berserker, the Monk and the Little Prince, which are drawn, and the Mighty Miner, which is not.

## The client's rule (Known from code, approximated)

**Which clips count.** The branch counts the row's clips at slot 2 (`attack1`, always counted) and at slots 6 and 7 (`attack2`, `attack3`): 1, plus 1 for each of those two the row has. Slot 8 (`attack4`) is not counted. With fewer than 2, the attack shows slot 2 (`attack-clips-001`).

**By hits: `AttackStateCount` 2 or more.** Take the battle's attack timer, minus `AttackFinishTime`, floored at 0. Divide it by `HitSpeed` to count hits, and take that count modulo the number of clips. 0 is slot 2, 1 is slot 6, 2 is slot 7. For the Goblin Brawler and the Goblin Machine (`AttackFinishTime` 500, two clips), the clips alternate, one per hit. Each changes 500 ms after a hit. Their follow-throughs are shorter than that under W-05's schedule (at most 401 ms), so each hit's follow-through finishes in its own clip. The row's `AttackSequence` is not read on this path (`attack-clips-001`).

**Sequence: `AttackStateCount` under 2 and more than one step.** This is the rule #63 read and the 3D actors already use. The graphic holds a step. While the battle's sequence index differs from it, the client times the battle's step's clip on the attack timer within its cycle, as a first attack is timed. Once that gives a frame past 0, the clip's wind-up has begun, and from then the graphic holds that step. Until then the held step's clip shows, timed on the whole timer. A step shows slot 5 + its entry for entries 1 to 3 (`attack2` to `attack4`), else slot 2 (`attack-clips-001`).

**`ResetHitTimerWhenNoTarget` (the Little Prince).** The same, with two differences (`attack-clips-002`):
- The battle's step is also taken once the held step's clip has played to its end. That is, its frame on the whole timer has gone back below the last frame shown, and that last frame was its last.
- On the update a step is taken, the slot is 6 for entry 1, 7 for entry 2, and 2 otherwise. Entry 3 gives slot 2 here, not 8 as on the update after. No row has an entry 3 here.

For the Little Prince this takes the next step when the follow-through ends, not when the next wind-up begins.

**When the held step is let go (`attack-clips-003`).** Any update outside an attack sets the held step to none (-1). The exception is a row with `TryToFinishAttackAnimationBeforeNextAttack` while it finishes its attack clip. Two more cases let it go. A row whose `AttackSequenceMode` is not `None` lets it go when its attack clip has played out. A row whose first step has a `VisualHitSpeed` lets it go on every update, whatever its mode. While no step is held, the battle's step is tested as above. If its clip is not yet winding up, the slot comes from the step list's entry at index -1, a read outside the list's bounds (`attack-clips-004`).

**The step list (`attack-clips-005`).** The client's loader builds the order the index counts in:
- A row with an `AttackSequence` column takes it as the order, with mode `AttackSequenceMode`. Where the mode names nothing, the loader takes 1, `StaticLoop`: this is the Monk.
- A row without one has the order 0. If it also has no `AttackSequenceList`, then while the last entry has a variable damage time, the next numbered entry joins: 1 for `VariableDamageTime1`, then 2 for `VariableDamageTime2`. The first of them makes the mode 3, `Hittime`: this is the Mighty Miner and the Inferno Dragon. The evolved Inferno Dragon names its order and mode (`Manual`).

crforge's loader builds the same order (`UnitRecords.attackSequence`). The index the API tells is crforge's, moved by the battle's own rules: by actions such as `ActionSetAttackSequenceIndex` and `ActionBerserk`, after each hit in `StaticLoop`, and by the time on target in `Hittime`. The `None` rows each name attack actions (for example `Archer_EV1_AttackSelect`, `ThreeMusketeer_Rework_Select_Attack`, `LP_OnStartingAttack`), and the Berserker runs `ActionBerserk`. Which action moves which row's index was not checked here. The renderer shows the index it is told; a wrong index would be a simulation finding.

## The evolved Baby Dragon (Known from code, approximated)

Its row has an `attack2` clip but no `AttackSequence`, no variable damage time and no `AttackStateCount`, so its order has one step and the attacking branch shows slot 2 (`attack1`), or slot 9 on its targeting test, as for any one-clip row. The rest of the update was read for another way to slot 6 (`attack-clips-007`):

- Slot 6 is set only in the attacking branch, by its two rules above. Every other slot the update picks is fixed by the logic state, a status, or the forced custom state.
- The frame routine (`FUN_00945244`) times the slot it is given and does not change it.
- The forced custom state, which the fork now reports (`ForcedAnimationFrame`, crforge fork `e2d3f512`), shows slots 24, 26 and 28, never 6. Nothing the evolved Baby Dragon runs starts one: its `OnAttackAction` spawns its wind area effect, whose actions play effects and give buffs to others. None of the actions its rows, area effect and buffs name is an `ActionRunForcedAnimationOnce`.

So by client 16.402.20's rules the evolved Baby Dragon shows `attack1` for every hit, and its `attack2` is never shown. This is approximated: its art changed after 16.426.25 (`sc/chr_baby_dragon_evolution.sc` differs between the 16.426.25 and 16.635.3 fingerprints), and a later client may pick it by a rule 16.402.20 does not have.

## What the renderer does

- The roster bake writes each character row's `attack` columns: the order and its mode, `AttackStateCount` and `AttackFinishTime`, `ResetHitTimerWhenNoTarget`, and the first step's `VisualHitSpeed`. It writes them only where they differ from a one-step row. 16 rows gain them. The Inferno Dragon, its evolution and the evolved Princess have no second attack clip, so they still show `attack1`, as the client does.
- Each tick, `AttackClips` and `Scene.Units` pick the clip by the rules above. Each unit holds its step and lets it go outside an attack. The clip is timed as before: W-05's schedule on the battle's attack timer, told on the frame (`attack-timer`; derived only for a frame that tells none), using the clip in the unit's facing. That includes the label used for the wind-up test, `action_frame` or else `action_frame1`.
- A slot whose clip the row lacks shows `attack1`. The client reports a missing clip as an error. No drawn row lacks one.
- The 3D actors take the same correction: they let go of their step outside an attack ([`3d-more-actors.md`](3d-more-actors.md#attack-sequences)).

## What is left out, each tracked (`attack-sequences`)

- **The Mighty Miner is not drawn.** Every one of its attack clips marks `action_frame` on frame 0, and its first step's `VisualHitSpeed` lets go of the held step on every update. So on most updates its clip comes from the out-of-bounds read, which is not established. It shows `attack1`. Two things are known and two are not (`attack-clips-008`):
  - The read is of the four bytes before a heap array: the loader allocates the order with `operator new[]` of 4-byte entries, which keeps no count before them. So the value is the allocator's, and depends on the device's allocator. Code alone cannot establish it. A value of 1 to 3 would show slot 5 + it, any other slot 2.
  - A label on frame 0 gives the wind-up test a lead of 1 ms, so the test's frame is 0 in a first cycle. It is not 0 everywhere: where the start-delay term the update adds carries the timer past a whole cycle, the schedule gives the clip's last frame if a flag of the clip's slot entry (`+0x34`) is set. Then the battle's step is taken and shown. What that flag is, and when the term is that large, is not read.
  - Its stages may also have been picked another way by 16.635.
- **While no step is held**, the renderer draws the battle's step, because the client's out-of-bounds read is not established. In a first cycle this is the clip's rest frame, frame 0, until the wind-up takes the step. So only which clip's frame 0 shows is at issue.
- **The frame rule of a mode other than `None`** (`StaticLoop`, `Hittime`) is not drawn for a row without a `VisualHitSpeed`: the client does not wrap the clip per cycle, its follow-through runs to the clip's last frame, even past the next cycle, then the held step is let go and the timer rebased by the whole cycles passed (`attack-clips-006`). Of the drawn rows only the Monk (`StaticLoop`) takes it. Under the client's rule its follow-through runs on the same lead as the schedule's, but to the clip's end rather than to where the cycle's window ends. Those differ only where the clip is longer than `HitSpeed`, and the Monk's clips are not (23 frames at 30 a second, 767 ms, against 800). So its frames are believed to differ at most on the tick its follow-through ends.
- **The Mighty Miner's `VisualHitSpeed` timing is not drawn**: its period is the held step's `VisualHitSpeed` (450, 300, 220), read where the step is let go every update, so from the same out-of-bounds read as its clip; and its labels on frame 0 keep it off the renderer's schedule. It keeps `attack1` on its clip's clock.

## VisualHitSpeed: the Inferno Dragons (#172, `attack-clips-009`)

The captain reported the Inferno Dragon's animation and sound as much faster than the game's. Checked on a scratch replay (Inferno Dragon against a Giant, not committed): its attack timer is the battle's, counting up through the attack (50, 100, … past 400), and the renderer timed its `attack1` (36 frames) on `HitSpeed`, 400 ms, so it wound up every 8 ticks, and sounded `AttackStartEffect` (`card_legendary_inferno_dragon_attack_start`) every 8 ticks, 24 times in 133 ticks of attack.

The client's frame routine (`FUN_00945244`, read for `attack-clips-006` and now in full) takes another branch where the row's first step has a `VisualHitSpeed` (`FUN_00ee0c98`):

- the period is that `VisualHitSpeed` (1200 for both Inferno Dragons: every step of both has it), not `HitSpeed`;
- in a mode other than `None` (`Hittime` for the Inferno Dragon, `Manual` for its evolution), the clip runs linearly, `(timer mod P) * frames / P`, and the routine's wind-up flag is never raised; except for the row named `InfernoDragon_EV1`, which it tests by name and runs on W-05's schedule over `P` with the mode flag, so without the wrap past its first cycle (`FUN_0094a9cc`), raising the flag only in its first cycle;
- with the mode `None` the schedule runs as for any row, on `P`.

`AttackStartEffect` is spawned only on the rising edge of that flag (`FUN_0093e524`, called when the update's flag is set and its last, graphics `+0xa15`, was not). So the base Inferno Dragon never plays its `AttackStartEffect`, nor its sound; the evolved one plays it once, at its first wind-up.

The renderer now follows it (`AttackClips.timing`, `ClipClock`, the effects hook and the audio's wind-up): the base Inferno Dragon's clip loops once every 1200 ms (24 ticks), the evolved one's runs on the schedule over 1200 ms and holds its last frame past its first cycle, and neither winds up again. The same replay then sounds no `AttackStartEffect`. What is left:

- The period is read at the held step's index, which the update lets go every time for these rows, so the client reads it outside the step list (as `attack-clips-004`); every step of the two rows has 1200, so the period is taken as 1200 (**Believed**: the read lands on one of them).
- What the evolved Inferno Dragon's clip shows past its last frame (the unwrapped schedule runs on) was not read: the renderer holds the last frame (**Believed**).
- The beam's own sound plays as each stage starts since #182 (`audio-beams`, [`audio-bake.md`](audio-bake.md), "The inferno beams"); whether its events loop is [#225](https://github.com/timtruthful/crforge-render/issues/225).
- The art row is the client's: `InfernoDragon` names `sc/chr_baby_dragon.sc` and `inferno_dragon` in the 16.635.3 table itself, not a fallback (Known, data).

- **`DisableAttackAnimationFrameMatching`** on a step plays that step's clip at its own rate from when its slot was entered, not on the schedule (`attack-clips-006`). Only `ElectroWizardHero`'s list sets it, and that is no 2D roster row. The bake leaves a row that would need it on `attack1` and lists it as a gap.
- **`TryToFinishAttackAnimationBeforeNextAttack`** (`MegaKnight_EV1`) keeps the attack showing after the battle leaves it, until its clip finishes ([`event-emission.md`](event-emission.md), "Attack clip timing"). The renderer switches to the battle's state at once, so it lets go of the step at once too.
- **The timer is the battle's**, told on the frame (`attack-timer`), so a retarget, a reset while the Little Prince has no target, and a change of speed are followed as the battle's hits are. The client's attack frame routine also adds a start-delay term to the timer it is given; the renderer's schedule does not (the told start delay drives nothing, `attack-timer`).
- **Between ticks.** The client interpolates the timer, checks that a switch does not cross a cycle, and keeps the last frame shown per slot. The renderer draws ticks. Its played-out test compares with the frame it drew on the tick before, and only when that tick showed the same clip.
- **Slot 9.** On the path to slot 2, the client takes slot 9 instead when the attacker has a target and a test on its targeting list fails. Slot 9 is not decoded ([`event-emission.md`](event-emission.md), "Clip selection"), as before.
- **No trace has these rows attacking** in a staged render, so no scene hash has shown a second clip yet.
