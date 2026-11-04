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

- W-02 — [`events-the-sim-does-not-expose.md`](events-the-sim-does-not-expose.md) — per presentation moment, what `BattleFrame` plus `WorldObserver` offer: attack phase and release, universal death and inert action rows are missing, and all are exposable read-only. Static reading on crforge `4256de7`, data 16.635.3.
- W-06 — [`data-triggers.md`](data-triggers.md) — the asset data settles what plays (94 effect columns, no broken names) but not clip selection or tick timing, and 276 sounds and 549 effects have no data trigger. Data only, no code read; client 16.635.7.
- W-05 — [`event-emission.md`](event-emission.md) — attack clips are scheduled backwards so `action_frame` lands on the attack period's end; direction, clip slots and footsteps are answered too, while crown triggers, z-order and most effect moments stay open. Code read on client 16.402.20 only (the supplied `libg-readable` copy is still encrypted), checked against 16.635 data.
