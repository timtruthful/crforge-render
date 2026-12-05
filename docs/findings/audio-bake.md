# Battle sound without the FMOD Engine (audio build)

**Question:** W-18 picked the FMOD Studio runtime, subject to an experiment that needs the captain's download. What can the renderer play now, deterministically, and from what?

**Answer:** real samples, chosen and placed by reading the banks' own event graph, on W-18's fallback route. Every event a sound-effect path names exists by name, and 994 of the 1,068 walk down to samples. The sound is tick-driven and its cue log holds across fresh JVMs. It is **not** the FMOD mix: each part takes its buses' static faders from the banks, and no modulator, snapshot, ducking or effect DSP runs, and the sounds whose moment no read has established, such as a spell's cast or a dash's start, stay silent ([`../parity/audio.md`](../parity/audio.md)).

Provenance: [`../provenance/audio.md`](../provenance/audio.md).

## Version and method

| Input | Version |
|---|---|
| Assets | `split_3.apk` of `Clash Royale_160635007.xapk`: client 16.635.7, `assets/fingerprint.json` version 16.635.1, sha `e48cc6ab70426e9836e01bb0e0fee0c3f039e7f8` |
| Trigger rules | **Client 16.402.20 code**, through W-05's read. No 16.635 code is readable. So every code-derived rule below is older than the assets it is applied to, and is recorded so in the parity list |
| Data rules | 16.635, measured here or by W-06 |
| Decoder | vgmstream r2168, pinned by hash in `tools/audio/audio.lock.json` |

- **No FMOD code ran.** The Engine is not on this machine: it needs an account, which is the captain's, and its library cannot be taken from the APK (W-18). The W-18 experiment is still not run, so whether the runtime gives reproducible PCM stays **Unknown**.
- **Known** below means parsed from the banks with `tools/audio/bake_audio.py`. FMOD publishes no bank format, so a **meaning** given to a field is **Believed** unless a check is named.

## The bank walk

```
strings bank: path -> GUID
EVNT -> timeline GUID -> TLNB: instruments placed, each (GUID, start, length)
  MUIT: PLST of (instrument GUID, weight); INST: volume, pitch
  WAIT: waveform GUID; INST: volume, pitch
  WAV : subsound number in the bank's FSB5 chunk
```

| Result | Evidence | Tag |
|---|---|---|
| The strings bank is a radix tree: 8-byte records of (label offset, first character in lower case) and (first child, child count). A childless record's child field is its GUID's number | 2,620 paths decoded. The tested read of each record's first character passes on all 4,117 nodes. Each Archer event's GUID gives its Archer path, and each bank's own GUID gives its `bank:/` path | Known |
| Each GUID link in the chain resolves | The bake refuses or lists a gap when one does not | Known |
| **All 1,068 effect sound names exist as events in the bank they name.** Closes W-06's and W-18's open check | Bake's resolver: no name missed, across 1,068 | Known |
| 994 of the 1,068 walk to samples | The other 74: 41 empty playlists, 14 command instruments, 11 playlists of something else, 7 of another mode, 1 nested event | Known |
| 149 of the 994 choose among samples, and 35 place more than one instrument | Same | Known |
| A timeline's numbers are samples at 48 kHz | Archer `steps`: the placed length, 12,386, equals its decoded sample's frames, and all of this bank's agree. Music: `BattleMusic` is 5,787,001 long, 120.56 s, against the 120 s from 180 to 60 seconds left | Known for those; Believed in general |
| `INST`'s first float is volume in dB | Range -80 to +5, median -11, and FMOD's -80 is its silence | Believed |
| `INST`'s second float is pitch in semitones | Range -5 to +7.5, 85 of 1,408 beyond ±1 | Believed |
| A non-empty `TRNS` with a whole-length region means the timeline loops | The arena music and its 60 s and 30 s forms have it, and a one-shot does not | Believed |
| `PLST`'s first word `2` means weighted random. Others are left unplayed | W-18 counted 1,375 of 1,408 | Believed |
| `PLST`'s first word `1` means weighted random as well (data 17.456.261206). `0` and `3` are left unplayed | 6 of 17.456's 32 lists of mode 1 set unequal weights (`card_champion_boss_bandit` 42.5/42.5/15, `card_evolution_executioner` 45.54/39.46/15, `card_evolution_hunter` 18.33 ×3/5/40, `card_legendary_ronin` 30/70), against 3 of 322 of mode 2; a weight matters only to a draw, and a sequential list would not need it. One play draws the same way under either mode. 17.456's `BattleMusic` is one such list, of three 120 s tracks (`move-battle-music`) | Believed |

