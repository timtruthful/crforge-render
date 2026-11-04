# Provenance: coverage inventory

Decisions about how cards are counted and classified, from [`../findings/coverage-inventory.md`](../findings/coverage-inventory.md).

**Sources for every entry.** Assets are paths inside `split_3.apk` of `Clash Royale_160635007.xapk`, under `assets/`. Crforge paths are at commit `4256de7987cf977216c656db7725dd7e6b40425f`. No entry rests on a code read of `libg`.

**Version for every entry.** Client 16.635.7; `assets/fingerprint.json` version 16.635.1, sha `e48cc6ab70426e9836e01bb0e0fee0c3f039e7f8`; crforge data 16.635.3.

**File shas for migration diffs** (from `assets/fingerprint.json`). A change to a card's own `.toml`, to `legacy_vfx/effects.json` or `emitters.json` ([shas in `data-triggers.md`](data-triggers.md)), or to `assets.scdb` also moves these counts.

| File | sha |
|---|---|
| `csv_logic/spells_characters.csv` | `c63a02875399a4e26ef00e01ba3cd4a3419f0137` |
| `csv_logic/spells_characters.toml` | `648f2f690363db58c1c32d6a32621d7230a313ec` |
| `csv_logic/spells_buildings.csv` | `92a38d12b1ecdf7064609986b135df39e0ba35af` |
| `csv_logic/spells_buildings.toml` | `496b172d99e2f1373e2acd5c69349986975c60f4` |
| `csv_logic/spells_other.csv` | `eb64f64dae0b3b6bc8671213e8e05e67bb8d50ec` |
| `csv_logic/spells_other.toml` | `ce608a1caba09b5bf7bd8c0e8ace8e13b5427022` |
| `csv_logic/spells_evolved.csv` | `4b933f23a502b8e340223cee5225a785fb020ff6` |
| `csv_logic/spells_evolved.toml` | `668a39ec6269a2427a62d122916a348803f6125e` |
| `csv_logic/spells_hero_form.csv` | `37944b12c00735648af40764469fdb9a61548b44` |
| `csv_logic/support_cards.toml` | `349e700b7678155fba1e96557f75a60c34531461` |
| `csv_logic/spawn_groups.toml` | `efeaa46ede03961d0d99ed9cc6c922b59aa1c330` |
| `csv_logic/arenas.csv` | `029f541b18466f032c7fe3e018195407f8f7916b` |
| `csv_logic/locations.csv` | `5d4261f388f04ccc3ea14db93c1e4d55ec6ec1c1` |

**Method for every entry.** `python3 -I` with `zipfile` read the XAPK; `lzma` (`FORMAT_ALONE`, size field padded), `tomllib` and `csv` read the tables; `sqlite3` read `assets/assets.scdb` read-only. Two repeats in `character_buffs.toml` were dropped so a strict parser would read it, as W-06 did. Row population: every `csv_logic/` TOML, by section, plus top-level rows of `buildings*`, `projectiles*`, `area_effect_objects*`, `character_buffs*`, `actions`, `characters_base`. `Base` chains were merged, `EXT` rows taking the section their chain ends in.

**To re-run on a new version:** apply entries 001 to 005 in order, then rebuild the tables. The scripts were scratch work and were not committed.

### coverage-001: The pool is visible, in-use card rows plus their listed forms
- decision: the renderer's card pool is each row of the three base spell tables without `NotVisible` or `NotInUse`, with the forms in its effective `EvolvedSpells`.
- source:
    - table: `csv_logic/spells_characters.csv`, `spells_buildings.csv`, `spells_other.csv`: `NotVisible`, `NotInUse`, `EvolvedSpells`
    - table: `csv_logic/spells_*.toml`, `csv_logic/characters/**/*`: `SPELL_*` sections, for example `csv_logic/characters/hero_form/giant_hero_spell.toml`:`SPELL_CHARACTER.Giant.EvolvedSpells`
    - crforge: core/src/main/java/org/crforge/core/battle/data/CardRecords.java:337 (reads `EvolvedSpells`)
    - crforge: core/src/main/java/org/crforge/core/battle/replay/ReplayScenario.java:1015 (refuses other modes)
- confidence: Known for the rows; Believed that this equals the Ladder pool.
- notes: 123 base, 45 evolution, 18 hero. Rows in `spells_evolved` and `spells_hero_form` that no card lists are not forms.

