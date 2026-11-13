# Provenance: data-driven triggers

Decisions about what the renderer may take from asset data, from [`../findings/data-triggers.md`](../findings/data-triggers.md).

**Sources for every entry.** Assets are paths inside `split_3.apk` of `Clash Royale_160635007.xapk`, under `assets/`. Crforge paths are at commit `4256de7987cf977216c656db7725dd7e6b40425f`. No entry rests on a code read of `libg`.

**Version for every entry.** Client 16.635.7; `assets/fingerprint.json` version 16.635.1, sha `e48cc6ab70426e9836e01bb0e0fee0c3f039e7f8`; crforge data 16.635.3.

**File shas for migration diffs** (from `assets/fingerprint.json`):

| File | sha |
|---|---|
| `legacy_vfx/effects.json` | `764602bab632cac16cf14a169f56e115634d2ef4` |
| `legacy_vfx/emitters.json` | `6e5c45f9d5afb4528d42927c02e58b6e7594f4c3` |
| `csv_client/sounds.csv` | `9859e25a4e326f239ce731012fbb83536db38a04` |
| `csv_client/music.csv` | `aa44321b9730a3a726c1289b0347d07a0aec9e50` |
| `csv_client/client_globals.csv` | `0f278b5980eb8cea7e2852216221c098cfdb11bf` |
| `csv_client/client_actions.toml` | `9066d8833ef60505d4bacf4b391537079a16c2ed` |
| `csv_logic/battle_timelines.csv` | `3eb9568ea39c5123ef09c18ed4deaa4622b783fa` |
| `csv_logic/actions.toml` | `627b757975938915e652c713dd028768467b3cb4` |
| `csv_logic/schemas.toml` | `c434cab2a0ec1502682587de583a0203270d21a9` |
| `data_manifest.toml` | `17722b1794005561ddfdc70da961003d775e72d8` |

**Method for every entry.** `python3 -I` with `zipfile` extracted the tables, `lzma` (`FORMAT_ALONE`, size field padded) decoded them, `tomllib` and `csv` parsed them, and `sqlite3` read `assets/assets.scdb` read-only. `.sc` files were read with `clash-royale-rl/tools/sc_render.py` `ScFile`.

### data-triggers-001: Effect bindings come from every column whose value names an effect
- decision: the renderer discovers effect bindings from row values against `effects.json`, and does not use the 25-column allowlist of the prior tool.
- source:
    - table: `legacy_vfx/effects.json`: top-level names (2,443)
    - table: `csv_logic/` rows, for example `csv_logic/characters/archer.toml`:`CHARACTER.Archer.SpawnEffect`
    - table: `csv_logic/schemas.toml`: column names
    - crforge: `tables/src/main/resources/org/crforge/tables/schema/16.635.1.json` (row population)
- confidence: Known for the resolution; Believed for the moment each column means.
- notes: 94 columns, 2,132 references, 0 names missing. Allowlist compared: `clash-royale-rl/tools/sound_map.py`, which has no `libg` input.

### data-triggers-002: Effect composition resolves through components, variants and nested effects
- decision: an effect's clips, emitters and sounds are read from its `RenderableComponents`, following `Effect`; `EnemyVersion` and `PrestigeVersion*` select variants.
- source:
    - table: `legacy_vfx/effects.json`:`ArcherDeploy`, `ArcherDie`
    - table: `legacy_vfx/emitters.json`
    - asset: `sc/*.sc` exports named by `FileName` and `ExportName`
- confidence: Known for resolution; Believed that `EnemyVersion` means the enemy side.
- notes: 10 clip references do not resolve (9 `Monk_ability_reflection_*`, `clan_war_collection_day`). W-16 owns composition.

### data-triggers-003: A sound is addressed by its path, without the registry
- decision: an effect's `Sound` path gives the bank and event; `sounds.csv` is a name registry, not a trigger or a requirement.
- source:
    - table: `legacy_vfx/effects.json`: `RenderableComponents[].Sound`
    - table: `csv_client/sounds.csv`: `BankName`, `EventName`
    - asset: `soundbanks/*.bank` (listed in `fingerprint.json`)
- confidence: Known for bank files and registry joins. Event existence inside a bank is Unknown.
- notes: 1,068 distinct paths; 86 outside the registry. W-18 owns event playback.

### data-triggers-004: Spell cast presentation reads the spell row
- decision: a card's `Effect` and `CastSound` columns are bound to the play; the moment is the play (`audio-030` in `audio.md`).
- source:
    - table: `csv_logic/spells_characters.csv`, `spells_buildings.csv`, `spells_other.csv`, `spells_evolved.csv`, `spells_hero_form.csv`: `Effect`, `CastSound`
    - table: `csv_logic/spells_other.csv`:`Fireball.CastSound`
- confidence: Known for the data; the cast timing is read in `audio-030` (`audio.md`).
- notes: corrects `CRRL` `findings/sounds.md` `sounds-spell-cast`, written for 16.402.20.

### data-triggers-005: Action rows are the data-defined presentation schedule
- decision: `ActionPlayEffect`, forced-animation and animation-modifier rows are presented from sim-run actions with their own columns, not reproduced from elsewhere.
- source:
    - table: `csv_logic/characters/*.toml`, `csv_logic/actions.toml`: `ACTION.*`, by `ClassType`
    - crforge: core/src/main/java/org/crforge/core/battle/data/ActionRows.java:1791-1793,1814 (built as `InertAction`)
