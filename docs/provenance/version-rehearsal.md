# Provenance: the version-move rehearsal (W-21)

Derivation entries for [`../findings/version-rehearsal.md`](../findings/version-rehearsal.md) and the runbook, [`../migration.md`](../migration.md).

All entries share these fields unless they say otherwise:

- **version:** data 16.635.3, from `Clash Royale_160635007.xapk` (inner `split_3.apk`; client 16.635.7, Believed, VM-07). Repository at the rehearsal's base, `7122466`.
- **method:** the committed bakes run as `python -I` processes from the committed locks, one at a time, into a scratch folder outside the repository, with the bake Python of `tools/bake/requirements.txt` (Python 3.13.17, pillow 13.0.0, texture2ddecoder 1.0.6, zstandard 0.25.0). Outputs were hashed with SHA-256 per file and deleted.
- **confidence:** Known.

### rehearsal-run: The pipeline reproduces 16.635.3 from its locks
- decision: a move starts from a rehearsal that reproduces the current version; the runbook's step list is the one rehearsed.
- source:
    - plugin: every file the four locks hold, in `tools/bake/` and `tools/audio/`
    - crforge: `~/.crforge/tables/16.635.3/build.properties` (`content_sha=dae6c6cc7e9126338da0c606e47e48a9ef80462c`, `data_version=16.635.3`, `client_version=16.635.1`, `decoder=3`)
    - plugin: `content_sha` in each of the 27 trace files
- method: two full runs of the four bakes (2026-11-10), then `tools/migration/rehearse.py` against the baseline. Each bake held its sources to its lock and wrote nothing until they matched. The audio bake also held its output to `output_sha256`.
- notes: steps 2, 3, 6 and 12 of the runbook were not run, as the version did not move. The tables' `client_version` of 16.635.1 is crforge's label for the content set; the renderer's docs name the client 16.635.7.

### rehearsal-baseline: Hold every baked file to a committed per-file hash
- decision: commit each bake's per-file SHA-256 as `tools/migration/outputs.json`, with a hash of the scripts, lock and pinned modules that decide it, and compare in `rehearse.py` rather than in the bakes.
- source:
    - plugin: the bakes' outputs: `manifest.json` (roster), `hud-manifest.json`, `effects-manifest.json`, `audio-manifest.tsv` and the files beside them
    - plugin: `tools/bake/bake_roster.py`, `bake_hud.py`, `bake_effects.py`, `tools/audio/bake_audio.py`
- method: the per-file listings of the two runs were compared byte for byte (identical), and the baseline was written from them; `rehearse.py` then ran all four against it.
- notes: the bakes' own manifests already list output hashes, as 16-digit SHA-256 prefixes, but were not committed, so there was nothing to compare a run with before this. Holding the 2D bakes to the baseline inside the bakes, or in staging, would fail every change that moves their output until it refreshes the baseline. That choice was left open here, and is settled by `rehearsal-baseline-hold`.

### rehearsal-ledger: Join a listing diff to the ledger by path text
- decision: `tools/migration/ledger.py` reads the `asset:` and `table:` lines of `docs/provenance/*.md` as path patterns, and joins a lock or fingerprint diff to them and to the locks.
- source:
    - table: `<dae6c6cc…>/fingerprint.json` (16.635.3, 11,467 entries), `062a11e0500c03cc041f123413b1ef1846b539a4/fingerprint.json` (16.635.8, 11,469), `97869d43e0745841430d11d7b4286ac0f8057363/fingerprint.json` (16.402.22, labelled 16.426.25, 10,720)
    - plugin: the four locks, above
- method: the 16.635.3 fingerprint is crforge's cached copy; the other two were fetched from the CDN crforge names. Each listing's sha was reproduced as in VM-06. The tool's diff counts equal VM-09's: 10 changed and 2 added for 16.635.3 → 16.635.8; 162 changed, 747 added and 0 removed for 16.402.22 → 16.635.3.
- notes: matching is loose (`*` crosses `/`, a bare name matches in any folder, a folder matches below it), so it over-reports. An entry citing a file only in prose, or by `libg:` and `crforge:` alone, is not reached. 97 of 207 entries cite no game file.

### rehearsal-constants: The places a move edits by hand
- decision: the runbook lists each file that writes the version, the package name or the inner package's name.
- source:
    - plugin: `git grep -n -E "16\.635|160635007|split_3"` outside `docs/`, `traces/` and the locks, at `7122466`
