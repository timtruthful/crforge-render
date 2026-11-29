# crforge-render

A private, tick-perfect audiovisual renderer for the [crforge](https://github.com/voonhous/crforge) Clash Royale battle simulator. It presents exactly what the simulation computes — frame- and tick-accurate — using real game art, animation, and sound. crforge itself receives a generic rendering/animation/sound **plugin system** (its current visualizer becomes the built-in default); this repo is the asset-backed plugin that implements it.

See [`vision.md`](vision.md) for the contract every change answers to, and [`docs/map.md`](docs/map.md) for the phases on the way there, what done means for each, and how work is tracked (the parity list, one GitHub milestone per phase, and a generated status).

## This repo is the system of record

Everything we learn is tracked here, deliberately, with provenance:

- **`docs/findings/`** — what we found, per research area, each tagged `Known` / `Believed` / `Unknown` with the evidence (command, file, or table).
- **`docs/provenance/`** — where every rendering/animation/sound decision came from: the exact asset file, table row, `libg` location, or crforge `file:line`, plus the game version it was derived on. This is the derivation map, and it doubles as the **version-migration ledger** — when an asset or table changes, we can see exactly what downstream depends on it. A version move follows [`docs/migration.md`](docs/migration.md), and `tools/migration/ledger.py` does the join.

A finding is not done until its provenance is recorded. This is why the project is kept separate and private: it is a growing, auditable map of how real-game presentation maps onto crforge's simulation.

## Assets

The renderer's **processed** assets — the sprites, models, and audio the plugin actually loads — **are to be committed here** (large binaries via **git-lfs**), so a clone is directly usable without re-deriving them from the findings. They are reproducible build outputs: a committed, deterministic pipeline regenerates them from the raw source for a given game version, and re-runs for newer versions (see `vision.md`, principle 10). They are committed for the version under work (`version.properties`), where the bakes write them, as git-lfs objects (`.gitattributes`), about 1.28 GB of files in all, 1,332 of them, stored as 1,113 git-lfs objects of 0.92 GiB (identical files share one):

| Folder | What | Written by |
|---|---|---|
| `plugin/baked/roster/` | the roster's and the arena's art | `./gradlew :plugin:bake` (`tools/bake/bake_roster.py`) |
| `plugin/baked/hud/` | the HUD's art and fonts | `:plugin:bakeHud`, which `:plugin:bake` also runs |
| `plugin/baked/effects/` | the 2D effects | `:plugin:bakeEffects`, which `:plugin:bake` also runs |
| `plugin/baked/3d/` | the 3D actors | `:plugin:bake3d` |
| `audio/baked/` | the battle's sound | `:audio:bake` (`tools/audio/bake_audio.py`) |

Each folder is a classpath root holding `crforge-render/<dataVersion>/` (`crforge-render-audio/` for the sound), and the plugin's and sound module's jars carry it. Install git-lfs before cloning (Git for Windows includes it); a clone made without it holds small pointer files instead, and `./run.sh` and `run.bat` say to run `git lfs pull`. A bake regenerates its folder in place from the raw package; `tools/migration/committed.py check` holds every committed file to the bakes' baseline, one file a bake in `tools/migration/outputs/`, and the validation holds a bake to reproduce that baseline byte for byte, for a change that moves it and in the full validation ([`docs/validation.md`](docs/validation.md)). A change that moves a bake's output commits the regenerated folder and its baseline entry (`committed.py write --only <bake>`). The 3D bake is committed but not yet in the baseline (`3d-migration` in [`docs/parity/README.md`](docs/parity/README.md)).

crforge's **game tables** for the version under work are committed too, in plain git, under `tables/<dataVersion>/`: the folder crforge's own build makes from the game's data (`:tables:dataVersionTables` in the fork). The harness and the viewer read them there by default, so a clone needs neither crforge's cache (`~/.crforge/tables`) nor a fetch from the game's CDN.

The **raw** upstream game package is **not** committed — it is the source, not what the renderer loads. The xapk and the native lib live locally under `assets-src/`, git-ignored (`.gitignore` excludes `/assets-src/` and `*.xapk`/`*.apk`/`*.obb`). Only the bakes read it.

## Layout

```
vision.md            the contract
docs/map.md          the phases, what done means for each, and how work is tracked
docs/findings/       findings per area (Known/Believed/Unknown + evidence)
docs/provenance/     source -> decision ledger, versioned
docs/parity/         the living list of what is and is not matched
docs/renders/        rendered output of a run, for looking at
plugin/              the renderer plugin (ServiceLoader, libGDX)
plugin/baked/        the baked art it loads, committed via git-lfs
audio/               the sound: cue rules, cue log, offline mix, device output
audio/baked/         the baked sound it plays, committed via git-lfs
tables/              crforge's game tables for the version under work, committed
harness/             plays a replay through crforge's real host, offscreen, to PNG; holds W-20's gates
traces/              the fixed replays, the hashes their scenes must keep, their cue logs, and the sweep's cue hash
tools/bake/          bakes the 2D roster's art, the HUD, the effects and the 3D actors from the raw package, against locks
tools/audio/         bakes the battle's sound from the raw package, against a lock
tools/migration/     re-runs every bake against a per-file baseline, holds the committed assets to it, and joins a version diff to the ledger (docs/migration.md)
tools/render/        makes the viewable artifacts from harness runs
tools/validate/      runs the render, sound and bake gates a change touches, or all of them (docs/validation.md)
tools/status/        prints where the renderer stands: parity rows by state, open issues by milestone, the link checks
run.sh               one command to watch the build in a window (Linux, WSL)
run.bat, run.ps1     the same on Windows
assets-src/          local-only, git-ignored game assets
```

## Run with a downloaded plugin

Bring your own crforge, bring your own plugin: the renderer comes as one file, `crforge-render-plugin-<version>.jar`, attached to a [release of this repository](https://github.com/timtruthful/crforge-render/releases). It holds the plugin's code and everything it loads: the baked art, effects, 3D actors and sound (about 1.5 GB). crforge loads it at launch with `--plugin <jar>`. Nothing else from this repository is needed: no clone of it, no git-lfs, no Python, no sound decoder and no game package. crforge builds its own game tables.

It needs a crforge that loads plugins from a file: the fork, [timtruthful/crforge](https://github.com/timtruthful/crforge), at `686bc1d2` or later. crforge checks the jar before loading anything of it: the jar declares, in its manifest, the presentation API version it was built against (`Crforge-Presentation-Api`, also in the release notes), and crforge runs it only if that is its own major version and its own minor version or an older one. Otherwise the launch stops and says why and which side to update (the fork's README, "Drawing with a downloaded plugin"). The plugin's art and sound are for one data version, the release notes name it (`Crforge-Render-Data-Version` in the manifest); crforge builds the data version its own lock names, and nothing checks the two agree yet (`plugin-file` in [`docs/parity/README.md`](docs/parity/README.md)).

This repository is private, so the download needs a GitHub account with access to it, signed in, or `gh release download --repo timtruthful/crforge-render --pattern "*.jar*"`.

### On Windows, from a plain clone

No WSL. You need Git for Windows and a Java 21 JDK, for example `winget install Microsoft.OpenJDK.21`, with `JAVA_HOME` set to it.

1. Download `crforge-render-plugin-<version>.jar` and its `.sha256` from the release into a folder whose path has no spaces, such as `C:\crforge-plugins`. To check the download, in Command Prompt: `certutil -hashfile C:\crforge-plugins\crforge-render-plugin-<version>.jar SHA256`, which prints the hash in the `.sha256` file.
2. Clone crforge and launch it with the plugin, in Command Prompt:

```bat
cd C:\
git clone https://github.com/timtruthful/crforge.git
cd crforge
gradlew.bat :desktop:run -Pcrforge.assetSource=cdn --args="--plugin C:\crforge-plugins\crforge-render-plugin-<version>.jar --replay C:\crforge\examples\replays\ladder.json"
```

In PowerShell, run it as `.\gradlew.bat` and quote the property, which PowerShell would otherwise split at its dot: `"-Pcrforge.assetSource=cdn"`.

The first run downloads Gradle and the game's files (`cdn` is crforge's opt-in to fetch them from the game's asset CDN) and builds the game tables in `%USERPROFILE%\.crforge`, which takes a while; later runs start at once. The replay viewer opens on crforge's example replay, drawn by the plugin, with its sound on Windows' own audio device through OpenAL, as the viewer plays it from a clone (from the released file it has not been heard yet: `plugin-file`). Closing the window ends the run.

On Linux or WSL the same works from a clone of the fork: `./gradlew :desktop:run -Pcrforge.assetSource=cdn --args="--plugin <jar> --replay $PWD/examples/replays/ladder.json"` (the replay path must be absolute: `:desktop:run` runs in `desktop/`).

How the file is built and released: [`docs/release.md`](docs/release.md). What was run to check it, and what has not been: `plugin-file` in [`docs/parity/README.md`](docs/parity/README.md).

## Build and run

To develop the renderer, or watch a build of it that is not released, run it from a clone of this repository. One command from the root of this checkout:

```
./run.sh
```

or, on Windows itself, from PowerShell or `cmd`:

```
.\run.bat
```

It opens crforge's replay viewer (`:harness:runWindow`), drawn by the plugin, on a bundled replay, with its sound. It reads the art, sound and tables committed here: it needs no game package, no Python and no sound decoder. On Windows, `run.bat` runs natively, and `./run.sh` runs in WSL, where the window appears through WSLg: see [`docs/running-on-windows.md`](docs/running-on-windows.md). Do not run it alongside a heavy build.

`run.sh` checks for JDK 21, the fork, the committed art and sound (downloaded by git-lfs) and the game tables, in that order, and says how to get whatever is missing. It never installs a JDK. `run.bat` checks the same, but needs only a Java 17 or later for Gradle itself: Gradle finds a JDK 21 on the machine or downloads one, once (toolchain auto-provisioning, `settings.gradle.kts`). With `-Pcrforge.gameTables=<dir>` naming a folder of the shape `<cache>/tables/<version>` with no built tables in it, `run.sh` builds them there once you name a source (`-Pcrforge.assetSource=cdn`, or a `file:` URI). `./run.sh --help` and `.\run.bat --help` list the options; `--check` does everything except open the window, and `run.bat --test` runs the unit tests.

The rest of this section is the individual steps.

Needs JDK 21 (`JAVA_HOME`), and a checkout of the crforge fork, `7230f365` (presentation API 1.9, which tells each area effect's hit passes, each made unit's maker and the action or buff row its making ran, whether a character is warping, and a character's height and its dash timers) or later, at `../crforge-fork`, or named with `-Pcrforge.fork=<dir>` or `CRFORGE_FORK`. It is an included build, so Gradle writes its build output into that checkout.

crforge is a separate checkout by design (bring your own crforge, bring your own plugin). Clone both side by side, with git-lfs installed, so the fork is at `../crforge-fork`:

```
git lfs install
git clone https://github.com/timtruthful/crforge-render.git
git clone https://github.com/timtruthful/crforge.git crforge-fork
```

Without a clone of this repository, the released plugin file runs in a clone of the fork alone: "Run with a downloaded plugin" above.

```
./gradlew :plugin:test :audio:test     # no game data or display needed
./gradlew :harness:audioReplay         # holds the sound cues to their logs; no window or audio device
./gradlew :harness:audioDeviceCheck    # names the sound device that opened; fails, saying why, if none plays
./gradlew :harness:renderBattle -Pcrforge.renderOut=<dir>   # the multi-unit battle, to PNG
./gradlew :harness:renderSlice -Pcrforge.renderOut=<dir>    # the Archer duel, to PNG
./gradlew :harness:rosterSweep -Pcrforge.renderOut=<dir>    # every roster trace, gates on
./gradlew :harness:rosterSweep -Pcrforge.battles=sweep-03   # only those sweep battles, each held to its file in traces/sweep.scenes/
./gradlew :harness:rosterSheet -Pcrforge.renderOut=<dir>    # every row drawn alone
./gradlew :harness:renderActor -Pcrforge.renderOut=<dir>    # the first 3D actor's battle, to PNG
./gradlew :harness:renderForms3d -Pcrforge.renderOut=<dir>  # the 3D forms' battle, to PNG
./gradlew :harness:renderRandom3d -Pcrforge.renderOut=<dir> # the Ronin's and hero Goblins' battle, to PNG
./gradlew :harness:renderSequences3d -Pcrforge.renderOut=<dir> # the hero Berserker's and hero Bowler's battle, to PNG
./gradlew :harness:renderWings3d -Pcrforge.renderOut=<dir> # the hero Wizard's battle, its wings effect materials, to PNG
./gradlew :harness:renderShield3d -Pcrforge.renderOut=<dir> # the hero Knight's battle, with and without its shield, to PNG
./gradlew :harness:renderProps3d -Pcrforge.renderOut=<dir> # the evolved Angry Barbarians' and hero Barbarian Barrel's battle, by PropState, to PNG
./gradlew :harness:renderHeroes3d -Pcrforge.renderOut=<dir> # the hero Electro Wizard's, Elite Archer's and Mega Minion's battle, to PNG
./gradlew :harness:renderDarkPrince3d -Pcrforge.renderOut=<dir> # the hero Dark Prince's battle, on foot and its rhino after its ability, to PNG
./gradlew :harness:renderCardPlays -Pcrforge.renderOut=<dir> # both sides' Lightning and a Mirror repeating one, their spell effects, to PNG
./gradlew :plugin:bake :plugin:bake3d :audio:bake           # regenerate the committed art and sound; see below
./gradlew :harness:renderStills -Pcrforge.trace=<replay> -Pcrforge.ticks=<a,b,...> -Pcrforge.renderOut=<dir>  # chosen ticks of a replay, to PNG
./gradlew :harness:runWindow           # crforge's replay viewer, drawn by the plugin
./gradlew :plugin:pluginJar            # the downloadable plugin file, to plugin/build/release (docs/release.md)
python3 -I tools/render/make_artifacts.py <dir> <artifacts dir>
python3 -I tools/render/make_arena_artifacts.py <dir> <artifacts dir>   # towers against the battle
python3 -I tools/render/make_roster_artifacts.py ...        # see its usage line
python3 -I tools/render/make_effects_artifacts.py ...       # see its usage line
python3 -I tools/render/make_hiding_artifacts.py ...        # see its usage line
python3 -I tools/bake/test_bake_roster.py                   # the bake's row rules; no Gradle task runs it
python3 -I tools/bake/test_bake_hud.py                      # the HUD bake's font, mask and bar rules; no Gradle task runs it
python3 -I tools/bake/test_bake_effects.py                  # the effects bake's rules; no Gradle task runs it
python3 -I tools/bake/test_bake_3d.py                       # the 3D bake's readers and rules; no Gradle task runs it
python3 -I tools/migration/test_migration.py               # the migration tools' rules; no game data needed
python3 -I tools/migration/committed.py check              # the committed baked assets against tools/migration/outputs/
python3 -I tools/status/status.py                          # where the renderer stands (docs/map.md); reads the issues through gh
python3 -I tools/status/test_status.py                     # the status summary's rules; no game data or network needed
python3 -I tools/audio/test_viewer_without_bake.py          # the viewer never waits on the sound bake; needs the fork and a JDK
```

A full render writes gigabytes of frames: every refresh of the replay, once it is hashed. Nothing reads them after the artifacts are made. `-Pcrforge.frames=<spec>` writes fewer, and changes nothing else: every refresh is still painted, read back and hashed. `<spec>` is `all` (the default), `none`, or a comma list of `every:N` (the ticks that are multiples of N) and tick numbers, each such tick written at its last refresh; `tools/validate/validate.sh` passes `every:10` to the gates it runs unless told otherwise.

The harness tasks read the committed art, sound and tables (`git lfs pull` first, on a clone made without git-lfs; they fail saying so otherwise). They also need:

- **crforge's built tables,** the committed `tables/<dataVersion>/` by default (16.635.3, named in [`version.properties`](version.properties)), or `-Pcrforge.gameTables=<dir>`.
- **An OpenGL context** for the harness. It uses a hidden window and asks for software GL.
- **Python 3, optionally,** for the version checks `:harness:test` and every harness task run first (`checkPins`, `checkCommitted`, `migrationTests`, `statusTests`: `python3` or `python` on `PATH`, or `-Pcrforge.python=<python>`). Without one they are skipped, each saying so, and `checkTables` still holds the tables to `version.properties`.

### The bake

The bakes are how the committed art and sound are made, and the only part that reads the raw game package. They are not run by any other task. They regenerate their committed folders in place (each clears its folder first), so `git status` shows what moved. They need:

- **The raw package** in `assets-src/`, or `-Pcrforge.xapk=<file>`.
- **Python with `tools/bake/requirements.txt`,** as `-Pcrforge.python=<python>`. The roster's bake takes about 2 minutes and 750 MB of memory, and writes about 700 MB to `plugin/baked/roster/`; its working files, about 2.2 GB, stay under `plugin/build/bake-work`. The HUD's bake (`:plugin:bakeHud`, which `:plugin:bake` also runs) adds about 50 seconds, peaks at about 440 MB of memory, and writes about 85 MB to `plugin/baked/hud/`.
- **For the 3D actors, `:plugin:bake3d`,** the same Python with `tools/bake/requirements-3d.txt` as well. It is apart from `:plugin:bake`. Its first run fetches the pinned glTF converter, [gltf-combiner](https://github.com/danila-schelkov/gltf-combiner), into `plugin/build/bake-work`, and checks it against `tools/bake/3d.lock.json`. Once the package is unpacked into `plugin/build/bake-work` (by it or another bake), it takes about 4 minutes, peaked at about 150 MB here (measured with fourteen of them), and writes about 20 MB to `plugin/baked/3d/`. Thirty-five actors are baked: `MinionGiant` ([`docs/findings/3d-first-actor.md`](docs/findings/3d-first-actor.md)), then `ElectroGiant_EV1`, `IceWizardHero` with its `IceWizardHeroFloatingCube`, `TombstoneHeroSkeleton` and `ValkyrieHero`, then `Ronin`, `GoblinHero`, `GoblinHero_Base` and `Goblin_dummy`, then `Giant_EV1`, `BerserkerHero`, `BerserkerHero_BearForm` and `BowlerHero`, then `WizardHero`, `MegaMinionHero` and `EliteArcherHero`, then `KnightHero`, `GiantHero`, `MusketeerHero`, `MiniPekkaHero` and `IceGolemiteHero`, then `AngryBarbarian_EV1`, `AngryBarbarian_EV1_2`, `BarbLogBarbarianHero` and `BarbLogBarbarianHeroNaked`, then `ElectroWizardHero`, then `DarkPrinceHero_Walking` and `DarkPrinceHero_Mount`, then `DarkPrinceHero` with the rhino its prefab hangs on a mount point, a rider drawn at its bone, as `BerserkerHero_BearForm` is with its alpha-blended bear mask, then `EliteArcherHero_Dummy`, `IceWizardHero_IceCube`, `TombstoneHero_visual_dummy` and `GoblinHero_Flag_Building`, whose IK point holds them unturned, and `WizardHero_air`, the hero Wizard in flight ([`docs/findings/3d-more-actors.md`](docs/findings/3d-more-actors.md)). The manifest also lists the rows whose prefab holds no model (`noModel`), which draw nothing but their bar. Without its folder the plugin says so once and draws the 3D forms as stand-ins.
- **For the sound, `:audio:bake`,** the same Python; its first run fetches the pinned decoder, [vgmstream](https://github.com/vgmstream/vgmstream) (Linux x86-64 only), into `audio/build`. The bakes stay on Linux or WSL; nothing else needs them.

After a bake whose output moved, `python3 -I tools/migration/committed.py write --only <bake>` writes its baseline entry from the committed folder; commit both.

`renderBattle`, `renderSlice`, `rosterSweep`, `renderActor`, `renderForms3d`, `renderRandom3d`, `renderSequences3d`, `renderWings3d`, `renderShield3d`, `renderProps3d`, `renderHeroes3d`, `renderDarkPrince3d` and `renderCardPlays` fail if the plugin changes the battle, or if the scenes stop matching the hash committed beside their traces under `traces/` (for the sweep, one file per battle in `traces/sweep.scenes/`). After reviewing a change that means to alter them, update the hash with `-Pcrforge.updateGolden`, or run the gate's update twin before it, `:harness:<gate>Update :harness:<gate>`: the twin writes the hash and the gate then holds it, each in its own fresh JVM, in one Gradle invocation. `:harness:writeRosterTraces` writes the roster's traces anew, which also changes those hashes, and `:harness:writeActorTrace` writes `traces/minion-giant.json`, `traces/3d-forms.json`, `traces/3d-random.json`, `traces/3d-sequences.json`, `traces/3d-wings.json`, `traces/3d-shield.json`, `traces/3d-props.json` and `traces/3d-heroes.json`, and `:harness:writeCardPlayTrace` writes `traces/card-plays.json`. `renderStills` runs the battle gate but holds its scenes to no hash. `:harness:test` plays every committed trace with no window, no bake and no sound, and fails if the host's tick path changes the battle or a second play gives another battle; `simTraces` writes each trace's simulation-trace hash. The gates, and what they leave unproven: [`docs/parity/gates.md`](docs/parity/gates.md).

`runWindow` plays the committed sound. `audioReplay` fails if the sound changes the battle or if the cues stop matching `traces/<trace>.cues.txt`; `-Pcrforge.updateGolden` writes them after a review, and `-Pcrforge.mixdown=<dir>` also writes the offline mix. What sounds and what does not: [`docs/parity/audio.md`](docs/parity/audio.md). A listening copy is in [`docs/renders/audio/`](docs/renders/audio/).

The viewer plays its sound through OpenAL (LWJGL's OpenAL Soft). On Windows OpenAL uses the system's audio device. On Linux and WSL, OpenAL Soft needs the PulseAudio client library (Ubuntu package `libpulse0`) to reach PulseAudio, which on WSL is WSLg's sound. Without it, on a WSL that has no other sound library either, OpenAL Soft opens no device and nothing is heard. The viewer says which it is in one line of its log, once the battle starts: `crforge-render: sound plays on OpenAL device "<name>"`, or `crforge-render: sound is off, and the battle plays on silent: <why>`, and then it plays on without sound. `audioDeviceCheck` prints the same and fails when sound is off. Both tasks have OpenAL Soft write its log to `harness/build/tmp/<task>/alsoft.log`, unless `ALSOFT_LOGFILE` is already set, and the line names the backend from it (`pulse`, `alsa`, `oss`) and each one that could not start.

## Contributing

Each change goes to `main` in its own pull request, through no-mistakes, validated once: the unit tests, plus only the scene gates, cue logs and bakes the change touches, each in a fresh JVM (`tools/validate/validate.sh`). Hashes, cue logs and renders a change leaves outdated are named in its pull request and on [#175](https://github.com/timtruthful/crforge-render/issues/175), the pending full regeneration, which `tools/validate/validate.sh full` runs on demand. The `staging` branch is retired. See [`docs/validation.md`](docs/validation.md).

## Credits

The sound's samples are decoded offline by vgmstream, copyright its authors under an ISC-style licence, run as a separate program and neither linked nor shipped. The game's banks were authored in FMOD Studio by Firelight Technologies Pty Ltd. The FMOD Engine is not used yet: on the free tier, its credit must read "FMOD Studio" and "Firelight Technologies Pty Ltd" (W-18).

The 3D actors' models and clips are converted from the game's `.glb` to standard glTF offline by gltf-combiner (danila-schelkov), under GPL-3.0, at a pinned commit: it runs as its own process at bake time and is neither linked, vendored nor shipped. Nothing in this repository imports it.