## What sounds, and when

Each rule's source and version is a [provenance](../provenance/audio.md) entry. All are stated on the tick clock.

| Moment | Rule | Tag |
|---|---|---|
| `SpawnEffect` | On an entity's first tick, for troops and buildings | Known (code, 16.402.20) for the path. The client's other two paths, and its row test, are not modelled |
| `AttackStartEffect` | Each cycle when the timer reaches `P - u` (W-05) | Known (code, 16.402.20). The timer is the battle's, told on the frame (`attack-timer`), followed on every tick whatever the state. Once a cycle is **Believed**: W-05 did not trace the latch |
| `MoveEffect` | When the run clip passes `action_frame1` or `action_frame2` | Known (code, 16.402.20). The clip runs at its own rate from the state's start |
| An effect's later component | The first tick at or past its `Time`, nested times adding | Known (code, 16.402.20, W-16) |
| Crown taken | `sound_get_star_player` or `_enemy` on the tick the count rises | Known (code, 16.402.20) for the sound. **Believed** for binding it to the count (W-05 G3), and the flight's clip is not drawn |
| Warnings | A crossing of 60, 30, 10 to 1 seconds left in the section | Known (code, 16.402.20) for the crossing; pairs from `client_globals.csv` are **Believed** (W-06) |
| Match music | `BattleMusic`, `60sec_loop`, `30sec_loop` at 180, 60, 30 seconds left, one channel | Pairs are data (16.635). **Believed**: that a new one replaces the old |
| Overtime | `sound_extra_time_jingle` and `Sudden_death` as `overtime` turns on | **Believed** (W-05 G7) |
| Battle end | `Gameend Horn` and the music stops | Known (code, 16.402.20) for the horn, with its condition **Believed**. Stopping stands in for the result screen, which the renderer does not have |
| A hand card selected | Its rarity row's `SpellSelectedSound`, then `ui_battle_general_select_spell`, as the host's selection turns to it; live only | Known (code, 16.402.20, `hud-033`) for the sounds and their order. Following the host's selection is the renderer's (`audio-hand`) |
| A card into a hand slot | `ui_battle_general_card_fly_in` on the tick the slot's card changes to another, either side's | Known (code, 16.402.20, `hud-033`) |

Sample choice is a draw from a value of (tick, entity, event, part), so it needs no call order and a step back gets the same draws. W-18's limit stands: the client's own draws cannot be matched.

**Checked against the trace (Known).** On `archer-duel`, side 0's wind-ups fall at ticks 321, 338 and 356, and `alignment.txt` has arrows at 330 and 348. The first leads its arrow by 9 ticks, as an Archer's first tick attacking already has its timer at 450 ms, 75 into the 525 ms stretch; the next leads by 10, the 525 ms lead on the tick clock. Until the timer was the battle's (`w22-attack-timer`) the derived audio timer counted no step on the attack's first tick, so these fell a tick later (339, 357) than the visual wind-up. This is the same rule twice, so it shows consistency and not correctness.

## Shots, hits and deaths (W-05 gap G6)

This build's own bounded read could not find who reads `ProjectileEffect`, `DamageEffect`, `HitEffect` and `DeathEffect`: scanning for the loaders' offsets gave over a thousand hits. The effects read ([docs/findings/effects.md](effects.md)) then followed the logic side's effect spawner instead, and found all four fired from logic code (**Known, code, 16.402.20**). The crforge fork `e7eecc41` tells deaths and strikes. So the sound takes the same moments as the effects:

