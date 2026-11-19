# What the asset data alone says about triggers (W-06)

**Question:** how much of unit, effect and sound triggering resolves from the tables, `effects.json` and ASM data on this build, before any code reading?

**Answer:** the data settles **what** plays almost completely, and **when** only in part.

- **What (resolved).** Every effect name in the object tables and spell tables that names an effect resolves, and so does each effect's clip, emitter and sound. The chain has no broken links apart from 10 clip references and 2 blank ASM audio events.
- **Which moment (named, not defined).** 94 row columns bind effects, and the column name is the only statement of the moment, for example `SpawnEffect` or `DeathEffect`. That reading is an inference, though a strong one.
- **Timing inside a moment (partial).** Clips carry frame labels, effect components carry delays, and ASM events carry frames. Nothing relates clip frames to sim ticks.
- **Selection (mostly absent).** No data maps sim state to a 2D clip, or says which direction to use. The 3D remapping table gives integer states to names, but not sim state to integer.
- **Client-side triggers (absent).** 276 of the 1,330 named `sounds.csv` rows, including crowns and deploy-timer sounds, have no reference in any data. So have 549 of the 2,443 effects.

[The leftover list](#what-the-data-cannot-answer-input-to-w-05) is what W-05 should read code for. Provenance: [`../provenance/data-triggers.md`](../provenance/data-triggers.md).

## Version and method

| Input | Version |
|---|---|
| Assets | `split_3.apk` of `Clash Royale_160635007.xapk`: client 16.635.7, `assets/fingerprint.json` version 16.635.1, sha `e48cc6ab70426e9836e01bb0e0fee0c3f039e7f8` |
| crforge | commit `4256de7987cf977216c656db7725dd7e6b40425f`, data version 16.635.3 (`crforge-data.lock`) |
| Prior work | `clash-royale-rl` (`CRRL`), client 16.402.20. Used as a lead only; each claim below was re-measured here |

- **No game code was read.** `libg` and its strings were not used as evidence.
- **Nothing was run in the game or crforge.** Files were decoded and joined with `python3`. crforge was read, not built.
- **Row population.** `data_manifest.toml` (261 files) plus the TOML files the crforge schema `16.635.1.json` registers. All of these exist in the XAPK. CSV rows come from `csv_logic/`. Two duplicate keys were dropped from `character_buffs.toml` so a strict parser would read it, and neither is an effect column.
- **Card pool.** Seeds are the 116 `card-deploy-c2/card_*` cases in crforge's `reference-expectations/16.635.3.json`, plus all 109 `spells_evolved` and 113 `spells_hero_form` rows. The pool is every row reachable by a column value that equals a row name. It holds 134 `CHARACTER`/`BUILDING` rows and 808 `ACTION` rows. **Believed** to be a slight over-estimate of what a Ladder match reaches, because name matching follows every column. It also includes evolved and hero forms of cards that have them.

## The chains, by route

### Route A: a row column to an effect, then to a clip, emitter or sound (Known)

```
CHARACTER.Archer.SpawnEffect = ArcherDeploy                     csv_logic/characters/archer.toml
ArcherDeploy.RenderableComponents[0].Sound = .../card_common_archer_deploy    legacy_vfx/effects.json
                                 [1].Effect = Deploy_ground_fX_mediumSize     (a nested effect)
.../card_common_archer_deploy -> soundbanks/card_common_archer.bank           file present
```

| Measure | Result |
|---|---|
| Columns whose values name an effect | **94**, with 2,132 references, 1,715 of them in the card pool |
| Of those, outside `CRRL/tools/sound_map.py`'s 25-column allowlist | **71 columns, 710 references**, including `Effect` (506 references, mostly `ActionPlayEffect` and spell rows), `DeployedEffect`, `RemoveEffect` and `ShieldLostEffect` |
| Nested effects or variants naming a missing effect | **0** (`Effect`, `EnemyVersion`, `PrestigeVersion`, `PrestigeVersion2`, `PrestigeVersion3`) |
| `ParticleEmitter` components | 5,262: 5,223 name an entry in `emitters.json`, and all of those resolve; 39 name none |
| `SWF`/`Filter` components with a file and clip | 630: 620 resolve; 10 do not (9 `Monk_ability_reflection_*`, 1 `clan_war_collection_day`) |
| `SWF` components with no clip | 1,211. These are sound-only |
| Distinct sounds on effects | 1,068, all with a bank file. 86 have no `sounds.csv` row (50 `ui_menu_general`, 12 `uncategorized`, remainder per-card); the path alone addresses them, so the registry is not required for route A |
| Whether each FMOD event exists inside its bank | **Unknown**: only the bank file was checked (W-18) |

Coverage of the 114 `CHARACTER` rows in the card pool:

| Column | Moment (Believed from the name) | Rows with effect | With a sound |
|---|---|---|---|
| `SpawnEffect` | deploy | 102 | 101 |
| `AttackStartEffect` | attack wind-up | 89 | 88 |
| `MoveEffect` | move | 99 | 98 |
| `DeathEffect` | death | 105 | 102 |
| `DamageEffect` | melee or direct hit | 72 | 66 |
| `ProjectileEffect` | projectile fired | 32 | 30 |

**Variants are selected by data structure, not by rule (Known/Believed).** Effects have `EnemyVersion` (326) and `PrestigeVersion`, `2`, `3` (193, 38, 28). Applying them requires side and cosmetic inputs. **Believed:** `EnemyVersion` applies to the enemy side, which the data does not define.

### Route B: spell rows (Known; corrects `CRRL`)

`CRRL` `sounds-spell-cast` says a spell card has no effect column of its own. On this build, the spell CSVs have both:

| Table | Rows | `Effect` naming an effect | `CastSound` |
|---|---|---|---|
| `spells_characters` | 108 | 107 | 1 |
| `spells_buildings` | 18 | 0 | 18 |
| `spells_other` | 27 | 9 | 24 |
| `spells_evolved` | 109 | 103 | 8 |
| `spells_hero_form` | 113 | 85 | 35 |

For example, `Fireball.CastSound = soundbanks/card_rare_fireball/card_rare_fireball_cast`. Whether cast means the play or the landing is **Unknown** here; a later code read answers it: the play (`audio-030` in [`../provenance/audio.md`](../provenance/audio.md)). The objects a spell spawns still have their own effects.

### Route C: action rows (Known; the data gives the most exact trigger here)

Actions are the one place the data expresses a presentation trigger as a schedule the sim already runs. Crforge builds these rows as `InertAction`, except `ActionSetAnimationModifier`, which it now runs and reports per entity (`3d-more-actors.md`), and W-02 lists the rest as needing an event.

| Class | Count (recursive) | Columns of note |
|---|---|---|
| `ActionPlayEffect` | 172 (a raw text count finds 173, as W-02 does; the extra one is outside this row population, not reconciled) | `Effect`, `EffectFlags`, `OverrideDuration`, `ActionDelay`, `ForceStopIfTrue`, `PauseIfTrue`, `ExecuteIfTrue`, `Singleton`, `PrefabAsset` |
| `ActionRunForcedAnimationOnce` | 21 | `CustomStateNumber`, `PlaybackDuration`, `ForcedDuration`, `PointToInstigator` |
| `ActionSetAnimationModifier` | 6 | `Parameter` (`PropState`), `Value` |
| `ActionStopForcedAnimation` | 1 | none |
| `ActionPlayAnimationIfHasTarget` | 1 | frame labels (`shake_start`, `shake_end`, ...) |
| `ClientActionAnimatorLayer` | 11 | `Filename`, `BlueExportName`, `LayerName` (extra sprite layers) |

`csv_client/client_actions.toml` itself is empty apart from a comment. Those 54 `CLIENT_ACTION` rows are in the manifest's files, 33 of them health-bar parts.

**The chain to a 3D selector is whole in data (Known for the names).** `ActionSetAnimationModifier(Parameter=PropState)` matches `AnimationParams[2]` of the remapping table, and `Selector` states in the ASM use `Parameter: 2` with `SwitchValues`.

### Route D: match clock (Known; narrows a `CRRL` unknown)

| Source | What it says |
|---|---|
| `battle_timelines.csv` | 16 `PlaySound` rows across 6 timelines (`RampUp`, `TeamVsTeam_RampUp`, `Default_short`, `TeamVsTeam_Default_short`, `Default_UltimateClash`, `TeamVsTeam_UltimateClash`). **`Default` has none** |
| `client_globals.csv` `SOUNDS_PVP` | 12 paths: 60 s warning, 30 s warning, countdown 10 to 1 |
| `client_globals.csv` `SOUND_START_TIMES` | 13 values: 180, 60, 30, 10 to 1 |
| `client_globals.csv` `MUSICS_PVP`, `MUSIC_START_TIMES` | `BattleMusic`, `60sec_loop`, `30sec_loop` and 180, 60, 30 |
| `locations.csv` | `Sound` and `AmbientSound` on 209 rows; `ExtraTimeMusic` (`Sudden_death` on 179); `MusicOverride` on 26 |
| `client_globals.csv` `REPLAY_MUSIC_ENABLED` | **FALSE** |

- **Believed:** the times are seconds remaining, since names match values (60, 60 s warning). The sound list is one shorter than the time list, so the pairing is by trailing alignment and 180 has no sound. Music aligns one to one, so `BattleMusic` starts at 180.
- This answers most of `CRRL` `sounds-ladder-timer-jingles` for the warnings, from data. The 2x and 3x elixir jingles remain open for `Default`: its rows have `ElixirNotifyChange` true, but no sound names it. **Believed** that flag leads to a client action.
- **`REPLAY_MUSIC_ENABLED` affects the fidelity target.** It is **Believed** to mean the real client plays no music in replays. Since crforge-render presents traces like replays, W-13 and W-14 should decide whether faithful means replay behaviour or live-match behaviour.
- Of 45 `music.csv` rows, 21 are referenced by name from the tables searched (`client_globals.csv`, `locations.csv`, `trail_themes.toml`). The other 24 are mostly menus and results, or other modes.

### Route E: 2D clips (Known for the data; state selection Unknown)

`FileName` and `BlueExportName`/`RedExportName` lead to `.sc` exports. Every `.sc` file that a unit row or effect names parsed.

| Measure | Result |
|---|---|
| Rows with a file and export (`CHARACTER`, `BUILDING`, `EXT`) | 218: 179 have clips named `<export>_<state><n>_<direction>`; **39 are static**, an export of the exact name. None is unresolved |
| State tokens | `idle` (174 rows), `attack` (172), `run` (166), far fewer `deploy` (13). `ability`, `dash`, `charge`, `jump` and `reborn` also occur |
| Death clip | Only 1 row has a `die` token. Death is **Believed** to be presented through `DeathEffect` |
| Directions | Mainly 9 per action (1 to 9). Which angle picks which clip is **Unknown** |
| Frame rates | 30 fps 6,282 clip references; 60 fps 3,621; 24 fps 1,913 (counted per row that names the clip). So tick mapping cannot assume one rate |
| Frame labels | Counted the same way: `action_frame` 3,926, `action_frame1` 3,491, `action_frame2` 3,074, plus a few named phases (`jump_start`, `charge_end`, `deploy_end`, ...) |

Example: `archer1_attack1_1` has 24 frames at 24 fps with `action_frame` at frame 14. `archer1_run1_1` has 16 frames with `action_frame1` at 5 and `action_frame2` at 13.

- **`action_frame` is Believed to be the release frame**, and `action_frame1`/`2` to be footfalls. Names and placement suggest this, and nothing in the data says what either triggers. No data ties `MoveEffect` to them.
- **`UseAnimator` is not a 3D flag (Known; corrects the map's framing).** It is true on 148 of 198 `CHARACTER`/`BUILDING` rows, of which 136 have no `PrefabAsset`, and it is true on `Archer`, whose art is `sc/chr_archer.sc`. What it selects is **Unknown**.
- **`HasRotationOnTimeline`** is on 4 rows: `Cannon`, `BrokenCannon`, `KingTower`, `Xbow`. **Believed** to mean the turning is frames in a clip, since `Cannon` has static exports and no directional set. Unknown how a facing picks a frame. *Answered since from code (issues #111 and #118, [`aim-angles.md`](aim-angles.md)): the clip holds still and its `turret` child takes a frame by the facing angle; a row with `UseAnimator`, such as `BrokenCannon`, turns by directional clips instead.*

### Route F: 3D state machines (Known; narrower than the map hoped)

The map suggested ASMs might reduce code reading for 3D units. They do, but only for the part of the pool that reaches them.

| Measure | Result |
|---|---|
| `AssetASMData` rows | 215 |
| `PrefabAsset` values on rows and effects | 63 distinct, all present in `assets.scdb`: 43 have an `AsmAsset`, 20 have none (projectiles, VFX) |
| ASMs reached from a row or effect | **43 of 215**, 41 under `hero/` or `evolution/`, plus `miniongiant` and `ronin_vanilla` |
| Merge Tactics | 52 ASMs name a `unit_merge_tactics` sound; **0 of the 43 reached do**. `asm_archer`, the map's example, is **not reached by any row or effect scanned** |
| Pool rows with a prefab | 10 of 134 `CHARACTER`/`BUILDING`, plus 36 `EXT` overlays |

What a reached ASM holds:

| Item | Count in the 43 |
|---|---|
| States | `AnimClip` 243, `Selector` 25, `Random` 10, `Sequence` 9 |
| `Marker` events | 134, nearly all `action_frame`, `action_frame1`, `action_frame2` with a frame number |
| `Audio` events | 91: 39 with a frame, 52 without (**Believed** to fire on state entry); 2 name no sound |
| `Effect` events | 34: 16 with a frame |
| `HideMesh` events | 22 |

**`VANILLA_3D_ACTOR_ANIMATION_REMAPPING` (Known).** It points to `sc3d/vanilla/animation_states_remapping`, an `AssetAnimStatesRemapping`. It holds 20 pairs from an integer `AnimState` to an ASM state name (for example `2` to `Attack`, `5` to `Deploy`, `24` to `Custom1`, `3` to `Charge`) and three `AnimationParams` (`EquipState`, `MountState`, `PropState`). 18 of its 19 distinct names occur in reached ASMs (`Walk2` does not).

- The integer's source is **Unknown**: the client sets it, and no table says which sim state gives which integer. The names make most of it easy to guess, and those guesses are **Believed** at best.
- **`CustomStateNumber` is Believed** to select `Custom1`, `Custom2` or `Custom3`. The data has `CustomStateNumber: 1`, but no explicit link.
- `Victory*` is in 8 reached ASMs and not in the remapping table, so its trigger is **Unknown**. No remapping entry names death; only 2 reached ASMs have a `Death` state.
- **`Random` states in reached ASMs:** 10, chiefly `Attack` (4) and `Victory` (2). These confirm the presentation randomness W-13 must rule on, and the data gives no seed. Sub-state lists repeat entries, which are **Believed** to act as weights.
- The clip frame rate is not in the ASM. `FLA2` was not parsed, so it is **Unknown** here (W-17).
- `BaseSpeed` (183 across all ASMs) and `TransInTime`/`TransOutTime` state blending are data. How they fit to sim speed is **Unknown**.

### Effect-internal timing (Known for fields; units Believed)

- `Time` is on components of 618 effects, up to 12,000, including 148 components with a `Sound`. **Believed** to be a millisecond delay from effect start.
- `ForcedLength` (40), `Loop` (491), `FollowParent` (301), `KillLoopingSoundsOnEnd` (24) and `ShakeScreen` (292) are also data.
- `OutputEvent` (31, three values such as `BlueFireball`) and `ChronosSetFlags` (71, tower death) name something the data does not define.

## Unmapped and refused

| Check | Result |
|---|---|
| Effect columns naming a missing effect | 0. 13 other `*Effect` or `*Clip` values are not effect names: 8 `IndicatorEffect` and 4 `DeployedClip` values are **Believed** clips; `DeflectionFBEffect = Monk_ability_reflection_` is a prefix, so **Believed** composed in code with a number |
| crforge row names | `EntityView.name` is the row name (`EntityView.java:20,70`), so mapping to these rows is by identity. Believed to be complete: crforge builds tables from these same files, though no built table was compared |
| Card seeds | All 116 cases map to spell rows, after removing `_until_stop` from 5 case names and reading `Elixir_Collector` as the row `Elixir Collector` |
| crforge refusals | The expectation file has 1,089 cases, all `diagnostic_match`, with 0 `unsupported`. The live refusal census (`ActionRowsTest.everyRowIsBuiltOrRefused`) needs a build and was not run |
| `sounds.csv` | 1,336 rows, 6 of them blank, so 1,330 named in 205 banks. 1,054 have a data reference; **276 have none** |
| Effects | 2,443: 1,894 reachable by name from tables or other effects; **549 unreachable** |

The 549 include `Deploy_*_Evolution` and `Crowd*` effects. `CrowdEffects` is a boolean column, which suggests name lookup in client code (**Believed**).

## What the data cannot answer (input to W-05)

| # | Question | Why data does not answer it |
|---|---|---|
| 1 | Which sim state selects which 2D clip, and when does a clip restart? | No table. `CRRL` `sprite-animation-state-selection` remains open |
| 2 | How does a facing map to direction 1 to 9, and to the frame on `HasRotationOnTimeline` rows? | No table |
| 3 | How does clip time map to sim time, such as warping `action_frame` onto `LoadTime`/`HitSpeed`? | Frame rates vary and no rule links them |
| 4 | Is a row's effect fired at the sim's moment or at a clip frame? For example, is `ProjectileEffect` tied to `action_frame`? | Only column names and labels |
| 5 | What sets each `AnimState` integer? What triggers `Victory`? | Remapping stops at the integer |
| 6 | What triggers the 276 unreferenced sounds? Battle-relevant: `First_Crown`, `Second_Crown`, `Third_Crown`, `sound_get_crown_1..3`, `sound_crown_appear_1..3`, `deploy timer tick`, `deploy timer ding`, `enemy deploy timer ding`, `Spell available`, `Spell not ready`, `Select spell`, `Drag spell`, `sound_card_fly_in`, `sound_extra_time_jingle`, `sound_ability_button_press`, `Gameend Horn`, `sound_get_star_player`, `sound_get_star_enemy`, and 34 rows in card banks such as `sound_inferno_dragon_attack` | No data names them |
| 7 | What triggers the 549 unreachable effects, especially `Deploy_*_Evolution` and `Crowd*`? | No data names them |
| 8 | What do `OutputEvent` and `ChronosSetFlags` do? Does `ElixirNotifyChange` play the 2x and 3x jingles in `Default`? | Named, not defined |
| 9 | What does `UseAnimator` select? | Only a boolean |
| 10 | How are ASM `Random` and particle randomness seeded? Is an audio event without a frame played on state entry? | Not in the data; FMOD behaviour belongs to W-18 |
| 11 | Is cast sound played at the card play or at the landing? When does `Effect` on a spell row fire? | Only column names |

## Notes for other tickets

- **W-02/W-04:** routes A, B and C need an event per moment or action row. Route C in particular is sim-authoritative if W-04 reports inert actions, without inference.
- **W-11:** `UseAnimator` must not be used as a 3D count. Use `PrefabAsset` on rows and `EXT` overlays.
- **W-13:** `Random` states and `REPLAY_MUSIC_ENABLED` both need a ruling.
- **W-16:** `effects.json` composition has `Layer`, `Time` and nested effects, and `Prefab` components (9). Not studied here.
- **W-18:** whether events exist in banks, and sample versus event behaviour.
