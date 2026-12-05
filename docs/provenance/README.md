# Provenance

The derivation map: where every rendering, animation, and sound decision comes from. This is the audit trail and the version-migration ledger. When an asset or table changes between game versions, a diff against these entries shows exactly what must be re-checked.

## Entry format

Provenance lives in per-area files (e.g. `units.md`, `sounds.md`, `effects.md`). Each entry records one decision and its source(s):

```
### <decision-id>: <short decision>
- decision: what the renderer does (e.g. "Archer attack plays clip `archer1_attack1_1`").
- source: one or more of
    - asset:   <path inside the assets archive>            (e.g. asset: sc/chr_archer.sc, clip 14)
    - table:   <csv/scdb table>:<row/key>                  (e.g. table: effects.json:ArcherDeploy)
    - libg:    <symbol or offset + what it showed>         (code read; say what question it answered)
    - crforge: <path:line>                                 (crforge source relied on)
- version: <game data version this was derived on>         (e.g. 16.635.3)
- method: how it was extracted/verified (tool, command).
- confidence: Known | Believed.
- notes: caveats, open questions, links to findings.
```

## Rules

- No decision without a source. If a decision rests on a code read, cite the `libg` location and state which question it answered — never paste engine addresses or disassembly into tracked files (mirror crforge's own rule).
- Record the game version on every entry; entries are version-scoped.
- A migration is a diff: when bumping the game version, re-run the extraction, diff against these entries, and update the ones whose sources changed.

## Index

(Per-area provenance files are added as research lands. The items go in the order of their file names, a blank line between each, so two files added or changed by pull requests in flight together touch different lines: [`../validation.md`](../validation.md), "Shared result files, and pull requests in flight together".)

- [`3d-first-actor.md`](3d-first-actor.md) — the first 3D actor: its row, prefab, ASM and remapping, the locked offline converter, clips by frame, the face, the camera's rotation order checked by aim, the offscreen route and lift, and its trace.

- [`3d-more-actors.md`](3d-more-actors.md) — the 3D actors after the first: the census of every 3D row against the bake's gates, several meshes on one skin, the face from the rest pose's left and right joints, the material override and blend mode gates, a frame-less marker, and the forms' trace; then the `Random`, `Selector` and `Sequence` states read in client 16.402.20, and the Random forms' trace; then the attack sequences' trace and the evolved Giant's refusal by the battle core; then the hero Wizard's trace.

- [`3d-pipeline.md`](3d-pipeline.md) — W-17: how 3D assets connect, shader requirements and compositing evidence.

- [`area-scale.md`](area-scale.md) — issue #173: an area's `ScaledEffect` parts drawn at the art's scale, as 16.402.20's area graphics give the run no radius.

- [`attack-clips.md`](attack-clips.md) — issue #105: the attacking branch's clip slots, `ResetHitTimerWhenNoTarget`'s switch, when the held step is let go, the loader's order, the frame rules read but not drawn, why the evolved Baby Dragon shows `attack1`, and what the Mighty Miner's out-of-bounds read reads.

- [`audio-fmod.md`](audio-fmod.md) — W-18: how FMOD banks are played, and from which runtime.

- [`audio.md`](audio.md) — the audio build: the bank walk, the decoder, each sound's rule and the game version it was read on, and the cue gate.

- [`character-shadow.md`](character-shadow.md) — character shadows: the columns, the matrix, the layer, the half-size target and its colour.

- [`coverage-inventory.md`](coverage-inventory.md) — W-11: which assets each card form needs, and the milestone counts.

- [`dash-leap.md`](dash-leap.md) — issues #170, #135: the dash wind-up filter, the dash's held effect, the run variant and its label-driven frames, and the headless cue path's dash moments; with #172's `VisualHitSpeed` timing in [`attack-clips.md`](attack-clips.md) (`attack-clips-009`).

- [`data-triggers.md`](data-triggers.md) — W-06: what asset data alone decides about triggers.

- [`deploy.md`](deploy.md) — issue #96: the drop clip's column, slot and start, and the deploy timer's clip, rows, frames and play.

- [`effects-composition.md`](effects-composition.md) — W-16: effect components, layer order, emitter rules and 3D particle reach.

- [`effects.md`](effects.md) — W-22 step 4 part 2: effect moments read from code, particle rules, the effects bake, stream and hook.

- [`event-emission.md`](event-emission.md) — W-05: bounded code read of how clips, directions and effects are triggered.

- [`hiding-buildings.md`](hiding-buildings.md) — how a building that hides is drawn: the Tesla's reproduction on the committed traces, the client's frame rule from a `libg` code read of 16.402.20, the hide counter stepped again from crforge's `HideHandler`, and the bake's two columns.

- [`hud.md`](hud.md) — the HUD's clips, health bar rows, text fields and fonts, from the asset files, and how the client drives them, from a `libg` code read of 16.402.20.

- [`presentation-seam.md`](presentation-seam.md) — W-01: the visualizer's sim inputs and hazards, sourced from crforge code.

- [`projectile-pose.md`](projectile-pose.md) — how a projectile is turned, lifted, framed and shadowed, and how a shot meets a flyer: the client's pose rule from a `libg` code read of 16.402.20, the sim's height and aim from crforge source, and the projectile table census.

- [`sc-decode-prototype.md`](sc-decode-prototype.md) — W-15: `.sc`/`.sctx` layouts, the test units, and how clips are timed.

- [`sim-events.md`](sim-events.md) — which simulation signals drive presentation (W-02).

- [`state-clips.md`](state-clips.md) — issue #135: which clip slot each battle state shows, from a `libg` read of 16.402.20's character graphics update, with crforge's state as the client's logic state plus one.

- [`tower-visuals.md`](tower-visuals.md) — issue #32: which towers are baked, a tower troop's top, the King's clip controller and shot effect, and the ground's water shader.

- [`version-migration.md`](version-migration.md) — W-10: crforge's migration mechanisms and the XAPK sha analysis, sourced from crforge code, fingerprints and `assets.scdb`.

- [`version-move-17456.md`](version-move-17456.md) — the move to data 17.456.261206: the renamed card tables, single-quoted rows, the chaos rows left out, 3D `.sctx` textures and their colour space, the converter re-pin, the CDN-assembled package, the buffs' `Damage` tables, the Royal Chef's cooking as its selection's action, the ledger's re-check, the battle music's playlist of mode 1, and the gaps left (first-attack AnimStates, new cards).

- [`version-rehearsal.md`](version-rehearsal.md) — W-21: the rehearsal's runs and baseline (one file per bake since #222), the ledger join, the version constants, and the `16.635.` version lines read as 16.635.3.

- [`w20-gates.md`](w20-gates.md) — W-20: the parity and determinism gates, every committed trace held to the battle alone and to itself in crforge's conformance observation ([`../parity/gates.md`](../parity/gates.md)).

- [`w22-arena-towers.md`](w22-arena-towers.md) — W-22 step 4: the arena default and layout, the fitted camera, paint order, the towers' clips, the King and the ruins

- [`w22-first-slice.md`](w22-first-slice.md) — W-22 first slice: the Archer bake, clip timing, facing, placement, stand-ins and gates.

- [`w22-roster.md`](w22-roster.md) — W-22 step 4 part 1: the 2D roster's walk and bake, clip choice, nested clocks, blends, projectile and area effect poses, the trace-seeded stream, and the traces.
