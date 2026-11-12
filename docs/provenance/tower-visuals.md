# Provenance: the rest of the tower visuals (issue #32)

Findings: [`../findings/tower-visuals.md`](../findings/tower-visuals.md). Gaps: [`../parity/README.md`](../parity/README.md). Asset hashes are in [`tools/bake/roster.lock.json`](../../tools/bake/roster.lock.json) and [`tools/bake/effects.lock.json`](../../tools/bake/effects.lock.json). Data 16.635.3, crforge fork `d12a73e1`.

Code source for every `libg` entry: the analysed Ghidra project of `clash-royale-rl/captured/libg.decrypted.so`, client 16.402.20, in `~/tools/cr-ghidra-proj`, through a private copy, read-only and with no re-analysis. No addresses here, per the [rules](README.md). Ghidra holds no references to these strings, so `adrp` and `add` pairs building each string's address were scanned for in the ELF, and the functions around them were decompiled. To find the code again, look up the anchor string. These are short scripts, described here rather than committed.

### tower-selection-rows: which towers are baked
- decision: every building row that an in-use tower selection's spawn group places: `support_cards.toml`, each card not `NotInUse`, its `SpawnGroup`'s `Objects`' `Data`. That gives `Cannoneer`, `ChefTower`, `ChefTowerKing`, `DaggerDuchess`, `KingTower` and `PrincessTower`, each by the rules the default pair already had (`tower-troop`, `king-tower`, `tower-ruin` in [`w22-arena-towers.md`](w22-arena-towers.md)). What a tower fires is baked for the roster and the effects: every projectile row a walk from the tower's row reaches, by the roster's own walk (`tower_projectiles`). That is its `Projectile`, its troop's, and any its actions fire, such as `ChefTower_CookingAction`'s `BuffProjectile`, `ChefTower_pancake_projectile`. The bake refuses a card whose spawn group places nothing, or places anything but a building.
- source:
    - table: `csv_logic/support_cards.toml`: `SpawnGroup`, `NotInUse`
    - table: `csv_logic/spawn_groups.toml`: `King_PrincessTowers`, `King_CannonTowers`, `King_KnifeTowers`, `King_ChefTowers`
    - table: `csv_logic/buildings.toml`: `FileName`, `BlueExportName`, `RedExportName`, `BlueTopExportName`, `RedTopExportName`, `AttachedCharacter`, `AttachedCharacterHeight`, `DeathEffect`, `Projectile`, `ProjectileEffect`, `HitSpeed`, `LoadTime`, `IsSummoner` on those rows
    - crforge: core/src/main/java/org/crforge/core/battle/replay/ReplayScenario.java, `BUILT_TOWER_SELECTIONS`: the same four selections; `GoblinQueen_SpawnAbility` is not built
- version: 16.635.3
- method: `tower_rows` in `tools/bake/bake_roster.py`, used by both bakes; `TowerRows`, `TowerProjectiles` and `ReachedRowsTest` in the bakes' tests. One bake to a scratch directory with `--write-lock` on copies of the locks; the eight new sources (six for the roster, two for the effects) were added to the committed locks from it, and a second run against the committed locks without `--write-lock` accepted them.
- confidence: Known for the rows and the art. Which name the battle tells for `ChefTowerKing` was not read; both it and `KingTower` are baked with the same exports.
- notes: tracked as `tower-troops`. No committed trace stands these selections.

### tower-troop-top: a tower troop's own top part
- decision: a tower troop whose own row has `BlueTopExportName` or `RedTopExportName` draws that export's first frame, held, at the troop's place, lift and mirroring, over the troop and under the tower's top. Only `TowerCannoneer` has one: `Cannoneer_Bottom`.
- source:
    - table: `csv_logic/characters/*.toml` `TowerCannoneer`: `BlueTopExportName`, `RedTopExportName`
    - asset: `sc/chr_cannoneer_troop.sc` `Cannoneer_Bottom`: one frame
    - findings: [`roster-2d.md`](../findings/roster-2d.md): a unit's top is drawn over its body, data-driven
- version: 16.635.3
- method: `TowerTroop` in `test_bake_roster.py`; `StageTest.troopTop`.
- confidence: Known for the columns. Where the part goes among the tower's parts is the roster's rule carried over, not read for a tower: **Believed**.
- notes: tracked as `tower-troop-attach`.

