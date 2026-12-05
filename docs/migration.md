# Moving the renderer to a new game version

The runbook for a game-version move (map W-21). It mirrors crforge's own move
([`findings/version-migration.md`](findings/version-migration.md), W-10): one version under work,
locks that name every input, refusal on anything else, a reviewed diff, and a tagged retirement.
It was rehearsed on 16.635.3 on 2026-11-10 by moving the version onto itself
([`findings/version-rehearsal.md`](findings/version-rehearsal.md)), and **run** for the first real
move, 16.635.3 → 17.456.261206, on 2026-12-03
([`findings/version-move-17456.md`](findings/version-move-17456.md); what it changed:
[`versions/16.635.3-to-17.456.261206.md`](versions/16.635.3-to-17.456.261206.md)). The steps below
are written as that run did them, with its times.

The version under work is data **17.456.261206** (content sha `dacb419a…`), from
`clash-royale-cdn-17.456.261206.xapk`, assembled from the CDN, with rules read from client code
**16.402.20**, approximated for client 17.456 (`move-client-code`). 16.635.3 stays buildable at the
tag `v16.635.3`. The code names it in one place, [`version.properties`](../version.properties) at the
root (below).

## What pins a version

| Input | Pinned by | Checked by |
|---|---|---|
| The version under work | [`version.properties`](../version.properties): `dataVersion`, `contentSha` (CDN form), `package`, `innerApk` | Every lock names the same `dataVersion` ([`tools/migration/pins.py`](../tools/migration/pins.py), run before `:harness:test` and every harness task as `:harness:checkPins`, and by the full validation) |
| The package's identity | `contentSha` in `version.properties` | `pins.py check --xapk`: every file the package's own listing names matches it by SHA-1, and the listing in CDN form (VM-08) hashes to `contentSha`. The full validation runs it first ([`validation.md`](validation.md)) |
| The raw package's files that each bake reads | `sources` in [`tools/bake/roster.lock.json`](../tools/bake/roster.lock.json) (626 files), [`hud.lock.json`](../tools/bake/hud.lock.json) (367), [`effects.lock.json`](../tools/bake/effects.lock.json) (402), [`3d.lock.json`](../tools/bake/3d.lock.json) (347): the first 16 hex digits of each file's SHA-256. [`tools/audio/audio.lock.json`](../tools/audio/audio.lock.json) (274): SHA-1 | Each bake, before it writes anything. Another package is refused, naming the files that differ |
| The files no listing vouches for: the client-bound files (VM-12: 139 `.shader`, `settings.csv`, `level/starting_home.json`, `version.number`), the listing's own three (`fingerprint.json`, `.assetdbhash`, `build.tag`), and `assets.scdb` | [`tools/migration/package.lock.json`](../tools/migration/package.lock.json): by the first 16 hex digits of their SHA-256, whichever of these the package holds: from the CDN-assembled package, two files (`.assetdbhash`, `fingerprint.json`) and the database (`client-files-pin`). `.assetdbhash` stands for the database in CDN form, but how it is computed is Unknown (VM-08), so the database is pinned by its own hash | `pins.py check --xapk`, in the full validation. No bake reads a client-bound file yet |
| The 2D forms | `formCounts` in `roster.lock.json` | The roster bake |
| The sound's output | `output_sha256` in `audio.lock.json` | The audio bake |
| Every bake's output, file by file | [`tools/migration/outputs/`](../tools/migration/outputs/): one `<bake>.json` a bake, and `baseline.json` for the data version, package and modules | The full validation, with `rehearse.py --refresh` ([`validation.md`](validation.md)): a bake whose scripts, lock and modules are unchanged must reproduce it, and one whose scripts or lock changed has its entry rewritten for review. A change that moves a bake commits its entry, and its test step holds the bake with `rehearse.py --only` (`bake:<bake>`). Not the 3D bake (`3d-migration`) |
| The committed baked assets | `plugin/baked/{roster,hud,effects,3d}/crforge-render/<dataVersion>/` and `audio/baked/crforge-render-audio/<dataVersion>/` (git-lfs) | `committed.py check`, in `:harness:test` and in the full validation: each held bake's committed folder is its entry, `outputs/<bake>.json`, file by file, and its code sha is current. Not the 3D bake (`3d-migration`) |
| The sound decoder | `decoder` in `audio.lock.json`: vgmstream r2168 by SHA-256 | The audio bake, as it fetches it |
| The 3D bake's glTF converter | `converter` in `3d.lock.json`: gltf-combiner `b67189c` (since the move to 17.456.261206; `ca6f0bb` before) by the SHA-256 of its source archive, with its modules in [`tools/bake/requirements-3d.txt`](../tools/bake/requirements-3d.txt) | The 3D bake, as it fetches it. `rehearse.py` does not run the 3D bake yet (`3d-migration`) |
| The bake's Python modules | [`tools/bake/requirements.txt`](../tools/bake/requirements.txt), and `environment` in `outputs/baseline.json` | `rehearse.py` reports a different environment. Nothing refuses one |
| crforge's tables | Committed under `tables/<dataVersion>`, read there by default (`harness/build.gradle.kts`). Their `build.properties` names `content_sha`, `data_version` and `client_version` | `:harness:checkTables` (no Python) and `:harness:checkPins` (`pins.py check --tables`): `data_version` and `content_sha` must be `version.properties`'. crforge also refuses a trace whose `content_sha` is not the tables' (VM-04). `client_version` is crforge's label for the content set and is not compared |
| crforge itself | `crforge-data.lock` in the fork: `version` and `compatible` | `:harness:checkPins` (`pins.py check --fork`): the data version must be among `compatible`, a version crforge plays (VM-02) |
| The traces | `content_sha` in each of the 27 files under [`traces/`](../traces/) | crforge, as above |
| Client code | The ledger's `libg` entries name 16.402.20 | By hand: a new capture, re-read (the client note atop [`parity/effects.md`](parity/effects.md), `audio-version-gap` in [`parity/audio.md`](parity/audio.md)) |