| Moment | Rule | Tag |
|---|---|---|
| `ProjectileEffect` | A projectile's first tick, from the nearest entity of its side whose row fires it, attackers first | Known (code, 16.402.20) for the moment. The source row is derived, as the API does not tell it |
| `HitEffect`, or a flying body's `DeathEffect` | A projectile leaves | Known (code, 16.402.20) for the routine. Leaving as the impact is **Believed** |
| `DamageEffect`, `DamageEffectSpecial` | Each strike the API tells, the attacker's row | Known (sim) for the moment |
| `DeathEffect` | Each death the API tells | Known (sim) for the moment. A buff's override and a kamikaze's end replace it (below) |

A tower has only these columns, so a tower's shot, a King tower's hit and a tower's fall now sound. On `archer-duel` the Archers' arrows sound at ticks 330 and 348, which `alignment.txt` has as the arrows' first ticks.

## Area effects, held effects and buffs (issue #41)

The effects plugin already plays these from the API's area entities, units and statuses, on 16.402.20 rules. The sound now takes the same moments:

| Moment | Rule | Tag |
|---|---|---|
| Area `ScaledEffect`, `LoopingEffect`, `OneShotEffect` | An area effect's first tick, each sound at its `Time`, while the area stays | Derived, as the effects plugin's; leaving as the stop is **Believed** |
| Unit `ContinuousEffect` | Its first tick out of deploying, while it stays | Known (code, 16.402.20) for the spawn; **Believed** (W-05) for start and lifetime |
| Buff `Effect`; `PreContinuousEffect`, `ContinuousEffect`, `TopEffect` | As the buff shows; the last three while it stays | Known (code, 16.402.20) for the start; **Believed** for the stop |
| Buff `DeathEffectOverride` | In place of the holder's `DeathEffect`, even when silent | Known (code, 16.402.20) for the order |

A sound held by an owner plays only on a tick its owner, or its buff, is told. What is already there on the first tick told sounds nothing, as with deploys.

**Looping effects are no longer silent.** All 53 sounds the bake left out as looping sit in a `Loop` effect without `ForcedLength`, at `Time` 0. On W-16's clock such an effect never restarts, so each sound starts once (**Known, code, 16.402.20**). A `Loop` effect with `ForcedLength` restarts, so its sounds repeat while their owner keeps it; Earthquake's is the one reached. No reached sound's own event loops.

**The bake read half the row files as empty (Known).** Its reader wanted keys at a line's start, and 155 of the 302 row files indent theirs; it also did not read `true` or `false`. 130 moment and projectile values were lost, so Berserker, Boss Bandit, Chef, Goblin Demolisher and the reworked Furnace made no sound, and `LoopMoveEffect` was never seen. With the fix, a walk of the banks that decodes nothing counts 637 reached events, 596 of them walking to samples, and 102 gap lines where there were 134. The staging bake's figures replace these.

**Still open** after issue #41 (`audio-023`): `KamikazeEffect`, `DestroyAtLimitEffect`, `DashEffect`, `DashStartEffect`, `ChargeEffect`, `LandingEffect`, `TakeDamageEffect`, a spell's `CastSound`, and an area's `HitEffect` and `SpawnEffect`.

## Kamikaze, limit, landing, dash and charge (issue #48)

The character loader names its columns from a table, so `FIND` reaches no reader. The effects read's loader walk gives each column's offset, and each offset has a one-instruction accessor beside the others; their callers are the readers. All read on **client 16.402.20**:

| Column | Rule read | Sound | Tag |
|---|---|---|---|
| `KamikazeEffect` | The kamikaze fire hands it to the graphics and marks the object; the death effect getter then returns nothing | On a `KAMIKAZE` death of a `Kamikaze` row, in place of any death effect | Known (code) |
| `DestroyAtLimitEffect` | The spawn routine, once a `DestroyAtLimit` row has used its `SpawnLimit`, marks the object to go and spawns it at the object | As such a row leaves with no death told (Phoenix Egg) | Known (code); the leave as the limit is Derived from the API's contract |
| `LandingEffect`, from a jump | The state setter, as a unit leaves state 5 (`JUMPING`) | The first tick told out of `JUMPING` | Known (code) |
| `LandingEffect`, from a dash | The dashing update, as the dash ends, with the landing's area damage | On the API's dash landing (`DashMoment.LANDED`, fork PR #14; `audio-032`) | Known (code) |
| `DashStartEffect` | The targeting update, as the dash wind-up timer starts | On the API's wind-up start (`DashMoment.WINDUP_STARTED`; `audio-032`) | Known (code) |
| `ChargeEffect` | The graphics update, as a `MOVING` unit whose charge progress is 10000 or more takes the charge's slot 3, which needs a clip | As the told charge progress reaches 10000 while `MOVING`, for a row with a `charge1` clip (`audio-032`) | Known (code); the slot's clip Believed `charge1` |
| `DashEffect` | The character graphics update spawns it at the unit while its logic state is 3 (`DASHING`), in a stretch Ghidra had not made a function of, after the searches of `audio-037` found only the preload ([`dash-leap.md`](dash-leap.md), `dash-leap-002`) | As a unit is first told `DASHING` (`audio-dash-charge`) | Known (code) |
| `TakeDamageEffect` | An accessor with one caller, not followed | Nothing to sound: no row sets it | Known (data) |

**A card play** (issue #79, `audio-030`). In 16.402.20 the logic's play routine resolves the spell row the card puts down in its form, calls the battle graphics' play handler, which plays that row's `CastSound` (an FMOD event named by its path, either side), and then spawns the row's `Effect` at the placed point with no owner. The API now tells each play (`TickFrame.plays`), so the play's tick cues the `CastSound` and then the `Effect`'s sounds. The bake reads the five card tables with their TOML overrides, which match crforge's decoded tables on all 375 rows: 286 rows' `Effect` is `CharacterDeploy`, so every troop play but `ElectroGiant`'s sounds `ui_battle_general_character_deploy`, and 87 rows set a `CastSound`. **A Mirror's play** (`audio-036`) is, in the client, the play of the card it repeats, its `CastSound` and `Effect`, and then the Mirror's own `Effect` (`deploy_mirror`, which sounds `card_epic_mirror_deploy`); the Mirror's own `CastSound` is never played. The cue does the same, taking the repeated card as the side's last play that was not a Mirror's, as the effects plugin does (**Believed**: the logic's store of it was not read).

The dash wind-up, a dash's end and a charge each needed a moment the API did not tell; `audio-031` named the client's moment and the fork's matching point for each (issue #79), and fork PR #14 tells them: `audio-032` sounds them.

**An area's `HitEffect`** (issue #188, `audio-037`). The area's update plays it on the area's own graphics once per hit pass, after the pass's hits and whether or not anything was hit. A pass runs on the step of the row's `HitSpeedOffset`, then every `HitSpeed` while that is a step or more, the test the fork ports as `filterHitDue`. The API tells no pass, and an area's first update falls on the tick it is first told or the next, by how it was made, so the sound waits for the fork to tell the pass (#200).

**Still open:** an area's `SpawnEffect` and a buff's `MarkEffect`, whose readers two searches have not found (#202); a character's `DashEffect` was found since (`dash-leap-002`). They are silent and tracked in [`../parity/audio.md`](../parity/audio.md).

## The inferno beams (issue #182)

The beams' stage effects, `TargettedDamageEffect1` to `3`, carry their sounds on 16.635.3: the Inferno Tower's `inferno_beam_lvl1` to `3` each sound `card_rare_inferno_tower_loop`, the Inferno Dragon's and its evolution's `inferno_dragon_beam_lvl1` to `3` sound `card_legendary_inferno_dragon_beam_lvl1` to `3`, and the Mighty Miner's `mighty_miner_beam`, `_lv2` and `_lv3` sound its `atk_loop`, `atk_hit` and (stages 2 and 3) `atk_vo` events. Every one is a `Loop` effect without `ForcedLength`, its sounds at `Time` 0, and none sets `KillLoopingSoundsOnEnd` or `EnemyVersion` (Known, data 16.635.3).

| What | Read | Tag |
|---|---|---|
| When a stage's effect plays | The effects plugin's rule (`beam-stages` in [`../parity/effects.md`](../parity/effects.md)): from the first strike on a victim while the attack holds, its stage by the battle's attack timer, crforge's window walk over `VariableDamageTime1` and `2`; it stops as either leaves, the attacker stops attacking or it strikes another | Derived, as the effects plugin's |
| Its sounds | On W-16's clock a `Loop` effect without `ForcedLength` never restarts, so each sound starts once, as the stage's effect starts (`audio-021`) | Known (code, 16.402.20) |
| Whether a stage's stop cuts its sound | The effect run's stop (its virtual `+0x10`) stops each component's child, then, only when the effect's data byte `+0xae` is set, hands each component's sound to the sound system's release: an FMOD `keyOff` for an event with a sustain point, nothing for one without. `+0xae` is loaded from `KillLoopingSoundsOnEnd`. No beam effect sets it, so a stage's sound is not released as the next starts | Known (code, 16.402.20) |
| Whether the events loop | The bake's timeline read finds no loop region (`TRNS`) on any of them, so each plays its timeline once (the dragon's `lvl1`, 0.62 s); an instrument's own loop mode and a sustain point are not parsed | Believed (the bake's read) |

The run's destructor releases its sounds the same way whatever the flag; when a stopped run is deleted was not read. So the renderer sounds each stage's effect as it starts, held by the attacker (none is delayed, so the hold cuts nothing), and plays each event once. Provenance: `audio-040` in [`../provenance/audio.md`](../provenance/audio.md).

## Hero and evolved forms (issue #116)

**Question:** the cue logs of the 3D traces had no sound from the hero forms (`BerserkerHero`, `BerserkerHero_BearForm` and `BowlerHero` in `3d-sequences`, `ValkyrieHero` and `IceWizardHero` in `3d-forms`). Do their effects carry sound, and if so why did the bake leave them out?

**Answer: most do, and the bake did not read their rows (Known, data 16.635.3).** A hero or evolved form is an `EXT` row in `csv_logic/characters/hero_form/` or the evolution files, whose `Base` names the row it overlays (`[EXT.BowlerHero]`, `Base = "CHARACTER.Bowler"`). The bake read `EXT` rows only over a buff (audio-028), so no form had a `row` line and none sounded. Their effects, flattened on the effect clock (`legacy_vfx/effects.json`):

| Row | Column | Effect | Sound |
|---|---|---|---|
| `BerserkerHero` | `SpawnEffect` | `vfx_berserker_hero_deploy` | `card_hero_berserker_deploy` |
| | `DamageEffect` (from `Berserker`) | `duelist_atk_hit_01` | none: art alone |
| | `DeathEffect` | `vfx_berserker_hero_die` | `card_common_berserker_die_vo`, `card_evolution_npc_die` |
| | `MoveEffect`, `AttackStartEffect` | set empty over `Berserker`'s | none |
| `BerserkerHero_BearForm` | `DamageEffect` | `vfx_berserker_hero_ability_hit_claw` | none: art alone |
| | the rest, from `BerserkerHero` | | as `BerserkerHero` |
| `BowlerHero` | `SpawnEffect` | `vfx_bowler_hero_deploy` | `card_hero_bowler_deploy` |
| | `MoveEffect` (from `Bowler`) | `bowler_steps` | `card_epic_bowler_steps`, `_steps_vo`: not sounded, below |
| | `DeathEffect` | `vfx_bowler_hero_die` | `card_evolution_npc_die`; `card_hero_bowler_die` is commands alone, so silent (`audio-unwalked-events`) |
| `ValkyrieHero` | `SpawnEffect` | `vfx_valkyrie_hero_deploy` | `card_hero_valkyrie_deploy` |
| | `DamageEffect` (from `Valkyrie`) | `valkyrie_hit` | `card_rare_valkyrie_hit` |
| | `DeathEffect` | `vfx_valkyrie_hero_die` | `card_hero_valkyrie_die` (its command instrument left out) |
| | `LandingEffect` | `vfx_goldenknight_dash_hit` | `card_champion_golden_knight_hit` |
| `IceWizardHero` | `SpawnEffect` | set empty | none |
| | `DeathEffect` | `vfx_icewizard_hero_die` | `card_evolution_npc_die` |
| | its card's area `IceWizardColdHero`, `OneShotEffect` | `vfx_icewizard_hero_deploy` | `card_hero_ice_wizard_deploy`, at 200 ms |

Their shots are `EXT` rows too: `BowlerHeroProjectile`'s impact sounds `card_epic_bowler_hit`, `BowlerHero_SiegeProjectile`'s and its close-range form's `card_hero_bowler_skill_hit`, and `IceWizardHeroProjectile`'s `card_hero_ice_wizard_atk_hit`.

**What changed.** The bake now reads every `EXT` row over a kind it walks (`CHARACTER`, `BUILDING`, `PROJECTILE`, `AEO`, `BUFF`) as a row of its own name over its parent, the battle telling the form by that name. Its kind is the one its `Base` names, through any `EXT.<row>` link, as the fork's decoded tables place it: `Cannon_EV1`, `Base = "CHARACTER.Cannon"`, is a character row over the building `Cannon`. Checked against those tables (`tables/16.635.3`, the game's own merged rows): every column the bake reads, 6,804 values over the 189 `EXT` rows placed, agrees, an empty value replacing its parent's as in `BerserkerHero`'s `MoveEffect` (**Known**). One overlay stays unread: `KingTower_SpookyChess`, whose parent `KingTower_chess` is in no row file (a gap line). The other nine unplaced overlays are over actions and a filter, kinds the bake does not walk.

On 16.635.3 the bake gains 100 `row` lines (25 of them heroes), 117 events and 902 moment lines, and no line it had before changes. In the cue logs, only cues are added: the forms' deploys, deaths, hits and their shots' impacts in `3d-sequences`, `3d-forms` and `3d-random`, and `MinionGiant_Projectile`'s impact in `minion-giant` (listed in the pull request).

**A 3D form's wind-up and footsteps stay silent (`audio-3d-clip-moments`).** `AttackStartEffect` and `MoveEffect` are timed by the 2D attack and run clips (`audio-005`). A form with a `PrefabAsset` is drawn in 3D, and which clip, if any, times these in the client for it was not read; `BowlerHero` and `IceWizardHero` inherit 2D clips (`sc/chr_bowler.sc`) from their base rows, which would be a guess. So such a row takes no 2D clip and these two moments are gap lines (38, over 23 rows, `BowlerHero`'s steps among them). The other moments, deploy, strike, death, landing and a shot's impact, take the same rules as any row: `DamageEffect` and `DeathEffect` are fired from logic code (16.402.20, `audio-014`, `audio-015`), and `SpawnEffect` from logic code too (`event-emission-017`). That the 3D form's graphics object plays them as a 2D one does is **Believed**: its own path was not read.