- method: read each hit; test comments and docstrings were left out of the list.
- notes: `tools/bake/bake_roster.py` said a move changes its two constants and the lock alone. That was not so, and its comment now points at the runbook. Superseded by `rehearsal-version-file`: the list is gone, as the code reads the version from one file.

### rehearsal-version-lines: Read "16.635." as data 16.635.3
- decision: the 19 `version:` lines in `audio.md` (11) and `event-emission.md` (8) that ended `16.635.` now read `16.635.3`.
- source:
    - plugin: the files' own headers, which name the XAPK's listing, `e48cc6ab…`
    - finding: VM-07: that listing is data 16.635.3 byte for byte
- notes: the lines were a version family with a full stop after it. The ledger prints an entry's version line, and a family does not say which data an entry was checked on.

## The follow-ups: issues #45, #46 and #47 (2026-11-11)

These entries share the fields above, except: repository at staging `dc65bdb` plus this change; the package checks ran with Python 3.14.4's standard library; the CDN files were fetched from `https://game-assets.clashroyaleapp.com/`, the source crforge names (`AssetSource.GAME_CDN`). No bake, render or scene hash was run.

### rehearsal-version-file: Name the version under work in one file
- decision: `version.properties` at the repository root names `dataVersion`, `contentSha`, `package` and `innerApk`. The root build reads it and generates `GameVersion.DATA_VERSION` for `:plugin` and `:audio`; the module builds, the harness, the bakes, `run.sh` and the staging script read it. `hud.lock.json` and `audio.lock.json` now name `dataVersion`, and their writers write it.
- source:
    - plugin: the 14 files `rehearsal-constants` listed
    - plugin: `VersionReaders` in `tools/migration/test_migration.py`
- method: every hit of `rehearsal-constants`' search now reads the file; `VersionReaders` runs the readers against a temporary file, and `git grep -E '16\.635|160635007|split_3'` outside `docs/`, `traces/`, the locks and the tests found none in code at this change. `:plugin:test`, `:audio:test` and `:harness:test` pass on it.
- notes: the generated class is a compile-time constant, so a version move recompiles; the bakes take the file as a Gradle input, so a move re-runs them. The bake scripts' output does not depend on where the constants come from (Believed: not baked here; staging's `--refresh` hold checks it on its first run).

### rehearsal-pins: Hold the locks, the tables and the fork to the version
- decision: `tools/migration/pins.py check` holds every lock's and the baseline's `dataVersion`, the tables' `build.properties` (`data_version`, `content_sha`) and the fork's `crforge-data.lock` (`compatible`) to `version.properties`. `:harness:checkPins` runs it before `:harness:test` and every harness `JavaExec` task; staging runs it with the package as well.
- source:
    - crforge: `~/.crforge/tables/16.635.3/build.properties` (`content_sha=dae6c6cc7e9126338da0c606e47e48a9ef80462c`, `data_version=16.635.3`)
    - crforge: `crforge-data.lock` (`version=16.635.3`, `compatible=16.635.3`)
- method: run on this machine (all hold), and unit-tested against tables and a fork lock that differ.
- notes: `client_version=16.635.1` is crforge's label for the content set (`rehearsal-run`), not the client the package is, so it is not compared.

### rehearsal-package-identity: Compute the package's CDN-form content sha
- decision: `pins.py check --xapk` holds a package to `contentSha` as VM-08 does by hand, after holding every file the package's listing names, and holds, to its listed SHA-1.
- source:
    - asset: split_3.apk `assets/fingerprint.json` (18,151 entries, version 16.635.1, sha `e48cc6ab…`), `assets/.assetdbhash` (`2554d0eb161069c9103980d973af11bc5088f4bd`)
    - table: `<dae6c6cc…>/fingerprint.json`, crforge's cached copy (`~/.crforge/fingerprints/`)
- method: keep the 11,466 listing entries with a file under `assets/`, put `{assets.scdb: .assetdbhash}` first, and hash as VM-06. Result `dae6c6cc7e9126338da0c606e47e48a9ef80462c`, with the same paths in the same order as the CDN listing. All 11,466 files match their listed SHA-1. About 18 s with the split copied out.
- notes: how `.assetdbhash` is computed is Unknown (VM-08), so a package could carry another database under the same value; `rehearsal-client-files` pins the database by its own hash for that reason.

### rehearsal-client-files: Lock the files no listing vouches for
- decision: `tools/migration/package.lock.json` holds the first 16 hex digits of the SHA-256 of every file under the split's `assets/` that neither listing names, and of `assets.scdb`. `pins.py write-lock` writes it, refusing a package that is not `contentSha`.
- source:
    - asset: split_3.apk `assets/**` against `assets/fingerprint.json`
