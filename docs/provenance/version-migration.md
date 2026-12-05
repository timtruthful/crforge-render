# Provenance: version migration (W-10)

Derivation entries for [`../findings/version-migration.md`](../findings/version-migration.md). Each decision is an input handed to W-21 or W-04, not a settled migration path.

All entries share these fields unless they say otherwise:

- **version:** crforge `4256de7987cf977216c656db7725dd7e6b40425f`, lock `version=16.635.3`.
- **method:** source reading of the crforge reference clone. crforge was not built or run.
- **confidence:** Known.

Asset entries used `python3 -I` with `zipfile`, `hashlib` and `sqlite3`, plus `zstandard` to unpack the `scdb` containers, in a scratch directory outside this repo. The XAPK is `Clash Royale_160635007.xapk`. CDN files came from `https://game-assets.clashroyaleapp.com/<sha>/<path>`, the URL crforge names. No asset is committed.

Source paths are relative to the crforge root. `T/` is `tables/src/main/java/org/crforge/tables/`. `R/` is `tables/src/main/resources/org/crforge/tables/`. `K/` is `core/src/main/java/org/crforge/core/`. `D/` is `desktop/src/main/java/org/crforge/desktop/`.

### VM-01: Treat client version and data version as separate axes
- decision: the renderer's version model names both a client and a content set.
- source:
    - crforge: docs/game-versions.md:6
    - crforge: docs/game-versions.md:36
    - crforge: docs/game-versions.md:40-44
    - crforge: docs/compatibility.md:12-14
    - crforge: K/battle/data/GameVersions.java:17-22
- notes: crforge says its range rule is inferred, not shown from client code.

### VM-02: Mirror the lock and the one-version-under-work rule
- decision: a renderer lock names one version under work. A newer version existing does not move it.
- source:
    - crforge: crforge-data.lock:1-13
    - crforge: docs/game-versions.md:44
    - crforge: docs/game-tables.md:17-22
    - crforge: .github/workflows/build-and-test.yml:57-58

### VM-03: Mirror local builds, the content-addressed cache and the build stamp
- decision: decode on the user's machine from a named source, keep files by hash, and stamp decodes with their inputs.
- source:
    - crforge: T/AssetSource.java:19-25
    - crforge: T/AssetCache.java:30-32
    - crforge: T/AssetCache.java:64-74
    - crforge: T/AssetCache.java:89-105
    - crforge: T/TableBuild.java:54-58
    - crforge: T/TableBuild.java:102-110
    - crforge: docs/game-tables.md:57-62
    - crforge: docs/game-tables.md:75
    - crforge: docs/game-tables.md:80

### VM-04: Mirror refusal on content mismatch
- decision: refuse to present a trace on assets of another content sha, naming both.
- source:
    - crforge: K/battle/replay/ReplayCapture.java:24-28
    - crforge: K/battle/replay/ReplayScenario.java:1938
    - crforge: K/battle/replay/ReplayScenario.java:1972-1989
    - crforge: D/replay/ReplayFile.java:243-247
    - crforge: D/battle/DataVersions.java:237
    - crforge: D/battle/DataVersions.java:276-283
    - crforge: D/DesktopLauncher.java:476-480
    - crforge: conformance/src/main/java/org/crforge/conformance/ReferenceSuite.java:217-230
    - crforge: T/DataVersion.java:37-43
    - crforge: docs/game-tables.md:78

