# Battle sound without the FMOD Engine (audio build)

**Question:** W-18 picked the FMOD Studio runtime, subject to an experiment that needs the captain's download. What can the renderer play now, deterministically, and from what?

**Answer:** real samples, chosen and placed by reading the banks' own event graph, on W-18's fallback route. Every event a sound-effect path names exists by name, and 994 of the 1,068 walk down to samples. The sound is tick-driven and its cue log holds across fresh JVMs. It is **not** the FMOD mix: no bus, modulator, snapshot or effect DSP runs, and the sounds whose moment no read has established, such as a spell's cast or a dash's start, stay silent ([`../parity/audio.md`](../parity/audio.md)).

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
| `LandingEffect`, from a dash | The dashing update, as the dash ends, with the landing's area damage | Silent: leaving `DASHING` is not that moment for rows with a landing time | Known (code); API moment missing |
| `DashStartEffect` | The targeting update, as the dash wind-up timer starts | Silent: the API tells no wind-up | Known (code); API moment missing |
| `ChargeEffect` | The graphics update, as a charge starts | Silent: the API tells no charge | Known (code); API moment missing |
| `DashEffect` | Only the preload reads its accessor | Silent | Not established |
| `TakeDamageEffect` | An accessor with one caller, not followed | Nothing to sound: no row sets it | Known (data) |

**Still open:** a spell's `CastSound` (the API tells no card play), an area's `HitEffect` (stored at `+0xd8`, reader not found) and `SpawnEffect`, a buff's `MarkEffect`, `HitEffect` and `RemoveEffect` (issue #58), and the dash, wind-up and charge moments above. They are silent and tracked in [`../parity/audio.md`](../parity/audio.md).

## Licence

- **vgmstream** is under an ISC-style licence (`COPYING`). It runs at bake time as its own process, is not linked, and is not in the jar. Its build notes name libao as GPL, for `vgmstream123` and not for this CLI: the pinned binary holds no `libao` string (**Known**). That binary does bundle FFmpeg and mpg123 code (**Known**, by their strings). Its notes give FFmpeg as primarily LGPL with GPL portions, and the build's own licence string was not found, so whether this build holds a GPL portion is **Unknown**. It stays an offline tool that nothing links, the same footing the captain accepted for `gltf-combiner`, and the audio it outputs is the game's.
- **FMOD** is not linked or distributed, so its EULA's credit clause does not yet bind. The credit is in `README.md`, ready for the Engine. W-18's free-tier reading stands for that day.
- No game-derived file enters the fork.

## Limits

- Nothing was compared with the real client, or heard by the worker that wrote it. `:harness:audioDeviceCheck` passed then because it did not ask which device opened: on that WSL, without `libpulse.so.0` or `libasound.so.2`, OpenAL opened none, so nothing played. It now names the device and fails when there is none (`docs/parity/audio.md`, `audio-live-output`).
- Volume and pitch field meanings are unproven. So relative loudness is **Believed**, and the mix's absolute loudness and its bus balance are not established.
- The bake reads `CHARACTER`, `BUILDING`, `PROJECTILE`, `AEO` and `BUFF` rows. Of the `EXT` overlays, only those over a buff row are read, as buffs of their own name (audio-028); the rest, which carry evolutions and heroes, are not, and `Base` is otherwise followed only inside a kind.
