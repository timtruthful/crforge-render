# Provenance: battle sound

Decisions behind the `audio` package and `tools/audio`, from [`../findings/audio-bake.md`](../findings/audio-bake.md).

**Data version for every entry.** Client 16.635.7; `assets/fingerprint.json` version 16.635.1, sha `e48cc6ab70426e9836e01bb0e0fee0c3f039e7f8`. Paths are inside `split_3.apk` of `Clash Royale_160635007.xapk`, under `assets/`. Each file's sha is in [`tools/audio/audio.lock.json`](../../tools/audio/audio.lock.json), which is the migration diff for this area.

**Code version.** Entries citing `libg` were read on client **16.402.20**, not 16.635.x, through W-05's and W-16's reads and this build's own. Each is a guide for 16.635, not proof, and `audio-version-gap` in the parity list tracks that.

**Method.** `tools/audio/bake_audio.py` under `python3 -I`, unless stated. Rules are in `audio/src/main/java/crforgerender/audio/CueRules.java`, and tests in `CueRulesTest`.

### audio-001: Samples come from the banks through an offline decoder, on W-18's fallback route
- decision: decode with vgmstream r2168, run as a process at bake time, pinned by hash; no FMOD Engine yet.
- source:
    - asset: `soundbanks/*.bank`, FSB5 mode 15
    - finding: `audio-fmod.md`, "If the runtime fails", and audio-fmod-001 for the condition
    - web: https://github.com/vgmstream/vgmstream `COPYING`, `doc/BUILD.md`, release `r2168`
- version: 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: bake; re-baked and matched the lock's output hash.
- confidence: Known that this works. Known that it is not the Engine's mix.
- notes: 615 samples, 107 MB. Replaced when the captain downloads the Engine and the W-18 experiment passes.

### audio-002: Events are walked through the banks' own graph
- decision: event to timeline to instrument to waveform to subsound, by GUID.
- source:
    - asset: `soundbanks/clashroyale.strings.bank`, `STDT`
    - asset: `soundbanks/*.bank`: `EVNT`, `TLNB`, `MUIT`, `PLST`, `WAIT`, `WAV `
- version: 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: bake; `test_bake_audio.py` on built bytes.
- confidence: Known for the links; Believed for each field's meaning.
- notes: supersedes the open name-by-name item in audio-fmod-004 and data-triggers-003: all 1,068 exist.

### audio-003: Instrument volume and pitch are applied; modulators are not
- decision: gain from `INST`'s first float in dB, summed from playlist and entry. Pitch from its second, in semitones.
- source:
    - asset: `INST` in `soundbanks/*.bank`, range -80 to +5 and -5 to +7.5
    - asset: `MODB` in the same, unused
- version: 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: range check over all 1,408 multi-instruments.
- confidence: Believed.
- notes: W-18 reads `MODB` as random pitch and volume, but its unit and shape are not established, so `audio-modulators` tracks it.

### audio-004: Sample choice is a draw over tick, entity, event and part
- decision: weighted choice from a hash of those values and one fixed seed.
- source:
    - asset: `PLST` weights
    - finding: `audio-fmod.md` "Seed", the fidelity limit
- version: 16.635.3
- method: `CueRulesTest`.
- confidence: Known that it is deterministic. Believed that `PLST` mode 2 is weighted random.
- notes: order-free, so it survives a step back.

### audio-005: Unit moments and the attack wind-up
- decision: `SpawnEffect` on first tick; `AttackStartEffect` at `t >= P - u`, once a cycle; `MoveEffect` on the run clip's two labels.
- source:
    - libg: as event-emission-002, -006 and -017. Answered: W-06 question 4 for these columns
    - table: `csv_logic/characters/*.toml`: `SpawnEffect`, `AttackStartEffect`, `MoveEffect`, `HitSpeed`, `LoadTime`, `LoopMoveEffect`
    - asset: `sc/chr_*.sc`, `*_attack1_5` and `*_run1_5`: frame count, rate, `action_frame`, `action_frame1`, `action_frame2`
- version: rule **16.402.20**; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: bake; `CueRulesTest` holds W-05's values for Archer, Pekka and Musketeer.
- confidence: Known for the rule on 16.402.20; Believed for 16.635 and for once a cycle.
- notes: the wind-up reads the battle's attack timer and hit speed the frame tells (`attack-timer`, `w22-attack-timer`), followed on every tick whatever the state, so a retarget it keeps the timer through sounds no new wind-up and a speed buff moves it. A frame built without attack timing derives the timer as the visual rule does. The first tick told, at a battle's start or after a step back, is what is already there: it sounds no deploy and no wind-up.

### audio-006: An effect's components start at `Time`
- decision: a sound in a component at `Time` ms fires on the first tick at or past it, nested times adding, negatives at once.
- source:
    - libg: as W-16's effect clock (`effects-composition.md`, "Effect playback")
    - table: `legacy_vfx/effects.json`: `RenderableComponents[].Time`, `Sound`, `Effect`
- version: rule **16.402.20**; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: bake; `test_bake_audio.py`.
- confidence: Known on 16.402.20.

### audio-007: `EnemyVersion` for the side that is not the listener
- decision: side 1 takes an effect's `EnemyVersion`, and side 0 is the listener.
- source:
    - table: `legacy_vfx/effects.json`: `EnemyVersion`
    - finding: W-06's belief that it applies to the enemy side
- version: 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: bake.
- confidence: Believed.
- notes: the trace names no viewer, and the cue log must not depend on the view. So a flip of the view does not swap sounds.

### audio-008: Crown, warning, horn and overtime sounds
- decision: as the finding's table.
- source:
    - libg: as event-emission-009 and -014
    - table: `csv_client/client_globals.csv`: `SOUNDS_PVP`, `SOUND_START_TIMES`
    - table: `csv_client/sounds.csv`: `sound_get_star_player`, `sound_get_star_enemy`, `sound_extra_time_jingle`, `Gameend Horn`
    - crforge: `presentation-api`, `SideFrame.crowns`, `TickFrame.sectionLeftMs`, `overtime`, `ended`
- version: call sites **16.402.20**; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: `CueRulesTest`.
- confidence: Known for the calls and the crossing; Believed for binding to crowns, overtime and the end.
- notes: W-05 G3 and G7. The battle-state flags that suppress warnings are not read. The first tick told, at a battle's start or after a step back, is what is already there: it sounds no star, warning, jingle or horn.

### audio-009: Match music
- decision: `BattleMusic`, `60sec_loop`, `30sec_loop` by seconds left in section 0, one channel. `Sudden_death` in overtime. Stopped at the end.
- source:
    - table: `csv_client/client_globals.csv`: `MUSICS_PVP`, `MUSIC_START_TIMES`, `REPLAY_MUSIC_ENABLED`
    - table: `csv_client/music.csv`
    - table: `csv_logic/locations.csv`: `ExtraTimeMusic`, as W-06 counted it (`Sudden_death` on 179 of 209)
    - asset: `soundbanks/music_arena_202610.bank`: 5,787,001 frames, 120.56 s
- version: 16.635.3; data 17.456.261206: moved, see `move-battle-music`
- method: bake.
- confidence: Known for the pairs; Believed for replacing and for stopping.
- notes: `REPLAY_MUSIC_ENABLED` is FALSE, so a real replay is **Believed** silent. The brief asks for match music, so the renderer plays a live match's: `audio-replay-music` tracks it. The first tick told starts the music for the state it shows, `Sudden_death` in overtime, and stops it once ended, so a step back finds the music it left.

### audio-010: The cue log is the gate
- decision: each trace's cues are committed as a log, and a sweep's as one hash, and `:harness:audioReplay` fails on a difference, with no window and no device.
- source:
    - finding: `audio-fmod.md`, W-20 note: "hash the audio command stream everywhere"
    - crforge: `desktop/.../presentation/TickFrames.java`, reached through `HostTicks`
- version: not game-dependent.
- method: two fresh JVMs; a re-bake from a cleared output; a byte comparison of the mixes.
- confidence: Known on this machine.
- notes: the same run proves the battle unchanged on every tick. The mix's hash is reported and not held.

### audio-011: Spell cast and area sounds are not fired
- decision: spell `CastSound` and a spell area effect's `OneShotEffect` and `HitEffect` play nothing. This build's own read, below, also failed on G6's columns; that part is superseded by audio-012 to audio-015.
- source:
    - libg: the projectile row's loader and the spell row's loader, for the stored fields; readers not found. Answered: only where they load
    - finding: `event-emission.md` G6, `effects-composition.md` G2
- version: **16.402.20**.
- method: read-only `clash-royale-rl/tools/ghidra/q.sh` over the saved project: `FIND`, `DECOMPILE`, `IMM`. Project closed after, and its working copy removed.
- confidence: Known that they are open.
- notes: `audio-spell-cast`.

### audio-012: `ProjectileEffect` as a projectile first appears
- decision: a projectile's first tick, after the battle's first, sounds `ProjectileEffect` of the nearest entity of its side whose row fires that projectile, attackers first.
- source:
    - libg: the effects read ([docs/findings/effects.md](../findings/effects.md) and [docs/provenance/effects.md](effects.md)), `effects-projectile-launch`: fired in the attack's fire routine as the projectile is made. Answered: W-05 G6 for this column
    - table: `csv_logic/` `CHARACTER` and `BUILDING` rows: `Projectile`, `ProjectileEffect`
    - crforge: fork `e7eecc41`, `EntityFrame.kind` `PROJECTILE`
- version: rule **16.402.20**; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: bake; `CueRulesTest`; on `archer-duel` arrows sound at 330 and 348, as `alignment.txt` has them.
- confidence: Known (code, 16.402.20) for the moment; the source row is derived.
- notes: `audio-shot`. The same inference as the effects read's, so the two agree.

