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

- W-02 — `events-the-sim-does-not-expose.md` — the sim's missing presentation events (attack phase/release, universal death, inert action rows); all exposable read-only. _(pending import from research)_
