# Provenance: how a projectile is posed in flight

Findings: [`../findings/projectile-pose.md`](../findings/projectile-pose.md). crforge paths are at fork commit `b2c663a9e9022a6b6c16caee068d367bcb6e784b`.

**Version difference.** Each `libg` entry below is client 16.402.20. The art, tables and sim are 16.635.3 and client 16.635.7, whose code cannot be read. A migration must re-check them first if newer code becomes available. The findings list what was checked.

Code source for every `libg` entry: the analysed Ghidra project of `clash-royale-rl/captured/libg.decrypted.so`, client 16.402.20, in `~/tools/cr-ghidra-proj`, through a private copy, read-only and with no re-analysis. The briefed `cr-engine-re/ghidra-proj` copies hold a 52 KB stub. To find the code again, look up the anchor string, then follow as described. No addresses here, per the [rules](README.md).

### projectile-rule: the client's pose rule
- decision: `ProjectilePose` and `Scene.Units.body` apply the table in the findings, and `projectileShadow` its last row.
- source:
    - libg: the projectile row's loader, found from the column strings `ShadowExportName`, `use360Frames`, `ProjectileRadius`, `Speed`. It gives each column's field.
    - libg: the shadow column's getter has one caller, the projectile graphics' init, which also reads `use360Frames`. Its class's update is a neighbour on the same vtable: it is the one that names the literal `BowlerProjectile` and calls the frame setter. Question: how is a projectile turned, lifted and framed? It showed all of them.
    - libg: the world-to-screen helper the sprite's position setter calls. Question: how does height reach the screen? It subtracts half the height from `y`.
    - libg: the graphics' layer getter, returning 10. Question: which layer? `Object`, by W-05's table.
- version: `libg` 16.402.20. Not known to hold on 16.635.x.
- method: decompile read. Checked against this build's art, in the findings.
- confidence: Known against the 16.402.20 code. Believed, not Known, for 16.635.x, which is what the renderer draws, and for the three named items in the findings.

### projectile-sim-height: the flight's height is the sim's
- decision: take height from `EntityFrame.height`, tween it as a position is. Never recompute the arc in the renderer.
- source:
    - crforge: presentation-api/src/main/java/org/crforge/presentation/EntityFrame.java, `height`
    - crforge: desktop/src/main/java/org/crforge/desktop/battle/BattleAdapter.java:389
    - crforge: core/src/main/java/org/crforge/core/battle/projectile/ProjectileFlight.java:397-436
- version: 16.635.3
- method: read; the plugin's parity gate holds with the field read.
- confidence: Known.

### projectile-aim-is-a-position: a flight's direction is not the aim on its own
- decision: heading is the aim minus the position.
- source:
    - crforge: core/src/main/java/org/crforge/core/battle/projectile/ProjectileEntity.java:838-850
    - crforge: core/src/main/java/org/crforge/core/battle/projectile/ProjectileFlight.java:353
    - crforge: desktop/src/main/java/org/crforge/desktop/render/BattleRenderer.java:665-673 (drawn as points)
    - libg: the two accessors the update takes its target from: a homing row's live target, or else the aim.
- version: 16.635.3; `libg` 16.402.20
- method: read.
- confidence: Known for the fields. Believed that a re-aim's timing matches the client's live read.

### projectile-flying-body: which rows keep their clip
- decision: the bake writes `flyingBody` from `ProjectileRadius`, `Homing`, `ProjectileRange`, `CheckCollisions` and `Scatter`.
- source:
    - libg: the test the update and init use, by field. Two fields have no name in the loader.
    - crforge: core/src/main/java/org/crforge/core/battle/projectile/ProjectileData.java:245-253, the same structure, naming them.
- version: 16.635.3; `libg` 16.402.20
- method: read; compared field by field.
- confidence: Believed for the two names, and for 16.635.x.

### projectile-table-census: which columns a projectile's art rests on
- decision: read `ExportName`, `ShadowExportName`, `RedShadowExportName`, `ShadowDisableRotate`, `use360Frames` and `Speed` from the row.
- source:
    - table: assets/csv_logic/** `PROJECTILE` rows, merged along `Base`
    - table: assets/legacy_vfx/effects.json, for the component types of each `TrailEffect`
- version: 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: the bake's table reader (`Rows.merged`), run with `python3 -I`, then counted.
- confidence: Known.

### projectile-crown-towers: what the crown towers fire is baked
- decision: the bake adds the `Projectile` of `KingTower` and `PrincessTower` to the rows it walks. Since issue #32, it adds every projectile row a walk from any baked tower's row reaches, for every tower an in-use tower selection places, and the effects bake adds them too (`tower-selection-rows` in [`tower-visuals.md`](tower-visuals.md)).
- source:
    - table: `BUILDING.KingTower`, `BUILDING.PrincessTower`, column `Projectile`
- version: 16.635.3
- method: table read. The first render showed `TowerPrincessProjectile` as a dot.
- confidence: Known.

### projectile-flyer-hit: a shot meets its flying target
- decision: a flyer's art and bar lift by half its row's `FlyingHeight` (`Projection.lift`), the same projection a projectile's height takes. So a homing shot, which ends at its target's height, shows where the flyer does. A projectile with no art, drawn as a stand-in dot, takes its height through the same projection.
- source:
    - crforge: core/src/main/java/org/crforge/core/pathfinding/state/EntityStateVisit.java:373, a flyer's height is `FlyingHeight`
    - crforge: core/src/main/java/org/crforge/core/battle/projectile/ProjectileFlight.java:345-354, `snapToTarget`, aimed at the target's height
    - libg: the game object graphics' base update, called first by the projectile update. Question: are all sprites placed by logic height, and how? It tweens position and height and passes them to the setter the projectile uses.
    - libg: the sprite setter, scaling by 0.002 into the world-to-screen helper. Question: does a character's height take the same half? Yes, for every sprite that setter places.
    - table: `FlyingHeight`, 25 rows, 1500 to 4000
- version: 16.635.3; `libg` 16.402.20
- method: decompile read; the captain's report taken as a symptom and checked against it. Tests `shotMeetsAFlyer` and `standInShotLifts`; still `docs/renders/w22-projectiles/shot-hits-flyer.png`.
- confidence: Known for the sim and for the setter's half. Believed that characters take that setter, and for 16.635.x.