### coverage-002: A form's assets are what its rows reach by name
- decision: coverage for a form is the walk from its spell row through object rows, effects, emitters and prefabs. Name-only comparison columns and `ClonedVersion` are not followed, and prestige and skin columns are counted as cosmetics.
- source:
    - table: `csv_logic/` rows, for example `csv_logic/characters/archer.toml`:`CHARACTER.Archer`
    - table: `legacy_vfx/effects.json`: `RenderableComponents` (`Effect`, `FileName`, `Sound`, `ParticleEmitterName`, `PrefabAsset`), `EnemyVersion`
    - table: `legacy_vfx/emitters.json`: `ParticleResource`
    - table: `assets.scdb`: `meta`, `asset` (`<path> | <uuid>` references in JSON; path strings in `.rmat`, `.glb`)
    - asset: `sc/<name>_<n>.sctx`, matched by file name to `sc/<name>.sc`
- confidence: Known for what resolves (0 unresolved references, no missing `.sc` or bank); Believed that it is what a battle needs.
- notes: columns not followed: `IgnoreBuff`, `DamageMultiplierPerUnitNames`, `MatchName`, `ExcludeName`, `IncludeCharactersWithData`, `ContainerName`, `BuffToConsider`, `ValidTargetBuff`, `IgnoreTargetsWithBuff`, `Stats`, `CardDataForStats`, `CardGroup`, `TargetIndicatorType`, `BlueExportName`, `RedExportName`. `SpellData` is followed to the named spell row. Client-only effects (`data-triggers-012`) are not attributed.

### coverage-003: Classes come from files reached, and body from the summoned row
- decision: a form is 2D, 3D or mixed by whether the walk reaches `.sc` files, prefabs or both. Its body is 3D when the summoned rows have `PrefabAsset`. `UseAnimator` is not used.
- source:
    - table: spell rows: `SummonCharacter`, `SummonCharacterSecond`, `SummonCharactersList`
    - table: `csv_logic/characters/hero_form/electro_wizard_hero.toml`:`EXT.ElectroWizardHero.PrefabAsset`
    - table: `csv_logic/characters/minion_giant.toml` and `ronin.toml` rows `MinionGiant`, `Ronin`: `PrefabAsset`
    - table: `Giant_EV1`: `PrefabAsset`, with `FileName` inherited from `CHARACTER.Giant`
- confidence: Known for the class; Believed that a prefab replaces an inherited `FileName`.
- notes: extends `data-triggers-008`. Corrects the map on evolutions and base cards.

### coverage-004: No pool form is known to be refused
- decision: the inventory excludes no card for refusal; four forms with no named case are flagged for W-14.
- source:
    - crforge: conformance/reference-expectations/16.635.3.json (1,089 cases, all `diagnostic_match`)
    - crforge: core/src/main/java/org/crforge/core/battle/data/ActionRows.java:1370 (the refusal of an unknown class), :913 (`VisualActionForEnemyTarget`)
    - crforge: core/src/test/java/org/crforge/core/battle/data/ActionRowsTest.java:1798 (the live census, not run)
- confidence: Known for the outcomes and class names; Unknown for column-level refusals.
- notes: forms with no named case: `DarkMagic`, `Giant_EV1`, `Mirror_EV1`, `GoblinCage_EV1`.

### coverage-005: Milestones count new files only, in W-22's proposed order
- decision: assets are charged to the first milestone that needs them: slice, 2D base, 2D evolutions, towers with arenas and HUD, then 3D forms.
- source:
    - table: `csv_logic/spawn_groups.toml`:`King_PrincessTowers`, `csv_logic/support_cards.toml`: tower rows, `NotInUse`
    - table: `csv_logic/tower_skin_sets.csv`:`Default` (`SC`, `KingDeathFx`, `PrincessDeathFx`)
    - table: `csv_logic/arenas.csv`:`IsInUse`, `PvpLocation`; `csv_logic/locations.csv`:`FileName`, `OverlaySC`, `CloudFileName`, `Sound`, `AmbientSound`; `locations/*.csv`: `SC`, object names; `csv_logic/decos.csv`
    - table: `csv_client/health_bars.csv`, `healthbars.toml`, `ability_button.toml`, `battle_page_button_layout.csv`; spell rows: `IconSWF`
    - table: `csv_client/sounds.csv`, `music.csv`: `BankName`; `csv_client/client_globals.csv`:`REPLAY_MUSIC_ENABLED`
- confidence: Known for the counts on these inputs; Believed for the HUD, which is a lower bound.
- notes: the order is W-22's proposal, not a decision. The slice uses `PvP_goblin`'s `.sc` files as its one arena. Sizes are uncompressed entry sizes from `split_3.apk`. `libg.strings.txt` was searched for `sc/*.sc` (0 hits) and supplies nothing here.
