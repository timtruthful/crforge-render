# W-01: Where presentation attaches to crforge

**Question.** What exact inputs does today's visualizer take from the sim, and which of them read mutable state, so that a presentation API can be limited to them?

**Scope.** This establishes the seam and its hazards. It does not design the API (W-04).

**Version.** crforge commit `4256de7987cf977216c656db7725dd7e6b40425f`, data lock 16.635.3. Nothing here comes from game assets or `libg`, so a game-data bump does not invalidate it. A crforge bump does.

**Method.** Source reading only. crforge was not built or run. **Known** means the cited code was read. **Believed** means inference, usually from a documented contract that was not proven exhaustively.

**Citation roots.** `D/` is `desktop/src/main/java/org/crforge/desktop/`. `K/` is `core/src/main/java/org/crforge/core/`. Provenance: [`../provenance/presentation-seam.md`](../provenance/presentation-seam.md), entries `PS-01` to `PS-12`.

## Conclusions

1. **Known: the frame is not fully immutable.** The map called `BattleFrame` and `EntityView` immutable. `EntityView.grid` is the character's live `GridUnitState` (`D/battle/BattleAdapter.java:214`), which its own Javadoc calls "a plain mutable holder". Every `CharacterEntity` in every frame therefore carries a writable handle into the sim. This is the same class of hazard as the `world` input, and the ticket did not list it.
2. **Known: the live `world` is used for only three things:** the tile map, the routing grid and record lookups. Only the grid is per-tick mutable state, and only an off-by-default overlay draws it.
3. **Known: all live sim access by presentation comes through four channels:** `EntityView.grid`, `Inputs.world`, the session queries made on the screens, and observer callbacks. Everything else is a value copy or belongs to the UI.
4. **Known: `WorldObserver` is not read-only by construction.** It takes no part only by convention. It hands out live entities mid-tick, and an exception it throws halts the battle.
5. **Known: today's visualizer is not tick-driven.** It samples one frame per render, not one per tick, and its popups and area indicators age on wall-clock time. An API modelled on today's call shape cannot meet vision principle 2.

## The input set

R = a detached value, safe to hand over as is. **M = exposes live mutable sim state.** U = UI state with no sim state in it. "Reach" says which screen uses the input.

### `BattleFrame` (`D/battle/BattleFrame.java:30`), built once per render by `BattleAdapter.frame` (`D/battle/BattleAdapter.java:95`)

| Input | Class | Note |
|---|---|---|
| `tick`, `timeMs`, `overtime`, `elixirRate`, `ended`, `winner`, `over`, `halted` | R | Primitives and a string |
| `entities` | R, except `grid` | `List.copyOf` (`:128`) |
| `sides`: `SideView`, `CardView`, `AbilityView` | R | Records of values, built fresh (`:426`) |
| `messages` | R | A fresh list, detached from the session. Not unmodifiable, but writing to it reaches nothing (`D/battle/BattleSession.java:727`) |

### `EntityView` (`D/battle/EntityView.java:66`)

| Input | Class | Note |
|---|---|---|
| All 34 primitive, string and enum fields | R | Copied when the frame is built |
| `meter`: `ActionMeter` | R | Record of an enum and ints (`D/battle/ActionMeter.java:19`) |
| `statuses`: `UnitStatus` | R | Copied (`D/battle/EntityView.java:107`). A buff source is reduced to a name string (`D/battle/BattleAdapter.java:327`) |
| `role`: `UnitRole` | R | Record derived from the row (`D/battle/UnitRole.java:28`) |
| **`grid`: `GridUnitState`** | **M** | Set at `D/battle/BattleAdapter.java:214`; holds live `MovementState`, `TargetingState`, `GridEntity` |

The only production reader of `grid` is the route overlay (off by default, `D/render/BattleRenderer.java:122`). It is reached through `D/render/BattleRenderer.java:1038-1041`, and it reads only:

- `movement().getRoute()` (`D/render/RouteOverlayRenderer.java:85`)
- `targeting().getReference()` (`D/render/RouteOverlayRenderer.java:114`)
- `entity().getState()` (`D/render/RouteOverlayRenderer.java:126`)

`BattleAdapterTest` also asserts that `grid` is non-null (`desktop/src/test/java/org/crforge/desktop/battle/BattleAdapterTest.java:111`), so removing the field means changing that test.

### `BattleRenderer.Inputs` (`D/render/BattleRenderer.java:310`)

