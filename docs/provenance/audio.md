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
- version: 16.635.3
- method: bake; re-baked and matched the lock's output hash.
- confidence: Known that this works. Known that it is not the Engine's mix.
- notes: 615 samples, 107 MB. Replaced when the captain downloads the Engine and the W-18 experiment passes.

### audio-002: Events are walked through the banks' own graph
- decision: event to timeline to instrument to waveform to subsound, by GUID.
- source:
    - asset: `soundbanks/clashroyale.strings.bank`, `STDT`
    - asset: `soundbanks/*.bank`: `EVNT`, `TLNB`, `MUIT`, `PLST`, `WAIT`, `WAV `
- version: 16.635.3
- method: bake; `test_bake_audio.py` on built bytes.
- confidence: Known for the links; Believed for each field's meaning.
- notes: supersedes the open name-by-name item in audio-fmod-004 and data-triggers-003: all 1,068 exist.

### audio-003: Instrument volume and pitch are applied; modulators are not
- decision: gain from `INST`'s first float in dB, summed from playlist and entry. Pitch from its second, in semitones.
- source:
    - asset: `INST` in `soundbanks/*.bank`, range -80 to +5 and -5 to +7.5
    - asset: `MODB` in the same, unused
- version: 16.635.3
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
- version: rule **16.402.20**; data 16.635.3
- method: bake; `CueRulesTest` holds W-05's values for Archer, Pekka and Musketeer.
- confidence: Known for the rule on 16.402.20; Believed for 16.635 and for once a cycle.
- notes: the API tells no attack timer, so the wind-up inherits `attack-timer`. The first tick told, at a battle's start or after a step back, is what is already there: it sounds no deploy and no wind-up.

### audio-006: An effect's components start at `Time`
- decision: a sound in a component at `Time` ms fires on the first tick at or past it, nested times adding, negatives at once.
- source:
    - libg: as W-16's effect clock (`effects-composition.md`, "Effect playback")
    - table: `legacy_vfx/effects.json`: `RenderableComponents[].Time`, `Sound`, `Effect`
- version: rule **16.402.20**; data 16.635.3
- method: bake; `test_bake_audio.py`.
- confidence: Known on 16.402.20.

### audio-007: `EnemyVersion` for the side that is not the listener
- decision: side 1 takes an effect's `EnemyVersion`, and side 0 is the listener.
- source:
    - table: `legacy_vfx/effects.json`: `EnemyVersion`
    - finding: W-06's belief that it applies to the enemy side
- version: 16.635.3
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
- version: call sites **16.402.20**; data 16.635.3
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
- version: 16.635.3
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
- version: rule **16.402.20**; data 16.635.3
- method: bake; `CueRulesTest`; on `archer-duel` arrows sound at 330 and 348, as `alignment.txt` has them.
- confidence: Known (code, 16.402.20) for the moment; the source row is derived.
- notes: `audio-shot`. The same inference as the effects read's, so the two agree.

### audio-013: A projectile's impact as it leaves
- decision: a projectile that leaves sounds its row's `DeathEffect` when it sets `ProjectileRange` and has one, else its `HitEffect`.
- source:
    - libg: the effects read ([docs/findings/effects.md](../findings/effects.md) and [docs/provenance/effects.md](effects.md)), `effects-projectile-end`: both fired in the impact routine, `DeathEffect` instead of `HitEffect` on rows with `ProjectileRange`
    - table: `csv_logic/` `PROJECTILE` rows: `HitEffect`, `DeathEffect`, `ProjectileRange`
- version: rule **16.402.20**; data 16.635.3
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
- notes: `audio-death`. The override chain (a buff's `DeathEffectOverride`) and `KamikazeEffect` are not taken.

### audio-016: The live sound names its device, or says it is off
- decision: on the first tick or refresh, `BattleAudio` asks which OpenAL device the host's audio opened and logs one line: the device, or that sound is off and why. When it is off the battle plays on silent and the device is never touched. `:harness:audioDeviceCheck` prints the same line and fails when sound is off. Off means libGDX's audio is not OpenAL, OpenAL has no current context (libGDX found no device), the device is OpenAL Soft's `No Output` or `Wave File Writer`, or ALC says it is disconnected.
- source:
    - library: libGDX 1.14.2 `OpenALLwjgl3Audio`, which sets `noDevice` and makes no context when `alcOpenDevice` returns null, and logs nothing; LWJGL 3.3.3 `ALC10` (`alcGetCurrentContext`, `alcGetContextsDevice`, `ALC_DEVICE_SPECIFIER`), `EXTDisconnect.ALC_CONNECTED`
    - library: OpenAL Soft 1.23.1, bundled by LWJGL. Its API does not name its backend; its log does, with `ALSOFT_LOGFILE` and `ALSOFT_LOGLEVEL=3`: `Failed to load <library>`, `Failed to initialize backend`, `Added "<backend>" for playback`, `Failed to open playback device`
- version: not game-dependent.
- method: `AudioOutputTest` and `AlsoftLogTest`, with no device; `:harness:audioDeviceCheck` on a WSL with no `libpulse.so.0`, `libasound.so.2` or `/dev/dsp`, on an Xvfb display: it failed with "OpenAL opened no output device", backend `oss`, which could not open `/dev/dsp`.
- confidence: Known on this machine for the no-device path. A device that plays has not been opened, here or on Windows.
- notes: `audio-live-output`. Earlier, the check printed only libGDX's audio class, so it passed on this machine while nothing played.
