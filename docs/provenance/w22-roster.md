# Provenance: W-22 step 4 part 1, the 2D roster

Findings: [`../findings/roster-2d.md`](../findings/roster-2d.md). Gaps: [`../parity/README.md`](../parity/README.md), and per form and row [`../parity/roster-2d.md`](../parity/roster-2d.md). Asset hashes are in [`tools/bake/roster.lock.json`](../../tools/bake/roster.lock.json), the first 16 hex digits of each file's sha256 inside `split_3.apk`. crforge paths are at fork commit `b2c663a9e9022a6b6c16caee068d367bcb6e784b`. `libg` entries inherit W-05's limit: read on client 16.402.20 only.

Unlisted decisions carry over from [`w22-first-slice.md`](w22-first-slice.md). Its `w22-bake` is replaced by `roster-bake`: `bake_unit.py` and `archer.lock.json` are gone.

### roster-pool: what counts as the roster
- decision: the forms W-11 classes 2D: visible, in-use base rows and their listed forms, whose walk reaches no prefab. The walk is committed in `tools/bake/bake_roster.py`, `Rows.forms` and `Rows.walk`.
- source:
    - table: `csv_logic/spells_characters`, `spells_buildings`, `spells_other`, `spells_evolved`, `spells_hero_form`, `.csv` and `.toml`
    - table: `csv_logic/` object rows, `legacy_vfx/effects.json`
    - findings: W-11's `coverage-001`, `coverage-002`, `coverage-003`
- version: 16.635.3
- method: run on the package. It gives 121 base 2D, 41 evolution 2D, 2 base, 4 evolution and 18 hero needing 3D, W-11's counts exactly. The lock holds these counts, and a bake with others is refused.
- confidence: Known for the counts; Believed that the pool equals Ladder's, as W-11 says.
- notes: A `Base` naming a row by another table, `CHARACTER.x` for a row in `BUILDING`, follows to that row. A row is found by name and kind, and a name with art in two tables is refused. W-11's scripts were not committed, so this walk is a rewrite. A form's class here comes from reaching `sc3d/` paths or a component's `PrefabAsset`, without W-11's asset closure, and agrees on all 186 forms' classes by count.

### roster-bake: every row's art is baked by a locked, deterministic step
- decision: `tools/bake/bake_roster.py` unpacks `split_3.apk` to a work file, then writes `roster.json`, a pruned `sc/<file>.json` and PNG atlases per `.sc` file, and a manifest. It refuses another package by source hash, other SC versions, and non-ASTC atlases. A clip with a mask, a scaling grid or an unexplained blend is left out and listed. None was reached. A `= + - * / %` pair in an inherited row resolves against the base's value, once, as crforge's table build does. A column read as a number that holds anything else refuses the bake.
- source:
    - asset: the 149 `.sc` files and their `.sctx` atlases in `roster.lock.json`
    - crforge: tables/src/main/java/org/crforge/tables/TableResolver.java, the operators
    - external: sc-workshop/SupercellFlash `41e894d` (MIT), `sc2_schemas/`, for field slots
    - external: sc-workshop/SupercellTexture `ebd2b0e`, for layout, nothing copied
    - external: PyPI `texture2ddecoder` 1.0.6, `zstandard` 0.25.0, `pillow` 13.0.0, pinned in `tools/bake/requirements.txt`
- version: 16.635.3
- method: two bakes compared file by file, and one refused against a changed lock with nothing written (see the findings). `tools/bake/test_bake_roster.py` for the operators, which set `Skeleton_EV1`'s `Scale` to 40 and `Mortar_EV1`'s `HitSpeed` to 4700, as the battle's tables do. A side with no art for a row is listed in the manifest's gaps, and shows a stand-in.
- confidence: Known for determinism and layout; Believed for pixel accuracy, which no reference decoder checks (W-15).
- notes: `.sctx` names come from the `.sc`'s own texture table, not from W-11's file name match. Colour order is the schema's `ColorTransform`: multiply red, green, blue, alpha, then add red, green, blue.

### roster-clips: which clip a row shows
- decision: `<export>_<token>_<direction>` by state: moving `run1`, attacking `attack1`, deploying `deploy1`, dashing `dash1`, jumping `jump1`, casting or following up an ability `ability1`, else `idle1`, which is also what a unit shows while a hook pulls it. A row lacking a token falls back: dash and jump to `run1`, the rest to `idle1`. A row with no directional clips shows its one timeline.
- source:
    - libg: W-05's clip selection and slot table
    - findings: W-06's clip tokens on this build: `dash`, `jump`, `reborn`
    - asset: the exports of each row's `.sc`, counted in `roster.json`
    - crforge: presentation-api/src/main/java/org/crforge/presentation/EntityState.java; core/src/main/java/org/crforge/core/battle/projectile/ProjectileFlight.java, the only setter of `FOLLOWING_REMOVED` and its building form
