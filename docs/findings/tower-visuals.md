# The rest of the tower visuals: the King's attack, the other tower kinds, river water

Issue #32. Data 16.635.3, client code 16.402.20 (the analysed Ghidra project of `libg.decrypted.so`), crforge fork `d12a73e1`. Rules read in 16.402.20 code and applied to 16.635 data are **approximated** (vision.md). Sources are in [`../provenance/tower-visuals.md`](../provenance/tower-visuals.md), gaps in [`../parity/README.md`](../parity/README.md).

## Answer

**The other tower kinds now draw from the package instead of squares.** Every tower an in-use tower selection places (`support_cards.toml`, each card's `SpawnGroup`) is baked: `Cannoneer`, `DaggerDuchess`, `ChefTower` and `ChefTowerKing` besides the default pair. Each one draws by the rules the princess tower already follows: the `StarTower` base, its troop by `attack1` and `idle1`, the tower's top, its ruin. `TowerCannoneer` also gets the part its own row draws over it, `Cannoneer_Bottom`, by the roster's rule for a unit's top. What they fire is baked too: every projectile row a walk from a tower's row reaches, so `CannoneerProjectile`, `TowerKnifeThrowerProjectile`, `ChefTower_spatula_projectile`, and the pancakes the Chef's cooking throws, `ChefTower_pancake_projectile`.

**The King has no attack animation, by the client's code (#53, read on 16.402.20; approximated).** The client object that drives the King tower's and the King's clips plays `idle` while the King is inactive. It plays `start` to `stop` once when the King wakes, and goes back to `idle` if the King becomes inactive again. The King's clip is handed to that same object, read past the `king_dummy` swap where the decompile had stopped, and the object's class has no slot an attack or a hit reaches: the four "empty slots" read before are its base class's own table. What stays **Believed** is that no code outside the routines read moves these clips on a shot; a client recording would close it. The shot's visible part is `King_attack`, the tower's `ProjectileEffect`: four emitters on `Above`, and the effects' `projectile-launch` rule already plays it at the new cannonball. The parity list said none of it played, and that was wrong.

**The tower shots' impacts now play where they have art.** The effects' table held only the two tower rows and what the 2D forms reach, and no form reaches a tower's projectile. So `KingProjectile`'s `cannon_hit` never played, although the parity list said it should. The effects bake now adds every projectile row a tower's walk reaches. `ArrowHit`, `TowerPrincessProjectile`'s impact, is sound only, so it draws nothing.

**The river has no water shader on this arena (Known for the art; the rule is approximated).** The client's battle-ground loader applies its water shader only to a child named `water_shader` in the ground's clip, and only when two flags hold. `goblin_bgr` has no named child at all, and `level_goblin_arena.sc` holds no `water_shader` string. So the client draws this river as the clip's own looping children, which is what the renderer does. What stays open is each child's phase (`nested-clip-phase`).

**That is not parity.** Nothing here has been compared with the real game, as no reference recording exists. And no committed trace stands a tower selection other than the default, so none of the new towers has been seen in a battle.

## What was found

**The towers a battle can stand come from the data (Known, table).** `support_cards.toml` has five tower selections. Four are in use: `King_PrincessTowers`, `King_CannonTowers`, `King_KnifeTowers` and `King_ChefTowers`. `GoblinQueen_SpawnAbility` is marked `NotInUse`, and crforge does not build it either (`ReplayScenario.BUILT_TOWER_SELECTIONS`). Each in-use card's spawn group places a king and two princess-side towers:

| Selection | King | Princess side | Troop | Troop art |
|---|---|---|---|---|
| `King_PrincessTowers` | `KingTower` | `PrincessTower` | `TowerPrincess` | `chr_princess.sc` |
| `King_CannonTowers` | `KingTower` | `Cannoneer` | `TowerCannoneer` | `chr_cannoneer_troop.sc` |
| `King_KnifeTowers` | `KingTower` | `DaggerDuchess` | `TowerKnifeThrower` | `chr_knives_thrower_troop.sc` |
| `King_ChefTowers` | `ChefTowerKing` | `ChefTower` | `Chef` | `chr_royal_chef.sc` |

**The princess-side towers share one building (Known, table and bake).** All four rows name `StarTower_base_*` and `StarTower_top_*` in `building_tower.sc`, with `TowerExplode` as their `DeathEffect`, so they share the ruin `Tower_destroyed_ground1`. They differ in the troop, the projectile, `HitSpeed` and `LoadTime`. `ChefTowerKing` is `KingTower` under another key, with the same exports, ruler and ruin. Its `Name` column is `KingTower`. Which name the battle tells for it was not read: crforge's `ChefTower` is told by its key. Both keys are baked with the same art, so either draws the King.

**What the bake read of the new troops (Known, read from the package):**

| Troop | Blue clips | Red clips | Also in the file, named by no column read |
|---|---|---|---|
| `TowerCannoneer` | `attack1`, `idle1`, `run1`, 9 directions | `attack1`, `idle1` | none: `Cannoneer_Bottom` is its `BlueTopExportName` and `RedTopExportName` |
| `TowerKnifeThrower` | `attack1` to `attack4`, `idle1` | the same | none |
| `Chef` | `attack1`, `attack2`, `idle1`, `idle2` | the same | `Royal_Chef_top_*` and `Royal_Chef_top_red_*`: `attack1`, `attack2`, `idle1`, `idle2` |

Every attack clip has an `action_frame` label, as `TowerPrincess`'s do. The renderer plays `attack1` while the tower is `ATTACKING` and `idle1` otherwise, as it does for the princess. Which of the Duchess's four attacks the client plays, and when the Chef plays `idle2` and `attack2`, were not read (`tower-troop-variants`). The Chef's `top` clips are not drawn (`chef-top`).

**The King's controller (Known, code 16.402.20, except where marked).** The tower's set-up makes a small controller object (`operator new(0x40)`, base constructor `FUN_00964590`) when a row test holds (`FUN_00ee13e0`), keeps it in the graphics' controller list (`+0xc50` to `+0xc58`), and hands it the tower's clip (`FUN_00963e70`), which checks the clip for the labels `idle`, `start` and `stop`. The set-up then makes `King_blue` or `King_red`, scales it by 1.5 when two tests hold (`FUN_00ee08e0`, one of the battle's tower rows, and `FUN_01093d3c` of the entity 2 or more; not followed), **hands it to the same controller** (`FUN_00963e70`) and swaps it in for the `king_dummy` child (`FUN_01342a8c`). Each turret clip the placeholder swaps make goes to that controller too. Ghidra had stopped the decompile at a string destructor it takes for one that does not return; the instructions after it were read directly. The controller keeps two lists of clips and acts on an entity flag. That the flag means "inactive" is **Believed**: it is what the behaviour fits.

Its class's table (`0x0198eec8`) has four slots, all its own: two destructors (`FUN_009644f4`, `FUN_00964544`), the set-up (`FUN_00964224`) and the per-frame update (`0x009643a0`), which the character graphics update calls on every controller in its list each frame (`0x00940d78`). The four slots after it (`0x0198eef8`: `ret`, a deleting destructor, `ret`, `ret`) are the base class's table, the one its constructor stores; they are not more slots of the controller, as the earlier read took them. So no attack or hit event reaches the controller:

- set-up: with the flag clear, it plays `stop`, and sets the second list's clips to their last frame. With it set, it plays `idle`, and the second list at frame 0.
- each frame: while the flag is clear and the controller has not started, it counts down a delay, then plays `start` to `stop` once, and runs the second list from frame 0 to its last frame. If the flag is set again, it goes back to `idle`. The delay is 0, or 0.3 s when the same two tests as the 1.5 scale hold.

The second list holds the tower's bar clips, handed over by the object graphics' set-up (`FUN_00936e58` through `FUN_00964088`, a clip of two or more frames, so only the king tower's `Summoner` bar): that is what plays its intro (`hud.md`, "Health bars", provenance `hud-039`).

So the King's clips change only with its activation. That matches `king-activation`: `idle`, then `start` to `stop` from the wake, then `stop`. It also says two things the renderer does not do: the King goes back to `idle` if it becomes inactive again, and the 0.3 s delay. The battle never puts the King back to sleep, so the first does not arise. The second is tracked under `king-activation`.

**The generic per-frame sprite update keys on labels the King's clips lack (Known, code 16.402.20).** The client's per-frame update of a unit's or building's sprite drives a building's attack and its other moves by these labels: `action_frame`, `action_frame1` and `action_frame2`, `pump_start` and `pump_stop`, `idle_start` and `idle_end`, and the `charge_`, `jump_`, `recover_`, `pull_`, `loop_` and `throw_` pairs. `KingTower_*` and `King_*` hold only `idle`, `start` and `stop`, so none of those branches finds a label on them. That no other code moves these clips on a shot is **Believed**: only the routines named here were read.

**A second turret swap does nothing on this art (Known).** The same set-up also swaps a child named `default_blue_turret_placeholder` for `default_blue_turret`. `KingTower_blue` and `KingTower_red` name only `turret` and `king_dummy`, and `building_tower.sc` exports neither name, so the swap finds nothing here. It may matter for tower skins (`arena-themes`).

**Shot effects are sound only, apart from the King's (Known, `legacy_vfx/effects.json`).** These are sound alone: `ArcherTowerAttack` (the princess tower's and the Cannoneer's `ProjectileEffect`), `royal_chef_attack` (the Chef tower's), `TowerKnifeThrowerAttack` (the Duchess's troop's) and `ArrowHit`. `King_attack` has a sound and four emitters. So on screen a tower's shot is its projectile, its trail where the row has one, and its impact where the row has one: `cannon_hit` for the King, `Cannoneer_explosion` for the Cannoneer, and `royal_chef_spatula_die` for the Chef.

**The water shader (Known, code 16.402.20 and shader 16.635).** The ground loader looks up a child named `water_shader` in the ground's clip, and only then sets the shader on it. Two flags must hold first, and neither was traced. That one of them is `ENABLE_WATER_SHADERS_IN_BATTLE` is **Believed**: the name fits, and the flag was not followed to that global. The 16.635 shader `custom_special_shader_water` reads a parameter map, and where the map's red is 0 it draws the texture unchanged. `Arena1`'s `WaterParamMapFilename` is `NULL`. On `PvP_goblin` the shader has no child to apply to, so whatever those flags hold, it changes nothing here. The other arenas' grounds were not surveyed for a `water_shader` child (`arena-themes`).

## What was run

| Check | Result | Tag |
|---|---|---|
| `tools/bake/test_bake_roster.py`, `test_bake_effects.py` | Pass: which towers are baked, a troop's top, and that each tower's projectile reaches the effects' table | Known |
| `:plugin:test`, `:audio:test`, `:harness:test` | Pass (`StageTest` covers a tower troop's top) | Known |
| One bake of the roster and the effects, to a scratch directory, with `--write-lock` on copies of the locks, before the tower walk took the pancake | Roster: 6 sources added, the three troop `.sc` files and their atlases. Effects: 2, `chr_royal_chef.sc` and its atlas. Every source hash already in the locks is unchanged. Against the bake before this change: no existing output under `sc/` changed, the six towers are in `arena.json` with `KingTower` and `PrincessTower` unchanged, `roster.json` gains the three projectiles, and `KingProjectile`'s `forms` gains `ChefTowerKing`. No new gap in the manifest | Known |
| The same bakes again with the tower walk, against the committed locks without `--write-lock` | Both accepted. Against the first run, only `roster.json`, `effects.json`, their manifests and the Chef's `sc` files changed: `ChefTower_pancake_projectile` is added, with its art, shadow, trail `royal_chef_pancake_trail` and impact `cannon_hit`. `TowerPrincessProjectile`'s `forms` also lists the other three princess-side towers: their troops' own rows name it as their `Projectile`, and the tower's row names another. Which one the battle fires is the battle's; `forms` only records what reaches a row No new gap | Known |
| Renders, scene hashes, a viewer | Not run: staging owned them (docs/validation.md, "The staging branch, retired") | Not run |

## What the API would need

| Missing | For | Now |
|---|---|---|
| Each side's tower selection, or its towers' rows named as the client does | Seeing the new towers in a committed trace | The bake draws any of them by the name the battle tells |
| An activation state on the King's frame | `king-activation`, including the controller's return to `idle` | Derived from hit points and towers |
