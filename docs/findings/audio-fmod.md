# Playing FMOD banks deterministically (W-18)

**Question:** does the FMOD Studio runtime meet the need (deterministic, non-real-time rendering, seedable randomness, a JVM binding, licence terms), or must samples and event behaviour be reproduced another way?

**Answer: use the runtime, subject to one experiment that has not been run.** Every requirement has a documented mechanism, but no source promises reproducible output, and no FMOD code was run here. Reproduction by hand is the fallback, and it is large: 1,862 events using modulators, effects, snapshots and transitions.

| Need | Verdict | Confidence |
|---|---|---|
| Plays these banks with event behaviour | The runtime is the format's own player. Bank load on a desktop runtime is untested | Believed |
| Non-real-time rendering | Documented: one mix per update on the NRT outputs. Documentation warns about NRT with Studio | Believed |
| Seedable randomness | `randomSeed` exists. Whether it governs all Studio randomness is not established | Known for the field; Unknown for the effect |
| Same trace gives the same PCM | No source promises it. Needs the experiment below | **Unknown** |
| JVM binding | LWJGL `lwjgl-fmod`, in the same LWJGL line crforge's libGDX pins. Natives are supplied separately | Known |
| Licence | Private, non-commercial, unmonetised use fits the EULA's free grant on its face. W-12 must rule on the edges | Known for the text; ruling open |

Provenance: [`../provenance/audio-fmod.md`](../provenance/audio-fmod.md).

## Version and method

| Input | Version |
|---|---|
| Assets | `split_3.apk` of `Clash Royale_160635007.xapk`: client 16.635.7, `assets/fingerprint.json` version 16.635.1, sha `e48cc6ab70426e9836e01bb0e0fee0c3f039e7f8` |
| crforge | commit `4256de7987cf977216c656db7725dd7e6b40425f`, read and not built |
| Prior work | `clash-royale-rl` (`CRRL`), client 16.402.20: a lead only |

- **Banks** were walked as RIFF trees with `python3 -I`. Chunk counts are Known. **Meanings of fields are Believed**, because FMOD publishes no bank format that I found.
- **No FMOD runtime was run, and no audio was decoded.** The Engine is not on this machine, and vgmstream is not either.
- **FMOD's website could not be read directly.** Its pages are a JavaScript shell, and the browser bridge was down in this session. Statements about FMOD's docs come from search-index text for the cited URLs, so they are at most **Believed** and should be re-read in a browser. The EULA text is Known from LWJGL's copy, which may lag FMOD's current terms.

## What is in the banks

| Measure | Result (Known) |
|---|---|
| Banks | 314: 311 with an FSB5 sample chunk (`SND `), 313 with events, plus `clashroyale.strings.bank` (no events) |
| Bank `FMT ` fields | `142, 140` in all 314. **Believed** to be format version and oldest compatible version |
| Events (`EVNT`) | 1,862, of which 1,124 are in 198 `card_*` banks |
| Samples | 2,623, all FSB5 mode 15 (**Believed** Vorbis, as `CRRL` found with vgmstream) |
| Multi-instruments (`MUIT`) | 1,408 |
| Modulators (`MODU`) | 1,173 |
| Effects | `BEFF` 99, `SCFF` 18 |
| Others | Parameters 42, snapshots 11, transitions 76, curves 502, instrument-bus and group-bus objects in every bank |

