# W-21: Rehearsing a game-version move

**Question.** Can the renderer's assets be moved to a new game version by replaying a written
procedure, and what in that procedure does not yet reproduce or is not yet pinned?

**Version.** Data 16.635.3 (content sha `dae6c6cc…`), from `Clash Royale_160635007.xapk`, client
16.635.7 (Believed, VM-07). Repository at `7122466`. Rehearsed 2026-11-10.

**Method.** The version was moved onto itself: every bake was re-run from the committed locks on
the committed package, twice, and held to a per-file baseline, with the tools now in
`tools/migration/`. Two real fingerprint diffs were joined to the ledger. Nothing was rendered, and
no scene hash was touched: those are staging's. **Known** means run or read directly. **Believed**
means inference.

**Outputs.** The runbook, [`../migration.md`](../migration.md). Provenance:
[`../provenance/version-rehearsal.md`](../provenance/version-rehearsal.md). Parity rows: "Version
moves" in [`../parity/README.md`](../parity/README.md).

## Conclusions

1. **Every bake reproduces 16.635.3 byte for byte from its lock (Known).** Two runs of the four
   bakes wrote the same 1,075 files, and `rehearse.py` matched a third run to the committed
   baseline.
2. **Before this, only the sound was held to its output (Known).** The 2D bakes hold their
   sources to their locks, but their output hashes were written only into manifests under
   `build/`. `tools/migration/outputs.json` now holds every file's hash. Nothing but
   `rehearse.py` reads it. (Since the follow-ups below, staging's validation holds it.)
3. **The ledger reaches every file the bakes read (Known), and over-reports (Believed).** All
   811 locked files are cited by at least one provenance entry. On 16.635.3 → 16.635.8 the join
   names 34 entries to re-check; on 16.402.22 → 16.635.3, 73.
4. **A same-range move still moves the 2D bakes' locks (Known).** 16.635.3 → 16.635.8 changes four
   `csv_logic` files that all three 2D locks hold, so those bakes refuse 16.635.8 until their locks
   are written again. Whether their output then changes is Unknown.
5. **The version is written in 14 files, and three pins are missing (Known).** The tables, the
   client-bound files and the package's own identity are not held to the renderer's locks.
   (Closed by the follow-ups below.)

## The bakes

| Bake | Files | Run 1 | Memory | Tree hash (first 16) | Run 2 | `rehearse.py` |
|---|---|---|---|---|---|---|
| roster | 308 | 5 min 22 s | 915 MB | `c73c4dcacdc97025` | identical | identical |
| HUD | 58 | 49 s | 440 MB | `5812ac3541d0003d` | identical | identical |
| effects | 92 | 1 min 49 s | 575 MB | `6e0b2d7b738e28c5` | identical | identical |
| audio | 617 | 1 min 18 s | 123 MB | `7263980bf7538d96` | (its lock) | identical |

- Each bake held its sources to its lock before writing: 620, 367, 400 and 222 files.
- The audio bake printed `output b4b3184834519c1d5ac2ccf5820d3d654f6a71638f7a64e5010e688eebc728e6`,
  its lock's `output_sha256`. Its first run is matched to its lock rather than to a second run.
- The roster's manifest says `fingerprintSha` `e48cc6ab…`, the package's own listing, and data
  16.635.3. The two are the same data (VM-07).
- About 1.1 GB is written in all. Each output was deleted once hashed.

## The ledger join

`ledger.py` reads 207 entries in 20 files, this rehearsal's own 5 among them. 110 cite a game file in an `asset:` or `table:` line,
as 115 distinct paths or patterns.

| Diff | Changed | Added | Removed | Reach a bake | Entries to re-check |
|---|---|---|---|---|---|
| 16.635.3 → 16.635.8 | 10 | 2 | 0 | 6 | 34 |
| 16.402.22 → 16.635.3 | 162 | 747 | 0 | 116 | 73 |

The counts equal VM-09's. In the same-range diff:

- `music.csv` and `clashroyale.strings.bank` reach the audio bake.
- `giant_ev1_spell.toml`, `mirror_ev1_spell.toml`, `spells_evolved.csv` and
  `wincon_202611_starter_decks.toml` reach the three 2D bakes. The 2D bakes hash every
  `csv_logic` file they parse, not only the rows they use, so a lock moves with any of them.
- `assets.scdb` reaches 8 entries, but its rows are not diffed (`scdb-row-diff`).
- `texts_patch.csv` is read by no bake and cited by no entry. The 16.402.22 diff has 16 such
  files, all UI or menu data.

The join is by path text. It over-reports: a `csv_logic/` entry is reached by any `csv_logic`
file, and the sound's bank entries by any bank. It cannot reach the 97 entries that cite only code
or prose. Those are re-read when the client or crforge moves (`ledger-reach`).

## What did not reproduce, or is not pinned

Nothing that was run failed to reproduce. What the rehearsal could not show:

| Gap | What is known | What is missing |
|---|---|---|
| `version-move` | Every step on one version | A move to another: new locks, tables, traces, tag |
| `output-baseline` | `rehearse.py` holds all four bakes to it | Neither the bakes nor staging read it, so it goes stale when a change moves an output (followed up: staging holds it) |
| `version-constants` | The 14 files are listed | The version is not read from one place. `hud.lock.json` has no `dataVersion` (followed up) |
| `tables-pin` | crforge's tables name their content sha | Nothing holds them to the renderer's locks (followed up) |
| `package-identity` | VM-08's normalization, by hand | No tool computes a package's CDN-form content sha (followed up) |
| `client-files-pin` | No bake reads one yet | Shaders and `settings.csv` are in no lock (followed up) |
| `scdb-row-diff` | VM-10's row diff, by hand | No tool (followed up) |
| `ledger-reach` | Every locked file is cited | 97 entries cite no file; `version:` lines are prose |

## The follow-ups (2026-11-11)

Issues #45, #46 and #47 closed the pins and the tools the rehearsal found missing. Provenance:
`rehearsal-version-file` to `rehearsal-scdb-rows`. No bake, render or scene hash was run for them.

- **One place names the version (Known).** `version.properties` holds the data version, its
  content sha, the package and the split. The build, the plugin, the harness, the bakes, `run.sh`
  and the staging script read it, every lock names its `dataVersion`, and the readers are unit-tested
  (no code named the version at this change, by `git grep`).
- **The tables and the fork are held to it (Known).** `:harness:checkPins` runs before the unit
  tests and every harness task, and refuses tables whose `build.properties` names another data
  version or content sha, and a fork that does not play the version.
- **The package's identity is computed (Known).** `pins.py` reproduces `dae6c6cc…` from the
  package, as VM-08 did by hand, after holding all 11,466 listed files to their SHA-1.
- **The client-bound files are locked (Known).** `package.lock.json` holds VM-12's 145 files no
  listing vouches for, and `assets.scdb`.
- **`assets.scdb` is diffed by row (Known).** `ledger.py scdb` gives VM-10's counts on the CDN's
  16.635.3 and 16.635.8 databases, and finds the package's database equal to the CDN's 16.635.3
  row for row.
- **Staging holds the bakes' output (not yet run).** Its validation runs `rehearse.py --refresh`:
  unchanged bakes must reproduce the baseline, and changed ones refresh it for review. The
  baseline is already stale against staging, so its first run rewrites every entry.

Also found and fixed:

- `bake_roster.py` said a move changes its two constants and the lock alone. It points at the
  runbook now.
- 19 `version:` lines in `provenance/audio.md` and `provenance/event-emission.md` read `16.635.`,
  a version family. Their files' headers name the 16.635.3 package, so they read `16.635.3` now.

## Not done

- No render, scene hash or cue gate ran: they are staging's, and a move hands them to it (runbook
  step 11).
- No real version was moved to. The 16.635.8 package is not on this machine, and its locks were not
  written.
- Fidelity: a byte-identical bake shows the pipeline is deterministic, not that it is right.
