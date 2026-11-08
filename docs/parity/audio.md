# Parity: sound

Part of the [parity list](README.md), with its states. Rules were read on **client 16.402.20** unless the entry says data; assets are 16.635; the API is the crforge fork's `e7eecc41` ([finding](../findings/audio-bake.md), [provenance](../provenance/audio.md)). No entry is `matched` against the real game: nobody has compared it with a recording.

## Paths and gates

| Subject | State | What holds | What is missing | Provenance |
|---|---|---|---|---|
| `audio-sim-parity` | matched | **Against the sim:** the battle with the audio attached equals the same battle alone, every tick of each trace, in `:harness:audioReplay` and through the plugin in `:harness:renderSlice` | Only the committed traces, and only the fields `simState` reads | `audio-010` |
| `audio-cue-determinism` | matched | **Against itself:** each trace's cues equal `traces/<trace>.cues.txt`, and the sweep's cues its one hash in `traces/sweep.cues.sha256`, across fresh JVMs and with no audio device | Only the committed traces | `audio-010` |
| `audio-pcm-determinism` | tracked-gap | The offline mix was byte-identical across two fresh JVMs on one machine | Reported, not held to a value. Another machine is not tried. This is our sum, not FMOD's | `audio-010` |
| `audio-live-output` | unknown | `:harness:audioDeviceCheck` runs on OpenAL through WSLg with no failure. Cues play on the refresh after their tick | **Nobody has listened to it.** It follows wall time, at any speed the host runs, and the device mixes it. A refresh plays every sound of the ticks since the last, so a stall the host catches up on plays them all at once, as a burst. A step back is told as a new battle from the tick shown: what is already there sounds nothing, and the music goes on if it is the same. A sound's timeline instrument that starts after 0 is not played, and music plays only its first instrument; the cue log and the offline mix keep both | `audio-010` |
| `audio-version-gap` | tracked-gap | All columns, sounds and timings are this build's data | **Trigger rules were read on 16.402.20; assets are 16.635.** No 16.635 code is readable. A capture of this client would settle it, and is the captain's call | all |
| `audio-committed-samples` | tracked-gap | The bake regenerates identical bytes against the lock | Samples are generated at build time, like the art, so a clone needs the raw package and a network fetch of the decoder. A separate task handles LFS | `audio-001` |
| `audio-decoder-platform` | tracked-gap | The pinned decoder is a Linux x86-64 static binary | On any other platform, aarch64 Linux among them, the bake refuses and says so, and the viewer runs silent. No other binary is pinned, and the lock's output hash is checked only with this build | `audio-001` |

## What the FMOD Engine would do

