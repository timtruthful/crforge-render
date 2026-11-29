# How a projectile is posed in flight

**Question:** how does the client turn a projectile, lift it and choose its frame, and where does its shadow go?

**Answer:** on client 16.402.20, the per-frame projectile update is readable and answers all four. It does not settle them for this build: the assets and tables are 16.635, whose code cannot be read. Its frames are the flight's **slope**, not a loop. `use360Frames` art also turns in the plane, 90 or 270 degrees past the heading, which is why it drew upright when it did not. Height comes from the sim, shows at half its value on screen, and makes the art up to half as big again. The shadow lies on the ground at the art's place, turned with it.

**All code-derived results describe client 16.402.20, not this build** (W-05's version caveat). Data and sim facts are 16.635.3, crforge fork commit `b2c663a9e9022a6b6c16caee068d367bcb6e784b`. Nothing here has been compared with a real client, which no recording allows yet. Provenance: [`../provenance/projectile-pose.md`](../provenance/projectile-pose.md).

## The client's rule

The update belongs to the class whose only reader of the row's shadow export is its constructor's init (**Known**, code: the shadow column's getter has one caller). It is the plain 2D path: a row with a 3D prefab takes another branch, not read here.

**Known (code)**, with `dz` the height's change this tick and `N` the clip's frames:

| What | Rule |
|---|---|
| Point aimed at | The live target if the row is `Homing` and holds one, otherwise the aim |
| Heading | `atan2` of that point minus the projectile's logic position, so not tweened between ticks |
| No movement | The last heading is kept. It starts at -1 degree |
| Other side's view | Heading + 180 |
| Height | Last tick's height + render share × `dz` |
| Screen | `y` on screen is `(y − height / 2)` × the scale, in the same units as `x` and `y`. A view flip turns `x` and `y` and never height |
| Size | `Scale`% × `(1 + min(0.5, height × 0.002 × 0.02))`, height in game units |
| Frame, ordinary row | `N/2 + atan(dz × 0.002) × N × 0.3501401`, kept to the clip. Level is the middle frame |
| Frame, `use360Frames` row | `N/360 × (atan2(dz, Speed) in degrees + 270) mod N`. The other side takes `N − 1 −` that |
| Turn, `use360Frames` row | Heading + 90, or + 270 for the other side |
| Flying body | A row with `ProjectileRadius`, and either `ProjectileRange` without `Homing`, or `CheckCollisions`, or a circle scatter: none of the three rows above. Its clip keeps running |
| `BowlerProjectile` only | A flying body whose height gains `\|sin(distance from start / Speed × 0.4)\|`, in units of 500 game units |
| Layer | `Object` (index 10 of W-05's table) |
| Shadow | `ShadowExportName`, or `RedShadowExportName` for the other side, from the row's file. At the projectile's place with height 0. Scale 1, so no `Scale` and no height growth. Turned to the art's final turn, unless `ShadowDisableRotate` |

**Believed:**

- The flying body test is the sim's. Two of its fields were not named by the loader, but the structure is that of crforge's `ProjectileData.homingLike` (`ProjectileData.java:245-253`), which names them `projectileRange` and `circleScatter`.
- `dz` uses the logic object's stored previous height, read here as last tick's.
- The heading's threshold field is the row's `MinimumLengthForVisualAngleCalculation`. The name's string is in the capture with no recovered reader. The threshold is 0 on all rows but 3 hero rows (10 units), and the renderer holds to 0.

## The version difference

The rule is 16.402.20's. Everything it is applied to is 16.635. 16.635.x code is not readable (W-05, G11), so the rule is unconfirmed on this build, and every gap it answers stays `approximated` in the parity list, not `matched`.

What was checked, and what it is worth (**Known**, measured):

- Of the columns this build's projectile rows use, 36 are not named by the 16.402.20 row loader. Those that matter here were looked for in the capture as strings, and all are present: `ConsiderZDistance`, `ShadowDisableRotate`, `MinimumLengthForVisualAngleCalculation`, `ProjectileRange`, `Scatter`, `UseFixedEffectSourcePosition`, `DoEffectSourcePositionHeightCorrection`, `InitialCollisionCheckFilter`, and the actions `ActionCannonBarrage` and `CannonProjectileSpawn`. So these are not columns added after that client. A string being present does not show what the code does with it.
- This build's art behaves as the rule says (next section). That is consistent with the rule still holding. It would also hold if the rule had changed in ways the art does not show.

Not checked: whether any constant in the rule (the slope factor, the size growth, the half height) changed. A later capture or a recording would settle it, and either is the captain's call.

## Art agrees with the rule

An independent check, measured on this build's baked clips with a long-axis fit (**Known**, data):

| Clip | What its frames do | What the rule says |
|---|---|---|
| `projectile_spear_360`, 33 frames | Long axis stays on `y`. Length 38 near frames 6 and 27, 12 near frames 15 to 18 | Level flight is 3N/4 = frame 24 to 25, near full length. Straight up or down is short. The art is a turn in depth, not in the plane |
| `projectile_arrow_basic_enemy`, 15 frames | Long axis on `x`, length 23 near frame 4 and 3 near frame 12 | Level is frame 7. Frames are a pitch, so a loop was wrong |
| `evo_cannon_projectile`, 42 frames | Long axis on `y` on every frame, 77 × 342 | See below |

## Height on screen, and a shot at a flyer

The captain saw shots land under flying units rather than at them. Checked against the game's own evidence:

| Step | What it shows | Tag | Evidence |
|---|---|---|---|
| 1 | A flying unit's height in the battle is its row's `FlyingHeight` | Known | crforge `core/.../pathfinding/state/EntityStateVisit.java:373`, `entity.setZ(config.flyingHeight())`. `FlyingHeight` is 1500 to 4000 on 25 rows of this build |
| 2 | A homing shot is aimed at its target's place **and height**, and its arc ends there | Known | crforge `core/.../battle/projectile/ProjectileFlight.java:345-354`, `snapToTarget`, and `arcHeight` |
| 3 | The client places every game object's sprites at its logic position and height, tweened between ticks, through one setter | Known (code, 16.402.20) | The game object graphics' base update, which the projectile update calls first. It gives each attached sprite the interpolated `x`, `y` and height, and the sprite's setter scales them by 0.002 into the world-to-screen helper |
| 4 | That helper takes half the height off the screen's `y`, for every caller | Known (code, 16.402.20) | The same helper as the projectile rule's "Screen" row |
| 5 | Characters take that path | **Believed** | The base update is a vtable entry, called from the projectile update and three other graphics classes. A direct call from the character update was not traced. The character update reads the logic height only to place effects, by the same height |

So in the client a shot and its flying target both show at half the target's height, and meet there. The renderer drew projectiles at half their height, by step 4, but lifted flyers by their whole `FlyingHeight`: the shot ended half a `FlyingHeight` below the flyer it hit. That is the captain's report, and the cause is the flyer's lift, not the shot.

The renderer now lifts a flyer by half its `FlyingHeight`, through the same `Projection.lift` as a projectile's height. Its health bar moves with it. Since fork PR #23 the API tells every character's height (`EntityFrame.characterHeight`), so the battle's own value is drawn, tweened between ticks: a flyer's `FlyingHeight` (the value the row's column stood in for before, step 1), a Mega Knight's leap and a river jump ([`dash-leap.md`](dash-leap.md), #181).

Not settled: a client recording would show whether flyers sit at half height (step 5), and the rule is 16.402.20's (see the version difference).

## What the sim tells

| Fact | Tag | Evidence |
|---|---|---|
| `EntityFrame.height` is the sim's height for a projectile, 0 otherwise | Known | `presentation-api/.../EntityFrame.java`, filled from `getZ()` in `BattleAdapter.java` |
| The height is the start height, a share of the climb to the aim height, and a parabola from `Gravity` | Known | `ProjectileFlight.arcHeight`, `ProjectileFlight.java:415-436` |
| **`aimX` and `aimY` are a place in the arena, not a direction** | Known | `ProjectileEntity.aim`, `ProjectileEntity.java:838-850` |
| A homing row's aim is moved onto its target as it flies, which is why aim minus position stands for the client's live target | Known for the call; Believed that its timing matches | `ProjectileFlight.java:353` |
| The API does not tell the sim's start position, target, launch facing or launch delay | Known | `presentation-api/.../package-info.java` lists them as TODO |

## What the renderer does

It follows the table, on the screen's own heading, with these differences, each tracked in [`../parity/README.md`](../parity/README.md):

- The other side's view is a half turn of the projection, so its heading comes from the vector rather than adding 180. The result on screen is the same for anything that has moved. The -1 start is shown as it is in both views.
- A start position is the first position told, as the API has no start. It only affects the Bowler's bounce.
- Shadows paint with ground art, not through the character silhouettes' shadow pass ([`character-shadow.md`](character-shadow.md)). The client's container for them was found, and which of `Shadow` and `ShadowGameObjects` it is was not read.
- `use360Frames` frames use the row's `Speed`, as the client does, so a launch's speed override is not seen.

## Tables

Counted over the 179 `PROJECTILE` rows of this build, after merging each row's `Base` chain (**Known**, data; `assets/csv_logic/**`).

| Column | Rows | Notes |
|---|---|---|
| `ExportName` | 164 non-empty | |
| `ShadowExportName` | 129 non-empty | `projectile_arrow_shadow` is the most common |
| `RedShadowExportName` | 7 | |
| `Gravity` | 107 non-zero | Drives the sim's height, not the renderer |
| `ConstantHeight` | 26 | 1000 to 3000. Also the sim's |
| `use360Frames` | 20 | |
| `TrailEffect` | 119 | Almost all are particle emitters. 17 rows' effects also hold a `SWF` part |
| `ShadowDisableRotate` | 2 | `BowlerProjectile`, `BowlerHeroProjectile` |

Four rows name their own `ExportName` as their shadow, and the renderer draws what the row says: `EliteArcherArrow`, `SuperArcherChargeArrow`, `SuperEliteArcherArrow`, `EliteArcherArrow_Chess`. Four rows have an empty shadow column and draw none: `Furnace_Rework_Projectile`, `BlowdartGoblinEvoProjectile`, `Furnace_Evolution_Projectile`, `BarbLogHeroProjectileReRolling`.

Crown towers are not card forms, so the roster's walk does not reach what they fire. `KingTower` fires `KingProjectile` and `PrincessTower` fires `TowerPrincessProjectile` (**Known**, data). The bake now follows those two.

## Export orientation

Exports do **not** all point along +x, and the rule has no per-export orientation. An ordinary row turns to its heading, and a `use360Frames` row carries its own offset.

The one ordinary row the roster review found with its length along `y`, `Cannon_EV1_barrage_projectile`, is explained by its flight. The sim launches it "aimed straight down at the same point" (`core/.../battle/action/CannonProjectileSpawn.java:12-18`). It never moves across the arena, so it keeps the -1 degree start, and art along `y` stands upright while its height falls. **Known** for the sim on 16.635.3 and for the rule on 16.402.20, **Believed** for the rule on this build and that this is why the art is drawn so. [`projectiles-level-flight.png`](../renders/w22-projectiles/projectiles-level-flight.png) gives every row the same heading to test it, so this one row's cell shows a turn it never takes in a battle.

## Seen on the art

[`projectiles-level-flight.png`](../renders/w22-projectiles/projectiles-level-flight.png) draws rows at one heading, up and to the right, for both sides. Spears and goblin rockets point that way for both, which also checks the 90 and 270 degree offsets and the reversed frames. These were not used to derive the rule. `RocketSpell`'s two sides show different frames at level, as the rule says, and its body lies ahead along the heading for both (**Known**, measured centroid). Whether that is what the client shows has no reference.

## Still open

| Id | Open question | Until resolved |
|---|---|---|
| P1 | `TrailEffect`: when it starts and how it follows. Emitters are not run by the renderer at all | Not drawn. Tracked |
| P2 | `HideWhenDelayed` needs a launch delay the API lacks | The projectile shows while delayed. Tracked |
| P3 | `AlwaysResetAnimation`'s child reset was seen on init only | Not applied. Tracked |
| P4 | Whether the rule still holds on 16.635.x | Tracked against every code result, W-05's G11 |
