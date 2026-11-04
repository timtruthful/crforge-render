# W-10: How crforge migrates versions, and what the renderer should mirror

**Question.** Which of crforge's version-migration mechanisms carry over to asset migration, and which have no equivalent?

**Scope.** This establishes the mechanisms and the evidence for them. It does not decide the renderer's migration path; W-21 does. Recommendations below are inputs to W-21.

**Version.** crforge commit `4256de7987cf977216c656db7725dd7e6b40425f`, lock `version=16.635.3`. Assets: `Clash Royale_160635007.xapk`, plus the asset CDN fingerprints of 16.402.22, 16.635.3 and 16.635.8.

**Method.** crforge source reading, without a Gradle build. Python hashing, fingerprint diffs and SQLite queries over the XAPK and CDN files, in a scratch directory outside this repo. No game code was read. **Known** means run or read directly. **Believed** means inference.

**Citation root.** Paths are relative to the crforge root. Provenance: [`../provenance/version-migration.md`](../provenance/version-migration.md), entries `VM-01` to `VM-12`.

**Vision reference.** The ticket brief cites "vision principle 10". `vision.md` has nine principles. This finding answers to principles 7 (versionable) and 9 (provenance ledger), which carry that intent.

## Conclusions

1. **The XAPK's assets are data 16.635.3, byte for byte (Known).** The sha and label differ only because the APK lists its data in a different form. The XAPK reproduces `dae6c6cc…` exactly once that listing is normalized.
2. **A content sha is a hash of a listing, not of the bytes (Known).** Equal shas mean equal data. Different shas do not mean different data. crforge never meets this case, because it reads CDN listings only. The renderer's first asset source does meet it.
3. **Most of the sim-side discipline carries over directly (Believed):** one version under work, a lock, content-addressed files, a build stamp, refusal on mismatch, a review-required expectation diff, and tagged retirement.
4. **Four things have no equivalent:** a recorded reference to score against, the rule that a client range shares behaviour across data, file-level change detection inside the asset database, and a CDN that serves everything the renderer needs.
5. **Reuse crforge's built tables, not its readers (Known for the API, Believed for the advice).** The raw readers are package-private and read only part of what a renderer needs.

## How crforge migrates

### Two version axes (Known, `VM-01`)

- A **client version** owns the battle rules, the replay format and the client schema. A **data version** owns the numbers and rows (`docs/game-versions.md:40-44`).
- A required client update starts a new **client range**. Every data version served to that range shares its rules (`docs/compatibility.md:12-14`). crforge says this is inferred from how the game handles updates, not from comparing client code.
- Client version and data version are recorded as pairs per range, with the content sha as the identity (`docs/game-versions.md:6`, `:36`).

### The lock (Known, `VM-02`)

`crforge-data.lock` holds three values: the data repository `commit`, the `version` under work, and the `compatible` list that CI tests. CI fails when `version` is not in `compatible` (`.github/workflows/build-and-test.yml:57-58`). A newer row on the versions page only records that the data exists. It does not move the version under work (`docs/game-versions.md:44`).

### Tables built on the user's machine (Known, `VM-03`)

- The repository ships no game data. `AssetSource` reads a base URI laid out as `<sha>/fingerprint.json` and `<sha>/<path>` (`tables/.../AssetSource.java:19-25`). The CDN is never a default: it is used only when named (`:23-24`, `docs/game-tables.md:57-62`).
- `AssetCache` keeps each file under its SHA-1, so versions share files. It refuses a file that does not match its fingerprint (`AssetCache.java:30-32`, `:89-105`) and a fingerprint that names another sha (`:64-74`).
- `TableBuild` stamps each folder with data version, content sha, client version, decoder number and schema digest. It rebuilds when any of them changes (`TableBuild.java:102-110`, `:54-58`).
- The decoder is held byte for byte to the private data repository's tables (`docs/game-tables.md:80`, `TableBuildReferenceTest.java:30`).
- There is one client schema per client, not per data version (`docs/game-tables.md:28-38`).

### Refusal (Known, `VM-04`)

