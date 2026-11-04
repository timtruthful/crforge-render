# Provenance: presentation seam (W-01)

Derivation entries for [`../findings/presentation-seam.md`](../findings/presentation-seam.md). Each decision is a constraint handed to W-04, not an API design.

All entries share these fields:

- **version:** crforge `4256de7987cf977216c656db7725dd7e6b40425f`, data lock 16.635.3. No asset, table or `libg` source is used, so these entries are re-checked on a crforge bump, not on a game-data bump.
- **method:** source reading of the crforge reference clone, plus `grep`. crforge was not built or run.

Source paths are relative to the crforge root. In them, `D/` is `desktop/src/main/java/org/crforge/desktop/` and `K/` is `core/src/main/java/org/crforge/core/`.

### PS-01: The value fields of `BattleFrame` and `EntityView` are the base of the input set
- decision: the frame's fields, other than `EntityView.grid`, may be presented as they are.
- source:
    - crforge: D/battle/BattleFrame.java:30
    - crforge: D/battle/EntityView.java:66
    - crforge: D/battle/BattleAdapter.java:95
    - crforge: D/battle/BattleAdapter.java:128
- confidence: Known.
- notes: `messages` is a detached but modifiable list (D/battle/BattleSession.java:727).

### PS-02: `EntityView.grid` is a live mutable handle and must not cross the API
- decision: exclude `GridUnitState`; carry only what the route overlay reads, as values.
- source:
    - crforge: D/battle/BattleAdapter.java:214
    - crforge: K/pathfinding/GridUnitState.java:45
    - crforge: D/render/BattleRenderer.java:1038
    - crforge: D/render/RouteOverlayRenderer.java:85
    - crforge: D/render/RouteOverlayRenderer.java:114
    - crforge: D/render/RouteOverlayRenderer.java:126
    - crforge: K/pathfinding/grid/Route.java:126
    - crforge: K/pathfinding/target/TargetingState.java:29
- confidence: Known.
- notes: corrects the map's "immutable records" starting note. The field is also asserted at desktop/src/test/java/org/crforge/desktop/battle/BattleAdapterTest.java:111.

### PS-03: `BattleWorld` must not cross the API
- decision: exclude the world handle. Its three actual uses are listed in PS-04 and PS-05.
- source:
    - crforge: D/render/BattleRenderer.java:311
    - crforge: D/screen/DebugGameScreen.java:520
    - crforge: D/screen/ReplayGameScreen.java:379
    - crforge: K/battle/unit/BattleWorld.java:222
- confidence: Known.

### PS-04: The routing grid is mutable and needs a value form
- decision: the cell-cost overlay's data must be copied per tick, and only when wanted.
- source:
    - crforge: D/render/BattleRenderer.java:287
    - crforge: D/render/BattleRenderer.java:345
    - crforge: D/render/BattleRenderer.java:1327
    - crforge: D/render/CellCostOverlayRenderer.java:135
    - crforge: K/pathfinding/grid/CellGrid.java:64
    - crforge: K/pathfinding/grid/CellGrid.java:147
- confidence: Known.

### PS-05: Tile map and records are static data, reachable without the world
- decision: treat arena geometry and card footprints as static values.
- source:
    - crforge: D/render/BattleRenderer.java:336
    - crforge: D/render/BattleRenderer.java:593
    - crforge: D/render/BattleRenderer.java:617
    - crforge: K/battle/data/AreaEffectRecords.java
- confidence: Believed, for records being independent of battle state. Known for the read sites. The `TileMap` claim rests on a grep for public mutators in K/pathfinding/grid/TileMap.java, which found none.

### PS-06: `WorldObserver` cannot be exposed raw
- decision: events must be translated to values on crforge's side, with exceptions contained.
- source:
    - crforge: K/battle/unit/WorldObserver.java:35
    - crforge: K/battle/unit/WorldObserver.java:461
    - crforge: K/battle/unit/WorldObserver.java:726
    - crforge: K/battle/unit/WorldEntity.java:3100
    - crforge: K/battle/unit/WorldEntity.java:3208
    - crforge: K/battle/unit/WorldEvents.java:49
    - crforge: K/battle/unit/BattleWorld.java:615
    - crforge: K/battle/unit/BattleWorld.java:1386
    - crforge: K/battle/unit/BattleWorld.java:3729
    - crforge: D/battle/BattleSession.java:142
    - crforge: D/battle/BattleSession.java:277
    - crforge: D/battle/AreaHitLog.java:29
