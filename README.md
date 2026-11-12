# crforge-render

A private, tick-perfect audiovisual renderer for the [crforge](https://github.com/voonhous/crforge) Clash Royale battle simulator. It presents exactly what the simulation computes — frame- and tick-accurate — using real game art, animation, and sound. crforge itself receives a generic rendering/animation/sound **plugin system** (its current visualizer becomes the built-in default); this repo is the asset-backed plugin that implements it.

See [`vision.md`](vision.md) for the contract every change answers to.

## This repo is the system of record

Everything we learn is tracked here, deliberately, with provenance:

- **`docs/findings/`** — what we found, per research area, each tagged `Known` / `Believed` / `Unknown` with the evidence (command, file, or table).
- **`docs/provenance/`** — where every rendering/animation/sound decision came from: the exact asset file, table row, `libg` location, or crforge `file:line`, plus the game version it was derived on. This is the derivation map, and it doubles as the **version-migration ledger** — when an asset or table changes, we can see exactly what downstream depends on it. A version move follows [`docs/migration.md`](docs/migration.md), and `tools/migration/ledger.py` does the join.

A finding is not done until its provenance is recorded. This is why the project is kept separate and private: it is a growing, auditable map of how real-game presentation maps onto crforge's simulation.

## Assets

The renderer's **processed** assets — the sprites, models, and audio the plugin actually loads — **are to be committed here** (large binaries via **git-lfs**), so a clone is directly usable without re-deriving them from the findings. They are reproducible build outputs: a committed, deterministic pipeline regenerates them from the raw source for a given game version, and re-runs for newer versions (see `vision.md`, principle 10). None is committed yet: the roster's art is baked at build time, a tracked gap (`docs/parity/README.md`, `committed-assets`).

The **raw** upstream game package is **not** committed — it is the source, not what the renderer loads. The xapk and the native lib live locally under `assets-src/`, git-ignored (`.gitignore` excludes `/assets-src/` and `*.xapk`/`*.apk`/`*.obb`). Committed renderer assets live under `assets/` and are tracked via git-lfs (install `git-lfs` before any assets are committed).

## Layout

```
vision.md            the contract
docs/findings/       findings per area (Known/Believed/Unknown + evidence)
docs/provenance/     source -> decision ledger, versioned
docs/parity/         the living list of what is and is not matched
docs/renders/        rendered output of a run, for looking at
plugin/              the renderer plugin (ServiceLoader, libGDX)
audio/               the sound: cue rules, cue log, offline mix, device output
harness/             plays a replay through crforge's real host, offscreen, to PNG; holds W-20's gates
traces/              the fixed replays, the hashes their scenes must keep, their cue logs, and the sweep's cue hash
tools/bake/          bakes the 2D roster's art, the HUD, the effects and the 3D actors from the raw package, against locks
tools/audio/         bakes the battle's sound from the raw package, against a lock
tools/migration/     re-runs every bake against a per-file baseline, and joins a version diff to the ledger (docs/migration.md)
tools/render/        makes the viewable artifacts from harness runs
run.sh               one command to watch the build in a window
assets-src/          local-only, git-ignored game assets
```

## Build and run

To watch the current build in a window, one command from the root of this checkout:

```
./run.sh
```

It opens crforge's replay viewer (`:harness:runWindow`), drawn by the plugin, on a bundled replay. On Windows the window appears on the desktop through WSLg, with no X server: see [`docs/running-on-windows.md`](docs/running-on-windows.md), which also covers an older WSL. Do not run it alongside a heavy build.

The script checks for JDK 21, the fork, the baked art (it bakes from `assets-src/` if there is none) and the game tables, in that order, and says how to get whatever is missing. It never installs a JDK. It does install the bake's pinned Python modules into `build/bake-venv` if no Python has them. If the tables are absent it builds them once you name a source (`-Pcrforge.assetSource=cdn`, or a `file:` URI). The defaults can be overridden with the same properties as below; `./run.sh --help` lists them, and `./run.sh --check` does everything except open the window.

The rest of this section is the individual steps.

Needs JDK 21 (`JAVA_HOME`), and a checkout of the crforge fork, `7239fbc2` or later, at `../crforge-fork`, or named with `-Pcrforge.fork=<dir>` or `CRFORGE_FORK`. It is an included build, so Gradle writes its build output into that checkout.

```
./gradlew :plugin:test :audio:test     # no game data or display needed
./gradlew :harness:audioReplay         # holds the sound cues to their logs; no window or audio device
./gradlew :harness:audioDeviceCheck    # names the sound device that opened; fails, saying why, if none plays
./gradlew :harness:renderBattle -Pcrforge.renderOut=<dir>   # the multi-unit battle, to PNG
./gradlew :harness:renderSlice -Pcrforge.renderOut=<dir>    # the Archer duel, to PNG
./gradlew :harness:rosterSweep -Pcrforge.renderOut=<dir>    # every roster trace, gates on
./gradlew :harness:rosterSheet -Pcrforge.renderOut=<dir>    # every row drawn alone
./gradlew :harness:renderActor -Pcrforge.renderOut=<dir>    # the first 3D actor's battle, to PNG (needs :plugin:bake3d too)
./gradlew :harness:renderForms3d -Pcrforge.renderOut=<dir>  # the 3D forms' battle, to PNG (needs :plugin:bake3d too)
./gradlew :harness:renderRandom3d -Pcrforge.renderOut=<dir>  # the Ronin's and hero Goblins' battle, to PNG (needs :plugin:bake3d too)
./gradlew :plugin:bake3d               # bakes the 3D actors; see below
./gradlew :harness:renderStills -Pcrforge.trace=<replay> -Pcrforge.ticks=<a,b,...> -Pcrforge.renderOut=<dir>  # chosen ticks of a replay, to PNG
./gradlew :harness:runWindow           # crforge's replay viewer, drawn by the plugin
python3 -I tools/render/make_artifacts.py <dir> <artifacts dir>
python3 -I tools/render/make_arena_artifacts.py <dir> <artifacts dir>   # towers against the battle
python3 -I tools/render/make_roster_artifacts.py ...        # see its usage line
python3 -I tools/render/make_effects_artifacts.py ...       # see its usage line
python3 -I tools/render/make_hiding_artifacts.py ...        # see its usage line
python3 -I tools/bake/test_bake_roster.py                   # the bake's row rules; no Gradle task runs it
python3 -I tools/bake/test_bake_hud.py                      # the HUD bake's font and bar rules; no Gradle task runs it
python3 -I tools/bake/test_bake_effects.py                  # the effects bake's rules; no Gradle task runs it
python3 -I tools/bake/test_bake_3d.py                       # the 3D bake's readers and rules; no Gradle task runs it
python3 -I tools/migration/test_migration.py               # the migration tools' rules; no game data needed
python3 -I tools/audio/test_viewer_without_bake.py          # the viewer never waits on the sound bake; needs the fork and a JDK
```

A full render writes gigabytes of frames: every refresh of the replay, once it is hashed. Nothing reads them after the artifacts are made.

All but the first need more:

- **The raw package** in `assets-src/`, or `-Pcrforge.xapk=<file>`.
- **Python with `tools/bake/requirements.txt`,** as `-Pcrforge.python=<python>`. The bake is not run by `:plugin:test`. It takes about 2 minutes and 750 MB of memory, and its output, about 700 MB, stays under `plugin/build/`, with about 2.9 GB there in all. The HUD's bake (`:plugin:bakeHud`, which `:plugin:bake` also runs) adds about 50 seconds, peaks at about 440 MB of memory, and writes about 73 MB to `plugin/build/baked-hud/`. No baked art is committed, so a clone cannot draw until it bakes (`docs/parity/README.md`, `committed-assets`).
- **For the 3D actors, `:plugin:bake3d`,** the same Python with `tools/bake/requirements-3d.txt` as well. It is apart from `:plugin:bake`, and optional: without it the plugin says so once and draws the 3D forms as stand-ins. Its first run fetches the pinned glTF converter, [gltf-combiner](https://github.com/danila-schelkov/gltf-combiner), into `plugin/build/bake-work`, and checks it against `tools/bake/3d.lock.json`. Once the package is unpacked into `plugin/build/bake-work` (by it or another bake), it takes under 30 seconds, peaked at 101 MB here, and writes about 5 MB to `plugin/build/baked-3d/`. Six actors are baked: `MinionGiant` ([`docs/findings/3d-first-actor.md`](docs/findings/3d-first-actor.md)), then `ElectroGiant_EV1`, `IceWizardHero` with its `IceWizardHeroFloatingCube`, `TombstoneHeroSkeleton` and `ValkyrieHero` ([`docs/findings/3d-more-actors.md`](docs/findings/3d-more-actors.md)).
- **crforge's built tables,** `~/.crforge/tables/<dataVersion>` by default (16.635.3, named in [`version.properties`](version.properties)), or `-Pcrforge.gameTables=<dir>`.
- **An OpenGL context** for the harness. It uses a hidden window and asks for software GL.

`renderBattle`, `renderSlice`, `rosterSweep`, `renderActor`, `renderForms3d` and `renderRandom3d` fail if the plugin changes the battle, or if the scenes stop matching the hash committed beside their traces under `traces/`. After reviewing a change that means to alter them, update the hash with `-Pcrforge.updateGolden`. `:harness:writeRosterTraces` writes the roster's traces anew, which also changes those hashes, and `:harness:writeActorTrace` writes `traces/minion-giant.json`, `traces/3d-forms.json` and `traces/3d-random.json`. `renderStills` runs the battle gate but holds its scenes to no hash. `:harness:test` plays every committed trace with no window, no bake and no sound, and fails if the host's tick path changes the battle or a second play gives another battle; `simTraces` writes each trace's simulation-trace hash. The gates, and what they leave unproven: [`docs/parity/gates.md`](docs/parity/gates.md).

The sound needs the raw package and the same Python, and its first bake (`:audio:bake`) fetches the pinned decoder, [vgmstream](https://github.com/vgmstream/vgmstream) (Linux x86-64 only), into `audio/build`. `runWindow` plays whatever sound is baked, and is silent with none; `./run.sh` tries the bake first, and if it fails, on another platform or for any other reason, warns and opens the viewer with the sound baked before, if any, and otherwise silent. `audioReplay` fails if the sound changes the battle or if the cues stop matching `traces/<trace>.cues.txt`; `-Pcrforge.updateGolden` writes them after a review, and `-Pcrforge.mixdown=<dir>` also writes the offline mix. What sounds and what does not: [`docs/parity/audio.md`](docs/parity/audio.md). A listening copy is in [`docs/renders/audio/`](docs/renders/audio/).

The viewer plays its sound through OpenAL (LWJGL's OpenAL Soft). On Windows OpenAL uses the system's audio device. On Linux and WSL, OpenAL Soft needs the PulseAudio client library (Ubuntu package `libpulse0`) to reach PulseAudio, which on WSL is WSLg's sound. Without it, on a WSL that has no other sound library either, OpenAL Soft opens no device and nothing is heard. The viewer says which it is in one line of its log, once the battle starts: `crforge-render: sound plays on OpenAL device "<name>"`, or `crforge-render: sound is off, and the battle plays on silent: <why>`, and then it plays on without sound. `audioDeviceCheck` prints the same and fails when sound is off. Both tasks have OpenAL Soft write its log to `harness/build/tmp/<task>/alsoft.log`, unless `ALSOFT_LOGFILE` is already set, and the line names the backend from it (`pulse`, `alsa`, `oss`) and each one that could not start.

## Contributing

Pull requests go to the `staging` branch with a light check (unit tests only), and staging alone runs the render and sound gates and regenerates the scene hashes before it merges to main: see [`docs/staging.md`](docs/staging.md).

## Credits

The sound's samples are decoded offline by vgmstream, copyright its authors under an ISC-style licence, run as a separate program and neither linked nor shipped. The game's banks were authored in FMOD Studio by Firelight Technologies Pty Ltd. The FMOD Engine is not used yet: on the free tier, its credit must read "FMOD Studio" and "Firelight Technologies Pty Ltd" (W-18).

The 3D actors' models and clips are converted from the game's `.glb` to standard glTF offline by gltf-combiner (danila-schelkov), under GPL-3.0, at a pinned commit: it runs as its own process at bake time and is neither linked, vendored nor shipped. Nothing in this repository imports it.
