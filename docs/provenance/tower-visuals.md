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
- version: 16.635.3; data 17.456.261206: moved, see `move-chef-cooking`
- method: `tower_rows` in `tools/bake/bake_roster.py`, used by both bakes; `TowerRows`, `TowerProjectiles` and `ReachedRowsTest` in the bakes' tests. One bake to a scratch directory with `--write-lock` on copies of the locks; the eight new sources (six for the roster, two for the effects) were added to the committed locks from it, and a second run against the committed locks without `--write-lock` accepted them.
- confidence: Known for the rows and the art. Which name the battle tells for `ChefTowerKing` was not read; both it and `KingTower` are baked with the same exports.
- notes: tracked as `tower-troops`. No committed trace stands these selections.

### tower-troop-top: a tower troop's own top part
- decision: a tower troop whose own row has `BlueTopExportName` or `RedTopExportName` draws that export's first frame, held, at the troop's place, lift and mirroring, over the troop and under the tower's top. Only `TowerCannoneer` has one: `Cannoneer_Bottom`.
- source:
    - table: `csv_logic/characters/*.toml` `TowerCannoneer`: `BlueTopExportName`, `RedTopExportName`
    - asset: `sc/chr_cannoneer_troop.sc` `Cannoneer_Bottom`: one frame
    - findings: [`roster-2d.md`](../findings/roster-2d.md): a unit's top is drawn over its body, data-driven
- version: 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: `TowerTroop` in `test_bake_roster.py`; `StageTest.troopTop`.
- confidence: Known for the columns. Where the part goes among the tower's parts is the roster's rule carried over, not read for a tower: **Believed**.
- notes: tracked as `tower-troop-attach`.

### king-clip-controller: what moves the King's clips
- decision: no King attack clip is drawn. The King tower's clip and the King's go from `idle` to `start`, then `stop`, on activation, and nothing changes them on a shot.
- source:
    - libg: `FUN_0093f4e4`, the routine that loads `king_dummy` and names `King_blue` and `King_red`. It hands the tower's clip to a controller (`FUN_00963e70`, which checks the clip for `idle`, `start` and `stop`). Past the call Ghidra takes for one that does not return (`FUN_0152fcc4`, a string destructor), read as instructions (`0x0093f5a0` to `0x0093f700`): the King's clip is scaled by 1.5 (`FUN_01343bc8`) when `FUN_00ee08e0(row)` and `FUN_01093d3c(entity) >= 2`, handed to the same controller (`FUN_00963e70(x19, clip)`), and swapped in for the `king_dummy` child (`FUN_01342a8c`); each turret clip of the placeholder swaps (`FUN_00940470`) is handed to it too
    - libg: the tower's set-up `FUN_00936e58` (`0x009385fc` to `0x00938654`): when `FUN_00ee13e0(row)`, a 0x40-byte object, base constructor `FUN_00964590` (vtable `0x0198eef8`), then its own vtable (`*0x01a7efb8 + 0x10`, `0x0198eec8`), pushed on the graphics' list `+0xc50`; its delay (`+0x8`) set to 0.3 under `FUN_00ee08e0(row)` and `FUN_01093d3c(entity) >= 2`
    - libg: the controller's table `0x0198eec8`: `FUN_009644f4`, `FUN_00964544` (destructors), `FUN_00964224` (the set-up: `stop` and the second list at its last frame with the status bits `*0x01a7f010 | *0x01a7f008` clear, else `idle` and frame 0), `0x009643a0` (the per-frame slot); the base's table `0x0198eef8`: `ret`, `b operator delete`, `ret`, `ret`. The character graphics update calls each listed controller's `+0x18` with the update's time (`0x00940d78` to `0x00940dac`)
    - libg: the per-frame sprite update, anchor strings `pump_start`, `idle_start`, `throw_start` and `action_frame`, for the labels a building's moves key on
    - asset: `sc/building_tower.sc` `KingTower_blue`, `KingTower_red`, and `sc/chr_king.sc` `King_blue`, `King_red`: labels `idle` 0, `start` 1, `stop` 97 only; the tower clips' only named children are `turret` and `king_dummy`
- version: code 16.402.20, art 16.635.3: **approximated**
- method: `adrp` scan for the anchor strings, then Ghidra decompiles; for the cut stretch, a pseudo-disassembly (`#53`); the vtables read as pointers; the clips read from the package with the bake's reader.
- confidence: Known for the controller's slots, that the King's clip is under it, and the labels. **Believed**: that the flag means inactive, and that no code outside the routines read moves these clips on a shot.
- notes: `king-attack` (approximated, #53 closed), `king-activation`. The 0.3 s delay, the return to `idle` and the 1.5 scale are not applied.

### king-attack-effect: what shows of the King's shot
- decision: `KingTower`'s `ProjectileEffect`, `King_attack`, at the new `KingProjectile`, by the effects' `projectile-launch` rule; and `KingProjectile`'s `HitEffect`, `cannon_hit`, by `projectile-impact`, now that the effects' table holds each tower's projectile.
- source:
    - table: `legacy_vfx/effects.json` `King_attack`: a sound and the emitters `cannon_firePareticles`, `cannon_glow`, `cannon_glow_top` and `cannon_smoke1`, all on `Above`; `cannon_hit`
    - table: `legacy_vfx/effects.json`: `ArcherTowerAttack`, `royal_chef_attack`, `TowerKnifeThrowerAttack` and `ArrowHit`, each a sound only
    - findings: [`effects.md`](../findings/effects.md): `ProjectileEffect` fires as a projectile is created, at the new projectile (Known, code 16.402.20)
- version: 16.635.3; the firing rule is from 16.402.20 code; held on data 17.456.261206 (`move-recheck`)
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
- version: code 16.402.20, art 16.635.3: **approximated**; the shader not re-checked on 17.456.261206 (`client-files-pin`)
- method: `adrp` scan and decompile; child names and strings read with the bake's reader.
- confidence: Known that this ground has no child for the shader. The two flags were not traced, so that one is `ENABLE_WATER_SHADERS_IN_BATTLE` is **Believed**. Other arenas' grounds were not surveyed.
- notes: tracked as `river-water`; the children's phase stays `nested-clip-phase`.