| Input | Class | Reach | Note |
|---|---|---|---|
| **`world`: `BattleWorld`** | **M** | Both | See the next table |
| `newAreaHits` | R | Both | `List.copyOf` of primitive records (`D/battle/AreaHitLog.java:41`), sourced from an observer |
| `hoverTileX/Y`, `hoverCellX/Y` | U | Both | Mouse position |
| `selectedSide`, `selectedSlot` | U | Debug | Replay passes -1 |
| `selectedCard`: `DeployCard` | R (Believed) | Debug | A record of static row data (`K/battle/deploy/DeployCard.java:71`). Its nested types were not audited deeply. Replay passes null |
| `preview`: `CardPlacement.Result` | R | Debug | A computed snapshot, but it contains an `int[] interval` (`K/battle/deploy/CardPlacement.java:84`) |
| `landingTiles`: `LandingTiles.Tiles` | U, shared | Debug | A cached object with a raw `boolean[]` (`D/battle/LandingTiles.java:48`), handed out repeatedly (`:175`). A writer corrupts the overlay cache, not the sim |
| `landing`: `LandingTiles.Landing` | R | Debug | Contains a raw `int[]` (`D/battle/LandingTiles.java:74`) |
| `screenLines`, `notes` | U | Both | Text |
| `view`: `ViewState` | U | Both | Mutable, but owned by the screen (`D/render/ViewState.java:24`) |

### What is read through `Inputs.world`

| Read | Site | Mutable? | Use |
|---|---|---|---|
| `getTileMap()` | `D/render/BattleRenderer.java:336`, and `:1256` on the legacy HUD path, which neither screen takes | No public mutators found (Known, by grep of `K/pathfinding/grid/TileMap.java`) | Arena drawing, arena height |
| **`getGrid()`** | `D/render/BattleRenderer.java:287`, `:345`, `:1327` | **Yes.** `CellGrid` has public setters (`K/pathfinding/grid/CellGrid.java:64-89`) and rotates at tick end (`:147`) | Cell-cost overlay only (off by default, `D/render/BattleRenderer.java:121`) |
| `getRecords()` | `D/render/BattleRenderer.java:593-603`, `:617-626` | Static rows, Believed. Reads build a record from the tables on each call (`K/battle/data/AreaEffectRecords.java`), with no battle state involved | Spell footprint of the hovered card, Debug only |

From the grid, the overlay reads `getPrevious()` (the raw live `int[]`), `getActive()`, `tiles()`, `getWidth()`, `getHeight()` and `getBuildingCost()` (`D/render/CellCostOverlayRenderer.java:135`, `:174`). Handing out `world` itself also exposes much more than this, including the battle's one random source (`K/battle/unit/BattleWorld.java:222`). A draw from it would alter the battle.

### Session reads made outside the renderer

| Read | Site | Effect | Reach |
|---|---|---|---|
| `BattleAdapter.frame` | `D/screen/DebugGameScreen.java:457`, `D/screen/ReplayGameScreen.java:356` | Reads live entities into values | Both |
| `cardUnavailableReason`, `abilityUnavailableReason`, reached from the frame build | `D/battle/BattleSession.java:465`, `:559` | Runs the client's try gates **once per render, including while paused**. Documented to change nothing (`K/battle/unit/PlayerCommands.java:387-394`). Believed pure; the private `tryCard` (`:507`) was read in part | Both |
| `session.preview` | `D/screen/DebugGameScreen.java:510` | Documented to change nothing (`K/battle/unit/Standard1v1Battle.java:1861`). No random-source use found in `CardPlacement`, `PlacementSearch` or `PlayerCommands` (grep) | Debug |
| `landingTiles`, `landingAt` | `D/screen/DebugGameScreen.java:469`, `:565` | Writes desktop-owned caches (`D/battle/LandingTiles.java:233`). The sim is not touched, Believed | Debug |
| `modelView()` | `D/screen/DebugGameScreen.java:546` | Reads the model opponent's last decision into `ModelView` | Debug |
| `getWorld().getTileMap()` | `D/screen/DebugGameScreen.java:293` | Hover bounds | Debug |

### Other renderer and workspace inputs

| Input | Class | Note |
|---|---|---|
| `OrthographicCamera` | U | Parameter of `render` (`D/render/BattleRenderer.java:328`) |
| `setHoverPoint`, `setInspectedEntity`, toggles and presets | U | Screen-driven setters (`:165`, `:170`, `:204`) |
| `showModel(ModelView)` | R | Debug only (`:250`) |
| **`Gdx.graphics.getDeltaTime()`** | **Wall clock** | See H5 |
| `BattleWorkspace.update(frame, paused, speed, ...)` | R / U | The workspace and its panels read only the frame and UI values (`D/render/BattleWorkspace.java:614`). `HandPanel` takes constants from `ChampionController` (`D/render/HandPanel.java:278`), not live state |

