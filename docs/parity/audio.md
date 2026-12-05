# Parity: sound

Part of the [parity list](README.md), with its states. Rules were read on **client 16.402.20** unless the entry says data; the data version of its assets is the [list's](README.md#entries); the API is the crforge fork's `e7eecc41` ([finding](../findings/audio-bake.md), [provenance](../provenance/audio.md)). No entry is `matched` against the real game: nobody has compared it with a recording.

## Paths and gates

### `audio-sim-parity`

**State:** matched

**What holds:** **Against the sim:** the battle with the audio attached equals the same battle alone, every tick of each trace, in `:harness:audioReplay` and through the plugin in `:harness:renderSlice`

**What is missing:** Only the committed traces, and only the fields `simState` reads

**Provenance:** `audio-010`

### `audio-cue-determinism`

**State:** matched

**What holds:** **Against itself:** each trace's cues equal `traces/<trace>.cues.txt`, and each sweep battle's cues its own hash in `traces/sweep.cues/` (one file a battle), across fresh JVMs and with no audio device

**What is missing:** Only the committed traces

**Provenance:** `audio-010`, `sweep-files`

### `audio-pcm-determinism`

**State:** tracked-gap

**What holds:** The offline mix was byte-identical across two fresh JVMs on one machine

**What is missing:** Reported, not held to a value. Another machine is not tried. This is our sum, not FMOD's

**Provenance:** `audio-010`

### `audio-live-output`

**State:** unknown

**What holds:** `:harness:audioDeviceCheck` and the viewer's log name the OpenAL device that opened, with OpenAL Soft's backend from its log, and the check fails when none opens or it is OpenAL Soft's `No Output`. The viewer then logs one line saying sound is off and why, and plays on silent (unit tests hold both, with no device). On the WSL where this was written, which has no `libpulse.so.0`, `libasound.so.2` or `/dev/dsp`, the check fails: no device opened, backend `oss`. So the earlier pass there played nothing. Cues play on the refresh after their tick

**What is missing:** **Nobody has heard it, and no real device has opened it.** On Windows OpenAL should use the system's device, and on WSL it needs `libpulse0` to reach WSLg's sound: neither is run. It follows wall time, at any speed the host runs, and the device mixes it. A refresh plays every sound of the ticks since the last, so a stall the host catches up on plays them all at once, as a burst. A step back is told as a new battle from the tick shown: what is already there sounds nothing, and the music goes on if it is the same. A sound's timeline instrument that starts after 0 is not played, and music plays only its first instrument; the cue log and the offline mix keep both. A source's gain is clamped at 0 dB, so with the bus gains (`audio-bus-mix`) 58 of the 1,122 baked choices, the battle UI's and the loudest card sounds', play quieter live than in the offline mix

**Provenance:** `audio-010`, `audio-016`, `audio-033`

### `audio-version-gap`

**State:** tracked-gap

**What holds:** All columns, sounds and timings are this build's data

**What is missing:** **Trigger rules were read on 16.402.20; assets are a later client's.** No code of that client has been read. A capture of this client would settle it, and is the captain's call

**Provenance:** all

### `audio-committed-samples`

**State:** tracked-gap

**What holds:** The bake regenerates identical bytes against the lock

**What is missing:** Samples are generated at build time, like the art, so a clone needs the raw package and a network fetch of the decoder. A separate task handles LFS

**Provenance:** `audio-001`

### `audio-decoder-platform`

**State:** tracked-gap

**What holds:** The pinned decoder is a Linux x86-64 static binary

**What is missing:** On any other platform, aarch64 Linux among them, the bake refuses and says so, and the viewer runs silent. No other binary is pinned, and the lock's output hash is checked only with this build

**Provenance:** `audio-001`

## What the FMOD Engine would do

### `audio-fmod-engine`

**State:** tracked-gap

**What holds:** Real samples, chosen and placed from the banks' own event graph

**What is missing:** The Engine itself. It needs the captain's account for a free-tier download, and then W-18's experiment. FMOD is not linked

**Provenance:** `audio-001`

### `audio-instrument-levels`

**State:** approximated

**What holds:** Each instrument's volume and pitch are applied

**What is missing:** Field meanings are **Believed**. Pitch is resampled linearly

**Provenance:** `audio-003`

### `audio-bus-mix`

**State:** approximated

**What holds:** Each part plays at its buses' static gain, from the banks: every fader from its track to the master bus, through its event's master track, input bus and mixer groups (`audio-033`). The battle music's `bus:/Music/Arena` is at -5 dB, card sounds' `bus:/SFX/Card` at +1, the battle UI's bus at +8, so the music is about 6 dB lower against card sounds than with no buses: measured over the committed cue logs' samples, music against the non-UI sounds went from -0.48 to -6.46 dB in `roster-battle` and from +9.76 to +3.90 dB in `archer-duel`

**What is missing:** The fader's field is **Believed** volume in dB. **The bank's ducking is not run** (`audio-034`, [#187](https://github.com/timtruthful/crforge-render/issues/187)): a side-chain modulator lowers `bus:/Music/Arena` under every sound effect, two compressors on it are keyed by card sounds and by jingles, and a multiband EQ's bands follow card sounds, so in the game the music dips further while sounds play. The ducking needs FMOD's DSP or a reading of it: [#201](https://github.com/timtruthful/crforge-render/issues/201). **No snapshot plays, as in the client's battle** (`audio-038`): 16.402.20 plays `Trigger_Ducking` (`Ducking_Music`, -35 dB on `bus:/Music`) only from a screen's set-up, **Believed** a menu screen. It names `Trigger_Mute` nowhere, and it sets no global parameter, which the hero BGM snapshots need; what a 16.635 client does for those heroes is not readable from 16.402.20. **The VCAs are at unity, the client's default:** both options start on at 100, so `vca:/SFX` and `vca:/MUSIC` sit at 1.0 until a player changes them. Sums clamp, with no limiter. Not compared with the game

**Provenance:** `audio-003`, `audio-033`, `audio-034`, `audio-038`

### `audio-modulators`

**State:** tracked-gap

**What holds:** Nothing

**What is missing:** 1,173 `MODU` objects, **Believed** random pitch and volume, unit and shape unknown. Each play is at its base value. The master bank's 26 are side-chain modulators on buses and effects, the music's ducking among them (`audio-034`, [#201](https://github.com/timtruthful/crforge-render/issues/201))

**Provenance:** `audio-003`, `audio-034`

### `audio-effects-dsp`

**State:** tracked-gap

**What holds:** Nothing

**What is missing:** 99 `BEFF` and 18 `SCFF`. On a battle's way: compressors and a multiband EQ on `bus:/Music/Arena` keyed by side-chains from `bus:/SFX`, `bus:/SFX/Card` and `bus:/Music/Jingle`, and three-band EQs on `bus:/SFX/Card` and some tracks (`audio-034`, [#201](https://github.com/timtruthful/crforge-render/issues/201))

**Provenance:** `audio-001`, `audio-034`

### `audio-sample-draws`

**State:** tracked-gap

**What holds:** The playlist's weights, from a seeded draw

**What is missing:** The client's own draws: not derivable from a trace (W-18), so this stays permanently

**Provenance:** `audio-004`

### `audio-unwalked-events`

**State:** tracked-gap

**What holds:** 728 of the 772 reached events play samples in the 16.635.3 bake, since the hero and evolved forms are read (`audio-029`); before them a walk of the banks that decodes nothing counted 596 of 637 (`audio-022`). An event's sampled parts play beside a command instrument, which is left out (`audio-028`): `card_epic_vines_end`, `card_epic_giant_skeleton_bomb_deploy` (the bomb and bottle rows' `SpawnEffect`), and Goblin Hut's `deploy2` and `die2` sound now

**What is missing:** 41 in [`audio-bake-gaps.tsv`](audio-bake-gaps.tsv), from that walk, and 44 in the bake's own `audio-gaps.tsv` now, three hero death events among them (`card_hero_bowler_die` and `card_hero_electro_wizard_die` hold commands alone, so those deaths sound only `card_evolution_npc_die`): empty playlists (**Believed** silent on purpose, many of them a unit's `_die`), command instruments, and voice lines whose playlists hold another mode or a non-waveform entry. 74 of all 1,068 effect sounds do not walk. **A command instrument's command is not read**: each of the four names another event (`card_epic_vines_hit`, `card_epic_balloon_steps`, `card_rare_goblin_hut_sleep`) with command word 0, whose meaning (start or stop) is not established, so what it does is not played

**Provenance:** `audio-002`, `audio-028`

## Which moments sound

### `audio-deploy`

**State:** approximated

**What is matched:** `SpawnEffect`'s sounds on the entity's first tick, with `Time`, or, for a unit a card play holds to its mark, on the tick its drop starts, as the picture fires it (`deploy`). Rows whose files indent their keys, such as Berserker's, sound now (`audio-022`)

**What is not, and what is missing:** The client's graphics path tied to deploy progress is followed for card plays only; other makers' marks are not (`deploy`). A row test is not modelled. Children and clones fire it too. Evolved and hero forms sound by their own `EXT` rows (`audio-hero-forms`). An entity already there on the first tick told, as after a step back, sounds none

**Provenance:** `audio-005`

### `audio-hero-forms`

**State:** approximated

**What is matched:** A hero or evolved form, an `EXT` row in the package, sounds by its own name: its row is its parent's columns with its own over them, as the fork's decoded tables have it (all 6,804 values the bake reads agree). In `3d-sequences` and `3d-forms` the hero Berserker's, Bowler's and Valkyrie's deploys, their deaths and the hero Ice Wizard's, the Valkyrie's hits, and the Bowler's and Ice Wizard's shots' impacts now sound; the Valkyrie's `LandingEffect` is baked and no trace reaches it ([finding](../findings/audio-bake.md#hero-and-evolved-forms-issue-116))

**What is not, and what is missing:** Their moments take the 2D rows' rules; that a 3D form's graphics object plays them as a 2D one does is **Believed**. Some effects are art alone: `BerserkerHero`'s `DamageEffect` `duelist_atk_hit_01`, the bear form's claw, `IceWizardHero`'s empty `SpawnEffect`. The hero Ice Wizard's deploy sound is its card's area `IceWizardColdHero`, baked, and told by no committed trace (not checked why). `KingTower_SpookyChess` is not read: its parent is in no row file. A form's ASM `Audio` events are `3d-asm-events`

**Provenance:** `audio-029`

### `audio-3d-clip-moments`

**State:** tracked-gap

**What is matched:** Nothing

**What is not, and what is missing:** A row with a `PrefabAsset`, drawn in 3D, takes no 2D clip, so its `AttackStartEffect` and `MoveEffect` are silent: 38 moments over 23 rows, `BowlerHero`'s steps (`bowler_steps`), `GiantHero`'s and `KnightHero`'s wind-ups among them. Which clip, if any, times them in the client for a 3D form was not read

**Provenance:** `audio-029`

### `audio-attack-start`

**State:** approximated

**What is matched:** W-05's wind-up moment, once a cycle, on the battle's attack timer told on the frame (`attack-timer`), so on the tick the visual wind-up fires. On the committed duel side 0's Archers wind up on 321, 338 and 356, and arrows are told on 330 and 348

**What is not, and what is missing:** The first wind-up leads its arrow by 9 ticks and the next by 10: an Archer's first tick attacking is already 75 ms into the stretch. The sound moved a tick earlier when the timer became the battle's (`w22-attack-timer`); the cue logs were regenerated then. The re-fire latch is the update's last wind-up flag (graphics `+0xa15`): it fires on the flag's rising edge, so once a stretch (`attack-clips-009`). Attack sequences' periods are not used, but a first-step `VisualHitSpeed` is: the base Inferno Dragon (and the Mighty Miner) never wind up, as the client's linear clip raises no flag, and the evolved Inferno Dragon winds up in its first cycle only, over 1200 (#172). None sounds on the first tick told

**Provenance:** `audio-005`, `attack-clips-009`

### `audio-footsteps`

**State:** approximated

**What is matched:** The run clip's two labels, in the states that show the run: `MOVING`, and `INGAME_PATHFIND` for a row with `IngamePathfindVisible` (`state-clips`)

**What is not, and what is missing:** A dash or jump drawn on `run1` by the roster's fallback is silent. No step sounds while the battle tells a dash wind-up timer above 0 in `MOVING` (fork PR #23), where the client shows the run variant or idle (`dash-leap-003`). While a charge shows `charge1` (`state-clips`) the steps still follow the run clip's labels: whether the charge clip has step labels was not read. The clip runs at its own rate from the state's start. The client's movement accumulator and per-entity offset are unread, so steps may be out of phase and pairs in step. The two `LoopMoveEffect` rows, `DartBarrell` and `SkeletonBalloon`, play no steps: when a looping move effect stops was not read. Until `audio-022` the flag was never read, so they stepped on their run clip

**Provenance:** `audio-005`, `audio-022`, `state-table-002`

### `audio-looping-effects`

**State:** approximated

**What is matched:** W-16's effect clock: a `Loop` effect without `ForcedLength` starts each sound once, so the 53 sounds of the 50 moments left silent before, such as `goblins_steps`, play as one-offs. A `Loop` effect with `ForcedLength` sounds again each length while its owner keeps it: Earthquake's, every 3,800 ms

**What is not, and what is missing:** The clock is 16.402.20's. An effect's stop releases its sounds (a key-off, for an event with a sustain point) only where it sets `KillLoopingSoundsOnEnd` (`audio-040`, Known, code 16.402.20); no effect that sets it is followed, and no reached sound's event loops by the bake's read. A repeat on a one-off moment, or inside another repeat, would be a gap: none is reached

**Provenance:** `audio-021`

### `audio-shot`

**State:** approximated

**What is matched:** `ProjectileEffect`'s sounds as a projectile first appears, a tower's shot among them. The client fires it as the projectile is made (16.402.20)

**What is not, and what is missing:** **The source row is inferred:** the API does not tell whose projectile it is, so it is the nearest entity of its side whose row's `Projectile` is this one, attackers first. Only the row picks the sound. A second weapon's projectile and `ProjectileEffectSpecial` are not fired. A projectile in flight on the first tick told sounds no shot

**Provenance:** `audio-012`

### `audio-impact`

**State:** approximated

**What is matched:** As a projectile leaves: its `HitEffect`'s sounds, or a flying body's `DeathEffect` (`ProjectileRange` set). Spells that fly, such as `Arrows`, `Fireball` and `Log`, sound here

**What is not, and what is missing:** A removal with no impact sounds like an impact. The flag is read as `ProjectileRange` alone. A flying body's hit on each victim as it rolls is not fired: the API tells it as no strike

**Provenance:** `audio-013`

### `audio-damage`

**State:** approximated

**What is matched:** **Against the sim:** the attacker's `DamageEffect` on each hit the API tells, `DamageEffectSpecial` for a special hit where the row has one. Melee hits and a King tower's sound here. One per victim

**What is not, and what is missing:** The moment is the sim's; the rule is the client's damage packet on 16.402.20

**Provenance:** `audio-014`

### `audio-death`

**State:** approximated

**What is matched:** **Against the sim:** the row's `DeathEffect` on each death the API tells. A tower's fall sounds here. A buff's `DeathEffectOverride` replaces it, even when silent: `GoblinCurse`'s transformation. A kamikaze's end, cause `KAMIKAZE` on a `Kamikaze` row, sounds its `KamikazeEffect` and no death effect, by the 16.402.20 fire routine and death effect getter: a Skeleton Balloon's `card_common_skeleton_balloon_die`, and nothing for the other kamikaze rows

**What is not, and what is missing:** The client fires `KamikazeEffect` as the kamikaze attack fires; the sound takes the death told. The Vines snares' `EXT` rows over a buff are read (`audio-028`), so `Vines_Trap_Snare_XLarge`'s and `XXLarge`'s override, `card_epic_vines_end`, now replaces the death of a carrier that dies holding one. Several rows' death events are empty playlists

**Provenance:** `audio-015`, `audio-020`, `audio-024`

### `audio-limit`

**State:** approximated

**What is matched:** `DestroyAtLimitEffect` as a `DestroyAtLimit` row leaves with no death told: the 16.402.20 spawn routine spawns it as the row's `SpawnLimit` is used up. Phoenix Egg is the one row

**What is not, and what is missing:** That such a leave is the limit is taken from the API's contract, which tells it as no death; a morph or plain removal of the row would sound it too. One tick later than the client's at most. Whether the removal also plays the death effect was not read

**Provenance:** `audio-025`

### `audio-spell-cast`

**State:** approximated

**What is matched:** Each card play the API tells sounds, on its tick, its spell row's `CastSound` and then its `Effect`'s sounds, with no owner, as 16.402.20's play routine and the battle graphics' play handler do: the row is the hand card's in the form played (its evolved or hero row from `EvolvedSpells`, else its own), so a troop play sounds `CharacterDeploy` and a spell or building its cast. A spell's area effect sounds as `audio-area` says, and spells that fly sound on impact (`audio-impact`). **A Mirror's play** (`audio-036`) sounds the play of the card it repeats, then the Mirror's own `Effect` (`card_epic_mirror_deploy`), and never the Mirror's `CastSound`, as 16.402.20's play caller does

**What is not, and what is missing:** The card a Mirror repeats is **Believed** its side's last card played that was not a Mirror, as the effects plugin takes it: the logic's store of it was not read. No committed trace plays a Mirror. Believed, not read: that a hand play leaves the card's second word unset, and that a hero row's form is `CardForm = HeroForm` and an evolution row's none. The handler first stops a sound it holds, not identified. The sound comes on the play's tick, which the API tells after the play runs at the head of its tick

**Provenance:** `audio-011`, `audio-023`, `audio-027`, `audio-030`, `audio-036`

### `audio-area`

**State:** approximated

**What is matched:** An area effect's `ScaledEffect`, `LoopingEffect` and `OneShotEffect` sound from its first tick, each at its `Time`, while it stays: Poison, Zap, Rage, Heal, Tornado, Earthquake's pulses and more, 45 rows

**What is not, and what is missing:** The start is derived from the area appearing, as the effects plugin's; the 16.402.20 loader's stores were found and their readers not. That leaving stops what is still to come is **Believed**. Those already there on the first tick told sound nothing

**Provenance:** `audio-017`

### `audio-area-hit`

**State:** approximated

**What is matched:** **`HitEffect` sounds on each hit pass the API tells** (fork API 1.5, `TickFrame.areaHitPasses`, `audio-039`): 16.402.20's area update plays it on the area's own graphics once per pass, hit or not (`audio-037`). The audio bake writes each area row's `HitEffect` as an `AEO.HitEffect` moment; the cue takes the area's side as told, or as last told when its life ended with its pass. 6 rows in 16.635.3 set one with a sound; the bake reaches 5 (`IceSpiritsAOE_EV1`, the three `SkeletonBalloonEvoDummyAeO` rows, `Wizard_EV1_ShieldLostExplosion`), not `LoveBuffAOE`

**What is not, and what is missing:** The pass's tick is the fork's port of the client's test (`AreaEffectEntity.filterHitDue`); the cue's place among the tick's other cues is the renderer's (after the entities' own, before the projectiles' impacts). **`SpawnEffect`'s reader was not found** ([#202](https://github.com/timtruthful/crforge-render/issues/202)): the area loader does not store it, and no code builds the column name's address. That proves nothing, as the names of columns the client does play, such as `MoveEffect`, have no reference either (`effects-buff-moments`, fourth pass); 8 rows, the Graveyards' `Graveyard_appear` and `DarkWitch_crazy_1_GlobalBats`'s `bat_deploy`. The card Graveyard's skeletons (`Graveyard_rework_Skeleton`) name `Graveyard_appear` as their own `SpawnEffect`, which sounds as each appears (`audio-spawn`); the `Graveyard` area row is the hero Graveyard's

**Provenance:** `audio-023`, `audio-027`, `audio-035`, `audio-037`, `audio-039`

### `audio-continuous`

**State:** approximated

**What is matched:** A troop's or building's `ContinuousEffect` on its first tick out of deploying, while it stays: 9 rows, the rocket silos and Goblin Party Hut among them

**What is not, and what is missing:** Its start and lifetime are **Believed** (W-05); the spawn is the 16.402.20 graphics routine's. Those already out of deploying on the first tick told sound nothing

**Provenance:** `audio-018`

### `audio-buffs`

**State:** approximated

**What is matched:** A buff's `Effect` once as it shows, and its `PreContinuousEffect`, `ContinuousEffect` and `TopEffect` while it stays, from the statuses the API tells: 10 buffs, Golden Knight's dash and Archer Queen's cloak among them. `EXT` rows over a buff row are read as buffs of their own name (`audio-028`); none adds a sound to these columns

**What is not, and what is missing:** Start is the 16.402.20 buff object's; that they stop with the buff is **Believed**. A `ContinuousEffect` that follows a `PreContinuousEffect` would be a gap, since it starts as the first's art ends; none with a sound is reached. Two buffs of one name are one

**Provenance:** `audio-019`

### `audio-buff-moments`

**State:** approximated

**What is matched:** A buff's `HitEffect` on each hit of its damage over time and its `RemoveEffect` as an instance goes, on the moments the effects plugin draws them (`buff-hit-effect`, `buff-remove-effect` in [`effects.md`](effects.md)), read in the 16.402.20 logic buff: a hit each `HitFrequency` over 50 visits of an instance, derived from its whole time less its time left; a removal as an instance told last tick is not told now, once per instance, none as the carrier's death is told. The Vines snares' sizes, read from their `EXT` rows over `Vines_Trap_Snare_Base`, sound `card_epic_vines_end` as they go

**What is not, and what is missing:** Both moments are derived, as the effects plugin's, and **Believed** to be the sim's. No reached `HitEffect` has a sound: `vine_spell_hit_01` is art alone, so the hit rule sounds nothing on 16.635.3. `card_epic_vines_end` places a command instrument beside its waveform, and the command is left out (`audio-unwalked-events`). Not read: the crazy mode's snares (`Vines_Trap_Snare_<size>_1` to `_3`, applied by `Vines_AeO_crazy_*`) and `Hunter_crazy_2_Invisibility` are in the decoded tables but in no row file the bakes read, so they sound nothing, as the effects plugin draws nothing for them; `Hunter_crazy_2_Invisibility`'s `RemoveEffect`, `Goblin_Bush_Die_Spell`, has no sound anyway. A carrier gone with no death told sounds no removal, as the effects plugin draws none

**Provenance:** `audio-028`

### `audio-buff-other`

**State:** approximated

**What is matched:** Nothing, for a buff's `MarkEffect`, which 16.402.20 is **Believed** never to play (`effects-buff-moments`, fourth pass): a scan of the whole code segment finds no call to its getter but the preload's, and no read of the row's `+0x98` is found in the logic or the battle graphics, including the code outside any function (`audio-037` searched the functions). A buff's `HitEffect` and `RemoveEffect` are `audio-buff-moments`, from [#78](https://github.com/timtruthful/crforge-render/issues/78)

**What is not, and what is missing:** 15 buffs' `MarkEffect` have a sound, all `Healing`'s, the Heal spell's, which would sound on Rage, the slows and the Tornados. Not ruled out: a read through a computed offset, or outside the logic and battle graphics

**Provenance:** `audio-019`, `audio-028`, `audio-037`

### `audio-landing`

**State:** approximated

**What is matched:** A jump's `LandingEffect` on the first tick a unit is told out of `JUMPING`: the 16.402.20 state setter plays it as the unit leaves state 5. The river jumpers' landings, Hog Rider, Royal Hog, Prince, Dark Prince and Ram among them

**What is not, and what is missing:** The tick is the first one told after the jump, not the setter's call. A dash's landing is `audio-dash-charge`

**Provenance:** `audio-026`

### `audio-dash-charge`

**State:** approximated

**What is matched:** The moments the API tells since fork PR #14, asked in issue #79 (`audio-032`): a dash wind-up's start sounds `DashStartEffect` (`MegaKnight`, `MegaKnight_EV1`, `Assassin`, `BossBandit`), a dash's landing its `LandingEffect`, both on the fork's tick; a dash its `DashEffect` as the unit is first told `DASHING` (`MegaKnight`'s `card_legendary_mega_knight_dashing`, `Assassin`, `BossBandit`, `ChampionGuard`), held by the unit, as the 16.402.20 graphics update spawns it in logic state 3 (`dash-leap-002`, #170); a charge sounds `ChargeEffect` as a `MOVING` unit's told charge progress reaches 10000 or more after a tick it did not (`Prince`, `DarkPrince`, `BattleRam`, `Ram`, the evolved Battle Ram and Royal Recruits), only for a row with a `charge1` clip, the client's condition for slot 3

**What is not, and what is missing:** The ticks are the fork's, not the client's; whether a dash cut short lands is the fork's call. `BossBandit`'s `dash_vo` is a playlist of mode 1 and silent (a gap line). A 3D form's `ChargeEffect` is a gap (none sets one). Slot 16, which the client takes before the charge, is not followed (#134). The footsteps go on under the charge clip (`audio-footsteps`). Whether the effect's stop as the unit leaves `DASHING` cuts its sound was not read; it plays out

**Provenance:** `audio-027`, `audio-031`, `audio-032`, `dash-leap-002`

### `audio-other-columns`

**State:** tracked-gap

**What is matched:** Nothing more than `audio-landing` and `audio-dash-charge`

**What is not, and what is missing:** Not established: abilities, `ActionPlayEffect` (the 3D actions' graphics components read their rows' effects, not followed), 3D ASM audio. `TakeDamageEffect` has a reader and no row sets it

**Provenance:** `audio-005`, `audio-027`, `audio-037`

### `audio-beams`

**State:** approximated

**What is matched:** **Rule from client 16.402.20 code; moments as the effects plugin's.** The inferno beams' stage effects, `TargettedDamageEffect1` to `3` (Inferno Tower, Inferno Dragon and its evolution, Mighty Miner), sound as each stage starts, held by the attacker: from the first strike on a victim while the attack holds, its stage by the battle's attack timer (`beam-stages`). Each is a `Loop` effect without `ForcedLength`, so each sound starts once (`audio-021`); none sets `KillLoopingSoundsOnEnd`, so 16.402.20's effect run stop releases nothing as the next stage starts, and the sound plays on

**What is not, and what is missing:** Each event plays its timeline once: the bake finds no loop region on any of them, and an instrument's own loop mode or a sustain point is not parsed, so a hum the game holds may be cut short. The run's destructor releases its sounds whatever the flag; when a stopped run is deleted was not read. Issue [#225](https://github.com/timtruthful/crforge-render/issues/225). Not compared with the game

**Provenance:** `audio-040`

### `audio-star`

**State:** approximated

**What is matched:** The star's sound by side, when `crowns` rises

**What is not, and what is missing:** **Believed** bound to the tower (W-05 G3). The client plays it on the flight's first update, and that clip is not drawn

**Provenance:** `audio-008`

### `audio-timer-warnings`

**State:** approximated

**What is matched:** 60, 30, 10 to 1 on a crossing of seconds left

**What is not, and what is missing:** Two battle-state flags suppress them in the client and are unread. The 2x and 3x elixir jingles are unknown (W-06)

**Provenance:** `audio-008`

### `audio-end-horn`

**State:** approximated

**What is matched:** `Gameend Horn` once when `ended` turns on

**What is not, and what is missing:** Condition **Believed** (W-05 G7). The result screen's music and crowns are absent, since the renderer has no result screen. A battle first told once it has ended stops the music with no horn

**Provenance:** `audio-008`

### `audio-extra-time`

**State:** approximated

**What is matched:** `sound_extra_time_jingle` and `Sudden_death` when `overtime` turns on

**What is not, and what is missing:** **Believed** (W-05 G7). On the first tick told in overtime, as after a step back, `Sudden_death` starts with no jingle

**Provenance:** `audio-008`, `audio-009`

### `audio-match-music`

**State:** approximated

**What is matched:** `BattleMusic`, `60sec_loop`, `30sec_loop` by seconds left

**What is not, and what is missing:** That a new one cuts the old is **Believed**: FMOD's transitions are not run. The trace names no arena, so `MusicOverride` and arena `ExtraTimeMusic` are not used. **On data 17.456.261206 `BattleMusic` is a playlist** (`move-battle-music`): `music_arena_general_battle`, one placed instrument holding a list of mode 1 over three tracks of 120 s and equal weight, of which a battle plays one, drawn as for any playlist. That mode 1 is a weighted random choice is **Believed**: an inference from its lists' weights, not read from the bank, which names the mode by number only. The client may instead play them in order, which would make its first track, subsound 1, the one every battle plays. On 16.635.3 it was the single track `music_arena_202610`

**Provenance:** `audio-009`

### `audio-replay-music`

**State:** tracked-gap

**What is matched:** The brief's "match music": a live match's

**What is not, and what is missing:** `REPLAY_MUSIC_ENABLED` is FALSE, so the real client is **Believed** to play no music in a replay. The renderer presents traces as live matches on purpose

**Provenance:** `audio-009`

### `audio-listener-side`

**State:** approximated

**What is matched:** `EnemyVersion` and player/enemy stars from a fixed listener, side 0

**What is not, and what is missing:** Which side a replay's viewer takes was not read. A view flip does not swap sounds, so that the log depends on the trace alone

**Provenance:** `audio-007`

### `audio-prestige`

**State:** tracked-gap

**What is matched:** Nothing

**What is not, and what is missing:** `PrestigeVersion` needs cosmetics, which the API does not tell

**Provenance:** `audio-007`

### `audio-deploy-timer`

**State:** approximated

**What is matched:** The deploy timer's tick on the play's tick and on each tick a quarter of the deploy time or more after the last one, and its ding on the first tick at the deploy time, the player's or the enemy's by the listener side. For every play that makes a timer, a card of several units too, and since #207 for every unit the battle makes that the batch maker gives a timer (the bombs and bottles, by the unit's side), from the tick it is first told ([`../findings/deploy.md`](../findings/deploy.md#the-deploy-timer))

**What is not, and what is missing:** The client counts on its frames, restated on the 50 ms tick. Which registry slot holds which of the four paths is **Believed** by role. A play takes the row it put down, as the timer: a hero play its hero row, a Mirror's the repeated card, Believed (`deploy-timer`). A made unit's timer sounds as a play's (its maker passes the constructor's sound flag set), Believed for its side as the picture's (`deploy-made-timer`)

**Provenance:** `deploy-timer-sounds`, `deploy-made-timer`

### `audio-hand`

**State:** approximated

**What is matched:** A newly selected hand card's rarity row's `SpellSelectedSound` where it names one, then `ui_battle_general_select_spell`, as the host's selection turns to it, live only (no trace selects); `ui_battle_general_card_fly_in` on the tick a card comes into a hand slot, either side's, in the cue logs ([`../findings/hud.md`](../findings/hud.md#playing-from-the-drawn-hand))

**What is not, and what is missing:** The client plays them on its frames, restated on the refresh and the 50 ms tick. The select follows the host's selection, not the card item's flag (`hand-input`). The hand's start, whose delays carry the arrival's sound flag, is not drawn or sounded (`hud-hand`)

**Provenance:** `hud-033`

### `audio-ui-sounds`, `audio-emotes`

**State:** tracked-gap

**What is matched:** Nothing

**What is not, and what is missing:** Other card and spell button sounds: `ui_battle_general_spell_available` and a rarity's `SpellAvailableSound` (read in part, `hud-033`: the card item plays them under conditions not followed, Believed as a card becomes playable), `ui_battle_general_drag spell` (the root's `+0xa40`, not followed), and emotes, are not read or not told

**Provenance:** `hud-033`
