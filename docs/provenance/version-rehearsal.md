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
- notes: the bakes' own manifests already list output hashes, as 16-digit SHA-256 prefixes, but were not committed, so there was nothing to compare a run with before this. Holding the 2D bakes to the baseline inside the bakes, or in staging, would fail every change that moves their output until it refreshes the baseline. That choice is left open: `output-baseline` in the parity list.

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
- notes: `tools/bake/bake_roster.py` said a move changes its two constants and the lock alone. That was not so, and its comment now points at the runbook.

### rehearsal-version-lines: Read "16.635." as data 16.635.3
- decision: the 19 `version:` lines in `audio.md` (11) and `event-emission.md` (8) that ended `16.635.` now read `16.635.3`.
- source:
    - plugin: the files' own headers, which name the XAPK's listing, `e48cc6ab…`
    - finding: VM-07: that listing is data 16.635.3 byte for byte
- notes: the lines were a version family with a full stop after it. The ledger prints an entry's version line, and a family does not say which data an entry was checked on.
