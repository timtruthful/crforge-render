# Provenance: the move to data 17.456.261206

Derivation entries for [`../findings/version-move-17456.md`](../findings/version-move-17456.md) and
the runbook, [`../migration.md`](../migration.md).

All entries share these fields unless they say otherwise:

- **version:** data 17.456.261206 (content `dacb419a3fe62e06421eb1b1c7567778d7f0e85c`; the CDN's
  listing, `~/.crforge/fingerprints/dacb419a….json`, 12,631 files), against 16.635.3 (content
  `dae6c6cc…`, `Clash Royale_160635007.xapk`). crforge: the fork's main at its upstream merge,
  `d4551795` ([timtruthful/crforge#27](https://github.com/timtruthful/crforge/pull/27)).
- **method:** single files fetched from `https://game-assets.clashroyaleapp.com/<content sha>/<path>`
  into the task's scratch folder, checked against the listing's SHA-1 where it matters, and read with
  the bakes' own readers (`python -I`); the old side read from the 16.635.3 package. The scout's
  investigation (2026-12-02), which fetched and dry-baked the whole set in scratch, is cited where
  this move relies on it rather than re-running it.
- **confidence:** Known, unless an entry says otherwise.

### move-client-code: client code stays 16.402.20; every `libg` rule is approximated for 17.456
- decision: no rule read from client code moves; each stays marked with the client it was read on (16.402.20), approximated for client 17.456, a new major version.
- source:
    - crforge: `crforge-data.lock` @ `d4551795`: `version=17.456.261206`, `compatible=17.456.261206`
    - libg: none read for this move. The Ghidra project holds 16.402.20 only
- notes: only a new capture can re-read them (`docs/migration.md` step 9).

### move-table-files: a card table's CSV is `<table>_base.csv` or `<table>.csv`
- decision: the bakes take each card table's CSV (`spells_characters`, `spells_buildings`, `spells_other`, `spells_evolved`, `spells_hero_form`; the roster's `tower_skin_sets`) as `csv_logic/<table>_base.csv` or `csv_logic/<table>.csv`, whichever the package holds, and refuse a package with both or neither (`table_csv`). The bakes do not read crforge's client schema, which names the files too: their inputs are the package and their locks.
- source:
    - table: the 17.456.261206 listing: `csv_logic/spells_{characters,buildings,other,evolved}_base.csv`, `tower_skin_sets_base.csv`, `game_modes_base.csv`, each beside its `.toml`; `spells_hero_form.csv` (no `_base`); no `csv_logic/spells_*.csv` of the old names
    - crforge: `tables/src/main/resources/org/crforge/tables/schema/17.456.261206.json` @ `d4551795`: registrations 13, 26, 27 and 28 name `csv_logic/spells_*_base.csv` with `csv_logic/spells_*.toml`
- method: the listing's file names; `test_bake_roster.py` `TableFiles` holds the rule on both namings; `test_bake_audio.py` holds the sound bake's read of a `_base` table.

### move-toml-quotes: row strings may be single-quoted
- decision: the sound bake's row reader takes a string column double-quoted or single-quoted (a TOML literal string), and a list of either (`SCALAR`, `QUOTED`, `BARE_HEADER` in `bake_audio.py`). The roster, HUD and effects bakes parse rows with `tomllib` and need no change.
- source:
    - table: `csv_logic/characters/hero_form/knight_hero_spell.toml` (17.456.261206): `SummonCharacter='KnightHero'`, `[SPELL_CHARACTER.Knight]` `EvolvedSpells=['Knight_EV1','Knight_hero']`; `csv_logic/projectiles.toml`, `spells_characters.toml`, `spells_evolved.toml`: every string single-quoted, none double-quoted (178, 156 and 28 lines)
- method: the files fetched and unpacked with the bake's `unpack`; `test_bake_audio.py` `test_client_17_456_rows_single_quoted_and_base_tables`.
- notes: before the fix the scout's dry run of the sound bake on the new data wrote 39 events against 772 and no `row` line, with no refusal.

### move-chaos-rows: the chaos mode's rows are not read
- decision: the bakes skip `csv_logic/chaos/` when they load row files (`row_tomls`).
- source:
    - table: the 17.456.261206 listing: 542 files under `csv_logic/chaos/`, with `chaos_manifest.toml`
    - crforge: the 17.456.261206 client schema names `csv_logic/chaos/chaos_manifest.toml` as `chaos_manifest`, apart from the table registrations
- method: the listing; the scout's check that the chaos sections add rows and that no section or `EXT` key collides with a base file's row (so skipping them changes no row the bakes read).
- confidence: Known for the listing; Believed (the scout's check, not re-run) that no chaos row overrides a base row.

### move-sctx-3d: a 3D texture is level 0 of an `.sctx`, its colour space by pixel type
- decision: the 3D bake reads a `.sctx` texture as the SCTX container (`sctx_level0` in `bake_roster.py`), accepting a mip chain and taking level 0, the first in the payload; pixel type 194 is sRGB, 208 and 212 are not, and any other type is refused (`SCTX_SRGB`, `decode_sctx` in `bake_3d.py`). The bake reads no `.ktx`.
- source:
    - asset: `sc3d/characters/electrogiant/materials/chr_electrogiant_main_{diff,mra,spec,n}.sctx` and `sc3d/characters/hero/hero_wizard/effect/texture/t_wizard_hero_wing.sctx` (17.456.261206): pixel types 194, 212, 212, 208 and 212; levels 10, 9, 9, 10 and 9; payload lengths the sum of their levels' ASTC sizes (87,424 for 512² in 8x8 blocks)
    - asset: the same paths as `.ktx` in `Clash Royale_160635007.xapk`: vkFormat 172, 171, 171, 165 and 171
- method: each pair decoded with the bake's readers: identical pixels (PIL `ImageChops.difference` has no box) and the same sRGB flag for all five. `test_bake_3d.py` `Sctx` holds the level-0 read, the chain's length and the refusal.
- confidence: Known for types 194, 208 and 212. The 2D types 186, 190 and 204 are left unmapped for 3D.

### move-converter: gltf-combiner `b67189c`
- decision: `3d.lock.json` pins gltf-combiner `b67189c5a3338bebf8f6b560313d20aa492ecb97` by its archive's SHA-256 `583e002f3283a367f069668b0e72f2824974b52030bb036a4dc5c81336de8b61`.
- source:
    - tool: gltf-combiner `b67189c` ("backport two commits from gltf-Supercell-IO", 2026-11-03), GPL-3.0, run offline as before (`actor3d-004`); `build_combined_gltf(geometry, animation, *, fix_texcoords)` as the bake calls it
    - asset: `evo_giant_walk.glb` (17.456.261206): its FLA2 chunk carries no `frameCount`, `firstFrame` or `lastFrame`, and `ca6f0bb` fails on it (`TypeError: Use () not None as shape arguments`)
- method: the archive fetched and hashed here. The scout's run: `b67189c` converts the old model and clip to bytes identical to `ca6f0bb`'s (`cmp`), and the new pair to the same glTF but for texture names (`.ktx` → `.sctx`) and `SC_shader.doubleSided: false`.
- confidence: Known (the hash here; the byte identity from the scout's run, not re-run).

### move-cdn-package: a package assembled from the CDN
- decision: `tools/migration/cdn_package.py` assembles a package from the content set's listing: every listed file, checked by SHA-1; `assets.scdb` unpacked from the CDN's container; `.assetdbhash` written from the listing's `assets.scdb` entry; the CDN's listing as `fingerprint.json`. `pins.py`'s CDN form drops a listing's own `assets.scdb` entry, which only a CDN listing has.
- source:
    - table: the 16.635.3 listing's first entry, `assets.scdb` `2554d0eb161069c9103980d973af11bc5088f4bd`, equals `assets/.assetdbhash` in `Clash Royale_160635007.xapk` (VM-08, `findings/version-migration.md`)
    - table: the 17.456.261206 listing's entries hash to `dacb419a…` (VM-06), its first `assets.scdb` `108e857b…`
    - crforge: `T/AssetDatabase.java` (the container's layout, as `ledger.unpack_scdb` reads it)
- method: `test_migration.py` `CdnPackage`, on a fake CDN served by `file://`: the package's split holds the content, `pins.read_package` reproduces the content sha with no mismatch, the same content gives the same bytes, and a tampered file, an unsafe path or a listing that is not its content sha is refused.
- notes: a client package's client-bound files and `build.tag` are absent from an assembled package (`client-files-pin`).

### move-first-attack: the first-attack AnimStates are not asked for
- decision: the plugin picks AnimState slots by client 16.402.20's rule as before, and never asks for slots 30 to 33.
- source:
    - table: `client_globals` AnimState remapping (17.456.261206): AnimState 30 to 33 → `AttackFirst`, `Attack2First`, `Attack3First`, `Attack4First` (the scout's dry 3D bake: the remapping table of every actor gains them)
- confidence: Known for the data; Unknown when the client takes them.

### move-new-cards: the new cards are left out
- decision: the roster sweep's deck choice skips the forms `BarbarianKing` and `ArcherQueen_EV1` (`WriteRosterTraces.NEW_FORMS`); no work draws them.
- source:
    - table: `csv_logic/characters/barbarian_king_spell.toml` (`[SPELL_CHARACTER.BarbarianKing]`, `Rarity='Champion'`) and `csv_logic/characters/archer_queen_ev1_spell.toml` (`[SPELL_EVOLVED.ArcherQueen_EV1]`, `NotInUse=false`) in 17.456.261206, neither in 16.635.3
    - decision: the captain, on the fork's upstream merge: "if there's new cards we can ignore them for now"

### move-chef-cooking: the Royal Chef's cooking is its selection's action
- decision: the roster and effects bakes walk each in-use support card's `SummonerAction` with the towers, for its `StatCharacter` (`selection_actions`), so `ChefTower_pancake_projectile` and its trail are baked again.
- source:
    - table: `csv_logic/support_cards.toml` `[King_ChefTowers]` (17.456.261206): `SummonerAction='ChefTower_CookingAction'`, `StatCharacter='ChefTower'`; `csv_logic/spawn_groups.toml` `[King_ChefTowers]` places `KingTower` and two `ChefTower`
    - table: `csv_logic/characters/chef_tower.toml` `[ACTION.ChefTower_CookingAction]`: `ClassType='ActionChefTower'`, `BuffProjectile='ChefTower_pancake_projectile'`
    - table: the tables' diff: `buildings` `ChefTowerKing` removed; `support_cards` `King_ChefTowers` `SummonerAction` null → `ChefTower_CookingAction`
- method: the first roster bake on 17.456.261206 dropped `ChefTower_pancake_projectile` from `roster.json` (reached on 16.635.3 only through `ChefTowerKing`); `test_bake_roster.py` `TowerProjectiles` and `test_bake_effects.py` `ReachedRowsTest` hold the new walk.
- notes: whose clock and place the client gives the action (the Chef's or the king's) is not read; the plugin draws the pancake the battle tells, wherever it starts.

### move-buff-damage: a buff's `Damage` table stands for its hit's columns
- decision: the effects bake gives a buff row whose `Damage` is a table its `Damage.Effect` as `HitEffect` where the row has none, and carries `BaseDamage` and `TowerDamage` as numbers; the plugin's hit gate (`Effects.hitDue`) takes either those or 16.635's `DamagePerSecond` and `CrownTowerDamagePerHit`. The sound bake reads `[<kind>.<row>.Damage]` into `Damage.<key>` and fills its `hit` line's damage fields and the hit's effect from them where the old columns are absent (`BUFF_DAMAGE`).
- source:
    - table: `csv_logic/characters/vines.toml` `[BUFF.Vines_Trap_Snare_Base.Damage]` (17.456.261206): `BaseDamage=60`, `TowerDamage=14`, `Effect='vine_spell_hit_01'`; on 16.635.3 the row had `HitEffect` `vine_spell_hit_01`, `DamagePerSecond` 60, `CrownTowerDamagePerHit` 14
    - table: `csv_logic/characters/poison.toml` `[BUFF.Poison.Damage]`: `BaseDamage=36`, `TowerDamage=8`; `csv_logic/character_buffs.toml` `[PoisonModePoison.Damage]`
    - table: the tables' diff: 33 `character_buffs` rows move `DamagePerSecond` (and `CrownTowerDamagePerHit`, `HitEffect` where set) into `Damage`; heals likewise into `Heal`
- method: the rows read from the assembled package with the bakes' readers; `test_bake_effects.py` `test_a_17_456_buffs_damage_table_gives_its_hit_effect_and_numbers`, `test_bake_audio.py` `test_a_17_456_buffs_damage_table_times_its_hit`, `EffectsTest.a_17_456_damage_table_gates_the_hit_as_the_old_columns_did`.
- confidence: Known for the data (same values, same effect name, the old columns gone). Believed: that client 17.456 plays `Damage.Effect` on each hit as 16.402.20 plays `HitEffect`, and gates it on damage the same way; client 17.456's code is not read (`move-client-code`). `Damage.BaseDamage` is not always the old per-second value (`Tornado`: 60 per second → 33), but the gate reads only whether it is above 0.
- notes: without this the hit effects and hit sounds of Poison, Earthquake, Tornado, the Vines and the other damage buffs would stop on 17.456 with no refusal. The scout's dry run did not see it.

### move-battle-music: the battle music became a playlist of mode 1
- decision: the sound bake reads a playlist of mode 1 as it reads mode 2, a weighted random choice of one entry (`RANDOM_MODES`; an inference from the lists' weights, not read from the bank: Believed), so `BattleMusic` plays one of its three tracks, whole, until the 60 s music. Modes 0 and 3 stay gaps. The same reading also gives four other events their sound: the Boss Bandit's `atk_vo` and `dash_vo`, the evolved Princess's `atk_cast` and the evolved Witch's `skill`.
- source:
    - table: `csv_client/music.csv` `BattleMusic` (17.456.261206): `soundbanks/music_arena_general_battle.bank`, event `music_arena_general_battle`; on 16.635.3 it named `music_arena_202610`
    - bank: `soundbanks/music_arena_general_battle.bank`: the event's timeline places one `MUIT` (0 to 96,000), playlist mode 1, three `WAIT` entries of weight 33.3 (subsounds 1, 5 and 2)
- method: the event read with the sound bake's own reader (`Sounds.bank`, `placements`, `instruments`), from the assembled package.
    - bank: the three entries (subsounds 1, 5 and 2) decode to 5,760,000 frames each at 48 kHz, 120 s: the time from three minutes left to the 60 s music. The event does not loop, so the 2 s placement does not cut its track (the mixdown and the live output play a part that does not loop to its wave's end)
    - bank: every playlist of mode 1 across 17.456's banks: 32, of which 6 set unequal weights (`card_champion_boss_bandit` 42.5/42.5/15 and 40/60, `card_evolution_executioner` 45.54/39.46/15, `card_evolution_hunter` 18.33/18.33/18.33/5/40, `card_hero_valkyrie` 40/60, `card_legendary_ronin` 30/70); of mode 2, 3 of 322
- confidence: Known for the data. Believed that mode 1 is a weighted random choice: a weight matters only to a draw, and the designers set them on mode 1's lists more than on mode 2's. Read from the banks' data alone, as the bake reads the other modes; no FMOD code was read or run. If mode 1 is the client's sequential order instead, a battle plays the first track (subsound 1), where the renderer draws one of the three. The FMOD Engine route (W-18), which plays the bank through FMOD itself, would settle it.
- notes: the audio diff of the move: 776 events against 772 (with mode 1 read); added the Barbarian King's, the evolved Archer Queen's and the evolved Knight's shield sounds; the hero Ice Wizard's own two sounds unplayed: its projectile now plays the plain Ice Wizard's hit, and `IceWizardColdHero`'s burst no longer names a sound. Every buff's `hit` line is kept (`move-buff-damage`).

### move-recheck: the ledger's entries re-checked on the new data
- decision: every entry a moved source file reaches (`ledger.py diff` of each lock, 16.635.3 against 17.456.261206: 157 entries, 148 outside this file) was re-checked against the move's output diff, and holds on data 17.456.261206 unless it is listed here as moved or as not re-checked. Its `version:` line says `held on data 17.456.261206`; the version it was read on stays. A rule read from `libg` stays a 16.402.20 rule, approximated for client 17.456 (`move-client-code`).
- source:
    - code: the five lock diffs (`ledger.py diff`), and the output diff of every held bake against the 16.635.3 baseline (`rehearse.compare`), in this move's pull request
    - table: the tables' diff, 16.635.3 against 17.456.261206: 977 rows changed, 779 added, 148 removed, most of them art references (`Highres*`), the chaos mode's and the buffs' `Damage` and `Heal` tables
- method: the output diff of each bake, read value by value: roster 621 of 632 files identical (`effects_evolution` and `vfx_autochess` repacked, two new tower skins, `ChefTowerKing` gone); HUD 92 of 110 (atlases repacked, the two new cards' art, the evolved champion frame); effects 92 of 98 (the buffs' numbers, `BattleHealerSpawnHealArea`'s `ScaledEffect` `Healing_Burst_blue` to `HealSpirit_burst_blue`, `ElectroGiant_EV1_Pulse_Debuff`'s scale gone); 3D every texture identical, 35 actor files changed (the remapping's new first-attack slots, `.sctx` paths, the evolved Electro Giant's prefab scale 0.669857 to 0.748147, four `ConstraintCenterEuler` defaults dropped, which the plugin does not read, and the hero Electro Wizard's `skill_end` clip moving 59 nodes against 65); audio 1,064 of 1,084 files identical (`move-battle-music`).
- moved:
    - `audio-028` (`move-buff-damage`); `audio-009` (`move-battle-music`); `tower-selection-rows` (`move-chef-cooking`)
    - `hud-039`: the Merge Maiden's rows (`MergeMaiden_Normal`, `MergeMaiden_Mounted`) dropped `HealthBar` `Medium` for `OnStartingClientActions` `['Healthbar_Medium']`, so the rule for a row naming no `HealthBar` gives them `High` by hit points, where the client draws `healthbars.toml`'s parts (#245)
    - `data-triggers-011`, `actor3d-003`: the remapping gains slots 30 to 33 (`move-first-attack`)
    - `unit-art-scale` (row `placement-scale`): `ElectroGiant_EV1_Pulse_Debuff`'s `Scale` 80 became `ScaleExpression='max(70, 100 - ElectroGiant_EV1_Delevel_Counter * 10)'`, stacking, and no bake evaluates an expression, so the effects bake no longer writes its scale and a unit it debuffs is not shrunk
- not re-checked: what an entry reads from a file the CDN-assembled package does not hold in the client's form (`client-files-pin`), which no output diff shows:
    - the client's shaders: `shadow-composite`, `shadow-alpha-cap`, `ground-water-shader`, `colour-2d-blend`, `actor3d-126`, `actor3d-152`, `P-007`, `P-009`
    - a client package or its own listing: VM-06 (the XAPK half; the CDN's listing is held to it by `cdn_package.py`), VM-07, VM-08, VM-12
- notes: 38 of the reached entries carry no `version:` line (`3d-first-actor.md`, `3d-more-actors.md`, `3d-pipeline.md`, `audio-fmod.md`, `coverage-inventory.md`, `data-triggers.md`, `version-rehearsal.md`); they were re-checked the same way and are not edited.
