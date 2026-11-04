# Provenance: FMOD audio

Decisions about how the renderer plays sound, from [`../findings/audio-fmod.md`](../findings/audio-fmod.md).

**Version for every entry.** Client 16.635.7; `assets/fingerprint.json` version 16.635.1, sha `e48cc6ab70426e9836e01bb0e0fee0c3f039e7f8`. Asset paths are inside `split_3.apk` of `Clash Royale_160635007.xapk`, under `assets/`, unless stated.

**Method for bank entries.** `python3 -I` with `zipfile` read each `.bank` from the archive in memory. A recursive RIFF walk (`RIFF`/`LIST` containers, 4-byte id, little-endian size, even padding) counted chunks. `PLST` entries are `(size - 12) / 20`, with a 32-bit float weight in the last 4 bytes of each entry. `MODB` fields are read at byte 34 onward for the 50-byte form. `.so` files were read as data, never loaded or run.

**File shas for migration diffs** (SHA-1 of file contents):

| File | sha |
|---|---|
| `soundbanks/card_common_archer.bank` (`split_3.apk`) | `c68f6bc68cfdc962e62b1de515240c890db543de` |
| `lib/arm64-v8a/libfmod.so` (`split_0.apk`) | `f22e5df02fb8464c1499c3eb2a4fc1e15ade25f9` |
| `lib/arm64-v8a/libfmodstudio.so` (`split_0.apk`) | `49ff04458ba91f7ef28778dc38d9b8ad0b4f20d9` |

### audio-fmod-001: Sound plays through the FMOD Studio runtime, subject to the experiment
- decision: event playback uses the FMOD Studio Engine, not re-implemented event logic, if the finding's experiment passes.
- source:
    - asset: `soundbanks/*.bank`: 314 banks, 1,862 `EVNT`, 1,408 `MUIT`, 1,173 `MODU`, 99 `BEFF`, 18 `SCFF`, 11 `SNAP`, 76 `TRAN`
    - web: https://www.fmod.com/docs/2.03/api/core-api-system.html (search-index text)
- confidence: Believed.
- notes: no FMOD code was run. If the experiment fails, the finding's reduced reproduction applies, with tracked gaps.

### audio-fmod-002: Deterministic output is attempted with NRT, synchronous update and a fixed seed
- decision: test with `FMOD_OUTPUTTYPE_*_NRT`, `FMOD_STUDIO_INIT_SYNCHRONOUS_UPDATE`, `FMOD_INIT_STREAM_FROM_UPDATE`, `FMOD_INIT_MIX_FROM_UPDATE`, `randomSeed`, and a fixed update count per tick.
- source:
    - web: https://www.fmod.com/docs/2.03/api/core-api-system.html (NRT; search-index text)
    - web: https://fmod.com/docs/2.03/api/studio-api-system.html (synchronous update; search-index text)
    - web: https://javadoc.lwjgl.org/org/lwjgl/fmod/FMOD_ADVANCEDSETTINGS.html (`randomSeed` field)
    - web: https://javadoc.lwjgl.org/org/lwjgl/fmod/FMOD.html and https://javadoc.lwjgl.org/org/lwjgl/fmod/FMODStudio.html (flag names)
- confidence: Known for names; Believed for behaviour; Unknown whether output is reproducible.
- notes: no source promises bit-exact output.

### audio-fmod-003: Battle sound is treated as randomised per play
- decision: bank events are treated as having presentation randomness; the client's specific draws are a tracked gap, never claimed as matched.
- source:
    - asset: `soundbanks/*.bank`: `PLST` (347 of 1,408 with 2 to 23 entries; all 1,364 populated lists sum to weight 100), `MODB` (1,052 of the 50-byte form)
    - asset: `soundbanks/card_common_knight.bank`, `soundbanks/card_common_archer.bank`
- confidence: Known for structure; Believed that these mean random choice and random modulation.
- notes: W-13 and W-14 own the policy.

