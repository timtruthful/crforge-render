# Moving the renderer to a new game version

The runbook for a game-version move (map W-21). It mirrors crforge's own move
([`findings/version-migration.md`](findings/version-migration.md), W-10): one version under work,
locks that name every input, refusal on anything else, a reviewed diff, and a tagged retirement.
It was rehearsed on 16.635.3 on 2026-11-10 by moving the version onto itself. A move onto the same
version cannot exercise every step, so the steps that did not run are marked **not rehearsed**:
they are written from crforge's procedure and this repository's code, not from a run. The results,
and what did not reproduce, are in [`findings/version-rehearsal.md`](findings/version-rehearsal.md).

The version under work is data **16.635.3** (content sha `dae6c6cc…`), from
`Clash Royale_160635007.xapk` (client 16.635.7, Believed), with rules read from client code
**16.402.20**.

## What pins a version

| Input | Pinned by | Checked by |
|---|---|---|
| The raw package's files that each bake reads | `sources` in [`tools/bake/roster.lock.json`](../tools/bake/roster.lock.json) (620 files), [`hud.lock.json`](../tools/bake/hud.lock.json) (367), [`effects.lock.json`](../tools/bake/effects.lock.json) (400), [`3d.lock.json`](../tools/bake/3d.lock.json) (316): the first 16 hex digits of each file's SHA-256. [`tools/audio/audio.lock.json`](../tools/audio/audio.lock.json) (222): SHA-1 | Each bake, before it writes anything. Another package is refused, naming the files that differ |
| The 2D forms | `formCounts` in `roster.lock.json` | The roster bake |
| The sound's output | `output_sha256` in `audio.lock.json` | The audio bake |
| Every bake's output, file by file | [`tools/migration/outputs.json`](../tools/migration/outputs.json) | `tools/migration/rehearse.py` only. Neither the bakes nor staging read it (`output-baseline` in [`parity/README.md`](parity/README.md)) |
| The sound decoder | `decoder` in `audio.lock.json`: vgmstream r2168 by SHA-256 | The audio bake, as it fetches it |
| The 3D bake's glTF converter | `converter` in `3d.lock.json`: gltf-combiner `ca6f0bb` by the SHA-256 of its source archive, with its modules in [`tools/bake/requirements-3d.txt`](../tools/bake/requirements-3d.txt) | The 3D bake, as it fetches it. `rehearse.py` does not run the 3D bake yet (`3d-migration`) |
| The bake's Python modules | [`tools/bake/requirements.txt`](../tools/bake/requirements.txt), and `environment` in `outputs.json` | `rehearse.py` reports a different environment. Nothing refuses one |
| crforge's tables | The folder name `~/.crforge/tables/16.635.3` (`harness/build.gradle.kts`). Its `build.properties` names `content_sha`, `data_version` and `client_version` | crforge refuses a trace whose `content_sha` is not the tables' (VM-04). Nothing checks the tables against the renderer's locks (`tables-pin`) |
| The traces | `content_sha` in each of the 27 files under [`traces/`](../traces/) | crforge, as above |
| Client-bound files (`.shader`, `settings.csv`; VM-12) | Nothing. No bake reads one yet | Nothing (`client-files-pin`) |
| Client code | The ledger's `libg` entries name 16.402.20 | By hand: a new capture, re-read (the client note atop [`parity/effects.md`](parity/effects.md), `audio-version-gap` in [`parity/audio.md`](parity/audio.md)) |

The version string also sits in code, and a move changes each one by hand (`version-constants`):

| File | What |
|---|---|
| `tools/bake/bake_roster.py` | `DATA_VERSION`, `INNER_APK` |
| `tools/bake/bake_hud.py`, `tools/audio/bake_audio.py` | `split_3.apk`, written out |
| `plugin/build.gradle.kts` | the four output folders `crforge-render/16.635.3` (the 3D bake's among them), and the default package name |
| `plugin/src/main/java/crforgerender/ArtLibrary.java` | `ROOT` |
| `audio/build.gradle.kts`, `audio/src/main/java/crforgerender/audio/AudioManifest.java` | `crforge-render-audio/16.635.3`, the default package name |
| `harness/build.gradle.kts` | the tables' default folder |
| `harness/src/main/java/crforgerender/harness/RosterSheet.java`, `WriteRosterTraces.java` | `/crforge-render/16.635.3/roster.json` |
| `run.sh` | `DATA_VERSION`, `XAPK_NAME` |
| `tools/staging/validate.sh` | `XAPK_NAME`, the default package name |
| `README.md`, `docs/staging.md` | the tables' folder and the package's name |

`git grep -n -E "16\.635|160635007|split_3"` outside `docs/`, `traces/` and the locks lists them.

## The tools

```
python3 -I tools/migration/rehearse.py --xapk <package> --python <bake python> --scratch <dir>
python3 -I tools/migration/ledger.py diff <old listing> <new listing>
python3 -I tools/migration/ledger.py deps <path>...
python3 -I tools/migration/ledger.py index
python3 -I tools/migration/test_migration.py
```

- **`rehearse.py`** runs the four bakes one at a time, as the Gradle `bake` tasks run them, from the
  committed locks, into `<scratch>`. It hashes every file each one writes, holds them to
  `outputs.json`, keeps each bake's manifest and log in `<scratch>`, and deletes the output. It
  exits 1 on any refusal or difference, listing each output file that changed, was added or was
  removed, and says when a bake's scripts or lock changed since the baseline was written. All four
  take about 9 minutes and at most about 0.9 GB of memory. `--write-baseline` writes
  `outputs.json` from the run instead, and `--only` and `--keep` narrow and keep a run.
- **`ledger.py`** joins a listing to the provenance ledger. A listing is a lock or a content
  fingerprint (`fingerprint.json`). For each changed, added or removed file it names the bakes
  whose lock holds it and every `docs/provenance/` entry whose `asset:` or `table:` lines cite it,
  then lists the entries to re-check, each with the version it was derived on. Matching is by path
  text, and loose on purpose: it over-reports rather than miss an entry. `index` lists every locked
  file the same way, then the entries that cite no game file, which no file diff can reach.

Scratch output goes outside the repository. Run nothing else heavy alongside a bake.

## Before a move: the rehearsal

Run this on the current version first. A move starts only from a pipeline that reproduces.

1. `python3 -I tools/migration/rehearse.py --xapk <package> --python <bake python> --scratch <dir>`.
   Every bake must say `identical to the baseline`. If one differs and its scripts or lock changed
   since the baseline, a merged change moved the output without refreshing the baseline: review
   that change, then `--write-baseline` on a clean checkout of it. If one differs and nothing
   changed, the pipeline does not reproduce: stop, and track it.
2. `python3 -I tools/migration/test_migration.py`, and the bake's own tests (`README.md`).
3. Delete `<dir>`.

## The move, step by step

crforge moves first. The renderer moves to a version crforge already plays: its lock names it, its
tables build for it, and the fork carries it. A newer version existing does not move the renderer
(VM-02).

1. **Branch.** One version under work. Note the old version's last commit for step 12.
2. **The new package.** Put it in `assets-src/` (never committed). Its content sha in CDN form
   should equal the one crforge's lock names, computed locally as in VM-08. **Not rehearsed:** no
   tool computes it yet (`package-identity`).
3. **The tables.** Build crforge's tables for the new version (`./run.sh` explains how, or
   `:tables:dataVersionTables` in the fork), and check that `build.properties` names the content
   sha of step 2. **Not rehearsed**, as the version did not move.
