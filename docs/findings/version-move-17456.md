# The move to data 17.456.261206

The renderer's first real version move ([`../migration.md`](../migration.md)), from data 16.635.3
(content `dae6c6cc…`) to **17.456.261206** (content `dacb419a3fe62e06421eb1b1c7567778d7f0e85c`,
client 17.456.261206). The fork's upstream merge
([timtruthful/crforge#27](https://github.com/timtruthful/crforge/pull/27), `d4551795`) made crforge
play only that version (`crforge-data.lock`: `compatible=17.456.261206`), and `pins.py check
--fork` refuses any other (VM-02), so the renderer has to move with it. The merge did not change the
presentation API (`git diff e7d947ee d4551795 -- presentation-api` is empty), so no plugin code
moves for it. Provenance: [`../provenance/version-move-17456.md`](../provenance/version-move-17456.md)
(`move-`). Client code stays 16.402.20: every rule read from `libg` is now approximated for client
17.456, a new major version, until a new capture is read (`move-client-code`).

## What the new client changed that the bakes read (Known)

- **Card tables renamed** (`move-table-files`). `csv_logic/spells_{characters,buildings,other,evolved}.csv`
  and `tower_skin_sets.csv` became `<table>_base.csv`, beside the `<table>.toml` that overrides
  them; `spells_hero_form.csv` kept its name. crforge's 17.456.261206 client schema registers both
  files for each table (`tables/.../schema/17.456.261206.json`, tables 13, 26, 27, 28). The bakes
  now take a table's CSV by its name: `<table>_base.csv` or `<table>.csv`, refusing a package with
  both or neither (`table_csv` in `package_tables.py`). They do not read crforge's
  schema: the bakes' inputs are the package and their locks, and the fork is not one of them.
- **Row strings single-quoted** (`move-toml-quotes`). Every string in the new TOML row files is a
  TOML literal string (`AttackStartEffect='ArcherAttackStart'`, `EvolvedSpells=['Knight_EV1','Knight_hero']`).
  The roster, HUD and effects bakes parse rows with `tomllib` and read them unchanged. The sound
  bake has its own line reader, which took only double quotes: on the new data it dropped every
  string column, and with it every sound moment, without a refusal (the scout's dry run: 39 events
  against 772). It now takes either quote.
- **The chaos mode's rows** (`move-chaos-rows`). 542 TOMLs under `csv_logic/chaos/`, listed by
  `chaos_manifest.toml`, which crforge's client schema names apart from the tables. They add rows
  to the crazy-arena mode and override none of the base files' rows (the scout's check). No bake
  reads a chaos row, so the bakes skip the folder. This keeps the 542 files out of every lock.
- **3D textures are `.sctx`** (`move-sctx-3d`). Each KTX2 `.ktx` became an `.sctx` of the same
  pixels: the SCTX container the 2D bake reads, with a full mip chain in one zstd stream, level 0
  first. Level 0 of `chr_electrogiant_main_{diff,mra,spec,n}` and `t_wizard_hero_wing` decodes to
  pixels identical to the old KTX2's, each with the same sRGB flag. The KTX2 vkFormat said sRGB by
  its parity. The SCTX pixel type says it by its value, read from those five pairs:
  - vkFormat 172 (ASTC 8x8 sRGB) became pixel type 194;
  - 171 (8x8 UNORM) became 212;
  - 165 (6x6 UNORM) became 208.

  The 3D bake takes level 0 and the flag from those three types. It refuses any other type until
  a pair shows that type's colour space.
- **The glTF converter** (`move-converter`). The pinned gltf-combiner `ca6f0bb` fails on the new
  clips, which no longer carry `frameCount`, `firstFrame` and `lastFrame` in their FLA2 chunk.
  Upstream `b67189c` reads them. On the old model and clip it writes bytes identical to `ca6f0bb`'s
  (the scout's `cmp`), so the re-pin moves no old output. `3d.lock.json` pins it by its archive's
  SHA-256, `583e002f…`, which was checked again here.
- **The database** (`move-cdn-package`). In a package, `assets.scdb` is plain SQLite; the CDN serves
  it as an `scdb` container. `.assetdbhash` is the container's SHA-1. On 16.635.3 the package's
  `.assetdbhash` (`2554d0eb…`) equals the CDN listing's `assets.scdb` entry.
- **A buff's damage became a table** (`move-buff-damage`). 16.635's `DamagePerSecond`,
  `CrownTowerDamagePerHit` and, on some rows, `HitEffect` moved into a `Damage` table of
  `BaseDamage`, `TowerDamage` and `Effect` (the Vines' snare: `vine_spell_hit_01`, 60 and 14 on both
  sides). A buff's heal over time became a `Heal` table the same way. The effects bake, the sound
  bake and the plugin's hit gate read the table where the old columns are gone. Without that, the
  damage buffs' hit effects and sounds (Poison, Earthquake, Tornado, the Vines) would have stopped
  with no refusal. That client 17.456 plays the table's `Effect` as 16.402.20 plays `HitEffect` is
  Believed.
- **The Royal Chef's cooking moved to its selection** (`move-chef-cooking`). `ChefTowerKing` is gone:
  `King_ChefTowers` stands the plain `KingTower` and names `ChefTower_CookingAction` as its
  `SummonerAction`. The bakes now walk a selection's action with its towers, so the pancake is
  still baked.
- **The Merge Maiden's bar is now a client action's.** Its rows dropped `HealthBar` `Medium` for
  `OnStartingClientActions` `['Healthbar_Medium']`. Such a row draws `healthbars.toml`'s parts, not
  a `health_bars.csv` clip (`hud-039`, Known). The renderer draws no parts (#245). For the clip it
  draws instead, the HUD bake follows the client's rule for a row naming no `HealthBar`: its hit
  points choose `High`, as for the Dark Prince's hero walk, the reworked Furnace and the other
  rows #245 lists. So the Merge Maiden's bar moves from `Medium` to `High` until the parts are drawn.
- **The battle music became a playlist** (`move-battle-music`, row `audio-match-music`).
  `BattleMusic` is now `music_arena_general_battle`: one playlist, of mode 1, of three tracks of
  exactly 120 s, the time until the 60 s music. The sound bake read only mode 2 as a random pick, so
  as first baked a battle had no music until 60 s were left. Mode 1's lists carry deliberately
  unequal weights (6 of 32, such as 42.5/42.5/15), which only a draw needs. So the bake now reads
  mode 1 as a weighted random choice too (Believed), and a battle plays one of the three tracks.
- **Defaults dropped from scenes.** The new database leaves out `pos`, `rot`, `Offset` and
  `ConstraintCenterEuler` where they are `[0,0,0]`. The 3D bake already defaults every one it reads;
  it reads no `Offset`.

## Not changed by this move, and tracked

- **The first-attack AnimStates** (`move-first-attack`, row `3d-first-attack`). The new client's
  AnimState remapping (`client_globals`) gains slots 30 to 33: `AttackFirst`, `Attack2First`,
  `Attack3First` and `Attack4First`. Which attack takes them is a rule of client 17.456's code,
  which has not been read. The plugin still picks only the slots client 16.402.20's code picks. So
  an actor's first attack shows `Attack` (or its sequence step), as before.
- **New cards** (row `new-cards-17456`). The Barbarian King (a champion) and the Archer Queen's
  evolution are new in 17.456. The captain chose to ignore them for now: the roster sweep does not
  pick them, and no work draws them. Their art is in the package and bakes where a form pool
  reaches it.

## The package

The package is `clash-royale-cdn-17.456.261206.xapk`, assembled from the game's CDN by
`tools/migration/cdn_package.py`, because no client package of 17.456.261206 is kept
(`move-cdn-package`; [`../migration.md`](../migration.md), step 2): 12,631 files, a 0.93 GB
package. Its identity is the listing's content sha, `dacb419a…`, which `pins.py check --xapk`
holds to `contentSha` in `version.properties`. It differs from a client package in the database's
form (above) and in what the CDN does not serve: the client-bound files and `build.tag`. No bake
reads them, but the findings that cite the client's shaders or a client package's own listing are
not re-checked on 17.456.261206 for that reason (`client-files-pin`). The fetch retries a dropped connection or a body cut short
(`http.client.IncompleteRead`), at most four tries a file, and a stopped run resumes from the files
it has checked.
