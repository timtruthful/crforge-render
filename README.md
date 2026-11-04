# crforge-render

A private, tick-perfect audiovisual renderer for the [crforge](https://github.com/voonhous/crforge) Clash Royale battle simulator. It presents exactly what the simulation computes — frame- and tick-accurate — using real game art, animation, and sound. crforge itself receives a generic rendering/animation/sound **plugin system** (its current visualizer becomes the built-in default); this repo is the asset-backed plugin that implements it.

See [`vision.md`](vision.md) for the contract every change answers to.

## This repo is the system of record

Everything we learn is tracked here, deliberately, with provenance:

- **`docs/findings/`** — what we found, per research area, each tagged `Known` / `Believed` / `Unknown` with the evidence (command, file, or table).
- **`docs/provenance/`** — where every rendering/animation/sound decision came from: the exact asset file, table row, `libg` location, or crforge `file:line`, plus the game version it was derived on. This is the derivation map, and it doubles as the **version-migration ledger** — when an asset or table changes, we can see exactly what downstream depends on it.

A finding is not done until its provenance is recorded. This is why the project is kept separate and private: it is a growing, auditable map of how real-game presentation maps onto crforge's simulation.

## What is not here

Game assets are never committed (`.gitignore` excludes `/assets-src/` and APK/xapk files). The xapk and the readable native lib live under `assets-src/` locally, untracked.

## Layout

```
vision.md            the contract
docs/findings/       findings per area (Known/Believed/Unknown + evidence)
docs/provenance/     source -> decision ledger, versioned
assets-src/          local-only, git-ignored game assets
```
