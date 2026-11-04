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
assets-src/          local-only, git-ignored game assets
```