4. **The estimate.** Diff the two content fingerprints, old and new, through the ledger:
   `ledger.py diff <old fingerprint> <new fingerprint>`. It lists the files that moved, the bakes
   and entries each one reaches, and the files no bake reads and no entry cites. Rehearsed on
   16.635.3 → 16.635.8 and 16.402.22 → 16.635.3 (the findings). A fingerprint does not list
   `assets.scdb`'s rows: diff them by row too (VM-10). **Not rehearsed** here: no tool does the
   row diff yet (`scdb-row-diff`).
5. **The version constants.** Change each place in the table above, in one commit. **Not
   rehearsed**: the version did not change.
6. **The new locks.** Run each bake with its lock-writing flag, one at a time, into scratch:
   `bake_roster.py`, `bake_hud.py`, `bake_effects.py` with `--write-lock`, and `bake_audio.py` with
   `--update-lock`, each with `--xapk`, `--lock`, `--work` and `--out` as the Gradle tasks pass
   them. A bake that refuses a form it does not read (an unknown blend, pixel type or `.sc`
   version, a mask) is a finding: record it as a tracked gap, or teach the bake the form with its
   provenance, and never let it pass unread. `formCounts` moving is expected, and is reviewed in
   step 7. **Not rehearsed**: on the same package, `--write-lock` rewrites the same values.
7. **The source diff.** For each lock, `git show HEAD:<lock> > <scratch>/old.json`, then
   `ledger.py diff <scratch>/old.json <lock>`. This is the authoritative list of files whose
   change reaches a bake, with every entry to re-check. Commit the locks with it in the
   description. Rehearsed on the unchanged locks: all four diffs are empty, as they should be.
8. **The output diff.** `rehearse.py` against the old baseline lists every baked file that
   changed, was added or was removed. Look at the changed art and listen to the changed sound.
   Then `rehearse.py --write-baseline`, and commit `outputs.json`.
9. **The ledger.** Re-check each entry from steps 4 and 7 against the new data. Where it still
   holds, update its `version:` line. Where it does not, change the decision and its source, and
   the code with it. An entry that rests on `libg` stays marked with the client version it was read
   on: it is re-read only from a new capture, and until then the rule is approximated for the new
   data. Entries no file reaches (`ledger.py index`, the last list) are re-read when the client
   version or crforge moves. **Not rehearsed**: no file moved, so no entry was due.
10. **The parity rows.** Update every row in [`parity/`](parity/) whose entries moved, and the
    "Game version for all entries" lines. Nothing becomes `matched` without its reference. **Not
    rehearsed**, as step 9.
11. **The traces and the gates.** The traces carry the old `content_sha`, and crforge refuses
    them on new tables. Write them again on the new tables (`:harness:writeTrace`,
    `:harness:writeRosterTraces`). The scene hashes and cue logs then change, and staging owns
    them: the PR goes to `staging`, whose validation regenerates and confirms them
    ([`staging.md`](staging.md)). A behaviour change that the bump reveals goes in its own change,
    after the bump, as crforge does (#734, #737, #748, #749). **Not rehearsed**: renders and scene
    hashes are staging's.
12. **The retirement.** Tag the old version's last commit, `v<old data version>`, so it stays
    buildable, as crforge does (VM-05). **Not rehearsed**: tagging is the captain's call.

## What a move cannot check

- **Fidelity.** A diff shows change, not correctness: no recording of the real client exists
  (W-07, W-08 parked).
- **Presentation inside a client range.** Art and sound change between data versions of one
  client (16.635.3 → 16.635.8 moved banks and `music.csv`), so a same-range move is still a move.
- **At run time.** The plugin cannot tell which data a battle was built on: `BattleStart` names no
  data version (`version-lock`).