## The attachment points today

| Point | Site | State |
|---|---|---|
| Renderer choice | `D/screen/DebugGameScreen.java:130`, `D/screen/ReplayGameScreen.java:136` | Hardcoded `new BattleRenderer()` |
| Frame stage | `D/screen/DebugGameScreen.java:516`, `D/screen/ReplayGameScreen.java:375` | Once per render, after that render's steps |
| Event stage | `D/battle/BattleSession.java:142` | One fixed `AreaHitLog` per session, via the public `BattleWorld.addObserver` (`K/battle/unit/BattleWorld.java:615`) |
| Plugin discovery | None | No `ServiceLoader` or `META-INF/services` anywhere in the repo (Known, by grep) |
| Audio | None | No `Gdx.audio`, `Sound` or `Music` in `desktop/src` (Known, by grep) |

## Hazards

Each hazard is a constraint for W-04, not a design for it.

### H1: live handles in the frame (`PS-02`)

**Known.** Holding a frame does not freeze `grid`, so a retained frame's route and reference silently change as the sim steps. A plugin could also write to it, for example through `Route.clear()` (`K/pathfinding/grid/Route.java:126`) or the `@Setter` on `TargetingState` (`K/pathfinding/target/TargetingState.java:29`). Either would change battle behaviour.

### H2: the `world` handle (`PS-03`, `PS-04`, `PS-05`)

**Known.** The three actual reads can each be replaced by values. `CellGrid.getPrevious()` returns the raw array, and the end-of-tick rotation (`K/pathfinding/grid/CellGrid.java:147`) makes it the current slot's backing store later. The visualizer also relies on an internal detail: it reads the slot the rotation moved the stamps into, a fact documented only in the overlay's Javadoc (`D/render/CellCostOverlayRenderer.java:44-47`).

### H3: observers are live, mid-tick and can halt the battle (`PS-06`)

**Known:**

- Callbacks receive live entities with public mutators, such as `killBy` (`K/battle/unit/WorldEntity.java:3208`) and `setAttackSequenceIndex` (`:3100`), and other mutable objects, such as `MovementState` (`K/battle/unit/WorldObserver.java:461`) and an `int[]` (`:726`).
- `WorldObserver` has 190 default methods, so its signatures are a large surface tied to sim internals.
- `WorldEvents` dispatches with no `try`/`catch` (grep, zero matches). A `RuntimeException` from an observer therefore unwinds the tick and `BattleSession.step` turns it into a halt (`D/battle/BattleSession.java:277`). A plugin bug would stop the battle mid-tick.
- Attaching an observer changes the code path. `events.listening()` adds list copies (`K/battle/unit/BattleWorld.java:1386`, `:3729`), and `wantsChampionViews` adds a walk over entities (`:617`, `:1823`). Believed to have no effect on the battle's results, but not proven.
- `conformance/src` does not reference `WorldObserver` (grep), while every desktop session attaches one. So conformance does not exercise the observer-attached path through its reference runs. **Input for W-20.**

**Believed:** a safe event stream has to be translated from these callbacks into values on crforge's side, as `AreaHitLog` already does by reducing them to primitive records. The translator would also need to contain exceptions. `AreaHitLog` is proof the pattern works, not proof that the raw interface is safe to expose.

### H4: render frames are not ticks (`PS-07`)

**Known.** Both loops run a variable number of steps and then build one frame (`D/screen/DebugGameScreen.java:437-457`, `D/replay/ReplayPlayer.java:164-173`, `D/screen/ReplayGameScreen.java:352-356`).

- Above about one tick per render, ticks are never shown as frames. Speed goes up to 8x (`D/replay/ReplayPlayer.java:45`).
- At low speed or while paused, one tick yields many frames.
- Only `newAreaHits` and the session's messages accumulate across steps. Everything else is last-tick-wins.

Damage numbers show this directly. They diff health between render frames (`D/render/DamageNumberRenderer.java:51-85`), so hits within one render merge, and a heal and a hit net out. The result depends on frame rate.

A per-tick presentation stream therefore does not exist today and must be added at the step loops, not at the render call. That addition changes no sim state (Believed, since it only reads between steps).

### H5: wall-clock state in the default visualizer (`PS-08`)

**Known.** `DamageNumberRenderer` and `AoeDamageRenderer` age their effects with `Gdx.graphics.getDeltaTime()` (`D/render/DamageNumberRenderer.java:52`, `D/render/AoeDamageRenderer.java:59`). `AreaHit` carries its tick, but the renderer ignores it (`D/render/BattleRenderer.java:379-382`). So today's output is neither tick-aligned nor reproducible.