### king-clip-controller: what moves the King's clips
- decision: no change to the renderer's `king-tower` rule. The King tower's clip and the King's go from `idle` to `start`, then `stop`, on activation, and nothing changes them on a shot.
- source:
    - libg: the routine that loads `king_dummy` and names `King_blue` and `King_red`. It hands the tower's clip to a controller, which checks the clip for `idle`, `start` and `stop`. It also swaps `default_blue_turret_placeholder` for `default_blue_turret`. Anchor strings: `king_dummy`, `default_blue_turret_placeholder`.
    - libg: that controller's virtual table, reached through the object the tower's set-up creates next to `GO_SPRITE`. One slot plays `stop`, with its second list at the last frame, when an entity flag is clear, and `idle`, with that list at frame 0, when it is set. The per-frame slot counts down a delay held on the object, then plays `start` to `stop` once, and goes back to `idle` when the flag is set again. Four more slots return at once. Anchor strings: `start` and `stop`, which these slots load.
    - libg: the tower's set-up, which sets that delay to 0.3 s under a condition of two calls that were not resolved
    - libg: the per-frame sprite update, anchor strings `pump_start`, `idle_start`, `throw_start` and `action_frame`, for the labels a building's moves key on
    - asset: `sc/building_tower.sc` `KingTower_blue`, `KingTower_red`, and `sc/chr_king.sc` `King_blue`, `King_red`: labels `idle` 0, `start` 1, `stop` 97 only; the tower clips' only named children are `turret` and `king_dummy`
- version: code 16.402.20, art 16.635.3: **approximated**
- method: `adrp` scan for the anchor strings, then Ghidra decompiles of the functions they fall in; the clips read from the package with the bake's reader.
- confidence: Known for the controller's slots and for the labels. **Believed**: that the flag means inactive; that the King's clip goes to the same controller, since the decompile is cut short after the swap; that the empty slots are its attack and hit events; and that no code outside the routines read moves these clips on a shot.
- notes: tracked as `king-attack` (a tracked gap, not confirmed: issue #53; confirm by reading the controller's base class and the code after the `king_dummy` swap, or comparing with a real-client recording) and `king-activation`. The 0.3 s delay and the return to `idle` are not applied.

### king-attack-effect: what shows of the King's shot
- decision: `KingTower`'s `ProjectileEffect`, `King_attack`, at the new `KingProjectile`, by the effects' `projectile-launch` rule; and `KingProjectile`'s `HitEffect`, `cannon_hit`, by `projectile-impact`, now that the effects' table holds each tower's projectile.
- source:
    - table: `legacy_vfx/effects.json` `King_attack`: a sound and the emitters `cannon_firePareticles`, `cannon_glow`, `cannon_glow_top` and `cannon_smoke1`, all on `Above`; `cannon_hit`
    - table: `legacy_vfx/effects.json`: `ArcherTowerAttack`, `royal_chef_attack`, `TowerKnifeThrowerAttack` and `ArrowHit`, each a sound only
    - findings: [`effects.md`](../findings/effects.md): `ProjectileEffect` fires as a projectile is created, at the new projectile (Known, code 16.402.20)
- version: 16.635.3; the firing rule is from 16.402.20 code
- method: read from the effects bake's output: `KingTower`'s row carries `ProjectileEffect` `King_attack`, and `KingProjectile`'s row carries `HitEffect` `cannon_hit` once the bake adds tower projectiles. Not checked on a frame: renders are staging's.
- confidence: Known for the table. That they show on a frame was not checked here.
- notes: tracked as `king-attack`, `tower-shots`.

### ground-water-shader: the river on this arena
- decision: no change. The river is `goblin_bgr`'s own looping children, with no shader.
- source:
    - libg: the battle ground's loader. With two flags set, it finds a child named `water_shader` in the ground's clip and sets the water shader on it, and on nothing else. Anchor string: `water_shader`.
    - asset: `sc/level_goblin_arena.sc` `goblin_bgr`: no named child; the file's strings hold no `water_shader`
    - asset: `sc3d/shaders/custom_special_shader_water.frag.shader`: reads `s_params`, and draws `s_texture` unchanged where its red is 0
    - table: `csv_logic/arenas.csv` `Arena1`: `Water` blank, `WaterParamMapFilename` `NULL`
- version: code 16.402.20, art 16.635.3: **approximated**
- method: `adrp` scan and decompile; child names and strings read with the bake's reader.
- confidence: Known that this ground has no child for the shader. The two flags were not traced, so that one is `ENABLE_WATER_SHADERS_IN_BATTLE` is **Believed**. Other arenas' grounds were not surveyed.
- notes: tracked as `river-water`; the children's phase stays `nested-clip-phase`.