| Subject | State | What holds | What is missing | Provenance |
|---|---|---|---|---|
| `audio-fmod-engine` | tracked-gap | Real samples, chosen and placed from the banks' own event graph | The Engine itself. It needs the captain's account for a free-tier download, and then W-18's experiment. FMOD is not linked | `audio-001` |
| `audio-instrument-levels` | approximated | Each instrument's volume and pitch are applied | Field meanings are **Believed**. Pitch is resampled linearly | `audio-003` |
| `audio-bus-mix` | tracked-gap | Nothing | Bus, group and VCA levels, snapshots, ducking. So card-against-music balance and overall loudness are not the game's. Sums clamp, with no limiter | `audio-003` |
| `audio-modulators` | tracked-gap | Nothing | 1,173 `MODU` objects, **Believed** random pitch and volume, unit and shape unknown. Each play is at its base value | `audio-003` |
| `audio-effects-dsp` | tracked-gap | Nothing | 99 `BEFF` and 18 `SCFF` | `audio-001` |
| `audio-sample-draws` | tracked-gap | The playlist's weights, from a seeded draw | The client's own draws: not derivable from a trace (W-18), so this stays permanently | `audio-004` |
| `audio-unwalked-events` | tracked-gap | 446 of the 480 reached events play samples | 34 in [`audio-bake-gaps.tsv`](audio-bake-gaps.tsv): 32 empty playlists (**Believed** silent on purpose, many of them a unit's `_die`) and two command instruments. 74 of all 1,068 effect sounds do not walk, mostly voice lines using playlists of other modes | `audio-002` |

## Which moments sound

| Subject | State | What is matched | What is not, and what is missing | Provenance |
|---|---|---|---|---|
| `audio-deploy` | approximated | `SpawnEffect`'s sounds on the entity's first tick, with `Time` | The client has two more paths, one tied to deploy progress, and a row test not modelled. Children and clones fire it too. Evolved and hero forms' `EXT` rows are not read. An entity already there on the first tick told, as after a step back, sounds none | `audio-005` |
| `audio-attack-start` | approximated | W-05's wind-up moment, once a cycle. Arrows on the committed trace come 9 ticks after | Inherits `attack-timer`, derived and not told. The re-fire latch was not traced. Attack sequences and `VisualHitSpeed` are not used. None sounds on the first tick told | `audio-005` |
| `audio-footsteps` | approximated | The run clip's two labels | The clip runs at its own rate from the state's start. The client's movement accumulator and per-entity offset are unread, so steps may be out of phase and pairs in step | `audio-005` |
| `audio-looping-effects` | tracked-gap | Nothing | 50 row moments name an effect that loops, such as `goblins_steps`, listed in [`audio-bake-gaps.tsv`](audio-bake-gaps.tsv). When a loop stops was not read, so they are silent | `audio-005` |
| `audio-shot` | approximated | `ProjectileEffect`'s sounds as a projectile first appears, a tower's shot among them. The client fires it as the projectile is made (16.402.20) | **The source row is inferred:** the API does not tell whose projectile it is, so it is the nearest entity of its side whose row's `Projectile` is this one, attackers first. Only the row picks the sound. A second weapon's projectile and `ProjectileEffectSpecial` are not fired. A projectile in flight on the first tick told sounds no shot | `audio-012` |
| `audio-impact` | approximated | As a projectile leaves: its `HitEffect`'s sounds, or a flying body's `DeathEffect` (`ProjectileRange` set). Spells that fly, such as `Arrows`, `Fireball` and `Log`, sound here | A removal with no impact sounds like an impact. The flag is read as `ProjectileRange` alone. A flying body's hit on each victim as it rolls is not fired: the API tells it as no strike | `audio-013` |
| `audio-damage` | approximated | **Against the sim:** the attacker's `DamageEffect` on each hit the API tells, `DamageEffectSpecial` for a special hit where the row has one. Melee hits and a King tower's sound here. One per victim | The moment is the sim's; the rule is the client's damage packet on 16.402.20 | `audio-014` |
| `audio-death` | approximated | **Against the sim:** the row's `DeathEffect` on each death the API tells, whatever its cause. A tower's fall sounds here | A buff's `DeathEffectOverride`, `KamikazeEffect` and `DestroyAtLimitEffect` are not chosen, so a kamikaze sounds its row's death. A unit that leaves at its limit sounds nothing, as the API tells no death. 30 rows' death events are empty playlists | `audio-015` |
| `audio-spell-cast` | tracked-gap | Nothing | Spell `CastSound`, on one evolved spell row, and a spell's area effect: its `OneShotEffect` and `HitEffect` sounds. When the client fires them was not read (W-06 question 11). Spells that fly sound on impact (`audio-impact`) | `audio-011` |
| `audio-other-columns` | tracked-gap | Nothing | `ChargeEffect`, `DashEffect`, `LandingEffect`, `TakeDamageEffect`, `ContinuousEffect`, buffs, abilities, `ActionPlayEffect`, 3D ASM audio. W-05 has moments for some, and the API has no event for them yet | `audio-005` |
| `audio-star` | approximated | The star's sound by side, when `crowns` rises | **Believed** bound to the tower (W-05 G3). The client plays it on the flight's first update, and that clip is not drawn | `audio-008` |
| `audio-timer-warnings` | approximated | 60, 30, 10 to 1 on a crossing of seconds left | Two battle-state flags suppress them in the client and are unread. The 2x and 3x elixir jingles are unknown (W-06) | `audio-008` |
| `audio-end-horn` | approximated | `Gameend Horn` once when `ended` turns on | Condition **Believed** (W-05 G7). The result screen's music and crowns are absent, since the renderer has no result screen. A battle first told once it has ended stops the music with no horn | `audio-008` |
| `audio-extra-time` | approximated | `sound_extra_time_jingle` and `Sudden_death` when `overtime` turns on | **Believed** (W-05 G7). On the first tick told in overtime, as after a step back, `Sudden_death` starts with no jingle | `audio-008`, `audio-009` |
| `audio-match-music` | approximated | `BattleMusic`, `60sec_loop`, `30sec_loop` by seconds left | That a new one cuts the old is **Believed**: FMOD's transitions are not run. The trace names no arena, so `MusicOverride` and arena `ExtraTimeMusic` are not used | `audio-009` |
| `audio-replay-music` | tracked-gap | The brief's "match music": a live match's | `REPLAY_MUSIC_ENABLED` is FALSE, so the real client is **Believed** to play no music in a replay. The renderer presents traces as live matches on purpose | `audio-009` |
| `audio-listener-side` | approximated | `EnemyVersion` and player/enemy stars from a fixed listener, side 0 | Which side a replay's viewer takes was not read. A view flip does not swap sounds, so that the log depends on the trace alone | `audio-007` |
| `audio-prestige` | tracked-gap | Nothing | `PrestigeVersion` needs cosmetics, which the API does not tell | `audio-007` |
| `audio-deploy-timer`, `audio-ui-sounds`, `audio-emotes` | tracked-gap | Nothing | Timer tick and ding (W-05 G10), card and spell buttons, and emotes are not read or not told | none yet |