**Event existence (W-06's open question), partly answered.** All 201 banks named by the 1,068 effect sounds exist, and in none does the count of distinct effect sound names exceed the events in the bank (Known). Name-by-name resolution is **Unknown**: the strings bank is prefix-compressed and was not decoded. The runtime can list events and paths and settle this cheaply.

**Paths need a translation (Known for the example).** `effects.json` says `soundbanks/card_common_archer/card_common_archer_deploy`, while `sounds.csv` says `event:/Main/Card/Common/card_common_archer/card_common_archer_deploy`. The effect path lacks the category folders, so the renderer must map by bank and event name. **Believed** this is a unique match; to be checked when events can be listed.

### Sources of randomness

| Source | Measure | Meaning |
|---|---|---|
| Sample choice | 1,364 multi-instruments have entries: 1,017 with one, **347 with 2 to 23**. Their weights always sum to 100. 44 have none | **Believed** weighted random choice. Field 0 is `2` on 1,375 and differs on 3, so a few may use another mode |
| Per-play variation | 1,052 of the modulators share one 50-byte form, in two shapes: 684 with values mostly 0.05 to 0.27, 368 with values 0.5 to 9 | **Believed** random modulators on two properties, such as pitch and volume. Which is which is Unknown. The other 121 (90 and 67 bytes) are unidentified |
| Coverage | Of 198 card banks: 92 have a multi-entry playlist, 165 have modulators, **23 have neither** | Most card sound has some random surface |

Example: `card_common_archer` has 6 events, 6 single-entry multi-instruments and 9 modulators, so the sample is fixed and the variation is **Believed** to be per play. `card_common_knight` has 2 multi-entry playlists, one of 5 at weight 20.

## Requirements in detail

### Non-real-time rendering (Believed, from docs text)

- `FMOD_OUTPUTTYPE_WAVWRITER_NRT` is described as one mix per `System::update`, with update driving the mixer instead of a background thread.
- The same page says to use it from one thread when Studio is not used, while the Studio docs allow NRT with `FMOD_STUDIO_INIT_SYNCHRONOUS_UPDATE`. These do not fully agree, and the experiment must test it.
- The docs warn that fast updates can outrun the streamer thread. `FMOD_INIT_STREAM_FROM_UPDATE` and `FMOD_INIT_MIX_FROM_UPDATE` exist (names Known from LWJGL); **Believed** to remove those threads. Music banks are the likely exposure.
- Clock fit: at an assumed 48 kHz, one 50 ms tick is exactly 2,400 frames (arithmetic Known; the rate must be chosen, and `CRRL` saw 48 kHz on one sample). A fixed mix block dividing 2,400, such as 480, would keep event starts tick-aligned. **Believed**; allowed block sizes are unverified.

Live speakers are a separate matter: a real-time output depends on wall time. **Believed** the reproducible artifact must be the offline render. Whether playback plays that render or plays live with a tracked gap goes to W-13, along with 0.25x to 8x speed and step back.

### Seed

`FMOD_ADVANCEDSETTINGS.randomSeed` is an `unsigned int` (Known from LWJGL's struct listing), described as the seed for FMOD's internal generators with 0 meaning ignore (**Believed**; older docs text). **Unknown:** whether Studio's sample choice and modulators draw from it, and whether output is order-independent. A shared generator would make each draw depend on all earlier calls, so a fixed call order per tick would be required. **Believed**.

**Fidelity limit.** The client's actual draws cannot be matched by any seed we control, since nothing in a trace records them. So "same as the real game" holds only for the distribution of sounds, never for the specific draw. This is a tracked gap for W-13 and W-14, as with ASM `Random` states in W-06.

### JVM binding (Known)

- LWJGL has shipped `org.lwjgl.fmod` since 3.3.2. Its notes give the targets: 3.3.3 is 2.02.16, 3.3.4 is 2.02.21, 3.3.5 is 2.03.04, 3.4.0 is 2.03.11.
- `lwjgl-fmod` on Maven has no natives jar (3.3.6 listing), and LWJGL says the licence does not permit redistributing them.
- crforge pins libGDX 1.14.2, whose build pins LWJGL **3.3.3**. So `lwjgl-fmod:3.3.3` matches that classpath.

### Which runtime version

- The client's `libfmod.so` and `libfmodstudio.so` both contain the immediate `0x00020230`. **Believed** to be version 2.02.30. They are in `split_0.apk`.
- Docs text says banks load in engines of the same product and major version, including earlier minors (a 2.02.03 bank in 2.02.00 and later). **Believed**: use a 2.02.x Engine, and do not assume 2.03 loads these banks.
- **Unknown:** whether a 2.02.16 binding runs against a 2.02.30 library. Pick the binding and library together in the experiment.

### Runtime source

**Do not use the APK's `libfmod`.** It is ARM64 only (Known: `lib/arm64-v8a` in `split_0.apk`, no other ABI), so it cannot load in a desktop JVM anyway, and it was not licensed to us as an SDK. Get the Engine from FMOD. **Believed** that download needs a free account, and that older 2.02 builds are offered; the captain would need to do this.

### Licence (Known for EULA text; ruling for W-12)

From the EULA copy in LWJGL:

- Clause 1.2 allows the Engine for "personal (hobbyist), educational (students and teachers) or Non-Commercial use only".
- It must be "integrated and redistributed in a software application (Product) only", and "not distributed as part of a game engine or tool set".
- Non-commercial use must not "involve any form of monetisation, sponsorship or promotion".
- Clause 3 requires a credit including "FMOD Studio" and "Firelight Technologies Pty Ltd".

Points for W-12:

1. A private plugin with no monetisation fits on its face. Commercial use would need a separate licence. Tiers and thresholds on `fmod.com/licensing` were **not read**.
2. FMOD must not enter the open plugin system or be distributed with it, since a plugin system could read as a "tool set". Keep it in private `crforge-render`.
3. The EULA covers FMOD's software, not this content. It gives no right over the game's banks, which stay local and never redistributed (vision principle 6).

### If the runtime fails: reproducing another way

Samples decode without the runtime (vgmstream on 16.402.20: 308 of 311 banks; not re-run on this build). Event behaviour would have to be re-implemented from an undocumented format, covering all structures counted above plus bus routing and effect DSP. A smaller form is possible: fixed-seed sample choice, volume and pitch only, with bus mix and effects as tracked gaps. That would be our own code and fully deterministic, but it would fall short on fidelity by an unmeasured amount.

## The experiment that decides this

Needs the captain's FMOD download. It should be small, and is W-19 evidence:

1. Load `clashroyale.strings.bank`, the `Master`-equivalent bank, and `card_common_knight.bank` on a 2.02.x Linux Engine. Note: no bank is named `master`, so `clashroyale.bank` is **Believed** to fill this role.
2. List events and paths; resolve all 1,068 effect sounds.
3. Script starts at fixed update counts with `SYNCHRONOUS_UPDATE`, NRT output, stream and mix from update, and a fixed seed. Render twice and compare PCM hashes.
4. Change the seed: output must differ. Same seed, another process: must match. Add a music bank to test streams.
5. Repeat on a second machine if available. Cross-machine equality is **Unknown**, so W-20 should plan to hash per pinned binary and platform at most, and to hash the audio command stream everywhere.

If step 3 fails, take the reduced reproduction route, or treat PCM as non-reproducible and gate on the command stream.

## The `.ogg` files (Known)

All 638 `.ogg` files are under `sfx/emotes/`. `csv_logic/emotes.csv` holds 628 references to `sfx/emotes/…`. So they are emote sounds, not unit or spell sound, and do not involve FMOD. Whether battle presents emotes belongs with cosmetics on the map. `sfx/tutorial_sfx_*` names in `sounds.csv` and `tutorials_npc.csv` have no `.ogg` file under `sfx/` in this archive.

## What the client calls (older `libg`, Believed)

Symbol names in `libg.strings.txt` include `EventInstance::setPitch`, `setParameterByName`, `keyOff`, `setCallback`, `VCA::setVolume`, `System::setOutput` and `System::setAdvancedSettings`. This `libg` is a few months older than the assets. So the client can change pitch and parameters from code, and banks alone may not state final playback. Values and call sites were not read. That is for W-05. The names do not reveal whether the client sets a seed.

## Notes for other tickets

- **W-05:** when the client calls `setPitch`, `setParameterByName` and `keyOff`, and on which events.
- **W-12:** the three licence points above.
- **W-13:** live versus rendered audio, draw-level gap, and `REPLAY_MUSIC_ENABLED` (W-06).
- **W-19:** FMOD fits a libGDX JVM by binding version only; whether it fits the shared clock depends on the experiment.
- **W-20:** PCM hash scope, per the experiment.