### One place names the version

`version.properties` is read by everything that used to write the version out:

| Reader | What it takes |
|---|---|
| The root `build.gradle.kts` | All four keys, refusing a file that lacks one. It generates `GameVersion.DATA_VERSION` for `:plugin` (`crforgerender`) and `:audio` (`crforgerender.audio`) |
| `plugin/build.gradle.kts`, `audio/build.gradle.kts` | The committed baked folders `crforge-render/<dataVersion>` and `crforge-render-audio/<dataVersion>`, the default package `assets-src/<package>`, and the file as an input of every bake task |
| `ArtLibrary.ROOT`, `AudioManifest.ROOT`, the harness's `RosterSheet` and `WriteRosterTraces` | `GameVersion.DATA_VERSION` |
| `harness/build.gradle.kts` | The tables' default folder, and `checkPins` |
| `tools/bake/bake_roster.py` (and through it the HUD, effects and 3D bakes), `tools/audio/bake_audio.py` | `DATA_VERSION`, written into each lock with its lock-writing flag, and `INNER_APK` |
| `run.sh`, `tools/validate/validate.sh` | The data version and the package's name |

The Python readers are unit-tested (`VersionReaders` in `tools/migration/test_migration.py`: `pins.read_version`
and the bake's `read_version`, each against a temporary
`version.properties`). That no code writes the version out is checked by hand: at this change
`git grep -E '16\.635|160635007|split_3'` outside `docs/`, `traces/`, the locks and the tests
found none in code, and a version move should run it again. The docs, the traces, the locks and
the tests' own fixtures name the version on purpose: they record what was derived on it.

## The tools

```
python3 -I tools/migration/pins.py check [--xapk <package>] [--tables <dir>] [--fork <dir>]
python3 -I tools/migration/pins.py write-lock --xapk <package>
python3 -I tools/migration/rehearse.py --xapk <package> --python <bake python> --scratch <dir> [--refresh]
python3 -I tools/migration/ledger.py diff <old listing> <new listing>
python3 -I tools/migration/ledger.py scdb <old> <new>
python3 -I tools/migration/ledger.py deps <path>...
python3 -I tools/migration/ledger.py index
python3 -I tools/migration/cdn_package.py --content-sha <sha> --out <package> --work <dir>
python3 -I tools/migration/test_migration.py
```