- method: 145 files: 139 `.shader`, `settings.csv`, `level/starting_home.json`, `version.number`, `fingerprint.json`, `.assetdbhash`, `build.tag`: VM-12's count. `assets.scdb` hashes to `1bac8864ece57cf1`, the value `effects-composition.md` records.
- notes: the set is computed, not listed by hand, so a move that adds a client-bound file shows it as added. No bake reads one yet.

### rehearsal-baseline-hold: Hold the bakes' output to the baseline on staging
- decision: the staging validation runs `rehearse.py --refresh` before its scene gates. A bake whose code sha (scripts, lock, `requirements.txt`, `version.properties`) and Python modules match the baseline must reproduce its files, or the gate fails. A bake whose code or modules changed has its entry rewritten from the run and its moved files listed, and staging commits `outputs.json` after review, as it does the scene hashes. Pull requests do not bake, so the hold cannot live in them, and holding inside each bake would refuse every change that moves output until someone with the package baked it.
- source:
    - plugin: `tools/migration/rehearse.py`, `tools/staging/validate.sh`, `docs/staging.md`
- method: unit tests of each case (`Rehearse` in `tools/migration/test_migration.py`). Not run on staging by this change.
- notes: the baseline is already stale against staging (the roster, effects and sound locks moved after it was written), and this change adds `version.properties` to every bake's code, so the first staging run rewrites all four entries; their files are listed in that run's log. A refresh is not confirmed by a second run; the next validation holds it. The 3D bake is not held (`3d-migration`).

### rehearsal-scdb-rows: Diff assets.scdb row by row, joined to the ledger
- decision: `ledger.py scdb <old> <new>` reads both databases' `meta` and `asset` tables and lists each path changed, added or removed, with the fields that moved (`meta.data` counted apart), joined to the entries whose `scdb:` or `assets.scdb` source lines name the row in backticks, then the entries that cite the database as a whole.
- source:
    - asset: CDN `<dae6c6cc…>/assets.scdb` (crforge's cache, `~/.crforge/assets/2554d0eb161069c9103980d973af11bc5088f4bd`)
    - asset: CDN `062a11e0500c03cc041f123413b1ef1846b539a4/assets.scdb` (16.635.8, 2,041,719 bytes)
    - asset: split_3.apk `assets/assets.scdb`
    - crforge: T/AssetDatabase.java (the container's layout)
- method: 16.635.3 → 16.635.8: 16,847 rows, then 16,849; `logic/autochess/character/barbarian/buff/barbarian_power_buff_flow` changed in `asset.data`; `soundbanks/music_competitive_mode_lobby` in `meta.data` alone; `soundbanks/music_arena_202611` and `soundbanks/music_lobby_general` added. VM-10's counts. No entry cites those rows; the 8 entries that cite the database as a whole are listed. The package's database against the CDN's 16.635.3 container: 16,847 rows, none differ (VM-07).
- notes: the container's XXH3 hash is not checked, as the standard library has no XXH3. A row named only by its asset type is not reached. Not run on 16.402.22 → 16.635.3.

### baseline-files: the bakes' baseline is one file per bake (#222)
- decision: the baseline `tools/migration/outputs.json` is split into the folder `tools/migration/outputs/`: each bake's entry (`code`, `files`, `tree`) in `<bake>.json`, and the data version, package and modules every entry was made with in `baseline.json`. `rehearse.load_baseline` reads the folder as the one dict the tools read before, and refuses a file that is no bake's entry; `committed.py write --only <bake>` and `rehearse.py --refresh` or `--write-baseline` rewrite only the entries they made, so a change that moves one bake's output rewrites that bake's file and no other. `effects.json` and `effects-manifest.json` stay one file each: every merge that moved the effects output also moved the bake's code sha, so the second of two such changes has to be baked again from the merged scripts whatever their layout.
- source:
    - repo: `tools/migration/rehearse.py` (`load_baseline`, `save_baseline`), `tools/migration/committed.py`, `tools/migration/pins.py` (`BASELINE`, now the header)
    - repo: `docs/validation.md`, "Shared result files, and pull requests in flight together"
- version: data 16.635.3
- method: the folder was written from `outputs.json` by `save_baseline` and read back equal to it; `committed.py check` and `pins.py check` pass on it, and `test_migration.py` (37 tests) holds the folder's reading, writing and refusals. No bake was run: no output moved.
- confidence: Known, for the committed folders on this branch.