### audio-fmod-004: Effect sound paths are matched to events by bank and name
- decision: `soundbanks/<bank>/<name>` maps to the `event:/…/<bank>/<name>` path found in that bank.
- source:
    - table: `legacy_vfx/effects.json`: `RenderableComponents[].Sound` (1,068 paths in 201 banks)
    - table: `csv_client/sounds.csv`: `Archer deploy` (`BankName`, `EventName`)
    - asset: `soundbanks/clashroyale.strings.bank`
- confidence: Known for the Archer example and bank-level counts; Believed for uniqueness; Unknown for name-by-name resolution.
- notes: settle by listing events through the runtime. Supersedes the open item in data-triggers-003 only at bank level.

### audio-fmod-005: Use a 2.02.x Engine from FMOD, never the APK's library
- decision: the runtime is an FMOD-distributed desktop 2.02.x Engine.
- source:
    - asset: `split_0.apk`: `lib/arm64-v8a/libfmod.so`, `libfmodstudio.so` (only ABI present; immediate `0x00020230` in both)
    - asset: `soundbanks/*.bank`: `FMT ` fields `142, 140` in all
    - web: https://fmod.com/docs/studio/fmod-studio-concepts.html and https://fmod.com/docs/studio/advanced-topics.html (bank compatibility; search-index text)
- confidence: Known for ABI and immediate; Believed that the immediate is version 2.02.30, and for compatibility.
- notes: re-check the immediate and `FMT ` fields on each game version bump. A new bank format may force a new Engine.

### audio-fmod-006: The JVM binding is LWJGL `lwjgl-fmod`
- decision: reach FMOD from the JVM through `org.lwjgl.fmod`, starting at `lwjgl-fmod:3.3.3` to match the pinned LWJGL, with natives supplied separately.
- source:
    - web: https://github.com/LWJGL/lwjgl3/blob/master/doc/notes/full.md (FMOD targets per release; natives not included)
    - web: https://repo1.maven.org/maven2/org/lwjgl/lwjgl-fmod/3.3.6/ (no natives jar)
    - web: https://raw.githubusercontent.com/libgdx/libgdx/1.14.2/gradle/dependencies.gradle (`versions.lwjgl3 = "3.3.3"`)
    - crforge: gradle/libs.versions.toml:21 (`gdx = "1.14.2"`)
- confidence: Known for versions; Unknown whether a 2.02.16 binding works against a 2.02.30 library.
- notes: W-19 decides the runtime.

### audio-fmod-007: FMOD stays in the private plugin, under the EULA's non-commercial grant pending W-12
- decision: FMOD is used only in private `crforge-render`, is absent from the open plugin system, and carries the required credit.
- source:
    - web: https://raw.githubusercontent.com/LWJGL/lwjgl3/master/modules/lwjgl/fmod/fmod_license.txt (clauses 1.2, 2, 3)
- confidence: Known for the text of this copy; ruling open.
- notes: `fmod.com/licensing` and `fmod.com/legal` could not be read. W-12 should check current terms in a browser.

### audio-fmod-008: `.ogg` files are emote sound, outside FMOD
- decision: `sfx/emotes/*.ogg` is not part of unit or spell audio; it is considered only if emotes are in scope.
- source:
    - asset: `sfx/emotes/*.ogg` (638; none elsewhere)
    - table: `csv_logic/emotes.csv` (628 references)
    - table: `csv_client/sounds.csv` and `csv_logic/tutorials_npc.csv` (`sfx/tutorial_sfx_*`, no `.ogg` file)
- confidence: Known.

### audio-fmod-009: Client-side FMOD calls may change playback
- decision: banks are not assumed to state final pitch or parameters; call sites stay open for W-05.
- source:
    - libg: `libg-readable/libg.strings.txt`, imported FMOD symbol names (`setPitch`, `setParameterByName`, `keyOff`, `setAdvancedSettings`, `setOutput`). Question: which FMOD calls does the client make? Names only, with no call sites read.
- confidence: Believed.
- notes: this `libg` is a few months older than the assets, and its version is not established.