### VM-05: Mirror the bump's review step and tagged retirement
- decision: a bump ends in a reviewed diff, and a retired range stays at a tagged release.
- source:
    - crforge: conformance/README.md:230-242
    - crforge: docs/game-tables.md:96
    - crforge: docs/compatibility.md:46-48
    - crforge: K/battle/data/GameVersions.java:14-15
    - crforge: desktop/src/test/java/org/crforge/desktop/replay/ExampleReplayTest.java:60
    - crforge: conformance/reference-expectations/16.635.3.json
    - crforge: git tag `v16.402.17-range-16.402.12-16.402.20`, at `4b235e52`
    - crforge: git commits `51b5bd14` (#734), `b40c4a36` (#737), `cebf235a` (#748), `30f0688f` (#749)
- notes: the commit order comes from `git log --grep=16.635`.

### VM-06: A content sha is the SHA-1 of the concatenated file shas
- decision: the renderer may compute a content sha itself from a listing.
- source:
    - table: `<dae6c6cc…>/fingerprint.json`:`sha`, `files[].sha`
    - asset: split_3.apk `assets/fingerprint.json`:`sha`, `files[].sha`
- version: 16.635.3 and the XAPK listing; the XAPK's listing not re-checked on 17.456.261206 (`client-files-pin`)
- method: `sha1("".join(f["sha"] for f in files))` equals `sha` for both listings. Sorted shas, path-plus-sha and JSON forms did not match. Not tested on other versions' listings.

### VM-07: Treat the XAPK's data as 16.635.3
- decision: use the XAPK as a 16.635.3 asset source. It needs no version of its own.
- source:
    - asset: split_3.apk `assets/fingerprint.json` (sha `e48cc6ab70426e9836e01bb0e0fee0c3f039e7f8`, version `16.635.1`, 18,151 entries)
    - asset: split_3.apk `assets/build.tag` (`16_635_1`)
    - asset: split_3.apk `assets/.assetdbhash` (`2554d0eb161069c9103980d973af11bc5088f4bd`)
    - asset: split_3.apk `assets/assets.scdb` (SQLite, SHA-1 `26062e5ed7bce42bf75d2b31d251baf41afd81c4`)
    - asset: base.apk `AndroidManifest.xml` (holds `160635007`)
    - table: `<dae6c6cc…>/fingerprint.json` (version `16.635.3`, 11,467 entries, `assets.scdb` = `2554d0eb…`)
    - asset: CDN `<dae6c6cc…>/assets.scdb` (container, decompressed SHA-1 `26062e5e…`)
    - crforge: docs/game-versions.md:29-32
    - crforge: crforge-data.lock:11-13
- version: 16.635.3; the XAPK not re-checked on 17.456.261206 (`client-files-pin`)
- method: compared listings path by path. Hashed every listed file in the APK (11,466 match, 0 mismatch). Compared `meta` joined to `asset` rows between the APK and CDN databases (0 differences), and whole-database SHA-1. Matched 6,685 listed `.json` shas to row `data` SHA-1 (all match). `legacy_vfx/effects.json`, `legacy_vfx/emitters.json` and `supercell_id_config.json` are real files, counted in the 11,466.
- notes: mapping `160635007` to client 16.635.7 is Believed; the versionName was not read. `5ad888ef…` and `e48cc6ab…` return HTTP 403 from the CDN, so what `5ad888ef…` holds is Unknown.

### VM-08: Pin a normalized content sha
- decision: from an APK, compute the CDN-form sha locally and compare it to the lock.
- source:
    - asset: split_3.apk `assets/fingerprint.json`, `assets/.assetdbhash`
    - table: `<dae6c6cc…>/fingerprint.json`
- version: 16.635.3; a client package's listing not re-checked on 17.456.261206 (`client-files-pin`)
- method: keep the listing's entries with a file under `assets/`, prepend `{assets.scdb: .assetdbhash}`, and hash as in VM-06. The result is `dae6c6cc7e9126338da0c606e47e48a9ef80462c`, with the same entries and order as the CDN listing (path-sorted).
- notes: this was shown on one APK. How the `.assetdbhash` value is computed is Unknown, so it is trusted as given. Independent checking would need a database comparison such as VM-07's. It is not the SHA-1 of the database, the served container or the row shas.

### VM-09: Expect asset migration to be an incremental diff
- decision: base migration on a per-path fingerprint diff.
- source:
    - table: `97869d43e0745841430d11d7b4286ac0f8057363/fingerprint.json` (16.402.22, CDN label 16.426.25, 10,720 entries)
    - table: `dae6c6cc7e9126338da0c606e47e48a9ef80462c/fingerprint.json` (16.635.3, 11,467 entries)
    - table: `062a11e0500c03cc041f123413b1ef1846b539a4/fingerprint.json` (16.635.8, 11,469 entries)
- version: 16.402.22, 16.635.3, 16.635.8; held on data 17.456.261206 (`move-recheck`)
- method: path-keyed dict diff, grouped by extension and by `csv_logic`/`csv_client`. Reproduces the map's table.

### VM-10: Diff `assets.scdb` by row
- decision: a migration diff reads inside the database, including `meta.data`.
- source:
    - asset: CDN `<dae6c6cc…>/assets.scdb`
    - asset: CDN `<062a11e0…>/assets.scdb`
    - table: `assets.scdb`:`meta`, `asset`
    - crforge: T/AssetDatabase.java:40-44
- version: 16.635.3 → 16.635.8; held on data 17.456.261206 (`move-recheck`)
- method: compared type, uuid, `asset.data` SHA-1, `extref` and `format` per path, then `meta.data` separately. 1 changed asset, 2 added rows, 0 removed, and 1 `meta.data` difference.
- notes: not run on 16.402.22 → 16.635.3. Row data and format counts were read on 16.635.3.

### VM-11: Reuse crforge's built tables, and write separate raw readers
- decision: sim-linked rows come from crforge's built tables. Other readers are the renderer's own, ported with citations.
- source:
    - crforge: T/TableBuild.java:51
    - crforge: T/DataVersion.java:28
    - crforge: T/DataVersion.java:37-43
    - crforge: T/Fingerprint.java:23
    - crforge: T/AssetDatabase.java:46
    - crforge: T/AssetDatabase.java:92-139
    - crforge: T/GameFiles.java:43
    - crforge: T/GameFiles.java:53
    - crforge: T/GameFiles.java:61-68
    - crforge: T/GameFiles.java:143-175
    - crforge: T/TableExport.java:29
    - crforge: T/TableExport.java:52-55
    - crforge: T/TableExport.java:65-70
    - crforge: T/LoadModel.java:114-116
    - crforge: T/AssetSource.java:75
    - crforge: T/AssetSource.java:80
    - crforge: T/AssetCache.java:56
    - crforge: T/AssetCache.java:89
    - crforge: R/data-versions.json
    - crforge: R/schema/16.635.1.json:136
    - crforge: K/battle/data/GameTables.java:114
    - table: `characters.json`:`Archer`, from an existing local build of 16.402.21
- version: crforge as above. Column check on 16.402.21.
- confidence: Known for visibility and scope. Believed for the recommendation, and for the columns on 16.635.3.

### VM-12: Pin client-bound files as a second input
- decision: a renderer lock covers files that no listing covers, by their own hashes.
- source:
    - asset: split_3.apk `assets/**/*.shader` (139 files, none in either listing)
    - asset: split_3.apk `assets/settings.csv`, `assets/level/starting_home.json`, `assets/version.number`
    - table: `<dae6c6cc…>/fingerprint.json` (0 `.shader` entries)
- version: XAPK client 16.635.7 (Believed mapping), content 16.635.3; the client-bound files not re-checked on 17.456.261206 (`client-files-pin`)
- method: listed split_3.apk's `assets/` entries against both listings. 145 entries are in neither: 139 `.shader`, `build.tag`, `.assetdbhash`, `fingerprint.json`, and the three above.
- notes: `assets/version.number` holds a generic build file header and was not read further. That `sc3d` content needs the shaders is Believed, pending W-17.