### audio-013: A projectile's impact as it leaves
- decision: a projectile that leaves sounds its row's `DeathEffect` when it sets `ProjectileRange` and has one, else its `HitEffect`.
- source:
    - libg: the effects read ([docs/findings/effects.md](../findings/effects.md) and [docs/provenance/effects.md](effects.md)), `effects-projectile-end`: both fired in the impact routine, `DeathEffect` instead of `HitEffect` on rows with `ProjectileRange`
    - table: `csv_logic/` `PROJECTILE` rows: `HitEffect`, `DeathEffect`, `ProjectileRange`
- version: rule **16.402.20**; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: bake, `test_bake_audio.py`; `CueRulesTest`.
- confidence: Known (code, 16.402.20) for the routine; the flag's exact condition and leaving as the impact are Believed.
- notes: `audio-impact`.

### audio-014: `DamageEffect` on each strike told
- decision: each `StrikeFrame` sounds its attacker's `DamageEffectSpecial` for a special hit where the row has one, else `DamageEffect`; the draw takes the victim.
- source:
    - libg: the effects read ([docs/findings/effects.md](../findings/effects.md) and [docs/provenance/effects.md](effects.md)), `effects-damage`: put in the damage packet by the fire routine and read as the packet is applied
    - crforge: fork `e7eecc41`, presentation-api `StrikeFrame`, `TickFrame.strikes`; desktop `TickEventLog`, reached through `HostTicks`
    - table: `DamageEffect`, `DamageEffectSpecial`
- version: rule **16.402.20**; moment from the sim.
- method: `CueRulesTest`; `roster-battle`'s Pekka hits.
- confidence: Known (sim) for the moment; Known (code, 16.402.20) for the path.
- notes: `audio-damage`.

### audio-015: `DeathEffect` on each death told
- decision: each `DeathFrame` sounds its row's `DeathEffect`, whatever its cause.
- source:
    - libg: the effects read ([docs/findings/effects.md](../findings/effects.md) and [docs/provenance/effects.md](effects.md)), `effects-death`: the object's death routine
    - crforge: fork `e7eecc41`, presentation-api `DeathFrame`, `DeathCause`, `TickFrame.deaths`
    - table: `DeathEffect` on `CHARACTER` and `BUILDING` rows, towers among them
- version: rule **16.402.20**; moment from the sim.
- method: `CueRulesTest`; `archer-duel`'s four Archer deaths.
- confidence: Known (sim) for the moment; the guard above the client's call was not recovered.
- notes: `audio-death`. The override chain is audio-020, a kamikaze's end audio-024.

### audio-016: The live sound names its device, or says it is off
- decision: on the first tick or refresh, `BattleAudio` asks which OpenAL device the host's audio opened and logs one line: the device, or that sound is off and why. When it is off the battle plays on silent and the device is never touched. `:harness:audioDeviceCheck` prints the same line and fails when sound is off. Off means libGDX's audio is not OpenAL, OpenAL has no current context (libGDX found no device), the device is OpenAL Soft's `No Output` or `Wave File Writer`, or ALC says it is disconnected.
- source:
    - library: libGDX 1.14.2 `OpenALLwjgl3Audio`, which sets `noDevice` and makes no context when `alcOpenDevice` returns null, and logs nothing; LWJGL 3.3.3 `ALC10` (`alcGetCurrentContext`, `alcGetContextsDevice`, `ALC_DEVICE_SPECIFIER`), `EXTDisconnect.ALC_CONNECTED`
    - library: OpenAL Soft 1.23.1, bundled by LWJGL. Its API does not name its backend; its log does, with `ALSOFT_LOGFILE` and `ALSOFT_LOGLEVEL=3`: `Failed to load <library>`, `Failed to initialize backend`, `Added "<backend>" for playback`, `Failed to open playback device`
- version: not game-dependent.
- method: `AudioOutputTest` and `AlsoftLogTest`, with no device; `:harness:audioDeviceCheck` on a WSL with no `libpulse.so.0`, `libasound.so.2` or `/dev/dsp`, on an Xvfb display: it failed with "OpenAL opened no output device", backend `oss`, which could not open `/dev/dsp`.
- confidence: Known on this machine for the no-device path. A device that plays has not been opened, here or on Windows.
- notes: `audio-live-output`. Earlier, the check printed only libGDX's audio class, so it passed on this machine while nothing played.

### audio-017: An area effect's sounds, from its first tick while it stays
- decision: an area effect's `ScaledEffect`, `LoopingEffect` and `OneShotEffect` sound from its first tick after the battle's first, each component at its `Time`, and a component still to come plays only on a tick the area is told. A `Loop` effect with `ForcedLength` sounds again every `ForcedLength` while the area stays.
- source:
    - finding: [`effects.md`](../findings/effects.md), "Moments": the same three columns run from an area's first tick until it leaves, Derived, with `Looping` Believed; the effects plugin plays them so (`area-particles`)
    - libg: W-16's effect clock (`effects-composition.md`, "Effect playback"), as audio-006 and audio-021
    - table: `csv_logic/` `AEO` rows: `ScaledEffect`, `LoopingEffect`, `OneShotEffect`
    - crforge: fork `e7eecc41`, `EntityFrame.kind` `AREA_EFFECT`, named by its `AEO` row
- version: rule **16.402.20** for the clock; moment derived from the sim; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: bake, `test_bake_audio.py`; `HeldSoundsTest`.
- confidence: Derived for the start; Believed that the area's leaving stops what is still to come, as the effects plugin does. This build's read found the 16.402.20 area loader [`FUN_00ec2e74`] storing `LoopingEffect` at `+0xc0`, `ScaledEffect` at `+0xc8` and `OneShotEffect` at `+0xd0`; their readers were not found, since a scan for such small offsets gives over a thousand sites (as audio-011).
- notes: `audio-area`. 92 moment lines over 45 rows. Earthquake's `Spell_earthquake_loop` is the one repeat, every 3,800 ms. Moments are baked as `AEO.<column>` so that a unit row of the same name, such as `HealSpirit`, cannot share them. `HitEffect` and `SpawnEffect` on area rows are not fired (`audio-area-hit`).

### audio-018: A unit's `ContinuousEffect`
- decision: a troop's or building's `ContinuousEffect` sounds on its first tick out of deploying, after the battle's first, and a component still to come plays only on a tick the unit is told.
- source:
    - libg: the effects read, `effects-continuous` in [`effects.md`](effects.md): the 16.402.20 character graphics routine spawns it at the unit with the unit as owner
    - table: `csv_logic/` `CHARACTER` and `BUILDING` rows: `ContinuousEffect`
- version: rule **16.402.20**; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: bake; `HeldSoundsTest`.
- confidence: Known (code, 16.402.20) for the spawn; Believed (W-05) for its start out of deploying and for its lifetime.
- notes: `audio-continuous`. 18 moment lines over 9 rows, among them the rocket silos', Goblin Party Hut's (at 500 ms) and Skeleton King's `ram_steps`. Each plays once: none of their effects restarts (audio-021).

### audio-019: A buff's sounds
- decision: as a buff first shows on an entity, after the battle's first tick, its `Effect` sounds once, and its `PreContinuousEffect`, `ContinuousEffect` and `TopEffect` sound held by it: a component still to come plays only on a tick the entity is told holding that buff. `LoopContinuousEffect` loops the `ContinuousEffect`. A buff with a `PreContinuousEffect` whose `ContinuousEffect` has a sound is a gap, since that one starts when the first's art ends.
- source:
    - libg: the effects read, `effects-buffs` in [`effects.md`](effects.md): the 16.402.20 buff graphics object's constructor and update
    - table: `csv_logic/` `BUFF` rows: `Effect`, `PreContinuousEffect`, `ContinuousEffect`, `LoopContinuousEffect`, `TopEffect`
    - crforge: fork `e7eecc41`, `EntityFrame.statuses`, `StatusFrame.name`
- version: rule **16.402.20**; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: bake; `HeldSoundsTest`.
- confidence: Known (code, 16.402.20) for start; Believed that they stop with the buff, as `effects-buffs`.
- notes: `audio-buffs`. 22 moment lines over 10 buffs. No reached buff has a `PreContinuousEffect` with a sound, or one followed by a `ContinuousEffect` with a sound. Two buffs of one name on one entity are one, as the effects plugin has it. `MarkEffect` is not fired (`audio-buff-other`); `HitEffect` and `RemoveEffect` are audio-028.

### audio-020: A buff's `DeathEffectOverride`
- decision: a death the API tells sounds the first buff last told on the dying entity that has a `DeathEffectOverride`, in place of the row's `DeathEffect`, even when the override is silent.
- source:
    - libg: the effects read, `effects-death` in [`effects.md`](effects.md): the 16.402.20 accessor takes the object's value, then a buff's, then the row's
    - table: `BUFF.GoblinCurse.DeathEffectOverride = effect_goblin_curse_transform`, the one `BUFF` row that sets it; its sound is `card_epic_goblin_curse_spell_transformation`
- version: rule **16.402.20**; data 16.635.3
- method: bake, which lists each such buff as an `override` line; `HeldSoundsTest`.
- confidence: Known (code, 16.402.20) for the order; the object's own value is not told, so it is never taken.
- notes: `audio-death`. The two `EXT` rows that set it, `Vines_Trap_Snare_XLarge` and `XXLarge`, are buffs over `Vines_Trap_Snare_Base`, read since audio-028: their override is `card_epic_vines_end`'s effect.

### audio-021: `Loop` and `ForcedLength` on the effect clock
- decision: an effect's sounds follow W-16's clock. A component due at or after its effect's `ForcedLength` never starts, nor does anything nested past it. A `Loop` effect with `ForcedLength` restarts at that length, so its sounds come again while their owner keeps it. A `Loop` effect without one never restarts, so each of its sounds starts once, as a one-off does. A repeat on a one-off moment, which has no owner whose leaving would stop it, is a gap, as is a repeat inside a repeat.
- source:
    - libg: W-16's effect clock (`effects-composition.md`, "Effect playback"), the same rules `EffectRun` draws by
    - table: `legacy_vfx/effects.json`: `Loop`, `ForcedLength`, `RenderableComponents[].Time`
    - asset: each sound's bank timeline: no event any moment reaches loops (`TRNS`), so a sound plays its timeline once