**Not reached in the traces.** The hero Ice Wizard's deploy sound is its card's area `IceWizardColdHero`, now baked, but no committed trace tells that area: `3d-forms` has no cue from it, and why the battle core does not make it there was not checked. The forms' own ASM `Audio` events stay `3d-asm-events`.

## The mixer (issue #163)

**Question:** is the battle music too loud against the game's sounds, as the captain heard? **Answer:** yes, by what the bank says. The renderer played each instrument at its own volume and nothing more, while the bank routes every event through buses whose faders put the battle music 6 dB lower against a card's sounds, and ducks it further while sounds play. The faders now apply; the ducking does not ([#201](https://github.com/timtruthful/crforge-render/issues/201)). No snapshot is part of a battle's mix in 16.402.20, and the VCAs sit at unity by default (`audio-038`). Provenance: `audio-033`, `audio-034`, `audio-038`.

```
instrument -> its track (GBUS) -> ... -> the event's master track (MBUS)
event -> its input bus (IBUS) -> mixer group -> ... -> bus:/   (master bank clashroyale.bank)
```

| Result | Evidence | Tag |
|---|---|---|
| Every part's way resolves: track to the event's master track, input bus to `bus:/` | All 785 parts of the 754 baked events; the bake refuses a part that does not | Known |
| The fader is the first float of a bus's third field, in dB | `bus:/Music/Arena` -5, `bus:/SFX/Card` +1, `bus:/SFX/UI/Battle/ui_battle_general` +8; the snapshots set the same buses in the same unit (`All_Mute` -80, `Ducking_Music` -35 on `bus:/Music`) | Believed |
| Parts' bus gains, 16.635.3 | 745 at +1 dB (cards), 12 at +8 (battle UI), 4 at -5 (music), the rest set by their own tracks | Known |
| Music against the non-UI sounds, energy over each committed cue log's samples | `roster-battle` -0.48 to -6.46 dB, `archer-duel` +9.76 to +3.90 dB | Known for this sum; not the game's mix |
| The bank ducks the arena music | A side-chain modulator on `bus:/Music/Arena`'s volume keyed by `bus:/SFX`; compressors on it keyed by `bus:/SFX/Card` and `bus:/Music/Jingle`; a multiband EQ whose bands follow card sounds | Known that they are routed so; not run |
| Snapshots | `Ducking_Music`, `All_Mute`, two hero BGM snapshots, two lobby ones. 16.402.20 plays `Trigger_Ducking` (`event:/Trigger/MUS_trigger/Trigger_Ducking`, without 16.635's `/Main`) only from a screen's set-up built over the menu's background, names `Trigger_Mute` nowhere, and sets no global parameter, which the hero snapshots need (`audio-038`) | Known (code) for those reads; that the screen is never in a battle **Believed**; the hero snapshots under a 16.635 client Unknown |
| VCAs | The client sets `vca:/SFX` and `vca:/MUSIC` from the player's options, off or the option's value over 100 (16.402.20); both default to on at 100, so 1.0, as the renderer plays them (`audio-038`) | Known (code) |
| No fader moves at run time | 16.402.20 imports no `getBus`; its only mixer calls are the two VCAs' | Known (16.402.20) |

## Licence

- **vgmstream** is under an ISC-style licence (`COPYING`). It runs at bake time as its own process, is not linked, and is not in the jar. Its build notes name libao as GPL, for `vgmstream123` and not for this CLI: the pinned binary holds no `libao` string (**Known**). That binary does bundle FFmpeg and mpg123 code (**Known**, by their strings). Its notes give FFmpeg as primarily LGPL with GPL portions, and the build's own licence string was not found, so whether this build holds a GPL portion is **Unknown**. It stays an offline tool that nothing links, the same footing the captain accepted for `gltf-combiner`, and the audio it outputs is the game's.
- **FMOD** is not linked or distributed, so its EULA's credit clause does not yet bind. The credit is in `README.md`, ready for the Engine. W-18's free-tier reading stands for that day.
- No game-derived file enters the fork.

## Limits

- Nothing was compared with the real client, or heard by the worker that wrote it. `:harness:audioDeviceCheck` passed then because it did not ask which device opened: on that WSL, without `libpulse.so.0` or `libasound.so.2`, OpenAL opened none, so nothing played. It now names the device and fails when there is none (`docs/parity/audio.md`, `audio-live-output`).
- Volume and pitch field meanings are unproven. So relative loudness is **Believed**, and the mix's absolute loudness is not established. Its bus balance is the faders' alone: the bank's ducking of the music is not run (["The mixer"](#the-mixer-issue-163)).
- The bake reads `CHARACTER`, `BUILDING`, `PROJECTILE`, `AEO` and `BUFF` rows, and the `EXT` overlays over them as rows of their own name (audio-028, audio-029), and the card tables' spell rows for a play (audio-030). Overlays over actions and filters are not read, nor `KingTower_SpookyChess`, whose parent is in no row file.