- **`pins.py`** holds the version inputs to `version.properties`: every lock's `dataVersion`,
  crforge's tables (`--tables`), the fork's `crforge-data.lock` (`--fork`), and the package
  (`--xapk`): its files against its own listing, the listing in CDN form against `contentSha`, and
  the files no listing vouches for and `assets.scdb` against `package.lock.json`. With `--xapk` it
  copies the split to a temporary folder and takes about 20 seconds. `write-lock` writes
  `package.lock.json`, and refuses a package that is not the content `version.properties` names.

- **`rehearse.py`** runs the four bakes one at a time, as the Gradle `bake` tasks run them, from the
  committed locks, into `<scratch>`. It hashes every file each one writes, holds them to
  the baseline (`tools/migration/outputs/<bake>.json`), keeps each bake's manifest and log in `<scratch>`, and deletes the output. It
  exits 1 on any refusal or difference, listing each output file that changed, was added or was
  removed, and says when a bake's scripts or lock changed since the baseline was written. All four
  take about 9 minutes and at most about 0.9 GB of memory. `--write-baseline` writes
  those bakes' entries from the run instead, and `--only` and `--keep` narrow and keep a run.
  `--refresh` is the full validation's hold: a bake whose scripts, lock and pinned modules match the
  baseline's must reproduce it, or the run fails; a bake whose scripts or lock changed has its
  entry rewritten, listing each file that moved, for review in the diff of `tools/migration/outputs/`.
- **`cdn_package.py`** assembles a package from the game's CDN, for a version no client package
  is kept for. It fetches every file the content set's listing names (`<base>/<sha>/<path>`),
  checks each by SHA-1, and keeps them in `--work` so a stopped run can resume. It unpacks the
  CDN's `assets.scdb` container into the plain SQLite a package holds, and writes `.assetdbhash`
  from the listing's `assets.scdb` entry, which is the container's SHA-1 (VM-08). The CDN's
  listing goes in as `fingerprint.json`. The output is `<package>`, holding the split `innerApk`
  of `assets/<path>` entries, stored, with a fixed date, so the same content always gives the same
  bytes. A client package's client-bound files (the `.shader` files, `settings.csv`,
  `version.number`, `level/starting_home.json`) and `build.tag` are not on the CDN, so they are
  absent, and `package.lock.json` then pins none of them. No bake reads any of them.
  `pins.py check --xapk` holds the result to `contentSha` as it does a client package.

- **`ledger.py`** joins a listing to the provenance ledger. A listing is a lock or a content
  fingerprint (`fingerprint.json`). For each changed, added or removed file it names the bakes
  whose lock holds it and every `docs/provenance/` entry whose `asset:` or `table:` lines cite it,
  then lists the entries to re-check, each with the version it was derived on. Matching is by path
  text, and loose on purpose: it over-reports rather than miss an entry. `index` lists every locked
  file the same way, then the entries that cite no game file or database row, which no diff can
  reach. `scdb` diffs `assets.scdb` row by row (VM-10): each path's `meta` and `asset` fields,
  `meta.data` counted apart, joined to the entries whose `scdb:` or `assets.scdb` source lines
  name the row, then the entries to re-check and those that cite the database as a whole. Either
  side is a database, the CDN's `scdb` container (its XXH3 hash is not checked), a split or a
  package.

Scratch output goes outside the repository. Run nothing else heavy alongside a bake.

## Before a move: the rehearsal

Run this on the current version first. A move starts only from a pipeline that reproduces.

1. `python3 -I tools/migration/pins.py check --xapk <package> --tables <tables> --fork <fork>`.
   Every pin must hold.
2. `python3 -I tools/migration/rehearse.py --xapk <package> --python <bake python> --scratch <dir>`.
   Every bake must say `identical to the baseline`. A change that moves a bake's scripts or lock
   commits its new entry, so a difference here means, with nothing changed, that the pipeline
   does not reproduce: stop, and track it.
