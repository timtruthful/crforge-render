# Events and state the sim does not expose (W-02)

**Question:** for each presentation moment, is what a real renderer needs available from `BattleFrame` plus `WorldObserver`, derivable from them, or missing?

**Answer:** no moment is wholly unavailable, but three common ones cannot be drawn faithfully from today's typed surface:

1. **Attack phase and release.** The sim holds the timers, but no frame field or event carries them. No event marks an attack starting or a direct hit being struck by a given attacker.
2. **A universal death event.** A dying entity has no final frame, and deaths are spread across several event kinds.
3. **Action-VM presentation rows.** The sim schedules and runs them as `InertAction`, and no event reports them.

All three can be exposed additively and read-only. A gap must never be closed by changing battle behaviour: the sim is authoritative (vision principle 1). What is left is client logic the sim never had, such as clip selection and clip phase.

Provenance for every decision below: [`../provenance/sim-events.md`](../provenance/sim-events.md).

## Versions and method

| Root | Source | Version |
|---|---|---|
| `core:` | crforge `core/src/main/java/org/crforge/core/` | commit `4256de7987cf977216c656db7725dd7e6b40425f`, data version 16.635.3 (`crforge-data.lock:12`) |
| `desk:` | crforge `desktop/src/main/java/org/crforge/desktop/` | same commit |
| `XAPK` | `split_3.apk` in `Clash Royale_160635007.xapk`, `assets/...` | client 16.635.7; `assets/fingerprint.json` says 16.635.1, sha `e48cc6ab…` |
| `CRRL` | `clash-royale-rl/findings/`, partly libg-derived | **16.402.20, older; not re-verified unless stated** |

