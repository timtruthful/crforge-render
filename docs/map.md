# Map

Where the renderer is going, the phases on the way, and what done means for each. This page stays high level, so it is changed only when a phase starts, ends or changes scope, each time in its own commit that says why ([`../vision.md`](../vision.md), principle 8). How far each phase has got lives in the parity list and the issues, not here, and the generated status below sums them up.

## Destination

The [vision's](../vision.md) definition of done:

- crforge ships a presentation plugin system, and its built-in default plugin reproduces today's visualizer, verified.
- `crforge-render` presents a real battle trace with the real game's art, animation and sound, tick-aligned to the simulation.
- The parity list is honest about what is and is not matched.
- One trace gives the same output on every run.
- A defined, reproducible path moves the renderer to a newer game version.
- Findings and their provenance are committed here, as the derivation map and the version-move ledger.
- The renderer's assets are committed, and a committed, deterministic pipeline regenerates them.

## How work is tracked

| What | Where | Holds |
|---|---|---|
| The map | this page | Destination, phases, what done means. No progress, no counts |
| Phases | one [GitHub milestone](https://github.com/timtruthful/crforge-render/milestones) per phase, named as below | The open issues of the phase |
| Fidelity | [`parity/`](parity/README.md) | Every subject and its state against the game. The record of every gap, with or without an issue |
| Work to pick | [GitHub issues](https://github.com/timtruthful/crforge-render/issues), titled `fm: …` | Bugs, and the gaps and enhancements we mean to pick next |
| Status | `python3 -I tools/status/status.py` | Generated: rows by state, open issues by milestone and label, and the link checks |

The rules:

- **Every open issue is in one milestone**, the phase whose "done" it holds back. An issue that several phases wait on, such as a field of the presentation API that 2D, effects and sound all need, goes to the plugin system.
- **Bugs come first.** A bug, where the renderer or its tooling does not do what its code, its docs or its parity row say it does, is labelled `bug` and fixed before the work of any phase, whichever milestone it is in.
- **Issues are filed sparingly.** The parity list already records every gap. An issue is for a gap that is clearly worth picking next; a small one waits in the list until the important issues are done.
- **A fidelity issue and its row name each other.** An issue for a gap where the renderer looks or sounds unlike the game carries the `gaps` label and a `Parity:` line naming its rows, and each row names the issue. Bugs and product or engineering issues carry labels and a milestone but no row. The rule's detail: [`parity/README.md`](parity/README.md), "Issues".
- **Labels** say the area: `rendering`, `effects`, `hud`, `audio`, `assets`, `platform`, and `gaps`, `bug` or `enhancement` for the kind.
- **The status is generated on demand.** `tools/status/status.py` is optional per pull request: one that adds, closes or relinks issues or parity rows carries its output, and the full validation prints it ([`validation.md`](validation.md)).
- **Pending work has an issue.** What a change leaves pending gets an `fm:` issue with labels and a milestone; a scene hash, cue log or render it leaves outdated is named in its pull request and on [#175](https://github.com/timtruthful/crforge-render/issues/175), the pending full regeneration.

## When a phase is done

Each phase below says what it covers. A phase is done when:

- none of its parity rows is `placeholder` or `unknown`;
- each of its rows is `matched`, or stays `approximated` or `tracked-gap` only for a reason this repository cannot remove by itself: it needs a recording of the real game (the real-game comparison phase), code of a client newer than the one that can be read, a decision of the captain's, or it is permanent by W-13 (the client's own random choices);
- its milestone has no open issue.

The real-game comparison phase is the exception: it is done when its own entry below says so.

## Phases

Phases overlap: work goes on in several at once. States are `not started`, `under way`, `parked` (waiting on a decision) and `done`.

### Plugin system

**Under way.** crforge's side, on the fork (W-03 kept it there): the presentation API module, plugins found by `ServiceLoader`, today's visualizer as the built-in default held to golden traces captured before the change (W-04, W-09), and the gates that hold the battle untouched and the output reproducible (W-20, [`parity/gates.md`](parity/gates.md)). Also every value or moment the renderer waits on the API to tell, which the parity rows name where they need one.

Done when the API tells every value and moment a parity row waits on, or the row records why it cannot be told; the default plugin still matches its golden traces; and the W-20 gates hold on every committed trace. Whether the plugin system is offered upstream is the captain's call, outside this phase.

### 2D

**Under way.** The 2D roster's units and buildings, towers and their troops, the arena, the camera, projectiles and shadows: [`parity/README.md`](parity/README.md), "The roster's units" and "Everything around the unit", and per form [`parity/roster-2d.md`](parity/roster-2d.md).

Done when every 2D form of crforge's playable pool draws its own art, its clips chosen and timed by the client's rules, on every arena and tower a replay can name, under the general rule above.

### Effects

**Under way.** The 2D effects: what fires each effect column, particles, filters and tints, beams, and their order: [`parity/effects.md`](parity/effects.md).

Done when every effect the client plays in a battle plays at its moment, by its rule, under the general rule above.

### Sound

**Under way.** Every sound the client plays in a battle, on the tick clock, and the FMOD mix: [`parity/audio.md`](parity/audio.md).

Done when every battle sound fires at the client's moment and the mix is the game's (bus levels, modulators, effects), or what is left of it is a tracked gap under the general rule above. Running the FMOD Engine needs the captain's account (W-18).

### HUD

**Under way.** The clock, elixir, hand, crowns, banners, names and health bars: [`parity/README.md`](parity/README.md), "The HUD".

Done when everything the client shows on a replay's HUD is drawn by its rule, under the general rule above.

### 3D

**Under way.** The forms that need 3D (W-11, W-17): models, clips and ASM states, materials, lighting, shadows, and the 2D parts of mixed forms: [`parity/README.md`](parity/README.md), "The 3D actors".

Done when every form that needs 3D draws in 3D, none as a stand-in, with its states, effects and shadow, under the general rule above.

### Packaging and platform

**Under way.** Using the renderer: the baked assets committed under git-lfs so a clone runs with no game package, a clone that runs on Linux and on Windows, the bakes that regenerate the committed assets, the validation (`tools/validate/validate.sh`) and other tooling, and a downloadable plugin that any compatible crforge loads at launch ([#68](https://github.com/timtruthful/crforge-render/issues/68)): built by `:plugin:pluginJar` and run in the fork with `--plugin` on Linux, released as v0.1.0, not yet run on Windows (`plugin-file` in [`parity/README.md`](parity/README.md)).

Done when a clone of this repository and the fork runs the viewer with art and sound on Linux and Windows; a single plugin file, attached to a release, runs in a compatible crforge with nothing else from this repository; and every committed asset, 3D included, is held to what its bake reproduces.

### Version moves

**Under way.** Moving the renderer to a newer game version (W-10, W-21): locks, version pins, the ledger and a rehearsal, run by [`migration.md`](migration.md); [`parity/README.md`](parity/README.md), "Version moves".

Done when a real move to a newer game version has been made end to end by the runbook, every bake held to its baseline, and the runbook changed by what that move taught.

### Real-game comparison

**Parked.** Comparing the renderer with the real client on a known replay, in video and sound (W-07, W-08). No recording of the real client exists: making one needs a patched client, and the captain parked it (2026-11-04). Until then no parity row can be `matched` against the game on screen, and every row that says "not compared with the game" waits here.

Done when recordings of the real client exist for named replays, and every row waiting on a comparison has been compared and moved to `matched`, or records the difference measured.

## Out of scope

- Changing the simulation for the presentation's sake. A battle that looks wrong is reported as a simulation finding.
- Game modes crforge refuses: 2v2, event maps, Merge Tactics and its 3D units.
- Live play, networking, or connecting to the game's servers.
- Reimplementing the game's logic: crforge simulates it. Code is read for how the game presents what it simulates.
- Redistributing the game's assets outside this private repository.

## The first plan's tickets

The plan that started this work numbered its questions W-01 to W-22, and the findings still name them. Each one's result is in [`findings/README.md`](findings/README.md) or below:

| Ticket | Question | Where it stands |
|---|---|---|
| W-01, W-02 | What the visualizer takes from the battle, and what a renderer needs that it does not tell | [`findings/presentation-seam.md`](findings/presentation-seam.md), [`findings/events-the-sim-does-not-expose.md`](findings/events-the-sim-does-not-expose.md) |
| W-03 | Where the plugin system lives | Decided: on the fork, no upstream offer yet |
| W-04, W-09 | The presentation API, and today's visualizer as its default | Built on the fork: a read-only, tick-driven API module, `ServiceLoader`, golden traces |
| W-05, W-06 | How visual and sound events are fired, from code and from data | [`findings/event-emission.md`](findings/event-emission.md), [`findings/data-triggers.md`](findings/data-triggers.md) |
| W-07, W-08 | What a recording of the real game can establish, and making one | Parked: the real-game comparison phase |
| W-10, W-21 | How crforge moves versions, and the renderer's way to | [`findings/version-migration.md`](findings/version-migration.md), [`migration.md`](migration.md) |
| W-11 | Which cards need 2D, 3D and sound | [`findings/coverage-inventory.md`](findings/coverage-inventory.md) |
| W-12 | Which grey areas are allowed | Decided: reuse anything that helps the vision, `.shader` files and earlier `libg` notes included |
| W-13 | What tick-perfect and deterministic mean | Decided: tween only between true tick states; the presentation's randomness is a stream seeded from the trace, apart from the battle's |
| W-14 | The parity list's form | [`parity/README.md`](parity/README.md) |
| W-15, W-16, W-17, W-18 | Decoding `.sc`, composing effects, 3D, and FMOD | [`findings/sc-decode-prototype.md`](findings/sc-decode-prototype.md), [`findings/effects-composition.md`](findings/effects-composition.md), [`findings/3d-pipeline.md`](findings/3d-pipeline.md), [`findings/audio-fmod.md`](findings/audio-fmod.md) |
| W-19 | The render runtime | Decided: libGDX on the JVM, in the viewer's process |
| W-20 | How parity and determinism are proven | [`parity/gates.md`](parity/gates.md) |
| W-22 | The build order and first slice | The first slice, [`findings/first-slice-render.md`](findings/first-slice-render.md); the rest became the phases above |