- confidence: Known.
- notes: needs the W-02/W-04 event. Counts are recursive over the row population (172 `ActionPlayEffect`; a raw text count gives 173).

### data-triggers-006: Match-clock warnings and music come from globals and locations
- decision: for `Default` battles, warnings and music come from `SOUNDS_PVP`, `SOUND_START_TIMES`, `MUSICS_PVP`, `MUSIC_START_TIMES`, and `locations.csv` overrides; timelines supply `PlaySound` only in the 6 timelines that have them.
- source:
    - table: `csv_client/client_globals.csv`:`SOUNDS_PVP`, `SOUND_START_TIMES`, `MUSICS_PVP`, `MUSIC_START_TIMES`, `REPLAY_MUSIC_ENABLED`
    - table: `csv_logic/battle_timelines.csv`:`EventType`, `EventTime`, `EventStringParameter1`, `ElixirNotifyChange`
    - table: `csv_logic/locations.csv`:`Sound`, `AmbientSound`, `ExtraTimeMusic`, `MusicOverride`
    - table: `csv_client/music.csv`:`BattleMusic`
- confidence: Known for values; Believed for seconds remaining and trailing alignment (the lists differ by one).
- notes: `REPLAY_MUSIC_ENABLED=FALSE` is for W-13 and W-14.

### data-triggers-007: 2D clips are found by name, and labels mark frames
- decision: a 2D unit's clips are `<export>_<state><n>_<direction>`; the labels give candidate frames. Selection stays open.
- source:
    - table: `csv_logic/characters/archer.toml`:`CHARACTER.Archer.FileName`, `BlueExportName`, `RedExportName`
    - asset: sc/chr_archer.sc, `archer1_attack1_1` (24 frames, 24 fps, `action_frame` at 14) and `archer1_run1_1` (16 frames, `action_frame1` at 5, `action_frame2` at 13)
    - asset: `sc/*.sc` of every row with a file and export
- confidence: Known for names, labels and rates; Believed for what labels mean.
- notes: 179 rows have clips and 39 are static. Clip frame rates vary (24, 30, 60).

### data-triggers-008: `UseAnimator` does not indicate 3D
- decision: 3D coverage is counted from `PrefabAsset`, never `UseAnimator`.
- source:
    - table: `csv_logic/characters/archer.toml`:`CHARACTER.Archer.UseAnimator`, `FileName`
    - table: `CHARACTER` and `BUILDING` rows: `UseAnimator` (148 of 198), `PrefabAsset` (12)
- confidence: Known that it is not a 3D flag; Unknown what it selects.

### data-triggers-009: Only ASMs reached from a row or effect count for battle
- decision: an ASM drives battle presentation only by `PrefabAsset` to `AsmAsset`; other ASMs, including `asm_archer`, are not used.
- source:
    - table: `assets.scdb`:`AssetASMData`, `ScrollRuntimeScene`, for example `sc3d/characters/hero/hero_giant/hero_prefab_giant_battle`
    - table: `PrefabAsset` columns on rows, `legacy_vfx/effects.json` `Prefab` components
- confidence: Known for the join; Believed that this is the complete way to reach an ASM in a battle.
- notes: 43 of 215 reached; none names a Merge Tactics sound.

### data-triggers-010: ASM events time 3D sounds, effects and markers
- decision: for a reached ASM, `Audio`, `Effect`, `Marker` and `HideMesh` events are taken from the state's `Events`, with `Frame` where given.
- source:
    - table: `assets.scdb`:`sc3d/characters/hero/hero_magic_archer/animation/asm_hero_magicarcher_battle` (`Marker`, `HideMesh`)
    - table: `AssetASMData` rows reached under data-triggers-009
- confidence: Known for the data; Believed that an event with no frame fires on state entry.

### data-triggers-011: The remapping table takes AnimState integers to ASM states
- decision: an integer state resolves to an ASM state through this table; the sim state to integer step stays open and must not be guessed silently.
- source:
    - table: `csv_client/client_globals.csv`:`VANILLA_3D_ACTOR_ANIMATION_REMAPPING`
    - table: `assets.scdb`:`sc3d/vanilla/animation_states_remapping` (`AssetAnimStatesRemapping`)
    - table: `csv_logic/` `ActionSetAnimationModifier`:`Parameter`, `Value`; ASM `Selector`:`Parameter`, `SwitchValues`
- confidence: Known for the table; Believed for what each integer means.

### data-triggers-012: Questions the data leaves open go to W-05
- decision: the list in the finding's "What the data cannot answer" is W-05's scope for trigger reading; it stands until a read or recording answers each item.
- source:
    - table: `csv_client/sounds.csv`: 276 named rows with no reference in tables, `effects.json` or `assets.scdb` JSON
    - table: `legacy_vfx/effects.json`: 549 effects not reached by name from tables or other effects
- confidence: Known for the counts; Believed that they are triggered by client code.
- notes: Reference search is by exact path or name; a name composed in code would not be found, and is exactly what W-05 must check.