This matters for the "default plugin reproduces today's behaviour" gate, because a pixel golden of these effects cannot be stable. **Input for W-09 and W-20.** No other wall-clock or random source appears in `render`, `battle` or `screen` (grep for `getDeltaTime`, `nanoTime`, `currentTimeMillis`, `Random`).

### H6: no lifecycle exists for presentation state (`PS-09`)

**Known.** `BattleRenderer` has no reset. A session is replaced on replay restart and step back (`D/replay/ReplayPlayer.java:100`, `:122`, `:136`) and on a Debug restart or version switch (`D/screen/DebugGameScreen.java:372`). The screens reset the workspace and clear pending hits (`D/screen/ReplayGameScreen.java:237-238`), but not the renderer.

- `previousHealth` and `activeIndicators` (`D/render/DamageNumberRenderer.java:29`, `D/render/AoeDamageRenderer.java:31`) survive into the new battle. Ids are Believed to restart there, since the battle is rebuilt, so old health can be compared with a different entity.
- A session's observers do not transfer to its replacement, because `BattleSession` attaches only its own log (`D/battle/BattleSession.java:142`).
- Step back re-fires every event from tick 0. `ReplayPlayer` hides this by clearing hits on each step (`D/replay/ReplayPlayer.java:136-143`). A plugin would hear all of them unless told otherwise.

### H7: no test guards read purity (`PS-10`)

**Believed.** A search of `desktop/src/test` found no test asserting that building frames leaves a battle's trace unchanged. Purity rests on Javadoc ("changes nothing", "takes no part") and on review. The frame build runs at render rate, so if any read path were impure, the sim would become frame-rate dependent. **Input for W-20**, whose candidate `ReferenceComparison` run with a plugin attached should also vary how many frames are built per tick.

### H8: narrower hazards

- **Known:** `RouteOverlayRenderer` takes the width from `TileMap.standard1v1()` rather than the battle's map (`D/render/RouteOverlayRenderer.java:89`). This is harmless on today's only arena.
- **Known:** `BattleAdapter`'s Javadoc calls itself the only place `desktop` reads entities (`D/battle/BattleAdapter.java:45`). `AreaHitLog` and `LandingTiles` also read them, so that sentence cannot be relied on as a boundary. W-04 must also respect the core dependency rule (`core/src/test/java/org/crforge/core/battle/BattlePackageDependencyTest.java`).

## What this means for W-04

To be read-only by construction, an API has to exclude or replace these four channels (`PS-01`, `PS-11`):

| Today | What W-04 must not expose | Value form that would cover today's use |
|---|---|---|
| `EntityView.grid` | `GridUnitState` | Route nodes, reference point, state; the state is already on the view |
| `Inputs.world.getGrid()` | `CellGrid`, raw arrays | A per-tick copy of cell classes, built only when wanted |
| `Inputs.world.getTileMap()`, `getRecords()` | `BattleWorld` | Static arena data; card footprint values |
| `WorldObserver` | Entities, raw callbacks | Translated value events with exceptions contained |

Screen-only reads (preview, landing, model) belong to the interactive Debug screen, not to battle presentation. A replay never uses them. W-04 can decide whether they are in the API at all (Believed: they need not be, for a replay-driven renderer).

W-04 also has to add what does not exist today: a per-tick stream (H4), a tick-based clock (H5), and restart and step-back lifecycle (H6). It must also keep the default plugin's reachable overlays working, since `grid` and `CellGrid` readers are part of today's behaviour.

## Corrections and notes for other tickets

**Correction to the map.** W-01's starting note calls `BattleFrame` and `EntityView` "immutable records, a natural base". They are records, but `EntityView.grid` makes them not deeply immutable. They remain a natural base once that field is replaced. No ticket order changes.

Notes, not widened here:

- **W-02:** this inventory is what exists, not what a real renderer needs. Missing data remains W-02's question.
- **W-09:** the golden capture must account for H5, and the overlays reading `grid` and `CellGrid` must keep working.
- **W-13:** H4 and H5 are concrete inputs to what tick-perfect means.
- **W-20:** see H3 and H7.

## Unknown

- Whether any read path in the frame build is impure. None was found, but the proof is a run, not a reading (H7). `match.gate`, `pickOption` and the mirror item paths were not read to the bottom.
- Whether attaching an observer can change results (H3).
- Whether all of `DeployCard`'s nested types are deeply immutable. This matters only if W-04 exposes that type.
- Whether a stale `grid` read has ever visibly affected the overlay. Frames are built and drawn in the same render, so this is Believed not to happen today.