- **Static evidence only.** Code and data were read. `java` is not installed on this machine and crforge was not built, so no event sequence here was observed at runtime. **Known** means read in code or measured in data, not seen firing.
- This lands an earlier W-02 investigation. Its citations and measurements were re-checked for this document, and the [changes](#corrections-to-the-earlier-report) are listed below. Rows that were not re-read are tagged Believed or Unknown, not Known.

### Classes

- **Available:** carried as a value by the frame, or by an event's own arguments.
- **Derivable:** computable from those, table rows and earlier frames, without guessing.
- **Missing-E (exposable):** the sim holds it, but the API does not offer it. Input to W-04.
- **Missing-C (client):** the sim never computes it. Goes to W-05 or W-13.

An observer can reach much of Missing-E today by calling getters on the live entities it is handed. That does not count as available, because W-04 must allow no mutable sim types.

## Classification by moment

| Moment | Item | Class | Evidence | Tag |
|---|---|---|---|---|
| **Deploy** | Unit card played | Available | `characterPlayed`, `core:battle/unit/WorldObserver.java:620`; fired at `core:battle/unit/Standard1v1Battle.java:1767,1927` | Known |
| | Children, clones, morphs, area spawns | Available | `characterSpawned` `:487`, `areaSpawned` `:738`, `cloned` `:1665`, `morphed` `:629` of `WorldObserver.java` | Known |
| | Spell cast | Available, by parts | `areaEffectCreated(how, source)` `WorldObserver.java:768`, `projectileLaunched` `:90`; `core:battle/unit/BattleWorld.java:1880` | Known for area effects; Believed for projectile spells |
| | One card-play event (side, card, slot, point) | Missing-E; partly derivable from hand diffs | Only `cardPlayHeard` `WorldObserver.java:221`, for listener rows | Believed |
| | Deploying or waiting state | Available | `EntityView.state`, `deploying`, `desk:battle/EntityView.java:81-82` | Known |
| | Deploy end | Derivable | State diff | Believed |
| | Deploy countdown left | Missing-E | `core:pathfinding/GridEntity.java:172`, not in `EntityView` | Known |
| | Tick `SpawnEffect` fires; deploy clip choice | Missing-C | No row or code found that says so | Unknown |
| **Attack wind-up** | First attack begins | Derivable | State becomes attacking | Believed |
| | Each later attack cycle begins | Missing-E | Hook at `core:pathfinding/target/TargetingVisit.java:602-604` emits no event; no hook named for it in `WorldObserver.java` | Known |
| | Attack timer, load timer, start delay, sequence index, burst, special load | Missing-E | Fields at `core:pathfinding/target/TargetingState.java:109-231` (class-level `@Getter` `:28`); `EntityView.java:66-104` has none. Since exposed, but for burst and special load: `EntityFrame.attack()` (fork `02f70e6e`) | Known |
| | Clip choice and clip frame | Missing-C | See [attack clips](#attack-clips-do-not-follow-from-state-alone) | Unknown |
| **Attack release** | Projectile launched | Available | `projectileLaunched`; launch path `core:pathfinding/target/HitApplication.java:199` | Known |
| | Direct strike, keyed by attacker | Missing-E | `hitSink` at `TargetingVisit.java:690,729` emits nothing; see [direct hits](#direct-hits-carry-no-attacker) | Known |
| | Target identity, for beams | Missing-E | The frame has only `hasTarget`, `targetX`, `targetY` (`EntityView.java:87-89`) | Known |
| | Facing vector | Available | `headingX/Y` read `getDirX/Y` (`desk:battle/BattleAdapter.java:204-205`); attacks turn the unit too (`core:battle/unit/CharacterEntity.java:4706`), so the "direction of travel" javadoc undersells it | Known |
| | Quantising facing to clip directions | Missing-C | Nine directions per action; the angle mapping is unknown in `CRRL` `sprite-animation.md` | Unknown |
| | Charge and dash | Available | `chargeCompleted` `:1337`, `chargeLost` `:1346`, `dashStarted` `:1429`, `dashLanded` `:1448` of `WorldObserver.java` | Known |
| | Damage stages, for `FlameEffect*`, `DamageLevelTransitionEffect*` | Missing-E | `attackCount`, `core:battle/unit/WorldEntity.java:237`; event only as `attackCountRead` `WorldObserver.java:1711` | Believed |
| **Hit** | Victim, amount, result | Available | `damageDealt` `:63`, `typedHitDealt` `:76`, `projectileImpacted` `:101`, `areaHit` `:436`, `areaEffectHit` `:844`, `buffDamaged` `:1322`, `shieldHit` `:1276`, `tetherHit` `:267` of `WorldObserver.java` | Known |
| | Attacker on a direct hit, for `DamageEffect` | Missing-E | See [direct hits](#direct-hits-carry-no-attacker) | Known |
| | Projectile area landing with no target | Derivable, only via live objects | `desk:battle/AreaHitLog.java` class javadoc: "The world tells no observer of a projectile's area" | Known |
| | HP and shield change | Derivable | Frame diff, `EntityView.java:75-78` | Known |
| **Death** | Dying entity's last state | Missing-E | The frame walks the holder's entities (`BattleAdapter.java:98`), so a removed entity is simply absent | Believed |
| | Death as one event | Missing-E | `deathHooksScheduled` covers only rows with hooks (`core:battle/unit/EntityDeaths.java:258,294`). Others: `DamageResult.died`, `decayDied` `:923`, `diedAtRemoval` `:883`, `kamikazeKilled` `:989`, `circleKilled` `:1366`. One seam exists: `WorldEntity.java:610-612` | Known |
| | Left the battle | Available, but not the same as death | `entityRemoved` `:112`; morph and `destroyedAtLimit` `:897` also leave | Known |
| | Area effect end | Available | `areaEffectRemoved` `WorldObserver.java:877` | Known |
| **Ability** | Request, fire, follow-up, button | Available | `abilityRequested` `:638`, `abilityFired` `:757`, `abilityStateEntered` `:687`; `BattleFrame.AbilityView` `desk:battle/BattleFrame.java:88` | Known |
| | Bespoke mechanics | Available, but raw | Many of the 190 hooks are card-specific | Believed |
| | `ActionPlayEffect`, forced animation, animation modifier running | **Missing-E** | `core:battle/data/ActionRows.java:1791-1793,1814` build `InertAction`; `core:battle/action/ActionHolder.java:227` holds one `Listener`, set only for tower activation (`core:battle/unit/TowerEntity.java:162`) | Known |
| | Client-only rows (`OnStartingClientActions`) | Derivable from row, trigger unconfirmed | `core:battle/data/UnitRecords.java:158-161` says only the unit's view object runs them, as the view is built | Believed |
| **Move** | Position, state, heading, speed asked | Available | `EntityView.java:72-73,81,90-91,99` | Known |
| | Height (jump, knockback, air, projectile arc) | Missing-E | `GridEntity.java:60,66`; `core:battle/projectile/ProjectileEntity.java:238`; absent from view | Known |
| | Projectile start, aim height, facing, target | Missing-E | `ProjectileEntity.java:219-258`; the view has only `aimX/Y` | Known |
| | Jump, warp, relocate | Available | `movementStateRequested` `:1357`, `warped` `:1948`, `relocated` `:475` of `WorldObserver.java` | Known |
| | Walk clip phase, footsteps (`MoveEffect`) | Missing-C | May follow `action_frame` labels (`CRRL`, not re-checked for run clips) | Unknown |
| **Buff** | Name, time left, total, source, side | Available | `UnitStatus`, `BattleAdapter.java:303-325` | Known |
| | Apply, refresh, remove | Available | `buffApplied` `:1232`, `buffRefreshed` `:1265`, `buffRemoved` `:1305` of `WorldObserver.java` | Known |
| | Buff visuals | Derivable | Row by name: `ContinuousEffect`, `MarkEffect`, `RemoveEffect` | Believed |
| | Clip rate under rage, slow, freeze | Missing-C | The sim's scale is inside `scaleTimeStep`, `core:pathfinding/target/AttackTimerAdvance.java`; the client rule is unknown | Unknown |
| | Hide and appear | Available | `hideVisited(…, effects)` `WorldObserver.java:1075` names the effects | Known |
| **Crown** | Count | Available | `SideView.crowns`, `BattleFrame.java:58` | Known |
| | Which crown, at which tick and tower | Derivable | Crown diff plus `entityRemoved`. A princess tower counts from the cleanup that removes it (`core:battle/match/LadderMatch.java:812-830`), so the crown can trail the death | Known |
| | King activation | Available as events; Missing-E in frame | `activation` `WorldObserver.java:424`; `isInactive` `TowerEntity.java:345` | Known |
| | Which sound plays when | Missing-C | `CRRL` `sound_crown_call_sites` unknown, libg-derived | Unknown |
| **Timer** | Clock, overtime, elixir rate, end, winner | Available | `BattleFrame.java:31-38` | Known |
| | Section left, frozen, end timer, tiebreak time | Missing-E | `core:battle/match/Timeline.java:52,260`; `LadderMatch.java:779,794` | Known |
| | Next-card cooldown | Missing-E | Not in `CardView` (`BattleFrame.java:72`); source field not traced | Believed |
| | Rate-change moment | Derivable | Frame diff of `elixirRate` | Known |
| | Ladder jingles and warnings | Missing-C | `CRRL` `sounds-ladder-timer-jingles` unknown; `battle_timelines.csv`, `SOUND_START_TIMES` not re-read here (W-06) | Unknown |
| **HUD and cosmetics** | Elixir, hand, next card | Available | `BattleFrame.java:54-61` | Known |
| | Evolution count | Missing-E | `core:battle/match/MatchSide.java:156` | Known |
| | Cosmetics, emotes, skins, profiles | Missing-E | Replay parsing carries them as "no battle input" (`core:battle/replay/ReplayScenario.java:621,874`); they reach neither frame nor observer as far as read | Believed |

## Findings that matter most

### Attack clips do not follow from state alone

Clip data is **Known**, measured on this build's `XAPK` `assets/sc/chr_*.sc` (`*_attack1_5`). `LoadTime` and `HitSpeed` are **Known**, from `assets/csv_logic/characters/*.toml`. The first-hit column is **Believed**: it reads `AttackTimerAdvance.java:107-112` as crediting a fresh unit its load time, so the first hit falls `HitSpeed − LoadTime` after the attack starts. It was not observed running.

| Unit | LoadTime | HitSpeed | First hit (ms) | `action_frame` at natural speed (ms) | Label − hit | Clip length (ms) |
|---|---:|---:|---:|---:|---:|---:|
| Archer | 400 | 900 | 500 | 583 (14 at 24 fps) | +83 | 1000 |
| Knight | 700 | 1200 | 500 | 733 (22 at 30 fps) | +233 | 1167 |
| Musketeer | 300 | 1000 | 700 | 467 (14 at 30 fps) | −233 | 1000 |
| HogRider | 1000 | 1600 | 600 | 500 (12 at 24 fps) | −100 | 833 |
| Pekka | 1300 | 1800 | 500 | 500 (12 at 24 fps) | 0 | 875 |
| Giant | 1000 | 1500 | 500 | 433 (13 at 30 fps) | −67 | 933 |
| Wizard | 900 | 1400 | 500 | 708 (17 at 24 fps) | +208 | 1250 |
| Prince | 900 | 1400 | 500 | 467 (14 at 30 fps) | −33 | 900 |

- The label is near the first-hit time but rarely on it, and clip length often differs from `HitSpeed`. So if the first-hit reading holds, 1x playback from state entry cannot be right for most of these units. **Believed.**
- The client probably warps or offsets clips to meet the hit: the columns `DisableAttackAnimationFrameMatching`, `TryToFinishAttackAnimation` and `TryToFinishAttackAnimationBeforeNextAttack` point that way. **Believed.** The rule itself is **Unknown** (W-05, W-13).
- Whatever the rule is, it needs the attack timer. W-04 should expose the timer rather than have plugins re-simulate it, which would risk diverging from the sim. Buff scaling already lives inside the timer's step.
- Sample limit: eight units, one direction. Both team variants of each clip have the same label frame.

### Direct hits carry no attacker

**Known.** A direct hit runs `TargetingVisit.java:690` → `HitSink` (`WorldEntity.java:317-320`) → `HitApplication` → `dealDirectHit` (`WorldEntity.java:819`, `core:battle/unit/HitQueue.java:496-498`) → the drain → `dealDamage`, which emits `damageDealt(entity, damage, result)` with no source (`HitQueue.java:610`). `typedHitDealt` has a source (`HitQueue.java:1583,1706`), but only typed hits use it. So an ordinary melee strike has no attacker in the event's arguments.

**Hazard (Known):** the default `typedHitDealt` forwards to `damageDealt` (`WorldObserver.java:76-83`). An adapter overriding `damageDealt` alone also hears typed hits, and cannot tell them apart.

### The action VM is a trigger source the map does not name

**Known**, counted as `ClassType` cells in this build's `XAPK` TOML:

| Class | Rows |
|---|---:|
| `ActionPlayEffect` | 173 |
| `ClientActionAddHealthBarPart` | 33 (10 in `csv_logic`, 23 in `csv_client/healthbars.toml`) |
| `ActionRunForcedAnimationOnce` | 21 |
| `ClientActionAnimatorLayer` | 11 |
| `ActionSetAnimationModifier` | 6 |
| `ActionStopForcedAnimation` | 1 |
| `ActionPlayAnimationIfHasTarget` | 1 |

The sim schedules and starts `InertAction` rows like any others (`core:battle/action/InertAction.java:13-20`), so their tick is sim-authoritative. A generic "action started or finished" event would give exact ticks with no inference. **Believed** to be the cheapest high-value gap, since it needs only a report from a place the sim already passes through.

### `*Effect` columns on this build

**Known** magnitudes: non-empty cells across all 311 `XAPK` TOML files, counted line by line. Some columns appear in both `CHARACTER` and `EXT` sections, and a few cells may be schema types, so do not read these as distinct rows.

| Moment | Columns (count) | Signal needed |
|---|---|---|
| Death | `DeathEffect` 307 | Universal death |
| Deploy | `SpawnEffect` 264 | Play or spawn event; tick Unknown |
| Wind-up | `AttackStartEffect` 164, `LoadAttackEffect1` 5 | Attack start and phase |
| Release | `ProjectileEffect` 93 | Attack fired, target id |
| Hit | `HitEffect` 156, `DamageEffect` 144, `TargetedHitEffect` 12 | Hit with attacker |
| Move | `MoveEffect` 163, `TrailEffect` 110 | Clip phase; projectile state |
| Lasting | `ContinuousEffect` 68, `ScaledEffect` 65, `LoopingEffect` 32, `OneShotEffect` 26 | Entity and buff lifetime, available |
| Buff | `MarkEffect` 23, `RemoveEffect` 5 | Buff events, available |
| Ability | `DeployedEffect` 29, `AbilityPendingEffect` 20 | Ability events, available |
| Spell cast | `IndicatorEffect` 6, `DestIndicatorEffect` 5, `CastSound` 6 | Cast parts; tick Unknown |

**Correction to `CRRL` `sounds-spell-cast` (16.402.20):** spells are no longer free of presentation columns, as the last row shows. Which rows hold those cells was not re-listed here; the earlier report named `Mirror_EV1` and `BarbLog_hero`, so treat those two as **Believed**.

### Structural hazards for W-04

- **Live types (Known):** 188 of 190 observer hooks pass mutable sim objects, by regex over `WorldObserver.java` (183 entity, buff or host types, plus 5 `ChampionController`). Handing `WorldObserver` to plugins would break "read-only by construction", so an adapter must convert to values during the call.
- **Timing (Believed):** events fire mid-tick with tick N, and `tick++` runs before the frame is read (`core:battle/Battle.java:115-129`), so the same step's frame reads N+1. W-04 must define this explicitly.
- **Several steps per draw (Believed):** frames sample between steps, so frame-diff derivations must run per step, not per draw. `AreaHitLog` drains "after each frame's steps" for this reason.
- **Steps with no entity tick (Known):** `replacesStep` (`Battle.java:121`) and `isLastTicked` (`LadderMatch.java:784`) mean some ticks produce no entity events. The clock must come from state.
- **Restart and step back (Known):** step back replays to the earlier tick (`desk:replay/ReplayPlayer.java:122`), and `WorldObserver`'s only registration is `addObserver` (`BattleWorld.java:615`), with no remove call. A plugin needs a reset and a way to silence effects during fast-forward.
- **Attaching (Known):** the only `addObserver` caller is `desk:battle/BattleSession.java:142`, for its own log, so there is no plugin attach point yet.
- **Parity of attaching (Believed):** `events.listening()` guards only list copies (`BattleWorld.java:1386,3729`), and `wantsChampionViews` (`WorldObserver.java:366`) adds a read walk. New hooks must meet the same bar. W-20 should prove it with a trace comparison.

### libg strings

**Known:** `grep -a -c` for `ANIMATION_STATE_ATTACK`, `first_crown`, `action_frame` and `legacy_vfx/effects.json` gives 0 on both `libg-readable/libg.decrypted.so` (sha256 `8fb84151…`) and `libg.strings.txt`. So libg-derived `CRRL` names could not be re-verified here and stay labelled 16.402.20. W-05 should settle why before relying on this copy. **Not re-checked here:** the earlier report's same result for the `CRRL` copy of the file.

## Corrections to the earlier report

| Earlier claim | Now | How |
|---|---|---|
| `ClientActionAddHealthBarPart` 10 | 33 in total; the 10 is `csv_logic` only, and 23 more are in `csv_client/healthbars.toml` | Counted per file |
| `ContinuousEffect` 61; "1 of 302 TOML files failed strict parsing", so buff counts understated | 68: the missing 7 are in `character_buffs.toml`. Line-based counting has no parse failures across 311 files | Counted per file |
| Attacker on a direct hit: "Unknown for path split" | Settled: a direct hit emits `damageDealt` with no source | [Traced](#direct-hits-carry-no-attacker) |
| "Knight and Wizard labels came from enemy or red clips" | Both team variants have the same label frame for all eight units | Measured |

Everything else re-checked held: the cited crforge lines, the clip table, the column and action counts, the 188 of 190 count and the libg string counts on the supplied copy.

## What this means for other tickets

**W-04 inputs (all additive and read-only; none changes battle behaviour). Believed sufficient; the API shape is W-04's decision:**

1. Per-tick character fields: attack timer, load timer, start delay, sequence index, burst and special-load progress, attack count, deploy countdown, height, target id, king inactive.
2. Per-tick projectile fields: height, start, aim height, facing, target id.
3. Match fields: section, section left, frozen, end timer, tiebreak time, next-card cooldown, evolution count.
4. New normalised events: attack started, attack fired (attacker, target, sequence step), died (last position, attacker, cause), card played, action started and finished (owner, row, cause).
5. A static battle header: cosmetics, emotes, profiles.
6. A final state for entities that leave during the tick.
7. A value-only event layer over `WorldObserver`, with defined tick numbering, per-step delivery and reset for step back.

W-04 should check these against `BattlePackageDependencyTest`.

**Noted for other tickets, not addressed here:**

- **W-13:** attack clip phase given timer, load and hit speed, with the table above as test data.
- **W-05:** the attack-clip warp rule; animation state selection; when `SpawnEffect`, `AttackStartEffect` and `MoveEffect` fire; crown and ladder-jingle triggers; `ClientAction*` start semantics.
- **W-06:** action-VM rows as a trigger source; HUD rows in `sounds.csv`; the full `SOUND_START_TIMES` array.
- **W-20:** prove that attaching new hooks leaves traces unchanged.

**Open check (Unknown until run):** before W-04 closes, run a small recording observer over one replay on a machine with Java, to confirm the event sequences this static reading assumes.