- A replay's capture block names its client version and content sha. Other tables' sha or data version is refused, naming both (`core/.../ReplayScenario.java:1938`, `:1972-1989`).
- A replay with no block plays with its data marked "assumed" (`desktop/.../ReplayFile.java:243-247`).
- The viewer switches to a built version with the replay's sha, or refuses: "it is not played on other data" (`desktop/.../DataVersions.java:237`, `:276-283`; `DesktopLauncher.java:476-480`).
- `ReferenceSuite.checkContent` refuses references and tables of different content (`ReferenceSuite.java:217-230`).
- The decoder refuses what it cannot read rather than read it another way (`docs/game-tables.md:78`). An unknown data version is refused too (`DataVersion.java:37-43`).

### The bump, and retiring a range (Known, `VM-05`)

The steps are in `conformance/README.md:230-242`:

1. Add the tables and references to the data repository, move the lock and let the core play the version (`GameVersions`).
2. List any replay format change, otherwise the version's replays are refused.
3. Run `updateReferenceExpectations`, and review `reference-expectations/<version>.json` with the change. Any moved outcome fails, a newly matching case included (`docs/game-tables.md:96`).
4. Regenerate the example replay. `ExampleReplayTest` fails until it matches.

On a required update, the old range leaves `compatible` and its expectation files go. Its last state stays playable at a tagged release, `v16.402.17-range-16.402.12-16.402.20` (`docs/compatibility.md:46-48`). Retiring a version means deleting its constant and fixing what stops compiling (`GameVersions.java:14-15`).