- confidence: Known for the hazard. Believed for translation being sufficient.
- notes: grep found no `try`/`catch` in WorldEvents.java, 190 `default` methods in WorldObserver.java, and no `WorldObserver` in `conformance/src`.

### PS-07: Presentation needs a per-tick stream; the render call does not give one
- decision: a tick stream attaches at the step loops, not at the render call.
- source:
    - crforge: D/screen/DebugGameScreen.java:437
    - crforge: D/screen/DebugGameScreen.java:457
    - crforge: D/replay/ReplayPlayer.java:164
    - crforge: D/replay/ReplayPlayer.java:45
    - crforge: D/screen/ReplayGameScreen.java:352
    - crforge: D/screen/ReplayGameScreen.java:356
    - crforge: D/render/DamageNumberRenderer.java:51
- confidence: Known for the sampling. Believed for the attachment point.

### PS-08: Wall-clock aging must not reach the plugin clock
- decision: presentation time comes from ticks. Today's wall-clock effects are recorded as existing behaviour for W-09 and W-20.
- source:
    - crforge: D/render/DamageNumberRenderer.java:52
    - crforge: D/render/AoeDamageRenderer.java:59
    - crforge: D/render/BattleRenderer.java:379
    - crforge: D/battle/AreaHitLog.java:41
- confidence: Known.

### PS-09: Presentation needs an explicit lifecycle
- decision: restart, step back and version switch must be told to a plugin, and its observers re-attached or replaced.
- source:
    - crforge: D/replay/ReplayPlayer.java:100
    - crforge: D/replay/ReplayPlayer.java:122
    - crforge: D/replay/ReplayPlayer.java:136
    - crforge: D/screen/DebugGameScreen.java:372
    - crforge: D/screen/ReplayGameScreen.java:237
    - crforge: D/render/DamageNumberRenderer.java:29
    - crforge: D/render/AoeDamageRenderer.java:31
- confidence: Known.

### PS-10: Read purity must become a tested property
- decision: W-20's parity gate should vary frames built per tick. Today's guarantee is only documented.
- source:
    - crforge: D/battle/BattleSession.java:465
    - crforge: D/battle/BattleSession.java:559
    - crforge: K/battle/unit/PlayerCommands.java:507
    - crforge: K/battle/unit/Standard1v1Battle.java:1861
- confidence: Believed. It rests on a search of `desktop/src/test` that found no such test.

### PS-11: Interactive deploy and model reads are outside battle presentation
- decision: W-04 decides whether preview, landing and model reads are in the API at all. A replay-driven renderer does not need them.
- source:
    - crforge: D/screen/DebugGameScreen.java:469
    - crforge: D/screen/DebugGameScreen.java:510
    - crforge: D/screen/DebugGameScreen.java:546
    - crforge: D/screen/DebugGameScreen.java:565
    - crforge: D/screen/ReplayGameScreen.java:378
    - crforge: D/battle/LandingTiles.java:48
    - crforge: D/battle/LandingTiles.java:233
    - crforge: K/battle/deploy/CardPlacement.java:84
- confidence: Known for the reach. Believed for the conclusion.

### PS-12: Attachment points to replace
- decision: renderer choice is hardcoded at two sites, and neither plugin discovery nor audio exists yet.
- source:
    - crforge: D/screen/DebugGameScreen.java:130
    - crforge: D/screen/ReplayGameScreen.java:136
    - crforge: D/screen/DebugGameScreen.java:516
    - crforge: D/screen/ReplayGameScreen.java:375
- confidence: Known.
- notes: grep of the repo found no `ServiceLoader` or `META-INF/services`, and grep of `desktop/src` found no `Gdx.audio`, `Sound` or `Music`.