3. `python3 -I tools/migration/test_migration.py`, and the bake's own tests (`README.md`).
4. Delete `<dir>`.

## The move, step by step

crforge moves first. The renderer moves to a version crforge already plays: its lock names it, its
tables build for it, and the fork carries it. A newer version existing does not move the renderer
(VM-02).

1. **Branch.** One version under work. Tag the old version's last commit first, `v<old data
   version>` (step 12), so the move's pull request can name it.
2. **The new package.** Put it in `assets-src/` (never committed): a client package, or one
   assembled from the CDN by `cdn_package.py --content-sha <sha> --out <package> --work <dir>`.
   **Run** for 17.456.261206: 12,631 files, a 0.93 GB package, 13.5 minutes at 8 threads and
   180 MB. On a machine busy with other work give `--threads 3`: a stopped run resumes without
   fetching again what it has checked. Its content sha in CDN form must equal the one crforge's
   tables name: `pins.py check --xapk <new package>` checks it against `contentSha` once step 5
   names the version, and prints it in its refusal before then.
3. **The tables.** Build crforge's tables for the new version (`:tables:dataVersionTables` in the
   fork, or `./run.sh -Pcrforge.gameTables=~/.crforge/tables/<new version> -Pcrforge.assetSource=...`),
   copy them to `tables/<new dataVersion>/`, delete the old version's folder, and commit them. Their
   `build.properties` must name the content sha of step 2; `pins.py` checks it once step 5 names the
   version. **Run:** the fork's 17.456.261206 tables, from `~/.crforge/tables/17.456.261206`,
   naming `dacb419a…`, `client_version` 17.456.261206.
4. **The estimate.** Diff the two content fingerprints, old and new, through the ledger:
   `ledger.py diff <old fingerprint> <new fingerprint>`. It lists the files that moved, the bakes
   and entries each one reaches, and the files no bake reads and no entry cites. Rehearsed on
   16.635.3 → 16.635.8 and 16.402.22 → 16.635.3 (the findings). A fingerprint does not list
   `assets.scdb`'s rows, so diff them too: `ledger.py scdb <old package> <new package or CDN
   assets.scdb>`. **Rehearsed** on 16.635.3 → 16.635.8, the CDN's two databases: 2 rows changed
   (1 asset, 1 `meta.data` alone) and 2 added, VM-10's counts. **In the 17.456 run** the lock
   diffs of step 7 took this step's place, once the new locks were written, as they list only what
   a bake reads; `ledger.py scdb` was not run, and the 3D bake's output diff (step 8) stood for the
   rows it reads.
5. **The version.** Change `version.properties`, then write `package.lock.json` from the new
   package (`pins.py write-lock --xapk <package>`) and review its diff: a moved shader or
   `settings.csv` is client-bound, and matters once a bake reads it or the plugin ports a rule from it (`client-files-pin`). **Run:** from the CDN-assembled
   package it holds two files and the database, as the CDN serves no client-bound file.
6. **The new locks and outputs, one run each.** Run each bake once with its lock-writing flag,
   straight into its committed folder for the new version: `bake_roster.py`, `bake_hud.py`,
   `bake_effects.py` and `bake_3d.py` (with `--python`) with `--write-lock`, and `bake_audio.py`
   with `--update-lock`, each with `--xapk`, `--lock`, `--work` and `--out
   plugin/baked/<bake>/crforge-render/<new dataVersion>` (`audio/baked/crforge-render-audio/<new
   dataVersion>` for the sound). One at a time, and only with no other bake, sweep or Gradle job
   running, the load under 8 and at least 3 GB free; a guard that looks for a bake by its script's
   name must not run in a shell whose own command names it. A bake that refuses a form it does not
   read (an unknown blend, pixel type or `.sc` version, a mask) is a finding: record it as a
   tracked gap, or teach the bake the form with its provenance, and never let it pass unread. A
   bake that *reads* a changed form wrongly does not refuse, so step 8's review is what finds it.
   `formCounts` moving is expected. **Run** on 17.456.261206 (load 2 to 5): roster 3 to 4.5
   minutes and 1.0 GB; HUD 30 s, 0.5 GB; effects 50 s, 0.6 GB; 3D 3 minutes, 0.35 GB; sound 6 s and
   0.1 GB with its decoded samples kept in `--work` (several minutes without). The old way, a run
   into scratch, then the rehearsal, then the Gradle tasks, baked each version three times.
7. **The source diff.** For each lock, `git show HEAD:<lock> > <scratch>/old.json`, then
   `ledger.py diff <scratch>/old.json <lock>`. This is the authoritative list of files whose
   change reaches a bake, with every entry to re-check. Commit the locks with it in the
   description. **Run:** 308 changed files, 13 added and 8 removed for the roster's lock, 157
   entries reached over the five locks.
8. **The output diff.** Hold each new folder to the old version's baseline entry (`git show
   <old tag>:tools/migration/outputs/<bake>.json`, compared with `rehearse.compare` against
   `committed.committed_tree(<new folder>)`), and the 3D folder to the old one file by file. Read
   every changed file's values, not only the list: look at the changed art and listen to the changed
   sound. **In the 17.456 run this found what no refusal did:** a bake that dropped the Royal Chef's
   pancake, a sound bake that would have lost every damage buff's hit, a bar that moved, the
   battle music unplayed (`move-chef-cooking`, `move-buff-damage`, `move-battle-music`). Fix such a
   bake and run it again (step 6). Then delete the old version's folders (`git rm -r`), run
   `committed.py write --only roster,hud,effects,audio --python <bake python>` and `committed.py
   check`, and commit the folders under git-lfs with `tools/migration/outputs/`. The full
   validation's `rehearse.py --refresh` (step 11) then bakes each again and holds it to what is
   committed.
9. **The ledger.** Re-check each entry from steps 4 and 7 against the new data. Where it still
   holds, update its `version:` line. Where it does not, change the decision and its source, and
   the code with it. An entry that rests on `libg` stays marked with the client version it was read
   on: it is re-read only from a new capture, and until then the rule is approximated for the new
   data. Entries no file reaches (`ledger.py index`, the last list) are re-read when the client
   version or crforge moves. **Run:** each entry step 7 reached was held against step 8's reviewed
   diff; those whose decision moved were changed with their own provenance, and the rest carry
   `held on data <new version>` on their `version:` line (`move-recheck`).
10. **The parity rows.** Update every row in [`parity/`](parity/) whose entries moved, and the
    "Game version for all entries" lines. Nothing becomes `matched` without its reference. Then
    write what changed, tables, art, sound and battle, and which rows moved, as
    `docs/versions/<old>-to-<new>.md`, linked from the README.
11. **The traces and the gates.** The traces carry the old `content_sha`, and crforge refuses
    them on new tables. Write them again on the new tables (`:harness:writeTrace`,
    `:harness:writeRosterTraces`). The scene hashes and cue logs then change for every
    trace, so the bump touches every gate: it runs `tools/validate/validate.sh --update full`, and
    its pull request's test step holds what that wrote ([`validation.md`](validation.md)). A
    behaviour change that the bump reveals goes in its own change, after the bump, as crforge does
    (#734, #737, #748, #749). **Run:** `writeRosterTraces` took 13 minutes at 0.5 GB; a scripted
    battle the new numbers change plays differently (`sweep-01`).
12. **The retirement.** The old version's last commit is tagged `v<old data version>`, so it stays
    buildable, as crforge does (VM-05): done in step 1, `v16.635.3` at `de2dcbb`. A release of the
    new version follows the move's merge ([`release.md`](release.md)).

## What a move cannot check

- **Fidelity.** A diff shows change, not correctness: no recording of the real client exists
  (W-07, W-08 parked).
- **Presentation inside a client range.** Art and sound change between data versions of one
  client (16.635.3 → 16.635.8 moved banks and `music.csv`), so a same-range move is still a move.
- **At run time.** The plugin cannot tell which data a battle was built on: `BattleStart` names no
  data version (`version-lock`).
