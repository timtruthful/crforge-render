# Vision

A tick-perfect audiovisual layer for the crforge Clash Royale battle simulator.
It renders exactly what the simulation computes — nothing more, nothing less — using real game art, animation, and sound, so that watching the renderer is watching the simulation.

This file is the high-level contract. Every plan, ticket, review, and change answers to it. When evidence demands, this vision is revised deliberately rather than quietly worked around.

## What we are building

Two parts, cleanly separated:

1. **A rendering / animation / sound plugin system in crforge.** Generic and asset-agnostic. crforge's *current* visual behavior becomes the built-in default plugin, so existing users see no change. The system exposes a stable API for alternative presentation layers.
2. **A renderer plugin (`crforge-render`).** Implements that API with real Clash Royale visuals, animations, and sound derived from game assets. It is a separate, swappable plugin and remains private.

## Principles

1. **100% parity with the simulation.** The visual layer never alters, reinterprets, predicts, or diverges from simulation state. It only presents what the sim produced. Any divergence between what the sim computed and what is shown is a bug, not an artistic choice.
2. **Tick-perfect and deterministic.** Visuals, animations, and sound are driven by the simulation's tick clock. The same simulation trace always produces the same output, so results are reproducible and regression-testable.
3. **Faithful to the real game.** Art, animation timing, and audio match the actual game's presentation. Fidelity is measured against the real thing, not against convenience.
4. **Track known things; never hand-wave.** Parity items, known discrepancies, approximations, and open unknowns are recorded explicitly in a living list. A gap that is known and tracked is acceptable; a gap that is silently approximated is not. If a specific card or effect cannot be worked out from the available evidence, record it as a **known, tracked parity gap** — explicitly not-yet-matched — rather than leaving it an open unknown or guessing it. Known-and-tracked is outside full parity but is a documented state, not a mystery, and each one carries what we do know and what is missing.
5. **Read code to understand the mechanisms; judgment over hard rules.** The renderer's content comes from the game's art, animation, and audio assets. To drive them correctly, read as much game code as is useful to understand the *presentation mechanisms* — how visual and sound events are emitted, timed, and triggered from state. Use your own judgment on how far to go; there is no hard restriction on reading code for this. The goal is not the game's mechanics or logic — crforge already simulates those — only how the game turns simulation state into what the player sees and hears.
6. **Clean open-core boundary.** The plugin system is generic enough that crforge's default plugin and the real-asset renderer are peers behind the same API. No real-game asset, and nothing private, leaks into the open plugin system.
7. **Versionable across game releases.** Assets, animations, and audio are tied to a game version, and there is a defined path to migrate the renderer to a newer game version as the game updates — mirroring how crforge already handles version migration on the simulation side. Version boundaries are explicit, and a version bump is a tracked, reproducible step, not a manual re-derivation.
8. **Revisable by evidence.** New findings may rework plans, tickets, and this vision. Changing the map is expected, not a failure — but changes are explicit and recorded.
9. **Findings and their provenance are tracked in the repo.** This repo is the system of record for everything we learn. Every rendering, animation, and sound decision records where it came from — the exact asset file, table row, `libg` location, or crforge source — committed here, not kept as scratch notes. This derivation map is a first-class deliverable: it makes the mapping auditable, and it is the ledger that drives version migration, because when an asset or table changes we can see exactly what downstream depends on it.
10. **The renderer's assets are committed, and reproducible.** This is a private repo, so the processed assets the plugin loads are committed here (large binaries via git-lfs): a clone is directly usable, no re-deriving from findings. The raw upstream game package is not committed — it is the source. Committed assets are reproducible build outputs: a committed, deterministic pipeline regenerates them from the raw source for a given game version, and is re-runnable against newer versions for migration (how much changes depends on the version gap). Nothing game-derived leaks into the open plugin system (principle 6); this repo stays private precisely so it can hold usable assets.

## Definition of done (high level)


- crforge ships a plugin system; its default plugin reproduces today's behavior at full parity, verified.
- `crforge-render` presents a real battle trace with real assets, tick-aligned to the simulation.
- A tracked parity/known-gaps list exists and is honest about what is and isn't matched.
- Given one simulation trace, output is reproducible run to run.
- There is a defined, reproducible path to migrate the renderer to a newer game version, aligned with crforge's own version-migration approach.
- Findings and their provenance live committed in this repo as a derivation map (source → decision), auditable and usable as the version-migration ledger.
- The renderer's assets are committed (large binaries via git-lfs) so a clone is directly usable, and are regenerable from the raw source by a committed, deterministic pipeline (this version, and re-runnable for newer ones).