In the last range move, tables came first (#734), then the move to the new client and data (#737), then the replay reading (#748) and the example replay (#749). Behaviour fixes followed as separate changes.

## The XAPK sha mismatch, settled

The three numbers mean different things:

| Value | Where | Meaning |
|---|---|---|
| 16.635.7 | versionCode `160635007` in `AndroidManifest.xml` | The client. Mapping the code to 16.635.7 is Believed. The versionName was not read. |
| 16.635.1, `e48cc6ab…` | `assets/fingerprint.json`, and `assets/build.tag` = `16_635_1` | The label and sha of the listing packed into the APK |
| 16.635.3, `dae6c6cc…` | crforge's lock, and the CDN's fingerprint | The data set, in its CDN listing |

**The content sha is the SHA-1 of the file shas concatenated in list order, as lowercase hex (Known, `VM-06`).** This reproduces both `dae6c6cc…` and `e48cc6ab…` from their own listings.

**The two listings differ only in form (Known, `VM-07`):**

| Check | Result |
|---|---|
| Paths in both listings | 11,466, with 0 differing shas |
| XAPK files against its own listing | 11,466 match by SHA-1, 0 mismatch |
| APK listing only | 6,685 `.json` entries with no file. Each matches by SHA-1 the `data` of a database row with that path minus `.json` |
| CDN listing only | `assets.scdb`, value `2554d0eb…`, which equals the APK's `assets/.assetdbhash` |
| APK `assets.scdb` (plain SQLite) against the decompressed CDN container | Byte identical, SHA-1 `26062e5e…` |

**Normalization reproduces the CDN sha (Known, `VM-08`).** Drop the listing entries that have no file in the APK, prepend `assets.scdb` with the `.assetdbhash` value, and hash. The result is `dae6c6cc…`, with the same entries in the same order. This needs no network access.

So the XAPK needs no version of its own. It is a valid 16.635.3 asset source, and replays captured on `dae6c6cc…` match it.

**What this does not settle:**

- **Unknown:** what `5ad888ef…` (crforge's shipped data for client 16.635.1) contains, and how it relates to `e48cc6ab…`. Both return 403 from the CDN. Both may be APK-form listings, but this is not established.
- **Unknown:** how the value `2554d0eb…` is computed. It is not the SHA-1 of the database, the container or the 6,685 row shas. crforge also treats it as opaque (`AssetDatabase.java:36-38`).
- **For crforge's docs, not changed here:** `docs/game-versions.md:51` says to take the data version from the client's copy of the fingerprint. For this APK that gives 16.635.1, the same label as a different row's sha, though the page's own row for 16.635.7 says 16.635.3. The page's row matches the data this finding measured. Its rule does not work for a packed APK listing, and its statement that "the content sha identifies the data" holds in one direction only.

## Fingerprint churn, verified

The map's table is correct (Known, `VM-09`):

| From → to | Changed | Added | Removed |
|---|---|---|---|
| 16.402.22 → 16.635.3 (new range) | 162: 55 `.sctx`, 49 `.sc`, 38 `csv_logic`, 9 `csv_client`, 5 `.bank`, 2 `.json`, and 1 each of `.scdb`, `.toml`, `.ktx`, `.rmat` | 747: 317 `.sc`, 317 `.sctx`, 47 `.ogg`, 22 `.rmat`, 17 `.ktx`, 12 `.glb`, 8 `csv_logic`, 3 `.bank`, 2 `.png`, 2 `.csv` | 0 |
| 16.635.3 → 16.635.8 (same range) | 10: 4 `csv_logic`, 3 `.bank`, 2 `csv_client`, 1 `.scdb` | 2 `.bank` | 0 |
| XAPK listing → 16.635.3 | 0 | 1 `.scdb` | 6,685 `.json` (listing form, above) |

**This adds two points to the map:**

- **Presentation changes inside a range (Known).** 16.635.3 → 16.635.8 changes `soundbanks/clashroyale.bank` and `clashroyale.strings.bank`, `csv_client/music.csv` and others, and adds `music_arena_202611.bank`.
- **A file-level diff overstates or hides database changes (Known, `VM-10`).** `assets.scdb` shows as one changed file, and its bytes differ. Row by row, 16.635.3 → 16.635.8 has 1 changed asset (`logic/autochess/character/barbarian/buff/barbarian_power_buff_flow`, which is out of scope), 2 added soundbank rows, and 1 changed `meta.data` (`soundbanks/music_competitive_mode_lobby`). The 16,847 rows hold ASM data, prefab timelines and emitter data, so migration needs a row-level diff.

## Can `crforge-render` reuse the `tables` readers?

**As a built product, yes (Believed). As a library of readers, no (Known, `VM-11`).**

**What is public:** `TableBuild.build`, `DataVersion`, `ClientSchema`, `AssetSource` and `AssetCache`, plus `core`'s `GameTables.load` for reading the result.

**What is not public:**

- `Fingerprint`, `GameFiles`, `AssetDatabase`, `TableResolver`, `LoadModel`, `TableExport` and `ClientCsv` are package-private.
- `AssetSource.file` and `.fingerprint`, and `AssetCache.file` and `.fingerprint`, are package-private too.

**What the readers cover falls short for a renderer:**

- `GameFiles` reads only `csv_logic/`, `csv_client/`, `tilemaps/` and `data_manifest.toml` (`GameFiles.java:53`, `:61-68`). A schema-registered file outside those folders, such as `legacy_vfx/effects.json` (`schema/16.635.1.json:136`), is skipped as "not in the set" (`LoadModel.java:114-116`).
- Only 28 tables and `actions` are exported (`schema/16.635.1.json`, `export_tables`; `TableExport.java:65-70`). `sounds`, `music`, `animations` and `client_globals` are not among them.
- `AssetDatabase` exposes only the chaos-config data assets. It cannot return ASM, prefab or emitter rows.
- The XAPK does not fit as a source. `DataVersion.of` knows no `e48cc6ab…`, `AssetSource` expects the CDN layout, and `AssetDatabase.unpack` refuses plain SQLite because it has no `scdb` header (`AssetDatabase.java:93-95`).
- `data-versions.json` lacks 16.635.8, so a bump there waits for crforge.

**What the built tables do give:** exported rows keep every resolved column (`TableExport.java:52-55`). Archer's row in an existing 16.402.21 build has `FileName`, `BlueExportName`, `RedExportName`, `AttackStartEffect`, `DeathEffect`, `MoveEffect`, `SpawnEffect`, `ProjectileEffect` and `UseAnimator`. The same is Believed for 16.635.3, since no such build exists on this machine.

**Recommendation for W-21 and W-04:**

- Take sim-linked rows from crforge's built tables, with their resolved inheritance and matching `content_sha`. Do not reimplement `TableResolver`.
- Write the renderer's own readers for everything else, porting the small formats with a citation at each ported function: the LZMA framing (`GameFiles.java:143-175`) and the `scdb` container (`AssetDatabase.java:92-139`). crforge is Apache-2.0.
- Whether the renderer calls `TableBuild` directly or reads a folder crforge has built is an API question for W-04.

## What carries over

| crforge mechanism | Renderer equivalent | Verdict |
|---|---|---|
| One version under work | One asset version under work | Direct |
| `crforge-data.lock` | A renderer lock naming the content sha, data version and client | Direct |
| Built on the user's machine, nothing shipped, no default CDN | Decode from a named local source, with assets never committed | Direct. Also required by vision principle 6 |
| SHA-1-addressed cache, shared across versions | The same. At 12 files between 16.635.3 and 16.635.8, this is cheap | Direct |
| `build.properties` stamp | Stamp each decode with content sha, client and decoder version | Direct |
| Refuse on sha mismatch, name both sides | Refuse a trace whose content sha differs from the assets | Direct |
| Switch to a built version with the replay's sha | Keep several decoded sets and pick by sha | Direct |
| "Assumed" for a replay with no capture block | The same: show it as assumed, and record it | Direct |
| Refuse unread forms | Refuse unknown `.sc` versions, `FLA2` shapes and unmapped rows, and track them | Direct |
| Review-required expectation files | Review a presentation-hash and ledger diff | Adapted: see below |
| `compatible` per client range | Decoder compatibility only | Adapted: see below |
| Client schema per client | Per-client decoder and mapping rules | Adapted: see below |
| Old range dropped to a tagged release | The same | Direct |
| Refusal on trace or data, version constants | The sim's own checks; arrive through the API | Inherited, not mirrored |

### Adapted

- **Expectation files.** crforge's expected outcome is agreement with a recording of the real game. The renderer can hold only its own previous output, so a diff shows change, not correctness. Fidelity scoring is W-14's question, since W-07/W-08 are parked.
- **`compatible`.** In crforge this means "same rules, different numbers". Art and sound differ across a range, so it cannot mean "same presentation". It could mean "the same decoder and mapping rules read it". Presentation expectations stay per content sha.
- **Client schema.** The rules for reading files map to the renderer's decoders. The client also carries presentation code, and `libg` emission patterns may change only with a client update (Believed). W-05 needs to confirm this.

## What has no equivalent

1. **A reference to score against.** No recordings of the real client exist (W-07/W-08 parked), and nothing like `diagnostic_match` exists for pixels or sound.
2. **Rules shared across data.** Nothing guarantees presentation stays stable across a range, as shown above.
3. **File-level sufficiency.** crforge reads only the chaos assets from the database, so a file-level check serves it. The renderer needs row-level diffing of `assets.scdb`, plus decoded `.bank` events if W-18 finds them necessary.
4. **A single complete source (Known, `VM-12`).** The content set does not cover everything:
    - 139 `.shader` files, and `settings.csv`, `level/starting_home.json` and `version.number`, are in the APK under `assets/` but in neither listing, so no fingerprint vouches for them. They are versioned with the client.
    - The content set's `sc3d` entries rely on those shaders (Believed, W-17).
    - So a renderer lock needs the client's files as a second pinned input, by their own hashes. crforge has no such input, because tables need none of these.

Conversely, the **provenance ledger** is new on the renderer's side. Per vision principle 9 it drives migration: a fingerprint and row diff, joined to the source paths and table rows in `docs/provenance/`, lists exactly the decisions to re-check. crforge does not need one, because its unit tests read the lock's tables and hard-code no game data (`conformance/README.md:234`).

## Inputs for W-21

- **Identity.** Pin the normalized CDN-form content sha, never a raw APK listing sha. Compute it locally as in `VM-08`, and refuse if it does not match.
- **Two pinned inputs.** The content set, and the client-bound files (`VM-12`).
- **Migration diff.** Per-path fingerprint diff, row-level `assets.scdb` diff including `meta.data`, then a join to provenance entries.
- **Scope filter.** Many changes are out of scope, such as autochess rows. The diff should classify them rather than report them all as work.
- **Expected shape.** New art is mostly additive: 747 added and 0 removed across a range change.

## Not done, and adjacent questions

- No Gradle build ran, so "built tables" evidence for 16.635.3 is by code reading.
- The row-level diff ran on 16.635.3 → 16.635.8 only, not 16.402.22 → 16.635.3.
- No `.csv` rows were diffed.
- **W-04:** the API must carry the trace's content sha to the plugin, since the refusal depends on it. What should a replay with no capture block do?
- **W-17/W-12:** the shader pin here assumes shaders are used, which W-12 has allowed.
- **W-18:** whether a row or file diff is enough for `.bank` changes, or event-level diffing is needed.
- **crforge docs:** the fingerprint-label rule above could be raised upstream. That is the captain's call.
