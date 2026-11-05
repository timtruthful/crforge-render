# crforge-render

A private, tick-perfect audiovisual renderer for the [crforge](https://github.com/voonhous/crforge) Clash Royale battle simulator. It presents exactly what the simulation computes — frame- and tick-accurate — using real game art, animation, and sound. crforge itself receives a generic rendering/animation/sound **plugin system** (its current visualizer becomes the built-in default); this repo is the asset-backed plugin that implements it.

See [`vision.md`](vision.md) for the contract every change answers to.

## This repo is the system of record

Everything we learn is tracked here, deliberately, with provenance:

- **`docs/findings/`** — what we found, per research area, each tagged `Known` / `Believed` / `Unknown` with the evidence (command, file, or table).
- **`docs/provenance/`** — where every rendering/animation/sound decision came from: the exact asset file, table row, `libg` location, or crforge `file:line`, plus the game version it was derived on. This is the derivation map, and it doubles as the **version-migration ledger** — when an asset or table changes, we can see exactly what downstream depends on it.

A finding is not done until its provenance is recorded. This is why the project is kept separate and private: it is a growing, auditable map of how real-game presentation maps onto crforge's simulation.

## Assets

The renderer's **processed** assets — the sprites, models, and audio the plugin actually loads — **are committed here** (large binaries via **git-lfs**), so a clone is directly usable without re-deriving them from the findings. They are reproducible build outputs: a committed, deterministic pipeline regenerates them from the raw source for a given game version, and re-runs for newer versions (see `vision.md`, principle 10).

The **raw** upstream game package is **not** committed — it is the source, not what the renderer loads. The xapk and the native lib live locally under `assets-src/`, git-ignored (`.gitignore` excludes `/assets-src/` and `*.xapk`/`*.apk`/`*.obb`). Committed renderer assets live under `assets/` and are tracked via git-lfs (install `git-lfs` before any assets are committed).

## Layout

```
vision.md            the contract
docs/findings/       findings per area (Known/Believed/Unknown + evidence)
docs/provenance/     source -> decision ledger, versioned
docs/parity/         the living list of what is and is not matched
docs/renders/        rendered output of a run, for looking at
plugin/              the renderer plugin (ServiceLoader, libGDX)
harness/             plays a replay through crforge's real host, offscreen, to PNG
traces/              the fixed replay, and the hash its scenes must keep
tools/bake/          bakes a unit's art from the raw package, against a lock
tools/render/        makes the viewable artifacts from a harness run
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

Needs JDK 21 (`JAVA_HOME`), and a checkout of the crforge fork at `../crforge-fork`, or named with `-Pcrforge.fork=<dir>` or `CRFORGE_FORK`. It is an included build, so Gradle writes its build output into that checkout.

```
./gradlew :plugin:test                 # no game data or display needed
./gradlew :harness:renderSlice -Pcrforge.renderOut=<dir>
./gradlew :harness:runWindow           # crforge's replay viewer, drawn by the plugin
python3 -I tools/render/make_artifacts.py <dir> <artifacts dir>
```

The last three need more:

- **The raw package** in `assets-src/`, or `-Pcrforge.xapk=<file>`.
- **Python with `tools/bake/requirements.txt`,** as `-Pcrforge.python=<python>`. The bake is not run by `:plugin:test`, and its output stays under `plugin/build/`: for this slice no baked art is committed, so a clone cannot draw until it bakes (`docs/parity/README.md`, `committed-assets`).
- **crforge's built tables,** `~/.crforge/tables/16.635.3` by default, or `-Pcrforge.gameTables=<dir>`.
- **An OpenGL context** for the harness. It uses a hidden window and asks for software GL.

`renderSlice` fails if the plugin changes the battle, or if the scenes stop matching `traces/archer-duel.scenes.sha256`. After reviewing a change that means to alter them, update the hash with `-Pcrforge.updateGolden`.