- version: 16.635.3; `libg` 16.402.20
- method: mapped by each state's meaning; the sweep records the clips reached.
- confidence: Known for moving, attacking and idle; Believed for the others. Only `deploy1` falling back to idle is from the client; the other fallbacks are this renderer's choice, tracked as `state-clips`.

### roster-direction-counts: directions come from the art
- decision: `Facing` takes as N the digit count of the side's fullest token: 9 for most, and 18, 5, 2 or 1 for the rest. A clip's digit is the direction's number, as `flying_machine_red_idle1_k` holds the same shapes as `flying_machine_red_run1_k`, and a token with fewer digits stops at its last. W-05's rule is written in terms of N, and is used with these N.
- source:
    - libg: W-05's direction selection
    - asset: `roster.json`: 148 rows with 9, 5 with 18, 2 with 5, 1 with 2, 4 with 1, on each side. `DartBarrell`'s red `idle1` has 9 of 18 and `GiantBuffer`'s blue `ability1` 8 of 9
- version: 16.635.3; `libg` 16.402.20
- method: counted. W-05 read N as "normally 9" and did not read other values.
- confidence: Known for the counts; Believed that the rule holds at other N.

### roster-nested: a nested clip's clock
- decision: a child on its parent's display list for the whole clip runs on the parent's time, the walk's phase included. Any other starts when it joins the list. Its frame is that time × its own fps, looped. Where the root's frame is not on that clock, on a timeline row's turn, an attack on its timer or a deploy over `DeployTime`, a child as long as the clip and on for all of it shows the clip's frame. A pure function of the tick clock, so it holds W-13's "clip phase snaps".
- source:
    - libg: W-15's rules 2 to 5: per-instance clocks, updates only while listed, removal does not reset
    - map: W-13's ruling
- version: 16.635.3; `libg` 16.402.20
- method: chosen. W-15 left the rule to W-13, and W-13 ruled the principle only. It is not the client's model, which depends on delta time history.
- confidence: Believed. Approximated, see `nested-clip-phase`.

### roster-blend-colour: how a child is drawn
- decision: blend 0, 1, 2 normal; 3 multiply; 4 screen; 8 add. A colour is multiplied and added per vertex, in `ArtBatch`'s shader. Nested colours multiply and add, with the add clamped.
- source:
    - findings: W-15's "Unknown": the prior tools' names, not checked against the client
    - findings: W-16's filter rule, for how multiply and add combine
    - asset: blend counts in the manifest's `scFiles`: values 12 and 64 were not reached
- version: 16.635.3
- method: chosen; seen right by eye on the sheet for add and normal.
- confidence: Believed.

### roster-timeline-turn: a building that turns on its timeline
- decision: `HasRotationOnTimeline` rows whose art is one timeline take their frame from W-05's bucket rule with N the clip's frames, mirrored past the half turn. Rows with directional clips turn by `Facing`, as any other.
- source:
    - table: `HasRotationOnTimeline` on `Cannon`, `Xbow`, and on `BrokenCannon` and `Cannon_EV1`, the last by its `Base`
    - asset: `roster.json`: `broken_cannon` and `building_cannon_evolution` have 18 `idle1` and 18 `attack1` clips; `broken_cannon` has 18 `deploy1` and 1 `run1`, and `building_cannon_evolution` has 1 `deploy1`
    - asset: `building_cannon`: 19 root frames, and a 19-frame `turret` child (CRRL `sprite-animation-turret-child`)
- version: 16.635.3
- method: chosen. W-05 lists this column's frame choice as unknown (its question 2b), and CRRL's `sprite-animation-turret-aim` is an unverified hypothesis.
- confidence: Believed. Approximated, see `timeline-turn`.

