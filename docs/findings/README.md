# Findings

One document per research area (or per map ticket). Each finding states what was established and tags its confidence, so a reader knows what is proven versus inferred.

## Rules

- Tag every claim: **Known** (ran or read it directly), **Believed** (inference), **Unknown** (open).
- Back each Known claim with evidence: the command run, the file read (`path:line`), or the table/row.
- Every finding that drives a rendering/animation/sound decision links to a provenance entry in `../provenance/` — no decision without a recorded source.
- State the game version the finding was derived on; findings are version-scoped.
- Reuse before redoing: cite prior work (e.g. the crforge reference or earlier findings) rather than repeating it, and re-verify anything carried from an older game build.

## Index

(Findings are added here as research lands. Each row: area — doc — one-line conclusion.)

- W-01 — [`presentation-seam.md`](presentation-seam.md) — the visualizer's sim inputs, each classed read-only or mutable; four live channels must not cross the API (`EntityView.grid`, `Inputs.world`, screen session queries, raw `WorldObserver`), and render frames are not ticks.
- W-02 — [`events-the-sim-does-not-expose.md`](events-the-sim-does-not-expose.md) — per presentation moment, what `BattleFrame` plus `WorldObserver` offer: attack phase and release, universal death and inert action rows are missing, and all are exposable read-only. Static reading on crforge `4256de7`, data 16.635.3.
- W-06 — [`data-triggers.md`](data-triggers.md) — the asset data settles what plays (94 effect columns, no broken names) but not clip selection or tick timing, and 276 sounds and 549 effects have no data trigger. Data only, no code read; client 16.635.7.
- W-11 — [`coverage-inventory.md`](coverage-inventory.md) — of 186 playable forms, 162 are 2D, 23 mixed and 1 3D; all heroes but only 4 of 45 evolutions and 2 base cards need 3D. Assets are counted per milestone: 1,566 files in all, and 6 `.sc`, 7 `.sctx` and 9 banks for the first slice. Client 16.635.7, crforge `4256de7`.
- W-18 — [`audio-fmod.md`](audio-fmod.md) — use the FMOD Studio runtime, subject to an unrun PCM-reproducibility experiment: NRT, seed, LWJGL binding and non-commercial EULA terms all exist, but no source promises reproducible output; the 638 `.ogg` are emotes. Client 16.635.7.
- W-10 — [`version-migration.md`](version-migration.md) — crforge's lock, local build, stamp, refusal and review discipline carry over; references, shared rules across data, file-level diffing and a single complete source do not. The XAPK is data 16.635.3 byte for byte: its sha differs only by listing form.
- W-05 — [`event-emission.md`](event-emission.md) — attack clips are scheduled backwards so `action_frame` lands on the attack period's end; direction, clip slots and footsteps are answered too, crown call sites, 14 ordered draw layers and logic-fired effects are also established, and what remains is 12 tracked gaps (notably the base sort key and projectile, damage and death effect moments). Code read on client 16.402.20 only (the supplied `libg-readable` copy is still encrypted), checked against 16.635 data.
- W-17 — [`3d-pipeline.md`](3d-pipeline.md) — one hero draws from game data alone: prefab, FLA2 model, ASM and readable GLSL connect fully, and material is specified but unproven. Compositing is feasible through an orthographic offscreen actor; scale and pass order remain Unknown. `cam_in_battle` is not the hero camera. Client 16.635.7.
- W-15 — [`sc-decode-prototype.md`](sc-decode-prototype.md) — Archer and Boss Bandit decode and render deterministically, but nothing was compared with the real client; about half of unit files nest clips, and those run on history-dependent per-instance clocks that need a W-13 rule. No Java or GPU path was run. Client 16.635.7; playback read on an older `libg`.
- W-16 — [`effects-composition.md`](effects-composition.md) — 2D effects are timed components drawn into 14 fixed layers, and emitters are data-defined spawners; 3D `MovieClipEmitterData` is reached only through scenes, 27 of 1,683 from battle. Order inside a layer, firing moments and the 3D runtime stay tracked gaps. Client 16.635.7; code read on 16.402.20 only.
- W-22 — [`first-slice-render.md`](first-slice-render.md) — the path sim, plugin API, libGDX, pixels works end to end for one Archer, with `action_frame` on all 8 arrows of the trace and the battle unchanged by the plugin; everything else is a stand-in, nothing is compared with the real game, and the API needs a share of the tick at `present`. Client 16.635.7.
- W-22 — [`roster-2d.md`](roster-2d.md) — all 162 2D forms are baked and draw from fixed traces, 302 of 304 rows seen in battle with the parity and determinism gates holding; nothing is compared with the real game, and effects, towers, arena, HUD and audio are still absent.
- HUD — [`hud.md`](hud.md) — asset files plus a `libg` code read of 16.402.20: `sc/ui.sc` holds the HUD's clips and bars, the two fonts its numbers use are shipped under the names its text fields give, and the code read gives the layout, clock, multiplier and bar rules. The renderer draws them; the stage's size, the arena's fit and the hand's placement are unread, and nothing is compared with the real game.
- Projectile pose — [`projectile-pose.md`](projectile-pose.md) — a `libg` code read of 16.402.20 gives the client's rule: frames follow the flight's slope rather than looping, `use360Frames` art turns 90 or 270 degrees past the heading, height comes from the sim and shows at half its value on screen, growing the art, and the shadow lies on the ground under it. The renderer takes height from `EntityFrame.height` and the heading from aim minus position, and lifts flyers by the same half, so a shot meets its flying target. The rule is unconfirmed on this build and nothing is compared with the real game. Code read on client 16.402.20; art, tables and sim 16.635.3, crforge `b2c663a9`.
- W-22 — [`arena-towers.md`](arena-towers.md) — the real arena and towers draw from the battle's ticks; a fitted camera lays the ground's grid on the tile map
