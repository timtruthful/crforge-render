# How visual and sound events are emitted (W-05)

**Question:** after assets and tables are exhausted, which trigger questions remain, and what does a minimal code read answer?

**Answer:** the client's per-frame character update is readable, and it settles the biggest gap. Attack clips are not played from state entry. They are scheduled backwards from the attack timer, so `action_frame` lands exactly when the timer reaches the attack period. The read also settles direction selection, the state-to-clip table for most states, footstep emission and the wind-up effect's moment, and it shows that some presentation choices use a client RNG and real elapsed time.

It does not settle crown sound call sites, z-order, spell cast timing, or when deploy, projectile, hit and death effects fire. Those are [listed as open](#questions-and-results).

**All code-derived results describe client 16.402.20, not this build.** No code for 16.635.x is readable. Nothing here has been seen running in a real client (W-07 is parked), and nothing was run in crforge.

Provenance: [`../provenance/event-emission.md`](../provenance/event-emission.md).

## The supplied `libg` is not readable

The map and brief describe `libg-readable/libg.decrypted.so` as a readable copy, a few months older than the assets. **It is not** (Known). This also answers W-02's open question about why expected strings were missing.

| File | sha256 | Code entropy (8 MiB onward) | `ANIMATION_STATE`, `action_frame`, `soundbanks` strings | Status |
|---|---|---|---|---|
| `libg-readable/libg.decrypted.so` | `8fb84151…` | 8.0 | 0 | Code still encrypted. Byte-identical to `clash-royale-rl/libg.decrypted.so` |
| `clash-royale-rl/captured/libg.decrypted.so` | `0319b8ec…` | about 6.7 | 19, 3, 44 lines | **Readable.** A memory capture of client 16.402.20 |
| XAPK `split_0.apk` `lib/arm64-v8a/libg.so` | `e31590ae…` | 8.0 | absent | The current client's library, encrypted on disk. No attempt was made to decrypt it |

So this ticket used the 16.402.20 capture and its existing Ghidra analysis, read-only. **Consequence for W-12 and later tickets:** 16.635.x code is not available, and every code-derived rule needs checking against this build's data, or a real client if one becomes available.

## Method and tags

- Bounded read of the character graphics update and its helpers, the character table loader, and the static sound registry. Each read was aimed at a listed question.
- **Known (code)** means read in the 16.402.20 decompile. It does not mean seen running, and it does not mean true of 16.635.x.
- **Known (data)** means measured in this build's XAPK (client 16.635.7, fingerprint 16.635.1, sha `e48cc6ab…`).
- **Believed** and **Unknown** are as in the [findings rules](README.md). Mapping a code field to its table column relies on walking the loader's name and store sequence; a few entries there looked misaligned, so columns are named only where usage supports them.

## Questions and results

Questions 1 to 11 are from [`data-triggers.md`](data-triggers.md#what-the-data-cannot-answer-input-to-w-05). Z-order and clip restart come from the map and W-02.

| # | Question | Result | Tag |
|---|---|---|---|
| 1 | Which sim state selects which 2D clip? | [Selection](#clip-selection), mostly answered | Known (code) for structure; Believed for state meanings |
| 1b | When does a clip restart? | Attack: from the timer, no restart event. Others: not fully read | Known (code), partial |
| 2 | How does facing map to directions 1 to 9? | [Direction](#direction-selection), answered for directional clips | Known (code) |
| 2b | `HasRotationOnTimeline` frame choice | Not answered. The loader offset was unreliable | Unknown |
| 3 | How does clip time map to sim time? | [Attack rule](#attack-clip-timing), answered | Known (code) |
| 4 | Is an effect fired at the sim moment or at a clip frame? | `MoveEffect` and `AttackStartEffect`: from clip progress. Others not established | Known (code) for those two; Unknown otherwise |
| 5 | What sets each `AnimState` integer? | Believed to be the same numbering as the 2D clip slots | Believed |
| 5b | What triggers `Victory`? | Only UI-looking uses read; no character trigger found | Unknown |
| 6 | What triggers the unreferenced sounds? | Paths are in one static registry. Readers not resolved | Known (code) for the registry; Unknown for triggers |
| 7 | What triggers `Deploy_*_Evolution`, `Crowd*`? | `_Evolution` is not a literal string in the capture. `CrowdEffects` is a loaded column; its consumer was not read | Unknown |
| 8 | `OutputEvent`, `ChronosSetFlags`, `ElixirNotifyChange` | Only their loaders were found | Unknown |
| 9 | What does `UseAnimator` select? | The column loads, and a scan found no direct read of its stored byte. It may be unused, or read another way | Unknown |
| 10 | How is presentation randomness seeded? | [RNG](#presentation-randomness): a global client generator; seed not found. ASM `Random` not read | Known (code) for the generator; Unknown for the seed |
| 10b | Does a frameless ASM audio event fire on entry? | Not read | Unknown |
| 11 | Cast sound and spell `Effect` moment | Only the loader was found | Unknown |
| 12 | Z-order | Not located in this read | Unknown |
| 13 | When do `SpawnEffect`, `ProjectileEffect`, `DamageEffect`, `DeathEffect` fire? | Not established. A reader scan by field offset was too noisy to use | Unknown |

## Attack clip timing

**Known (code).** For each attack clip the client computes a frame from four inputs: the elapsed attack time `t`, the attack period `P`, the clip's `action_frame` label `L`, and its frame count `N`. Time is in milliseconds.

```
W = min(P, clip duration)          the clip is compressed only if longer than P
u = max(1, W * L / N)              time from clip start to the label
```

| Condition (`r` = `t mod P`) | Frame |
|---|---|
| First cycle, `t < P - u` | 0, held |
| First cycle, `t >= P - u` | `(t - (P - u)) * L / u` |
| Later cycle, `r < W - u` (after the hit) | `L + r * L / u` |
| Later cycle, `W - u <= r < P - u` (waiting) | 0, or the last frame if the clip's flag says so |
| Later cycle, `r >= P - u` (wind-up) | `(r - (P - u)) * L / u` |

**What follows:**

- **`action_frame` falls exactly on `t = P`.** The clip is scheduled backwards from the hit.
- Rate is natural unless the clip is longer than `P`, then it is scaled by `duration / P`.
- A unit whose first attack starts late joins the clip part-way. One with time to spare holds frame 0.
- `t` is interpolated between the previous and current tick values with the render alpha. So this rule has a defined value for every tick, and between ticks only if W-13 allows it.
- A row with no `action_frame` falls back to `action_frame1` in some cases, and the clip then has no scheduled hit if neither exists.
- With several attack states (`AttackStateCount`, attack sequences), the same rule runs with a per-sequence `P`, which is `VisualHitSpeed` when set.
- **Believed:** the clip query used for the duration really is its length in milliseconds, and `t` corresponds to the sim's attack timer. Neither name is in the binary. The first is supported by the arithmetic below.

**Applied to W-02's eight units (this build's data):**

| Unit | `P` | `t` at attack start (`LoadTime`) | `N` / `L` / fps | `u` | Wind-up begins at `t` | Effect on first attack |
|---|---:|---:|---|---:|---:|---|
| Archer | 900 | 400 | 24 / 14 / 24 | 525 | 375 | Compressed 1.11x; joins 25 ms in |
| Knight | 1200 | 700 | 35 / 22 / 30 | 733 | 467 | Joins 233 ms in |
| Musketeer | 1000 | 300 | 30 / 14 / 30 | 466 | 534 | Holds frame 0 for 234 ms |
| HogRider | 1600 | 1000 | 20 / 12 / 24 | 500 | 1100 | Holds frame 0 for 100 ms |
| Pekka | 1800 | 1300 | 21 / 12 / 24 | 500 | 1300 | Starts at once |
| Giant | 1500 | 1000 | 28 / 13 / 30 | 433 | 1067 | Holds frame 0 for 67 ms |
| Wizard | 1400 | 900 | 30 / 17 / 24 | 708 | 692 | Joins 208 ms in |
| Prince | 1400 | 900 | 27 / 14 / 30 | 466 | 934 | Holds frame 0 for 34 ms |

The holds and skips equal W-02's "label − hit" column, with Archer's +83 being 58 ms of compression plus a 25 ms skip. **This is not independent validation:** given the rule, those deltas are what it must absorb, so agreement is arithmetic. It shows the rule accounts for W-02's whole discrepancy with nothing left over. It also inherits W-02's Believed reading that a fresh unit starts with `LoadTime` credited. The evidence for the rule is the code read itself.

**W-13/W-04 impact.** The clip is a pure function of the attack timer, the row and the clip, as vision principle 2 needs. W-02's request that W-04 expose the attack timer is now a hard requirement, along with the sequence index.

### Related columns

`TryToFinishAttackAnimationBeforeNextAttack` keeps the attack clip going after the logic state leaves attacking, using a client time accumulator scaled by attack speed (Known code for the branch; Believed for the column name). `AttackFinishTime` shifts the attack-state count calculation for multi-state attacks. `TryToFinishAttackAnimation` is read outside this update, in code not studied. `AttackShakeTime` adds a random offset near the end of the cycle using libc `rand()`, so it is a [randomness](#presentation-randomness) case.

`DisableAttackAnimationFrameMatching` was found only as a load in a sub-table. How it changes this rule is **Unknown**. Columns exist on this build: `VisualHitSpeed` 8 cells, `AttackFinishTime` 10, `TryToFinishAttackAnimation` 9, `TryToFinishAttackAnimationBeforeNextAttack` 2, `DisableAttackAnimationFrameMatching` 2, `AttackShakeTime` 2, `AttackStateCount` 5 (Known data, `csv_logic/*.toml` assignment lines).

## Direction selection

**Known (code).** With `N` directional clips (normally 9), and angle `a` in degrees:

```
i = (2N * (a mod 360) / 360) mod 2N        for N = 9, one bucket per 20 degrees
```

| Bucket | Clip index (0-based) | Mirror |
|---|---|---|
| `i` is `N` or `N - 1` | `N - 1` | **unchanged from before** |
| `i` is `0` or `2N - 1` | `0` | **unchanged from before** |
| other `i < N` | `i` | no |
| other `i >= N` | `N - 1 - (i mod N)` | yes |

- The export digit is clip index + 1. Each clip also receives a rotation parameter of `index * 180 / (N - 1)`.
- **The mirror depends on history.** At straight up and straight down it keeps its last value. A renderer needs per-entity state here, and its first value needs a rule (**Unknown**).
- `a` is the logic angle plus 270 or 450 degrees, chosen by a side or view test. Which applies to a replay's perspective was not read (**Unknown**).
- **Facing updates are rate-limited.** A changed direction is adopted only when a countdown has expired, which then resets to 0.5 s of client time. A unit does not snap every tick.
- `RotateAngleSpeed` rows instead turn gradually at that rate per unit time (Known code; 7 cells on this build, Known data).

This resolves `CRRL` `sprite-animation-direction`'s open quantisation on 16.402.20.

## Clip selection

**Known (code).** A clip slot number selects the name suffix. Slots from the suffix switch:

| Slot | Suffix | | Slot | Suffix |
|---:|---|---|---:|---|
| 0 | `_run1_` | | 13-15 | `_run%d_` variants |
| 1 | `_idle1_` | | 16 | `_bersek1_` |
| 2 | `_attack1_` | | 17 | `_idle_ability1_` |
| 3 | charge (**Believed** `_charge1_`) | | 18 | `_idlebreak1_` |
| 4 | `_run%d_` | | 19 | `_idle1_inactive_` |
| 5 | deploy (**Believed** `_deploy1_`) | | 20 | `_idlebreak1_inactive_` |
| 6, 7, 8 | `_attack2_`, `3`, `4` | | 21 | `_activation1_` |
| 10, 29 | `_run2_` | | 22, 23 | `_summon1_`, `_summon1_inactive_` |
| 12 | `_ability1_` | | 25, 27 | `_idle2_`, `_warp1_` |
| 9, 11, 24, 26, 28 | not decoded | | | |

Selection from the logic state (state meanings **Believed** from what each branch does):

| Logic state | Slot | Notes |
|---|---|---|
| Idle | 1 | Idle break slot 18 after a random 6 to 12 s; alternate idle forms exist |
| Moving | 0 | Slot 3 at very high speed (a speed value at or above 10000, **Believed** charge) |
| Attacking | 2, or 6 to 8 | Multi-state rows choose by attack state or by cycle count |
| Deploying | 5 | Falls back to 1 if the clip does not exist |
| Certain other states (3, 5) | 4, 13-15 | A random variant is chosen, and re-chosen when a target-related value changes |
| Status flags | 16, 21-23 and others | Row and flag dependent |

Rows without a directional clip set use named frame ranges instead, for example deploy frames scaled by deploy progress, and `pump_start`/`pump_stop`, `idle_start`/`idle_end` on one building class (Known code). If no clip exists for a chosen slot, the client logs an error rather than guessing a clip.

**Clip tokens on this build (Known data, from W-06):** `dash`, `jump` and `reborn` occur, but `_dash` and `_jump` are not literal suffixes in the 16.402.20 capture. These states must have been added since, or be composed differently (`CustomAnimationPostfix` has 4 cells). **Unknown**; this table needs extending for them.

**`AnimState` (Believed).** W-06's remapping table gives `2`→`Attack`, `3`→`Charge`, `5`→`Deploy`, `24`→`Custom1`, and these match the slots above. Forced custom states choose slots 24, 26 or 28 from a stored 1, 2 or other value. So the remapping integer is **Believed** to be this slot number, and `CustomStateNumber` that stored value.

## Effects tied to clip progress

**`MoveEffect` footsteps (Known code).** While the run clip advances from its last frame to its current one, the effect spawns if the walk passes `action_frame1` or `action_frame2`. The stored column at that offset was confirmed by the loader as `MoveEffect`. So this corrects a hedge in W-06: labels do drive footsteps. A per-row flag (**Believed** `LoopMoveEffect`, offset not confirmed) instead keeps one looping instance alive.

Run clip phase comes from a movement accumulator scaled by a speed value, plus a per-entity offset derived from a logic id, so units do not step in unison. The accumulator's relation to crforge position was not traced (**Unknown**; W-13).

**`AttackStartEffect` (Known code).** It fires from the update when the clip reaches the wind-up stretch above (`t >= P - u`), not when the attack state begins. The wind-up flag is forced off if the time offset is positive. It uses the sequence-specific effect when a row has one, and scales it by an attack-speed factor. Whether it re-fires each cycle depends on a latch that was not fully traced (**Unknown**).

The **special** effect variant is selected by a parameter at the accessor; the normal path passes false.

## Presentation randomness

**Known (code):**

- Idle break interval and random run-variant selection use one global linear congruential generator in client memory (multiplier `0x15a4e35`, increment 1). It is shared, so its sequence depends on everything else that draws from it.
- `AttackShakeTime` jitter uses libc `rand()`.
- Facing's 0.5 s limit and idle break timing advance with client frame time, not ticks.

**Unknown:** the seed, and how ASM `Random` states draw.

**W-13 impact.** The real client's choices here can't be derived from a trace. Matching the distribution with a trace-seeded stream is possible, but matching the exact choices isn't, so each case should go in the parity list. Client-time rules such as the 0.5 s limit can be restated on the tick clock, though that restatement is itself a tracked approximation.

## Sounds in code

**Known (code).** Crown, deploy-timer, card, spell-button, horn, extra-time and star sounds are all path constants in one static registry built at startup. **Their triggers remain Unknown.** Direct address scans found no reader other than four UI functions for `crown_appear_1`, and an indirect-pointer scan produced no reliable result. `CRRL` `sound_crown_call_sites` stays open.

**Known (data), from W-06:** `Default`'s warnings and countdown come from `client_globals.csv`. The code loads these columns but the consumer wasn't read, so the seconds-remaining reading stays Believed.

## Prior notes classified

These are `clash-royale-rl/findings/` notes on 16.402.20. All entries marked libg-derived fall under the same version caveat as this document.

| Note | Class | Why |
|---|---|---|
| `sprite-animation-state-enum` (libg-derived) | Keep, as 16.402.20 | Strings re-seen in the capture |
| `-clip-naming` (libg-derived) | Keep, extended | Switch decoded here |
| `-direction` (libg-derived) | Keep | Quantisation added here |
| `-pivot-anchor`, `-effect-attach`, `-team-mirror`, `-placement-scale` (libg-derived) | Re-derive before use | Not re-read here; placement goes beyond this ticket |
| `-data-config` (libg-derived) | Re-derive | This build's action rows are in W-06 |
| `-state-selection` | Replace | Now largely answered |
| `-enum-order` | Replace in part | Slot table recovered; name-to-slot pairing still inferred |
| `-zorder`, `-nested-playback`, `-character-scale`, `-turret-aim`, `-projectile-pose`, `-character-shadow` | Still open | Not read here |
| `-direction-sweep`, `-action-frame-label`, `-turret-child`, `-projectile-heading` (asset-derived) | Re-derive on this build | Asset facts; cheap to re-measure |
| `sounds-registry`, `-effect-to-event`, `-object-effect-fields` | Superseded | W-06 re-measured them |
| `sounds-spell-cast` | Set aside | W-06 corrected it |
| `sounds-timeline-playsound` | Superseded | W-06 |
| `sounds-hud-match-events` (libg-derived) | Keep, as 16.402.20 | Paths re-seen; call sites still open |
| `sounds-effect-trigger-timing` | Partly replaced | Two effects answered here |
| `sounds-ladder-timer-jingles` | Superseded in part | W-06 found warnings in data; elixir jingles open |

## Notes for other tickets

- **W-04:** expose the attack timer with its previous value, the period, sequence index, logic state and a movement accumulator. Without the timer the attack rule can't be evaluated.
- **W-13:** the attack rule gives the tick-to-frame mapping; rule on interpolation, on per-entity mirror history, and on the randomness and client-time cases above.
- **W-14:** track every Unknown above, and the 16.402.20-to-16.635 gap on all code-derived rules.
- **W-12:** the source of code evidence is the 16.402.20 capture only. If newer code is wanted, a new capture is needed, which is the captain's call.
- **W-15:** test the attack rule on a decoded unit, including one with `P` shorter than its clip.
- **W-07/W-08:** if capture becomes available, first checks are one attack cycle's frames and direction changes under the 0.5 s limit.
- **W-16:** effect firing moments for deploy, projectile, hit and death remain open and need a targeted read of the effect owners.