- version: rule **16.402.20**; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: `test_bake_audio.py`; a `python3 -I` scan of the package: all 53 sounds that the bake used to leave silent as looping sit in a `Loop` effect without `ForcedLength`, at `Time` 0.
- confidence: Known (code, 16.402.20) for the clock. Whether an effect's end cuts a sound already playing (`KillLoopingSoundsOnEnd`) was read later, in `audio-040`: only an effect that sets it releases its sounds as it stops.
- notes: supersedes audio-005's leaving every looping effect silent. `audio-looping-effects`.

### audio-022: Row files are read as TOML lays them out
- decision: the bake's row reader takes keys and headers with leading spaces, and `true` and `false` as 1 and 0.
- source:
    - table: `csv_logic/**/*.toml`: 155 of the 302 files indent their keys, `goblin_curse.toml` among them
- version: 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: `python3 -I` comparison of the old reader against the files' indented keys: 130 moment, `Projectile`, `HitEffect` or `ProjectileRange` values on `CHARACTER`, `BUILDING` and `PROJECTILE` rows were lost, among them every moment of Berserker, Boss Bandit, Chef, Goblin Demolisher and the reworked Furnace; `test_bake_audio.py`.
- confidence: Known.
- notes: those units made no sound before. `LoopMoveEffect = true` was never read, so `DartBarrell` and `SkeletonBalloon` stepped on their run clip; they now play no footsteps, as `CueRules` intends for such rows (`audio-footsteps`). The roster and effects bakes parse with `tomllib` and were not affected.

### audio-023: What this build's read could not reach
- decision: `KamikazeEffect`, `DestroyAtLimitEffect`, `DashEffect`, `DashStartEffect`, `ChargeEffect`, `LandingEffect`, `TakeDamageEffect`, spell `CastSound` and area `HitEffect` and `SpawnEffect` stay silent.
- source:
    - libg: read-only `clash-royale-rl/tools/ghidra/q.sh` over `~/tools/cr-ghidra-proj`. `FIND` gives no code reference to the strings `KamikazeEffect`, `DestroyAtLimitEffect`, `ChargeEffect`, `TakeDamageEffect`, and only a data reference to `DashEffect` and `DashStartEffect`: the character loader takes these names from a table, as audio-011 found. `LandingEffect` has one candidate reference, `FUN_00fbb11c`, which was not read. The spell loader [`FUN_00f7c738`] stores `CastSound` at `+0xd0`; its reader was not found
    - crforge: fork `e7eecc41`: `DeathCause.KAMIKAZE` and `EXPIRED`, and `EntityState.DASHING` and `JUMPING`, would carry these moments once the client's rule is read
- version: **16.402.20**.
- method: `FIND`, `DECOMPILE`. Project copied to a private work directory and removed after.
- confidence: Known that they are open.
- notes: superseded for `KamikazeEffect` (audio-024), `DestroyAtLimitEffect` (audio-025) and a jump's `LandingEffect` (audio-026); the rest is followed in audio-027. `audio-death`, `audio-other-columns`, `audio-spell-cast`, `audio-area-hit`. Rows that would sound: `SkeletonBalloon` and `SuspiciousBush` kamikaze, `PhoenixEgg` at its limit, Assassin, Mega Knight and Champion Guard dashes, Prince, Dark Prince, Battle Ram and Ram charges, and the hog and ram landings.

### audio-024: A kamikaze's end sounds its `KamikazeEffect`, not its death
- decision: a death told with cause `KAMIKAZE` of a row with `Kamikaze` sounds that row's `KamikazeEffect`, if it has one, and no death effect, a buff's `DeathEffectOverride` neither. The bake lists every `Kamikaze` row as a `kamikaze` line, even when its effect is silent.
- source:
    - libg: the effects read's `colour-kamikaze` ([`effects.md`](effects.md)): the attack's fire routine sets the object's flag `+0x171` and hands `KamikazeEffect` (character `+0x518`) to the graphics [`FUN_01083018`, called from `FUN_010c619c`]. This build re-read the death effect getter [`FUN_01082898`]: with no object value at `+0x1c8`, it returns nothing once `+0x171` is set, before a buff's value or the row's `DeathEffect` [`FUN_00ee047c`, `+0x1d0`]
    - table: `csv_logic/` `CHARACTER` rows: `Kamikaze` on 14 rows, 11 of them read by the bake (the three evolution rows, `IceSpirits_EV1`, `SkeletonBalloon_EV1` and `Wallbreaker_EV1`, are not); `KamikazeEffect` on 3, of which only `SkeletonBalloon`'s has a sound (`card_common_skeleton_balloon_die`)
    - crforge: fork `e7eecc41`, presentation-api `DeathCause.KAMIKAZE`
- version: rule **16.402.20**; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: decompile read; `CueRulesTest`, `test_bake_audio.py`.
- confidence: Known (code, 16.402.20) for the rule. The client fires it as the kamikaze attack fires; the sound takes the death told, as the effects plugin does.
- notes: `audio-death`. Supersedes audio-023 for `KamikazeEffect`. Every kamikaze row but `SkeletonBalloon`, the spirits and Wall Breakers among them, now sounds nothing at its kamikaze end, where it sounded its row's death before.