### roster-projectile-pose: how a projectile is turned
- decision: its export turned from where it is towards the aim, the point the API says the flight ends at, or, once there, to its last move. `use360Frames` rows take a frame by that angle instead of turning, but those clips have no in-plane turn: their frames hold the art upright and change only its height, so `SpearGoblinProjectile`, `SpearGoblinGiantProjectile`, `RocketSpell` and `GoblinMachineRocketProjectile` draw upright or foreshortened off the vertical. `Cannon_EV1_barrage_projectile`'s export has its length along y, not +x; in a battle it falls straight down onto one point, so it draws upright, and it leans only on the sheet's made-up aim. No height: the fork's API exposes a projectile's `height` since `b2c663a9`, and this renderer does not read it yet.
- source:
    - asset: exports point along +x (CRRL `sprite-animation-projectile-heading`, seen again on the sheet), save `Cannon_EV1_barrage_projectile`, 77 wide by 342 tall, which only the sheet's made-up aim turns. `projectile_spear_360`, `projectile_rocket` and `projectile_goblin_rocket` keep their long axis on y at the frames measured in the bake
    - table: `use360Frames`, 12 rows; `ExportName`, `RedExportName`
    - crforge: presentation-api/src/main/java/org/crforge/presentation/EntityFrame.java, `aimX`, `aimY`; core/src/main/java/org/crforge/core/battle/projectile/ProjectileEntity.java, "Where the flight ends", and its facing, `aimX - x`; core/src/main/java/org/crforge/core/battle/unit/BattleWorld.java, `cannonBomb`, the barrage shell's only launch, through `dropOnto`
- version: 16.635.3
- method: chosen. CRRL's `sprite-animation-projectile-pose` is unknown, and the client's rule was not read.
- confidence: Believed.

### roster-area-effects: what an area effect shows
- decision: the `SWF` parts of its `ScaledEffect`, `LoopingEffect` and `OneShotEffect`, nesting flattened, by side through `EnemyVersion`. Each part starts at its `Time` from the entity's first tick. A scaled part is fitted to the radius by its reach. Particle emitters, filters and sounds are not played. A row with no `SWF` part is a stand-in circle.
- source:
    - table: `area_effect_objects*.toml`, `legacy_vfx/effects.json`
    - findings: W-16's composition and layer table
- version: 16.635.3
- method: read; the fit is chosen. W-16 and W-05 leave firing moments open (G2, G6), and the columns' moments are read from their names.
- confidence: Known for the components; Believed for the moments and the fit.

### roster-parts: shields and tops
- decision: `BlueShieldExportName` clips replace the body's while the API's `shield` is above 0. `BlueTopExportName` draws over the body, holding its first frame.
- source:
    - table: those columns on 7 and 2 rows
    - crforge: EntityFrame.java, `shield`
- version: 16.635.3
- method: chosen from the names.
- confidence: Believed. See `shield-art`, `top-parts`.

### roster-flying: lift
- decision: a row's `FlyingHeight` lifts its art that many game units up the screen, health bar with it, while the API's `air` holds. So `RoyalHog_EV1_Grounded`, whose row inherits 4000, sits on the ground once the battle lands it.
- source:
    - table: `FlyingHeight`, 25 rows, 1500 to 4000
    - crforge: presentation-api/src/main/java/org/crforge/presentation/EntityFrame.java, `air`
    - crforge: core/src/main/java/org/crforge/core/battle/unit/WorldEntity.java, `layerAir`
    - libg: CRRL `sprite-animation-placement-scale`: placement lifts by height z (older client; re-derive)
- version: 16.635.3
- method: chosen. The unit relation to the client's projection is not derived.
- confidence: Believed.

### roster-random: the trace-seeded stream
- decision: `VisualRandom`: per entity, `SplittableRandom` seeded from its id, name, first tick and first position. Today it picks each walker's phase.
- source:
    - map: W-13's ruling: a trace-seeded stream, separate from the battle RNG
    - libg: W-05: "a per-entity offset derived from a logic id, so units do not step in unison"
- version: 16.635.3
- method: `SceneTest`, and the scene hashes across fresh JVMs.
- confidence: Known for its determinism. It does not match the client's choices, by W-13's ruling.

### roster-traces: the fixed replays
- decision: `traces/roster-battle.json`, to look at, and `traces/sweep/`, to check with. `WriteRosterTraces` chooses decks by the rows not yet seen, plays each on both sides, puts cards with evolved forms in evolution slots, and takes turns at saving for the dearest card and playing the first it can. No recorded battle is in them.
- source:
    - crforge: desktop/src/main/java/org/crforge/desktop/replay/ExampleReplay.java, how a scripted battle is built and written
    - crforge: core/src/main/java/org/crforge/core/battle/match/MatchSide.java, evolution counts
- version: 16.635.3
- method: `:harness:writeRosterTraces`.
- confidence: Known.

### roster-gates: what was checked, on what
- decision: as `w22-gates`, on the battle, the duel and every sweep trace.
- source:
    - map: W-20's three gates
    - crforge: desktop/src/main/java/org/crforge/desktop/presentation/PresentationHost.java
- version: 16.635.3
- method: fresh JVM runs; see the findings and [`summary.txt`](../renders/w22-roster/summary.txt).
- confidence: Known, for these traces on this machine.