### audio-025: `DestroyAtLimitEffect` as a spawner leaves at its limit
- decision: a unit whose row has `DestroyAtLimit` and a `DestroyAtLimitEffect` sounds that effect on the tick it is gone, when no death was told for it. The bake keeps the column only on rows with `DestroyAtLimit`.
- source:
    - libg: the character loader stores `DestroyAtLimitEffect` at `+0x1d8` (the effects read's loader walk). The object's spawn routine [`FUN_010800bc`], when the row's `SpawnLimit` (`+0x480` [`FUN_00ee0700`]) is positive, its spawns left (`+0x14c`) are used up and `DestroyAtLimit` (`+0x3de` [`FUN_00ee0718`]) is set, marks the object to go (`+0x173`) and, if the row's `+0x1d8` is set, spawns it at the object's position through the world's effect listener (`+0x90`, vtable `+0x48`), as effects-spawner
    - table: `CHARACTER.PhoenixEgg`: `DestroyAtLimit = true`, `SpawnLimit = 1`, `DestroyAtLimitEffect = egg_phoenix_die`, the one row that sets the column; its sounds are the collector's die, `sound_generic_death` and `boulder_impact`
    - crforge: fork `e7eecc41`, presentation-api `DeathCause`: "a spawner leaving at its limit ends none"; `TickFrame.deaths`: a death is told by the list, at or before the unit leaves
- version: rule **16.402.20**; data 16.635.3
- method: instruction scan (`IMMR 0x1d8` over the logic code), decompile read; `CueRulesTest`, `test_bake_audio.py`.
- confidence: Known (code, 16.402.20) for the moment. Taking a leave with no death told as that moment is Derived from the API's contract: a morph or a plain removal of such a row would sound it too. Whether the object's removal also runs the death routine's `DeathEffect` was not read; the API tells no death, so none sounds.
- notes: `audio-limit`. The sound comes on the tick the unit is gone, which may be a tick after the client's.

### audio-026: `LandingEffect` as a unit leaves its jump
- decision: a unit told in state `JUMPING` and then in any other state sounds its row's `LandingEffect` on that tick.
- source:
    - libg: the object's state setter [`FUN_0107f2c8`], given a new state that differs from the stored one at `+0x11c`: on the branch for a stored state of 5 to 7, a stored state of 5 with the row's `LandingEffect` (`+0x100` [`FUN_00ee066c`]) set hands that effect to the object's graphics (`+0x58`, vtable `+0x80`), then stores the new state. The stored state is not reassigned on that branch
    - crforge: fork `e7eecc41`, core `GridEntityState.JUMPING = 5`, the client's numbering; presentation-api `EntityState.JUMPING`, set by the route follower's jump (`set_state_jumping`)
    - table: `LandingEffect` with a sound on 21 `CHARACTER` rows; the river jumpers (`JumpHeight` 4000: Hog Rider, Royal Hog, Prince, Dark Prince, Ram and their variants) are the ones that jump
- version: rule **16.402.20**; data 16.635.3
- method: decompile read; `CueRulesTest`, `test_bake_audio.py`.
- confidence: Known (code, 16.402.20) for the rule; the tick is the first one told out of the jump.
- notes: `audio-landing`. The candidate audio-023 named, `FUN_00fbb11c`, is an action row's loader with its own `LandingEffect`, not a reader of this column. A dash's landing plays the same column by another path (audio-027).

### audio-027: Moments read but not sounded, and what is still unread
- decision: `DashStartEffect`, a dash's `LandingEffect`, `ChargeEffect`, `DashEffect`, `TakeDamageEffect`, spell `CastSound`, area `HitEffect` and `SpawnEffect`, and buff `MarkEffect` stay silent. Buff `HitEffect` and `RemoveEffect` sound since audio-028.
- source:
    - libg, `DashStartEffect` (`+0xf0` [`FUN_00ee0674`]): the targeting update [`FUN_010c7e20`] plays it through the graphics as the dash wind-up timer (`+0x48`) is started from the row [`FUN_00ee05fc`], then counts the timer down and starts the dash [`FUN_010c7a78`] when it runs out. Known. The API tells no wind-up, only `DASHING` once the dash has begun
    - libg, a dash's landing: the dashing branch of the movement update [`FUN_010ccd94`], as the dash ends, calls [`FUN_01083484`], which runs the landing [`FUN_010834e4`]: `LandingEffect` through the graphics and the landing's area damage. It then sets the moving state at once only when the row's landing time [`FUN_00ee0bb0`] is below 1, else holds the unit. Known. How the hold ends, and whether a dash cut short lands, were not read, so leaving `DASHING` is not taken as the landing
    - libg, `ChargeEffect` (`+0x200` [`FUN_00ee0828`]): the character graphics update [`FUN_00940d44`] plays it once, as the logic's charge value is positive and the graphics state is not already 3. Known. The API tells no charge
    - libg, `DashEffect` (`+0xf8` [`FUN_00ee067c`]): the accessor's only caller is the effect preload [`FUN_00f6bde0`]; the graphics update loads a `+0xf8` at 30 sites, not attributed to the row. Not established
    - libg, `TakeDamageEffect` (`+0x310` [`FUN_00ee0830`]): read by [`FUN_010cb29c`], not followed: no 16.635 row sets the column, so nothing would sound
    - libg, area `HitEffect`: the area loader [`FUN_00ec2e74`] stores it at `+0xd8`, beside `NoFollowObjectEffect` at `+0xe0`; no accessor for it was found among the loader's neighbours. Area `SpawnEffect` is not stored by that loader
    - spell `CastSound`: as audio-023; the API tells no card play
    - buff columns: as audio-019; issue #58 traces them for the effects plugin, and the sound follows its read
    - table: as audio-023
- version: **16.402.20**.
- method: `GETTER`, `LIST`, `IMMR` and `DECOMPILE` over a private copy of `~/tools/cr-ghidra-proj`, read-only, removed after.
- confidence: Known for what is said read; the rest is open.
- notes: `audio-other-columns`, `audio-spell-cast`, `audio-area-hit`, `audio-buff-other`. Each needs an API moment (a wind-up, a dash's end, a charge, a card play) or a further read. Superseded for spell `CastSound` by audio-030, which reads it and sounds it on the card play the API now tells; the dash and charge moments are made precise in audio-031.

### audio-028: A buff's `HitEffect` and `RemoveEffect`
- decision: a buff's `HitEffect` sounds on each hit of its damage over time and its `RemoveEffect` as an instance goes, on the moments the effects plugin draws them. A hit: an instance's visits are its whole time less its time left, over 50 ms, and a hit comes each `HitFrequency` over 50 visits (at least 1), or on the first visit alone for a negative `HitFrequency`, for a row with `DamagePerSecond` above 0, or `CrownTowerDamagePerHit` above 0 on a crown tower; an instance last told with 50 ms or less left, gone now, hits as it goes; rows with `HitTickFromSource`, and instances that never run out, sound no hit. A removal: an instance told last tick and not now, on a carrier still told, once per instance, none when the API tells the carrier's death that tick. Neither sounds on the first tick told. Both are one-off sounds with no owner. The bake reads each `EXT` row whose `Base` names a buff row (directly or through another such `EXT` row) as a buff of its own name over that row, and leaves a command instrument out of an event's parts, playing the rest.
- source:
    - libg: the effects read's `effects-buff-moments` ([`effects.md`](effects.md); [`../findings/effects.md`](../findings/effects.md), "A buff's moments"): the 16.402.20 logic buff's tick [`FUN_01086668`] puts `HitEffect` (buff `+0x248`) in the damage packet on a hit, and the list's removal [`FUN_010c0558` calling `FUN_010c1884`] plays `RemoveEffect` (buff `+0x180`)
    - table: `csv_logic/` `EXT` rows `Vines_Trap_Snare_Small`, `Medium`, `Large`, `XLarge` and `XXLarge`, `Base = "BUFF.Vines_Trap_Snare_Base"`, each with a `RemoveEffect` `vine_spell_<size>_trap_end` whose one sound is `card_epic_vines_end`. `Vines_Trap_Snare_Base`'s `HitEffect`, `vine_spell_hit_01`, has no sound, nor has `Goblin_Bush_Die_Spell`. Of the 199 `EXT` rows, 14 sit over a buff row. The crazy mode's `Vines_Trap_Snare_<size>_1` to `_3` and `Hunter_crazy_2_Invisibility` are in the fork's decoded tables (`tables/16.635.3/character_buffs.json`) and in no `csv_logic/` row file, so the bake does not reach them
    - asset: `card_epic_vines.bank`: `card_epic_vines_end`'s timeline places a command instrument (`CMDI`, 0 to 9,600) naming `card_epic_vines_hit` with command word 0, and a waveform (0 to 101,042). The other three events with a command instrument: `card_epic_giant_skeleton_bomb_deploy` (naming `card_epic_balloon_steps`), `card_rare_goblin_hut_deploy2` and `die2` (naming `card_rare_goblin_hut_sleep`), each beside sampled parts
    - crforge: fork `e7eecc41`, `StatusFrame.remainingMs` and `totalMs`, `TickFrame.deaths`; its own tests tell the snares by their size names (`Vines_Trap_Snare_Small`)
- version: rule **16.402.20**; data 16.635.3; data 17.456.261206: moved, see `move-buff-damage`
- method: `python3 -I` scan of the package's rows, effects and the vines bank; bake; `BuffMomentsTest`, `test_bake_audio.py`.
- confidence: Known (code, 16.402.20) for the rules; the moments are derived from the statuses, as the effects plugin's, and **Believed** to be the sim's. What command word 0 does was not read: no source here tells start from stop, so the command is not played.
- notes: `audio-buff-moments`, `audio-unwalked-events`. 10 new moment lines, the Vines snares' `BUFF.RemoveEffect`, and the two `XLarge` and `XXLarge` overrides with 4 more. The command change also gives sounds to 11 rows' `SpawnEffect` or `DeathEffect`: the bomb and bottle rows (`GiantSkeletonBomb`, `BalloonBomb`, `BombTowerBomb` and the bottles) and Goblin Hut's (`GoblinHut_Rework`, `BarbarianHut`, `AxeManTower_SpookyChess`). No `hit` line is baked on 16.635.3, since no reached buff's `HitEffect` has a sound. `EXT` rows over the other kinds, evolutions and heroes, stay unread.

### audio-029: Hero and evolved forms' `EXT` rows are read as rows of their own name
- decision: the bake reads each `EXT` row whose `Base` names a `CHARACTER`, `BUILDING`, `PROJECTILE`, `AEO` or `BUFF` row (directly, or through `EXT.<row>` links) as a row of its own name in that kind, over that parent: its columns replace the parent's, an empty value too. A `Base` of `CHARACTER.<row>` names an overlay of that name when there is one, and a `BUILDING` row of that name when there is no `CHARACTER` one. An overlay whose parent is in no row file is a gap line. A row with a `PrefabAsset` takes no 2D clip, and its `AttackStartEffect` and `MoveEffect` are gap lines when they have a sound; its other moments take the rules every row takes.
- source:
    - table: `csv_logic/characters/hero_form/*.toml`, among them `berserker_hero.toml` (`[EXT.BerserkerHero]`, `Base = "CHARACTER.Berserker"`, `SpawnEffect = "vfx_berserker_hero_deploy"`, `DeathEffect = "vfx_berserker_hero_die"`, `MoveEffect = ""`, `AttackStartEffect = ""`; `[EXT.BerserkerHero_BearForm]`, `Base = "CHARACTER.BerserkerHero"`, `DamageEffect = "vfx_berserker_hero_ability_hit_claw"`), `bowler_hero.toml` (`[EXT.BowlerHero]`, `Base = "CHARACTER.Bowler"`, `SpawnEffect = "vfx_bowler_hero_deploy"`, `DeathEffect = "vfx_bowler_hero_die"`, `PrefabAsset`), `valkyrie_hero.toml`, `ice_wizard_hero.toml`; `characters/minion_giant.toml` (`[EXT.MinionGiant_Projectile]`, `Base = "PROJECTILE.MergeMaidenProjectile_Mounted"`). Of the 199 `EXT` rows, 189 sit over a kind the bake walks; 8 over actions (`Graveyard_rework_Spawn_Skeleton_1` to `_8`), 1 over a filter, and `KingTower_SpookyChess` over `BUILDING.KingTower_chess`, which is in no row file
    - table: `legacy_vfx/effects.json`: the effects and sounds in the finding's table
    - crforge: the fork's decoded tables, `tables/16.635.3/characters.json`, `buildings.json`, `projectiles.json`, `area_effect_objects.json`, `character_buffs.json` (`content_sha` `dae6c6cc7e9126338da0c606e47e48a9ef80462c`): each form a row of its own name with its `Base` and merged columns, `BerserkerHero`'s `MoveEffect` `""` and `DamageEffect` `duelist_atk_hit_01`; `Cannon_EV1`, `GoblinQueenTower` and the other `CHARACTER.<building>` overlays in `characters.json`
    - libg: none read for this entry. The moments' rules are `audio-005`, `audio-012` to `audio-015`, `audio-017`, `audio-026` and `event-emission-017`, read on 16.402.20 for 2D rows
- version: data 16.635.3; rules **16.402.20**; held on data 17.456.261206 (`move-recheck`)
- method: `python3 -I` scripts outside the repository that run the bake's own `read_rows`, `overlays`, `row_value` and `flatten_effect` over the package, and compare every column the bake reads on each placed `EXT` row with the decoded tables: 6,804 values, none differing (an absent value against `0` or `""` counted as the same); the bake into scratch writing the lock, then into the committed folder against it, the same output; `test_bake_audio.py`; `:harness:audioReplay` with `-Pcrforge.updateGolden`, then the cue logs' diff, cues added only.
- confidence: Known for the data and for the merge, against the decoded tables. That a 3D form's graphics object plays a fired `SpawnEffect`, `DamageEffect` and `DeathEffect` as a 2D one does is **Believed**: its path was not read. Which clip times a 3D form's wind-up and footsteps is not established.
- notes: `audio-hero-forms`, `audio-3d-clip-moments`. On 16.635.3: 100 new `row` lines (25 heroes), 117 events, 902 moment lines, no earlier line changed. New event gap lines: three hero death events (`card_hero_bowler_die`, `card_hero_electro_wizard_die`, `card_hero_valkyrie_die`) place a command instrument, and `card_hero_bowler_die` and `card_hero_electro_wizard_die` hold nothing else, so they are silent (`audio-unwalked-events`); six evolutions' voice and cast events do not walk. `IceWizardColdHero`, the hero Ice Wizard card's area, is baked with `card_hero_ice_wizard_deploy`; no committed trace tells it.

### audio-030: A card play sounds its spell row's `CastSound`, then its `Effect`
- decision: each card play the API tells (`TickFrame.plays`) cues, on its tick and in the API's order, the `CastSound` of the spell row the play put down, then that row's `Effect`'s sounds, with no owner. The row is the hand card's in the form played: its own for `BASIC`, else the first of its `EvolvedSpells` of that form (a row naming `CardForm = HeroForm` for `HERO`, one naming none for `EVOLVED`), else its own. A Mirror's play, and a form that resolves to a Mirror row, sounds nothing. The bake reads the five card tables, `csv_logic/spells_*.csv`, with each row's TOML overrides (`[SPELL_<KIND>.<row>]` sections, and bare `[<row>]` sections in the table's own `csv_logic/spells_*.toml`), and writes a `play` line per card and form and `SPELL.CastSound` and `SPELL.Effect` moment lines per row played.
- source:
    - libg: the logic's play routine [`FUN_0109f47c`], with the played card at `param_2`, takes the spell row the card puts down through its resolver (`FUN_00f80680`: the card's row's virtual `+0x1f0`), makes the play's units, then calls the battle listener (`+0x58`, vtable `+0xd8`) with the placed point and the card, then, if that row's `Effect` (`+0x110` [`FUN_00f7e994`]) is set, spawns it at the placed point through the world's effect listener (`+0x90`, vtable `+0x48`) with no owner, as `audio-025`'s spawn
    - libg: the battle graphics' play handler [`FUN_0095b058`], slot `+0xd8` of the vtable at `0x0198e448` (its one data reference, `0x0198e520`): stops the sound it holds at `+0xca0`, if any, then plays the resolved row's `CastSound` (`+0xd0` [`FUN_00f7e98c`], a path) through the sound system [`FUN_00dba648` makes the FMOD event by path, 0 for none; `FUN_0092dac8` plays it], for either side, before handing the play to the deploy timer's handlers (`deploy-timer`)
    - libg: the resolver [`FUN_00f7dbd8`]: the card's second word (`FUN_00f8065c`), when set; else, for a card with a form (`FUN_00f805d0`, its low 4 bits), the first row of `EvolvedSpells` (`+0x258`, count `+0x264`) whose form (`+0x2e0`'s `+100`) is the card's; else the row itself
    - libg: the play's caller [`FUN_0109ea68`], after the play routine, also spawns the hand card's own row's (`FUN_00f80654`) `Effect` when that row is a Mirror (`+0x179`, `Mirror` [spell loader `FUN_00f7c738`]). The spell loader stores `CastSound` at `+0xd0` and `Effect` at `+0x110`
    - table: `csv_logic/spells_characters.csv`, `spells_buildings.csv`, `spells_other.csv`, `spells_evolved.csv`, `spells_hero_form.csv`, and `csv_logic/**/*.toml`: the merged rows equal crforge's decoded tables (`tables/16.635.3/spells_*.json`) on `Effect`, `CastSound`, `Mirror`, `CardForm` and `EvolvedSpells` for all 375 rows. 286 rows' `Effect` is `CharacterDeploy` (`ui_battle_general_character_deploy`): the troop cards, their evolved and hero forms, and `Heal`, but not `ElectroGiant`, which has a `CastSound` instead; 87 rows set a `CastSound`, 74 of them `ui_battle_general_spellcasting` and the rest their own (Fireball's `card_rare_fireball_cast`)
    - crforge: fork PR #9, presentation-api `TickFrame.plays`, `CardPlayFrame`: each play that put its card down, on its tick, with its side, the hand card, its form and the placed point
- version: rule **16.402.20**; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: decompile, disassembly and vtable reads; the bake on the package; `CueRulesTest`, `test_bake_audio.py`; the cue logs regenerated (`audio-cue-determinism`).
- confidence: Known (code, 16.402.20) for the two moments, their order and the row's columns. Believed: that a hand play leaves the card's second word unset, so the resolver takes the form's row (its writer was not read); that the form's match is a hero row's `CardForm = HeroForm` and an evolution row's none, from the data (the form row at `+0x2e0` was not followed); and that the effects plugin's effect listener and this cue are the client's one spawn. The play's second caller [`FUN_010a06ec`] was not read; the API tells only card plays.
- notes: `audio-spell-cast`. Supersedes `audio-011`, `audio-023` and `audio-027` for spell `CastSound`. A Mirror's play is a gap: the API tells the Mirror and the form of the card it repeats, not that card, and how the client puts the repeated card down (the resolver's second word, and the Mirror's own `Effect` in [`FUN_0109ea68`]) was not read. The sound held at `+0xca0`, which the handler stops first, was not identified. The cue logs gain one `SPELL.Effect` cue per troop play, and a `SPELL.CastSound` cue per play of a row with one; no other cue moves. Superseded for a Mirror's play by audio-036.

### audio-031: What the API must tell for the dash wind-up, a dash's end and a charge
- decision: `DashStartEffect`, a dash's `LandingEffect` and `ChargeEffect` stay silent until the fork tells their moments. The ask (issue #79) is one event per moment, on `TickFrame`, read-only: (1) **a dash wind-up started**, the entity's id, on the tick its targeting visit loads the wind-up timer from a timer at or under 0; (2) **a dash landed**, the entity's id, on the tick its route follower stops the dash and lands it; (3) **a charge's value and flag**, the entity's charge progress and its charging flag on `EntityFrame` (or an event as the charge completes), so that the rule can be keyed once the client's value is identified.
- source:
    - libg, wind-up: the targeting update [`FUN_010c7e20`], on its dash branch, when the timer `+0x48` is below 1, loads it from the row's `+0x448` [`FUN_00ee05fc`] and plays `DashStartEffect` (`+0xf0` [`FUN_00ee0674`]) through the graphics (`+0x58`, vtable `+0x80`); then counts the timer down by the visit's step and, at 0, reloads it (to 0 for a row whose landing time `+0x6a8` [`FUN_00ee0bb0`] is above 0, else to `+0x448`) and starts the dash [`FUN_010c7a78`]. A row without a landing time thus reloads its timer as each dash starts, and a wind-up that runs from that reloaded timer, entered above 0, plays no `DashStartEffect`; the update sets the timer to 0 on other paths (`+0x48` stores of 0), which were not followed. A frame field that rises from 0 cannot tell the moment, an event can
    - libg, a dash's end: the movement update's dashing branch [`FUN_010ccd94`] calls [`FUN_01083484`], which runs the landing [`FUN_010834e4`]: `LandingEffect` (`+0x100` [`FUN_00ee066c`]) through the graphics and the landing's area damage; then sets the moving state (1) at once for a row with no landing time, else, when `+0x1f0` is 0, sets it to 50 and holds the unit
    - libg, a charge: the character graphics update [`FUN_00940d44`] plays `ChargeEffect` (`+0x200` [`FUN_00ee0828`]) once, when an int it reads through the graphics' `+0x308` binding (its `+0x18`, read by [`FUN_0094a9c4`]) is above 0 and its own state (`+0x4d4`) is not 3, and sets that state to 3. Which logic value that binding holds, the charge progress or the completed charge, was not identified
    - crforge: fork `f26a1ed0`, core: `TargetingVisit.java:534-535` loads `dashWindupMs` from `DashCooldown` when it is at or under 0 and `:543` reloads it as the client does, so the fork names the row's `+0x448` `DashCooldown` (the two `DashStartEffect` rows, `MegaKnight` and `Assassin`, set it); `RouteFollower.java:458` calls `MovementChain.dashLanded()` where the client lands a dash; `ChargeBookkeeping` grows `MovementState.chargeProgress` toward 10000 and `MovementChain.startCharging()` raises the charging flag as it completes. None of these reaches the presentation API
    - table: `CHARACTER` rows with `DashStartEffect` (`MegaKnight`, `Assassin`), `LandingEffect` on a dasher (`MegaKnight`, `Assassin`; `DashLandingTime` on `MegaKnight`, `GoldenKnight`, `ChampionGuard`), `ChargeEffect` (`Prince`, `DarkPrince`, `BattleRam` and kin)
- version: rule **16.402.20**; fork `f26a1ed0`; data 16.635.3
- method: decompile reads; fork source read, not changed.
- confidence: Known (code, 16.402.20) for the wind-up's and the landing's moments. The column at `+0x448` is Believed `DashCooldown`, from the fork's port and the data, not from the loader, which takes its int columns through a table this pass did not read. Not established: the charge's logic value, and whether a dash cut short (a stun, a freeze, a death) lands.
- notes: `audio-other-columns`. Follows `audio-027`. Followed by `audio-032`, which sounds the three moments the fork now tells, and corrects this entry's charge source: the int read through `+0x308` is the slot table's entry for slot 3 (whether the slot has a clip), and the charge value is the movement component's `+0x1e0`, the charge progress.

### audio-032: The dash wind-up, a dash's landing and a charge sound on the moments the API now tells
- decision: each `DashFrame` of `TickFrame.dashes` (fork PR #14), in its order, after the tick's card plays: `WINDUP_STARTED` sounds the entity's row's `DashStartEffect`, `LANDED` its `LandingEffect`, `STARTED` nothing; the row is the entity's as told that tick, else as told the tick before; none on the first tick told. A unit's `ChargeEffect` sounds on the tick it is told `MOVING` with a charge progress of 10000 or more after a tick it was not (or on its first tick told, when not the battle's first), once per entry. The bake reads `DashStartEffect` and `ChargeEffect` as moments, keeping `ChargeEffect` only on a 2D row with a `charge` clip and listing a 3D form's as a gap. A jump's `LandingEffect` (`audio-026`) is unchanged.
- source:
    - libg: as `audio-031` for the wind-up (`FUN_010c7e20`) and the landing (`FUN_010ccd94` → `FUN_01083484` → `FUN_010834e4`)
    - libg: `FUN_00940d44`, logic state 1: when the movement component's (`FUN_010942c8`) `+0x1e0` is 10000 or more and the slot table's entry for slot 3 (`graphics + 0x308`, its `+0x18`) holds a clip, it takes slot 3 and, when the slot stored at `+0x4d4` is not 3, plays the row's `ChargeEffect` (`FUN_00ee0828`) through the graphics; the update stores the slot it shows at `+0x4d4` at its end. With no slot 3 clip it plays nothing and keeps slot 1. `+0x1e0` is the charge progress: the charge bookkeeping `FUN_010cf8d4` grows it by the step times 1000 over the charge range in state 1 and resets it otherwise, as the fork's `ChargeBookkeeping` does (`actor3d-137`)
    - crforge: fork `e2d3f512` (PR #14): `TickFrame.dashes`, `DashMoment` (`WINDUP_STARTED` at `TargetingVisit`'s load of the wind-up timer from 0 or less, `LANDED` at the route follower's landing, before a landing hold), `EntityFrame.chargeProgress`
    - table: 16.635.3: `DashStartEffect` on `Assassin`, `BossBandit`, `MegaKnight`, `MegaKnight_EV1` (with sound); `ChargeEffect` on `Prince`, `PrinceBuff`, `DarkPrince`, `DarkPrince_Small`, `BattleRam`, `BattleRam_EV1`, `Ram`, `Recruit_EV1`, each with a `charge1` clip in its SC file; the hero Dark Prince and its mount charge (`ChargeRange`) but set no `ChargeEffect`
- version: rule **16.402.20**; fork `e2d3f512`; data 16.635.3
- method: decompile reads (`DECOMPILE`, `IMM`); `CueRulesTest` (`aDashSounds…`, `aDashMoment…`, `aChargeSounds…`, `aChargeAlreadyComplete…`), `test_bake_audio.py`; the bake into scratch with `--update-lock`, then into the committed folder; `committed.py write --only audio`; `:harness:audioReplay -Pcrforge.updateGolden`.
- confidence: Known (code, 16.402.20) for the three moments; the ticks are the fork's. Believed: that the movement component's `+0x1e0` is the charge progress (the bookkeeping matches line for line), that a 2D row's slot 3 is its `charge1` clip (W-05's `_charge1_`), and that the stored slot of a unit's first update is not 3 (a unit made charging sounds at once). The slot stored is the one shown, so a forced custom state shown while charging would replay `ChargeEffect` each update in the client; no row both charges and forces one, and the cue rule does not follow it. Slot 16, taken before the charge by status bits not identified, is not followed (#134).
- notes: `audio-dash-charge`, `audio-other-columns`. Follows `audio-031`. On 16.635.3 the bake gains 10 `DashStartEffect` and 20 `ChargeEffect` moment lines (`MegaKnight_EV1`'s with a part 800 ms in), `card_evolution_recruits.bank` in the lock, 16 samples, and one gap line: `BossBandit`'s `card_champion_boss_bandit_dash_vo`, a playlist of mode 1, has no plan. The committed traces: the sweep gains 27 cues (73,268 to 73,295, against staging's code with this fork); no other trace's cues move. `3d-shield`'s log also gains 2 `card_fly_in` cues that are not this change's: staging's committed log does not hold them, and staging's own code gives them.

### audio-033: Each part plays at its buses' static gain: its track's fader to the master bus
- decision: the bake adds, for each instrument an event places, the volume of every bus fader on its way to the speakers: its track, the tracks above it up to the event's master track, then the event's input bus and every mixer bus above it up to the master bus `bus:/`. It writes the sum and the mixer group the event feeds as a `mix` line per part, and the cue's gain is the instrument's plus that sum. A part whose way does not resolve is refused as a gap (none on 16.635.3). Only faders: effects, sends, modulators, snapshots and VCAs are not applied (audio-034).
- source:
    - asset: `soundbanks/clashroyale.bank`, the master bank `assets.scdb` names (`"masterBanks":["soundbanks/clashroyale | …"]`): 412 group buses (`GBUS`), 2 returns (`RBUS`), the master bus `bus:/` (`MBUS`), 13 effects (`BEFF`), 18 side-chains (`SCFF`), 4 VCAs, 6 snapshots and 26 modulators. Each event bank holds its events' input buses (`IBUS`, parent: a mixer group), master tracks (`MBUS`) and tracks (`GBUS`, parent: a master track)
    - asset: a bus's first chunk is its GUID, a value field of 24 bytes and its parent's GUID; `BUS ` is two words, then fields in the layout the playlists use (a list is its count coded 2n+1 and a stride; a value is its size, even, then its bytes): two lists of effect GUIDs, a value of two floats whose first is the fader's volume in dB, and a list of VCA GUIDs (`vca:/SFX` on `bus:/SFX`, `vca:/MUSIC` on `bus:/Music`). An event's record names its input bus at bytes 48 to 64 and its master track at 64 to 80, after its timeline. An instrument's record (`INST`, 130 bytes in all 4,437) names its track bus at byte 86, after the word `0x7fffffff` and a value header of 24 bytes
    - asset: the faders on the battle's ways, 16.635.3: `bus:/Music/Arena` -5 dB (the battle music, `music_arena_202610` and `music_arena_general_battle`), `bus:/SFX/Card` +1, `bus:/SFX/UI/Battle/ui_battle_general` +8, `bus:/SFX/UI/Menu/ui_menu_general` +6, `bus:/Music/Lobby` -1; every other mixer fader on a battle's way is 0. A few events' own tracks and master tracks are set too (down to -80 dB on one track)
    - client: 16.402.20 sets only VCAs on the mixer (`FMOD::Studio::System::getVCA` and `VCA::setVolume` are its only bus-side calls, from [`FUN_00dbbcc4`] and [`FUN_00dbbde4`]); no `getBus` is imported, so no fader is changed at run time
- version: data 16.635.3; client calls 16.402.20; held on data 17.456.261206 (`move-recheck`)
- method: `python3 -I` walks of the master bank and every battle bank; `test_bake_audio.py` (the chain on a built bank, and each refusal), `BusGainTest`; the bake with `--update-lock` (the master bank joins the lock's sources), `committed.py write --only audio`, `tools/validate/validate.sh --update` for every committed cue log, in which only gains move.
- confidence: Known (data) for the routing, which resolves for all 785 parts of the 754 baked events. Believed for the meaning of the fader's first float as its volume in dB: its values (-5, +1, +8, +6, -1, -2) are those of a fader, and the snapshots set the same buses in the same unit (`All_Mute`: -80 on `bus:/SFX` and `bus:/Music`; `Ducking_Music`: -35 on `bus:/Music`). The parts' gain sums are added in dB, as faders in series multiply.
- notes: `audio-bus-mix`, issue #163. Measured over each committed cue log's samples, by the energy of the battle music against the sounds other than the battle UI's: `roster-battle` from -0.48 to -6.46 dB, `archer-duel` from +9.76 to +3.90 dB, so the music is now about 6 dB lower against a card's sounds, as the bank's faders put it. 745 of 785 parts take +1 dB (`bus:/SFX/Card`), the battle UI's 12 +8, the 4 music parts -5. Live output clamps a source's gain at 0 dB (`audio-live-output`): 58 of the 1,122 choices now pass it, against 19 before, so the live battle UI and the loudest card sounds are less loud than the offline mix.

### audio-034: The mixer's ducking and snapshots are read and not run
- decision: none of these is applied: the renderer's mix stays the faders of audio-033.
- source:
    - asset: `clashroyale.bank`, effects on `bus:/Music/Arena`: two compressors (`BEFB` type 18, FMOD's compressor; threshold -25 dB, ratio 1.8, attack 150 ms, release 2,000 ms; and threshold -18 dB, ratio 1.2, attack 300 ms, release 2,500 ms) and a multiband EQ (type 36). Side-chains (`SCFF`): `bus:/SFX/Card` feeds the second compressor (and the Lobby's) and four modulators on the multiband EQ's band gains; `bus:/SFX` feeds a side-chain modulator on `bus:/Music/Arena`'s volume (`MODU` `cd55fc59…`, values 1.0, -30, -6, 100, 1,500, field meanings Unknown); `bus:/Music/Jingle` feeds the first compressor. `bus:/SFX/Card` also holds a three-band EQ (low -4 dB, high -2 dB). So the bank ducks the battle music under every sound effect, harder under card sounds, and under jingles
    - asset: snapshots, 6 in the master bank: `Ducking_Music` (-35 dB on `bus:/Music`), `All_Mute` (-80 on `bus:/SFX` and `bus:/Music`), `Character_Ingame_BGM/Hero_Bowler_BGM` and `Hero_Electro_Wizard_BGM` (on `bus:/Music/Arena`, driven by `parameter:/SnapShot_Control/…`), `Lobby_Event/Win_Streak_Event`, `New Snapshot`. `sys_trigger.bank`'s `event:/Main/Trigger/MUS_trigger/Trigger_Ducking` and `Trigger_Mute` hold `Ducking_Music` and `All_Mute`
    - asset: `assets.scdb`: `"sfxVCA":"vca:/SFX","musicVCA":"vca:/MUSIC"`; the bank's VCAs are at 0 dB
    - client: 16.402.20 sets each of the two VCAs to 0 when its option is off, else to its option's value over 100 clamped to [0, 1] [`FUN_00dbbcc4`, `FUN_00dbbde4`, the options' byte and word at `+0`/`+4` and `+1`/`+8`]. Which option is which and their defaults were not read. The trigger events' names are not in its strings, so what plays `Trigger_Ducking` was not found
- version: data 16.635.3; client 16.402.20; held on data 17.456.261206 (`move-recheck`)
- method: `python3 -I` walks of `clashroyale.bank` and `sys_trigger.bank`; `SYM`, `DECOMPILE` over a private copy of `~/tools/cr-ghidra-proj`, read-only.
- confidence: Known (data) that these exist and what they are routed to. Believed for the compressor's parameter order (FMOD's documented order fits all five). Unknown: the side-chain modulator's fields, FMOD's compressor and modulator curves, when `Trigger_Ducking` or the hero snapshots play, and the options' defaults. With both options on at the same value the VCAs scale music and effects alike, so they do not move the balance.
- notes: `audio-bus-mix`, `audio-effects-dsp`, `audio-modulators`. Running them needs FMOD's own DSP, or a reading of its algorithms; that, and the snapshots' moments, are issue #187. Followed by audio-038: what plays the snapshots, and the VCAs' defaults; the DSP is issue #201.

### audio-035: The area's effect fields have no getter near their loader
- decision: area `HitEffect` and `SpawnEffect` stay silent (`audio-area-hit`); the remaining reads of issue #48 move to issue #188.
- source:
    - libg: the area loader [`FUN_00ec2e74`] stores `LoopingEffect` at `+0xc0`, `ScaledEffect` at `+0xc8`, `OneShotEffect` at `+0xd0`, `HitEffect` at `+0xd8` and `NoFollowObjectEffect` at `+0xe0`. A scan of every load `ldr x0,[x0,#off]` for those offsets and `+0xb8` finds no group of getters for them anywhere in the code, so the area graphics read them inline; `+0xd8` alone has about 2,950 instruction sites, and no area-graphics function is known to narrow them
- version: **16.402.20**.
- method: `DECOMPILE`, `IMM` over a private copy of `~/tools/cr-ghidra-proj`, read-only.
- confidence: Known that no getter was found; the reader is open.
- notes: `audio-area-hit`, `audio-other-columns`, `audio-buff-other`, `audio-spell-cast`, issue #188. `TakeDamageEffect` is left out of #188: no 16.635 row sets it (audio-027). Followed by audio-037, which finds `HitEffect`'s reader in the area's update.

### audio-036: A Mirror's play sounds the card it repeats, then the Mirror's own `Effect`
- decision: a play of a Mirror hand card (`Mirror` set) sounds as the play of its side's last card played that was not a Mirror, in the form the API tells: that row's `CastSound`, then its `Effect`'s sounds (audio-030). Then it sounds the Mirror's own row's `Effect`. It never sounds the Mirror row's `CastSound`. With no card told before it, only the Mirror's `Effect` sounds. The repeated card is resolved as the effects plugin's `CardPlays` does (`card-play-effect`), and a reset forgets it. The bake writes a `mirror` line for each Mirror hand card and that row's `SPELL.Effect` moments, in place of its two gap lines. A card whose form's row alone is a Mirror would be a gap line (none on 16.635.3).
- source:
    - libg: the play's caller [`FUN_0109ea68`]: the hand card's own row (`FUN_00f80654`) is taken before the play. For a Mirror, the card word is rewritten to the repeated card [`FUN_00f80e00`] before the play routine [`FUN_0109f47c`] runs, so the battle graphics' play handler plays the repeated card's resolved row's `CastSound` and the routine spawns its `Effect`, as audio-030. After the routine, when the hand card's own row is a Mirror [`FUN_00f7edfc`, `+0x179`] and its `Effect` (`+0x110` [`FUN_00f7e994`]) is set, it calls the world's effect listener (`+0x90`, vtable `+0x48`) with the placed point, height 0, that effect and no owner. No call in the caller or the routine plays the Mirror row's own `CastSound` (`+0xd0`). This confirms the lead read for pull request #192 (`effects-card-play` in [`effects.md`](effects.md))
    - asset: `legacy_vfx/effects.json`: `deploy_mirror`, the `Mirror` row's `Effect`, plays `soundbanks/card_epic_mirror/card_epic_mirror_deploy`; `Mirror_EV1`'s `vfx_mirror_evo_deploy` plays `card_evolution_mirror_deploy`, which this rule does not reach, since the caller takes the hand card's own row
    - table: `spells_other`: `Mirror` sets `Mirror`, `CastSound` `ui_battle_general_spellcasting`, `Effect` `deploy_mirror` and `EvolvedSpells` `Mirror_EV1`; `Mirror_EV1` and `Mirror_hero` set `Mirror` too
    - crforge: `TickFrame.plays` tells a Mirror's play with the Mirror's card and the form of the card it repeats, as `card-play-effect` reads it
- version: rule **16.402.20**; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: `DECOMPILE` over a private copy of `~/tools/cr-ghidra-proj`, read-only; `CueRulesTest` (`aMirrorSounds…`), `test_bake_audio.py`; the bake with `--update-lock` into scratch, then into the committed folder; `committed.py write --only audio`.
- confidence: Known (code, 16.402.20) for the two plays and that the Mirror's `CastSound` is not played. **Believed**, as for the effects plugin: that the repeated card is the side's last card played that was not a Mirror (the logic's store of it was not read, `deploy.md`, "Timer of a Mirror play"), and that the form the API tells is the one the client plays.
- notes: `audio-spell-cast`, issue #188. Supersedes audio-030 for a Mirror's play. On 16.635.3 the bake gains the `mirror` line, two `SPELL.Effect` moment lines, one event and one sample (`card_epic_mirror.bank` joins the lock), and loses the two `play Mirror` gap lines. No committed trace plays a Mirror, so no cue log moves.

### audio-037: An area's `HitEffect` plays on each hit pass, a moment the API does not tell
- decision: area `HitEffect` stays silent until the fork tells an area's hit pass (the ask, issue #200). Character `DashEffect`, a buff's `MarkEffect` and an area's `SpawnEffect` stay silent: no reader was found (issue #202).
- source:
    - libg, the pass: the area effect's update [`FUN_0107a34c`], slot `+0xd0` of the vtable at `0x01a35688`, its row at `+0x48` (`FUN_01079d48`, the row getter the area graphics use). It counts its time down by 50 a visit. It runs a hit pass on the visit whose elapsed steps (its row's `+0x148` less the time left, over 50) equal its row's `+0x104` over 50. After that visit, it runs one again on every visit a whole number of `+0x100` over 50 steps on, when that is 1 or more. A pass lists its targets (`FUN_0109a594`, or `FUN_01099ef4` with the filter at `+0x1d0`) and hits each. Then, whether or not it hit anything, it spawns the row's projectile (`+0xf0`, when `TargetProjectiles` `+0xbd` is clear). When `HitEffect` (`+0xd8`) is set, it calls the area's graphics (`+0x58`) at virtual `+0x80` with it [`0x0107b140` to `0x0107b158`], the hook that spawns an effect at the object (`FUN_0094e784` on the character graphics' vtable; the area graphics' own was not dumped)
    - libg, the area graphics: the constructor [`FUN_00933b84`, vtable `0x0198c8f8`] spawns `LoopingEffect` (`+0xc0`), `OneShotEffect` (`+0xd0`) and `ScaledEffect` (`+0xc8`), and its update [`FUN_009342c8`] spawns `NoFollowObjectEffect` (`+0xe0`) when the area follows nothing. Neither reads `+0xd8`. This answers audio-035: the area's effect fields are read inline, through `FUN_01079d48`
    - crforge: fork `67e2dd5b`: `AreaEffectEntity.filterHitDue` is the same test, on `HitSpeedOffset` and `HitSpeed`, and every shipped area row is that form (`AreaEffectRecords`). So `+0x104` is `HitSpeedOffset`, `+0x100` `HitSpeed` and `+0x148` `LifeDuration`, as the fork names them. `WorldObserver.areaEffectUpdated` tells each update's pass count to the observers, but not to the presentation API. The fork admits an area at a cleanup, so its first update falls on the tick it is first told or on the next one, by how it was made (`BattleWorld.createAreaEffect` and its callers). Counting steps from the tick an area is first told would therefore guess the pass's tick
    - libg, the searches that found nothing: every function in the logic (`0x01070000` to `0x01120000`) and the battle graphics (`0x00920000` to `0x00970000`) was decompiled and searched for a pointer load at `+0xf8` (`DashEffect`) or `+0x98` (`MarkEffect`), in any form. The hits are other objects' fields: the 3D actions' graphics components (vtables from `0x0198ed00`; their action row at `+0x18` of the action, owner at `+0x20`), and the actions' logic (`FUN_010b7b08`, `FUN_010baf34`). None reads the character row's `+0xf8` or the buff row's `+0x98`. The callers of the effect spawn [`FUN_0092dcb0`, `FUN_0092dc54`] in the battle graphics were read too. Area `SpawnEffect`'s name string (`0x003cf10b`) has no resolved reference
    - table: `area_effect_objects`, 16.635.3: `HitEffect` on 6 rows, each with a sound: `LoveBuffAOE` (`HitSpeed` 3000, `HitSpeedOffset` 2500), the three `SkeletonBalloonEvoDummyAeO` rows (offset 600), `IceSpiritsAOE_EV1` (offset 3000), `Wizard_EV1_ShieldLostExplosion`. `SpawnEffect` on 8 rows, each with a sound: the Graveyards' `Graveyard_appear`, `DarkWitch_crazy_1_GlobalBats`'s `bat_deploy`
- version: rule **16.402.20**; fork `67e2dd5b`; data 16.635.3
- method: `DECOMPILE`, `DISASM`, `PTRS`, `FUNC`, `XREFS` and a ranged decompile-and-search over a private copy of `~/tools/cr-ghidra-proj`, read-only; fork source read, not changed.
- confidence: Known (code, 16.402.20) for the pass, its test and that `HitEffect` plays once a pass on the area's graphics. The column names of `+0x100`, `+0x104` and `+0x148` are **Believed**, from the fork's port of the same test. Not established: the readers of `DashEffect`, `MarkEffect` and area `SpawnEffect`; a search by load offset cannot rule out a read through a computed offset.
- notes: `audio-area-hit`, `audio-other-columns`, `audio-buff-other`, issue #188. Follows audio-035. The effects plugin can draw the same `HitEffect` on the same moment (`area-particles` in [`../parity/effects.md`](../parity/effects.md)).

### audio-038: What plays the mixer's snapshots, and the VCAs' defaults
- decision: the renderer applies no snapshot and leaves the VCAs at unity, now on the client's rule. The music's ducking DSP (side-chain modulator, compressors, EQs) stays unapplied (issue #201).
- source:
    - libg, `Trigger_Ducking`: the client names it `event:/Trigger/MUS_trigger/Trigger_Ducking` (`0x003d7fbd`), without the `/Main` of 16.635.3's bank, which is why audio-034's search by the bank's path missed it. Its one reader [`FUN_00dbaa5c`] starts it through the sound system [`FUN_00dbc14c`: `getEvent`, `createInstance`, `start`, the instance kept under a handle]. Its one caller is a screen's set-up [`FUN_00adf498`], which keeps the handle at `+0x258` and passes `"CHEST"` to `FUN_00dc7b60`. That set-up's one caller, `FUN_00adf6a0`, makes the screen over `UI_menu_background` (or `main_screen_bg`), and its own one caller, `FUN_00cf06ac`, is reached only through a data reference (`0x019f78f0`), not followed. No path from the battle to it was found, so `Ducking_Music` (-35 dB on `bus:/Music`) is taken as a menu screen's, not a battle's
    - libg, the rest: `Trigger_Mute` (`All_Mute`), `SnapShot_Control` and `Play_win` are not named in the client's strings (`FIND`, `FINDI snapshot`). The client imports `EventInstance::setParameterByName` (one caller, `FUN_00dbc79c`) and no `Studio::System::setParameterByName`, so it sets no global parameter, such as `parameter:/SnapShot_Control/…`, which drives `Hero_Bowler_BGM` and `Hero_Electro_Wizard_BGM`. Those heroes are 16.635 content
    - libg, the VCAs: the options' constructor [`FUN_008883e8`] sets the bytes `+0` and `+1` to 1 (on) and the words `+4` and `+8` to 100, before it reads the saved preferences. Its setters clamp a value to 0 to 100 [`FUN_00888de8`, `FUN_00888e38`]. The VCA setters (audio-034) read `+0` with `+4`, and `+1` with `+8` [`FUN_00888f2c`, `FUN_00888f34`, `FUN_00888f1c`, `FUN_00888f24`], so both VCAs default to 1.0
    - asset: the master bank's snapshots and VCAs, as audio-034
- version: **16.402.20**; data 16.635.3
- method: `FIND`, `SYM`, `DECOMPILE`, `DISASM`, `XREFS` over a private copy of `~/tools/cr-ghidra-proj`, read-only; a byte search of every non-bank file in the package for the trigger and snapshot names (only `assets.scdb`'s bank directory holds them).
- confidence: Known (code, 16.402.20) that `Trigger_Ducking` has that one player, that `Trigger_Mute` is not played by name, that no global parameter is set, and the options' defaults. **Believed** that the screen is a menu one and never shown in a battle (its background names; the data reference that makes it and what `"CHEST"` selects were not read). Unknown: what a 16.635 client does for the hero snapshots, and the ducking DSP's algorithms.
- notes: `audio-bus-mix`, `audio-modulators`, `audio-effects-dsp`, issue #187. Follows audio-034. A player who lowers an option scales that VCA; the renderer plays the defaults.

### audio-039: An area's `HitEffect` sounds on each hit pass the API tells
- decision: each `AreaHitPassFrame` of `TickFrame.areaHitPasses`, in its order, sounds its area row's `AEO.HitEffect` once, by the area's side as told that tick, else as told the tick before (an area whose life ends with its pass may be gone); a pass of an area never told sounds nothing. The audio bake writes each area row's `HitEffect` as an `AEO.HitEffect` moment. The cues come after the entities' own on the tick, before the projectiles' impacts. The harness's tick path (`HostTicks`) now tells the passes and the makers, as the host's `tellTick` does.
- source:
    - libg: the rule is audio-037 (the area update [`FUN_0107a34c`] plays `HitEffect` on the area's graphics once per pass, after its targets, hit or not)
    - crforge: fork `b35ce03e` (PR #18, presentation API 1.5): `TickFrame.areaHitPasses`, `AreaHitPassFrame` (the area's id, row name and point as the pass ran), each pass told in the frame after the tick its update ran in, none on a battle's first frame; desktop `TickEventLog.drainAreaHitPasses`
    - table: `area_effect_objects`, 16.635.3, the 6 rows of audio-037
- version: rule **16.402.20**; fork `4146b0c1`; data 16.635.3
- method: `CueRulesTest.anAreaSoundsItsHitEffectOnEachHitPassToldByItsSideEvenAsItLeaves`, `test_bake_audio.py`; the audio bake on the package.
- confidence: Known for the moment, through the fork's port of the pass test. The cue's order within the tick is the renderer's: the client plays it inside the area's update, among the logic's other updates, which the API does not order against the other events.
- notes: `audio-area-hit`, issue #200. Follows audio-037. The effects plugin draws the same `HitEffect` on the same moment (`effects-area-hit` in [`effects.md`](effects.md)). On 16.635.3 the audio bake gains 10 `AEO.HitEffect` moment lines on 5 rows (`IceSpiritsAOE_EV1`, the three `SkeletonBalloonEvoDummyAeO` rows, `Wizard_EV1_ShieldLostExplosion`; the bake's walk does not reach `LoveBuffAOE`) and one sample, `card_evolution_wizard_firewhoosh`. Of the committed traces only the sweep's cues move: 73,293 to 73,306, all 13 added cues `AEO.HitEffect` (the sweep run with the pass sound switched off gives the committed hash); no other cue log moves.

### audio-040: The inferno beams' stage effects sound as each stage starts
- decision: the audio bake writes each row's `TargettedDamageEffect1` to `3` as held moments, and a `beam` line with its `VariableDamageTime1` and `2`. The cue rules hold a beam from an attacker's first strike on a victim, while it is told attacking and both are told, until it strikes another; on each tick its attack timer (the battle's, else derived from the load time as the effects plugin derives it) reaches a stage it has not sounded, they sound that stage's moment, held by the attacker. Each sound plays its event once; nothing cuts it as the next stage starts.
- source:
    - repo: the effects plugin's `Effects.struck`, `beams` and `stage` (`beam-stages` in [`../parity/effects.md`](../parity/effects.md)), whose moments the cue rules follow
    - libg: the effect data loader [`FUN_00f217f4`] stores `KillLoopingSoundsOnEnd` at data `+0xae` (and `ForcedLength` at `+0xb4`); the getter [`FUN_00f22094`] returns `+0xae`
    - libg: the effect run (made by [`FUN_0092dcb0`], 0xe0 bytes, built by [`FUN_0092b7ac`] with vtable `0x0198c2a0`); its stop, slot `+0x10` [`FUN_0092d074`], which the effect manager's stop by handle [`FUN_0092e4a4`] calls (as the dash's held effect is stopped, `dash-leap-002`): for each component (0x40 bytes from run `+0x70`, count `+0x6c`) it stops the component's child (its virtual `+0x10`), then only when `FUN_00f22094(run +0x38)` is set and the component holds a sound handle (`+0x14`), passes the handle to [`FUN_00dbc508`] and to [`FUN_0092dac8`] and clears it; then the run's virtual `+0x38`
    - libg: [`FUN_00dbc508`] finds the FMOD event instance by the handle, takes its description and, when `EventDescription::hasSustainPoint` holds, calls `EventInstance::keyOff` (the thunks at `0x0197d9f0`, `0x0197db00`, `0x0197db10`, named by Ghidra): so a release lets an event pass its sustain point, and does nothing to one without
    - libg: the run's destructor [`FUN_0092bcdc`] calls [`FUN_0092be20`], which releases every component's sound the same way without reading the flag; when the manager deletes a stopped run was not read
    - table: `legacy_vfx/effects.json`, 16.635.3: `inferno_beam_lvl1` to `3`, `inferno_dragon_beam_lvl1` to `3`, `mighty_miner_beam`, `_lv2`, `_lv3`: each `Loop`, no `ForcedLength`, no `KillLoopingSoundsOnEnd`, its sounds at `Time` 0; `TargettedDamageEffect1` to `3` on `InfernoTower`, `InfernoDragon`, `InfernoDragon_EV1`, `MightyMiner`, each with `VariableDamageTime1` and `2` of 2000
    - asset: the banks' timelines: none of the 12 events has a loop region (`TRNS`) by the bake's read
- version: rule **16.402.20**; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: headless Ghidra 12.1.4 `FIND`, `DECOMPILE`, `VTBL`, `DISASM`, `FUNC` and `XREFS` on the analysed project, read-only through a private copy; `test_bake_audio.py`, `CueRulesTest.aBeamSoundsEachStageAsItsAttackTimerReachesIt`; the audio bake on the package (it gains the 4 `beam` lines, 34 moment lines and 12 events, and drops the 4 `dash` lines the cue rules no longer read).
- confidence: Known (code, 16.402.20) that the stop releases no beam's sound, and for the clock. Derived for the moments, as the effects plugin's. Believed that each event plays once: an instrument's own loop mode and a sustain point are not parsed by the bake.
- notes: `audio-beams`, issue #182. Also answers `dash-leap-002`'s open question: `mega_knight_dashing` sets no `KillLoopingSoundsOnEnd`, so stopping it releases nothing. `audio-021`'s open question is answered for every effect: the effects that set `KillLoopingSoundsOnEnd` release their components' sounds as they stop, by key-off where the event has a sustain point; none of them is followed here.
