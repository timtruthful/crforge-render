# Provenance: W-22 step 4, the arena and the towers

Findings: [`../findings/arena-towers.md`](../findings/arena-towers.md). Gaps: [`../parity/README.md`](../parity/README.md). Asset hashes are in [`tools/bake/roster.lock.json`](../../tools/bake/roster.lock.json). Game version throughout: data 16.635.3, client 16.635.7.

CRRL ids below are entries in `clash-royale-rl`'s `findings/arena-art.md` and `findings/sprite-animation.md`, read on its older client, and re-read here from this package where this says so.

### arena-default: which arena is drawn
- decision: `arenas.csv` row `Arena1`, whose `PvpLocation` is `PvP_goblin`, always. It is the bake's constant `ARENA_ROW`.
- source:
    - crforge: presentation-api/src/main/java/org/crforge/presentation/BattleStart.java, which holds the arena's size and start tick only
    - crforge: core/src/main/java/org/crforge/core/battle/replay/ReplayFormat.java: a replay's header holds `arena` and its players' `trl`, and neither reaches the plugin
    - table: `csv_logic/arenas.csv`:`PvpLocation`
    - findings: W-11's coverage-inventory provenance: the slice uses `PvP_goblin`'s `.sc` files as its one arena
- version: 16.635.3
- method: read the API for a cosmetic field; there is none, so the brief's "documented default" applies, and it is W-11's choice.
- confidence: Known that the plugin cannot see an arena. The choice is a default, not a finding.
- notes: tracked as `arena-choice`. The other 32 Ladder arenas are tracked as `arena-themes`.

### arena-layout: where the location's art goes
- decision: `locations.csv` `FileName` names a location file, whose `FileName` section is the ground's file and export and whose `Objects` section lists decos with their points. Each deco is a `decos.csv` row. Points are game units with y down from the arena's far edge. In a view, the location does not turn: `(x, y)` is `(x, 32000 - y)` of the arena with side 0 at the bottom, and `(18000 - x, y)` with side 1. A blank coordinate is 0. Each export holds its one frame, and its children run on the tick clock, `tick * 50` ms, so that the river moves the same way in any run of a trace.
- source:
    - table: `csv_logic/locations.csv`:`FileName`; `locations/goblin_arena.csv`; `csv_logic/decos.csv`:`FileName`, `ExportName`, `Layer`
    - findings: CRRL `arena-art-location-layers`, `arena-art-location-y-down`, confirmed on this package by `Grassland_bush1`'s four points at the river's ends
    - asset: `sc/level_goblin_arena.sc` `goblin_bgr`: one frame, with looping children on slots 84 to 93, read from the bake
- version: 16.635.3
- method: parsed in `read_location`; composed and looked at on the fitted grid.
- confidence: Known for the tables. Believed for a blank coordinate (`goblin_tree4`, once) and for the location staying upright in side 1's view, which follows from its blue and red stands being tied to the screen rather than a side (no client read).
- notes: The four `foldable*Frame` rows are left out and listed in the manifest's gaps: they lie outside any view this camera shows, in a file of their own.

### arena-camera: art units against game units
- decision: a clip unit is one art unit, and `art_x = (x - 9000) * 0.03`, `art_y = (32000 - y) * 0.024` with side 0 at the bottom: the client's battle layer, 15 and 12 of its units for every 500 game units. All art, units included, draws at that one scale, a sprite's times its row's `Scale` (`unit-art-scale`). It replaced the factors fitted on `goblin_bgr`'s grid, 0.0298 and 0.024125, and before them the first slice's 40 game units per clip unit, chosen by eye. The camera's framing is the client's replay framing (`hud-020` in [`hud.md`](hud.md)). It only applies to an 18,000 by 32,000 arena; any other, such as `RosterSheet`'s, keeps the stand-in ground and the host's rectangle.
- source:
    - libg: the layer's mapping `FUN_00957ffc` and `FUN_009583bc`, a position times 0.002 times the floats at `0x0043cdc0` and `0x0043cdc4`, read from the binary as 15.0 and 12.0; the origin across from `FUN_009578e4` (`hud-020` read the same)
    - libg: the ground's export added to the layer at scale 1 (`FUN_009589a4`), and units at their row's `Scale` (`unit-art-scale`)
    - asset: `sc/level_goblin_arena.sc` `goblin_bgr`: the checker, river rows and bridge columns against a grid drawn at the fitted factors
    - findings: CRRL `arena-art-logic-to-art`, whose hypothesis gave the fitted factors
    - crforge: built `tilemaps/tilemap.csv`: water and bridge cells, as in `w22-placeholders`
- version: code 16.402.20; data 16.635.3
- method: the fit drew the export with a 18 by 32 grid over it. Every grid line lay on the art's checker edges, the river on rows 15 and 16, the left bridge's art spanned 2.52 to 4.54 tiles against the map's 2.5 to 4.5, and the princess and King pads were centred on (3500, 6500) and (9000, 3000). The client's factors were then read by Ghidra decompiles and from the binary's bytes (issue #43, [`unit-art-scale.md`](../findings/unit-art-scale.md)). The grid was not drawn again at the client's factors: renders are the staging validation's. The grid's outer lines move by up to 1.8 art units across and 2 along, under a tenth of a tile.
- confidence: Known for the factors and the origin across, on 16.402.20, so approximated on this build. Known that a clip unit is a layer unit for the ground and, times `Scale`, for a character's body, with the parts `unit-art-scale` leaves Believed. Not compared with a real client's frame.
- notes: tracked as `camera` and `placement-scale`. The two factors differ, so a game unit is longer across than along. Sprites hold their shape: only positions take the difference, and with them lifts, bars and stand-ins, as all go through the one projection. So a part fitted to a radius (`roster-area-effects`, since replaced by `area-scaled-effect`) reached 0.833 of it across and 1.042 along, and an angle worked out in game units (`w22-facing`, `roster-projectile-pose`, `king-tower`) can be up to about 6.4 degrees off its path on screen. Both are recorded, not corrected; the client takes those angles in game units too (`aim-angles`). At 720 by 1280 the replay framing (`hud-020`) draws the arena at about pixels x 72 to 648 and, counting rows from the top, y 267 to 1086, inside the host's rectangle; the plugin reports this camera to the host so its hovers and clicks map to what is drawn (`arena-camera-report`).

### unit-art-scale: a unit's clip against the ground's
- decision: a character's clip draws at its row's `Scale` / 100 art units a clip unit, its origin on its position, times `Scale` / 100 of each buff told on it whose row scales the body (issue #75). A projectile's draws the same with no buff factor, times its growth with height (`projectile-pose`); the client's base factor at `+0x310` is 1.
- source:
    - libg: the character row loader at `0x00edec40` to `0x00edec88`: `Scale` (string `0x003fdea9`) read, × 0.01 (`0x3c23d70a`), stored at row `+0x4cc`; getters `0x00ee04c4`, and `0x00ee04cc` through the row at `+0x2f8`
    - libg: `FUN_00936e58` at `0x00938444` to `0x00938468`: the getter's value (or a virtual override) stored at the gfx's `+0x32c` and set as the scale of its body node at `+0x138` by `FUN_0133c564` (`a` and `d` of the node's matrix); the node added to a sub-layer by `FUN_009569f0`; the clip added to the node by `FUN_00951604`
    - libg: `FUN_00940d44` at `0x00944a94`: each update sets the body node's scale to `+0x32c` times a chain of floats at `+0x24` of an object at `+0x5e0`, up the owners, 1 where there is none
    - libg: `FUN_009589a4`: the location's export made by `FUN_0130cc50` and added to the layer by `FUN_01352994`, with no scale set, turned 180 degrees at scale 1 (`FUN_0133e8b4`) for the mirrored view, on the 2D route (a `.ktx` name takes a texture route; a 3D route behind `FUN_00c8fec8` and the layer's `+0x110` hands the export to a 3D object given the same 15 and 12 by `FUN_008c3bc0`, not read further); `FUN_0095868c` places decos by the mapping into sub-layers; `FUN_0095625c` adds the 14 sub-layers with no matrix set
    - libg: `FUN_00951b84`: the gfx's node placed by the layer's mapping, `FUN_00957ffc`
    - libg: `FUN_009545e0` at `0x00954c34`: a projectile's node scaled to `+0x310` × its row's `Scale` (`+0x1e4`) × 0.01 × (1 + growth); `+0x310` is 1.0 from the projectile gfx's constructor `FUN_00954598` (factory `FUN_0094fc88`, type 4, 0x320 bytes) and its reset `FUN_00955470`, the only stores to it in `0x00954598` to `0x00955b8f`; `FUN_00933b84`, `FUN_00933ea8`, `FUN_009342c8` are the `GO_SPRITE` class (0x328 bytes), where `+0x310` is an effect handle
    - libg (issue #75): the gfx's `+0x5e0`, made in `FUN_00936860` at `0x00936b9c` by `FUN_00935628` when `FUN_010940fc` hands over the logic's list, cleared by `FUN_00936c0c` and `FUN_009393ac`; updated by `FUN_00935788` (called at `0x0093b61c`) with one `FUN_009348c8` child per entry; `FUN_00935bd8` recomputing `+0x24` as the product of row `+0x100` × 0.01 over entries whose row does not name both strings at `+0x1e0` and `+0x1f0` (`FUN_00edae3c`, `FUN_00edae44`), and `+0x20` from row `+0x250`; the owner chain through the logic's `+0x180` and its `+0x58` gfx, slot `0x1c0` (`FUN_00940d44`)
    - libg (issue #75): the buff loader `FUN_00edb148`, its stores in the order of its references to the column strings (`Scale` at `0x00edb304`, stored at `+0x100`), checked against the getter `FUN_00edc170` (`+0xa8` to `+0xf0`, `ShadowAlpha` `+0x250`)
    - libg (issue #75): a filtered buff's scale, `FUN_00934f74` (`1 + min(v × 0.0025, 1) × (Scale − 100) / 100`, `v` from `FUN_01086f1c`) set by `FUN_0092ef6c` through slot `0x30` on the gfx's part nodes (list at `+0x290`, entries by `FUN_0094d4ec`) whose `+0x2d` is 0. Only `FUN_0093ea74` sets `+0x2d` (to 1), on the parts it hangs on a named part. The constructor `FUN_00936860` registers `GO_SPRITE` (`+0x10`), `BASE_SPRITE` (`+0x138`) and `TOP_SPRITE`, and `FUN_00936e58` registers `ATTACHED_TOP`. Order in a frame: the update through slot `0x2a8` at `0x00939e50`, then the buff list at `0x0093b61c`
    - libg (issue #75, second pass): `+0x180` of a character. The decoder is `FUN_0107e6f4`. `FUN_0108aac8` at `0x0108b620` sets it to the spawner when the spawner's row has `+0x3a5` (`FUN_00ee0710`; **Believed** to be `SpawnAttach`). `FUN_0108d9a8` copies it, and `FUN_01081da4` clears it when the object leaves. Slot `0x1c0` of the character gfx (table entry `0x0198cab8`) is `FUN_00934764`, which returns 1. `FUN_00951b84` lifts a type-5 object by its holder's height. `FUN_0108e6fc` also writes `+0x180` and is **Believed** to be the projectile's (beside the projectile row getter `FUN_0108e020`; `FUN_0108f618` clears it after a hit). Data: `SpawnAttach` true on 12 rows of `characters` in 16.635.3, the carriers
    - libg (issue #75, second pass): sub-layer 7 `FUN_0096969c` is `FUN_00950c20` over `FUN_01352778` with no matrix set; sub-layer 4 `FUN_0096b2e0` is `FUN_01352778` plus a shadow render target (`FUN_0096b3f4`, `FUN_0096b510`, `FUN_0096b66c`, `FUN_0096ba78`) with no matrix set
    - libg (issue #75, second pass): Capstone sweep of `0x00920000` to `0x00980000` for slot-`0x30` virtual calls (47) and direct calls of `FUN_0133c564`, `FUN_0133c570`, `FUN_0133c578`. Body writes are only the known ones. The others: particles `FUN_009311e8` and `FUN_0092f2c0`, scattered pieces `FUN_0095a11c`, the turret's mirror `FUN_009455cc`, an effect's mirror `FUN_0092b49c`, UI in `0x0097xxxx`, and another class's slot `0x30` (`FUN_0094ab94`, `FUN_0094b410`, `FUN_0094e088`)
    - libg (issue #75, second pass): `FUN_01082908`'s three paths: `FUN_00ec7bf0` (`+0x1a8`) `+0x68` slot `0x48`; `FUN_00e339d0` (the player's `+0x2e8` list) `+0x10` through `FUN_012d2408`; and the player's `+0x1b0` `+0x18` `+0x1c8` slot `0x48`
    - libg (issue #75): the layer's constructor `FUN_00955d04`: 14 sub-layers by `FUN_01352778` over `FUN_0133c4d4` (matrix from `0x003b4540`: 1, 0, 0, 1), sub-layer 7 by `FUN_0096969c`, sub-layer 4 in one mode by `FUN_0096b2e0`; `FUN_0095625c` re-parents each by `FUN_0133c928` and `FUN_01352994`; display object slots `0x30`, `0x38`, `0x40` = `FUN_0133c564`, `FUN_0133c570`, `FUN_0133c578` (table `0x0198dfd8`)
    - libg (issue #75): `FUN_01082908`, whose object's slot `0x58` replaces the row's `Scale` at `+0x32c` and `+0x328` when found, not read further
    - data: `character_buffs`' `Scale` on five rows in 16.635.3; `tools/bake/bake_effects.py` `buff_scales` writes the ones that scale the body to `effects.json`'s `buffScales`
    - libg: `FUN_0094f314`: an angle between two positions taken on screen after the mapping
- version: code 16.402.20, sha256 `0319b8ec399eabd0...`; data 16.635.3
- method: Ghidra queries over a private copy of the analysed project (DECOMPILE, XREFS, PTRS, IMM, FIND), and a Capstone disassembly of the same file to find the `adrp`/`add` pair building the `Scale` string's address, the store after it, the getters, and every `bl` to them and to the scale setters from `0x00920000` to `0x00970000`.
- confidence: Known for the loader, the getters, the scale set on creation and on update, the ground added at scale 1 on the 2D route, the buff factor and its column, the projectile's base factor of 1, and twelve of the sub-layers at identity. Known that sub-layers 7 and 4 have no scale. Believed that the 3D route keeps those proportions, and that buildings and towers take the character graphics. Known (second pass) which parts a filtered buff scales; and the owner chain's rule and field. Believed that `+0x3a5` is `SpawnAttach`. Not drawn: a filtered buff's scaling, because how its replacing setter combines with the body's `Scale` is not established; and the owner chain, because the API does not tell a character's carrier. Open: the `Scale` override's objects for a troop, and scale writes outside `0x00920000` to `0x00980000`. Not compared with a real client's frame.
- notes: tracked as `placement-scale`. Issue #43; issue #75 read the four factors in two passes, and what stays open is listed in the row.

### aim-angles: which aims the client works out on screen
- decision: `Facing.angle` and `ProjectilePose.screenDegrees` keep taking the heading in game units, as the client takes a unit's facing, a `turret` child's angle and a projectile's turn. Nothing is turned to the screen's angle: the client's one screen-angle helper only aims a timed action pose (clip slots 24, 26, 28) that the renderer does not draw.
- source:
    - libg: `FUN_0094f314`: the target at height 0 and the character's logic position at its gfx's height (`+0x88` of the node at `+0x10`) mapped by `FUN_00957ffc` with the view mirror, the difference truncated to whole layer units, the table atan `FUN_013946d4` of it, + 90, modulo 360
    - libg: its only callers, by XREFS: `FUN_00fc74a0`, `FUN_010ae238`, `FUN_010b70bc`, each slot 32 (`+0x100`) of a vtable (`0x01a2b5e0`, `0x01a37ba0`, `0x01a391c8`), each passing the angle to `FUN_00947694`
    - libg: `FUN_00947694`: angle to the gfx's `+0xc70`, mode `+0xc6c`, play time `+0xc74`, limit `+0xc80`; a fourth call from `0x009e67e8`, in no function Ghidra holds
    - libg: `FUN_00940d44`: while `+0xc6c` is 1 or more the stored angle replaces the facing angle, and the clip slot is 24, 26 or 28 by the mode; the angle kept at `+0x4d0`
    - libg: `FUN_00944f78`: the facing angle, `FUN_01081d0c` (the table atan of the logic object's vector at `+0xf8`, by `FUN_01394e04`) or a held angle at `+0x4e0`, + 270 or 450 by `FUN_0094f424`, modulo 360; its callers `FUN_00940d44`, `FUN_009455cc`, `FUN_00945efc`
    - libg: `FUN_009455cc`: a `turret` child's frame, mirror and offset from `FUN_00944f78`
    - libg: `FUN_009545e0`: a projectile's turn, `atan2f` of logic positions × 57.297466
    - libg: the other callers of `FUN_013946d4`: `FUN_00fe60a4`, `FUN_01253b34`, `FUN_012c0fc8`, `FUN_01394e04`, none calling the layer's mapping
- version: code 16.402.20, sha256 `0319b8ec399eabd0...`; data 16.635.3
- method: Ghidra queries over a private copy of the analysed project (FUNC, XREFS, DECOMPILE, IMM, PTRS, FIND); the unit update's decompile is the one `unit-art-scale` read.
- confidence: Known on 16.402.20 for the helper, its three callers and the pose they set, and for the facing, `turret` and projectile angles being in game units; approximated on this build. Believed, when read, that the King's turret is posed by `FUN_009455cc` and that `timeline-turn` takes the facing angle: both are Known since issue #111 (`turret-rule`). Believed that a tower's troop takes the facing angle, and that `+0xc74` is a play time. Which rows take the action pose and the other screen angles: see `aim-pose-actions`, the second pass.
- notes: tracked as `camera`, `facing`, `timeline-turn`, `tower-attacks`, `turret-aim` and `projectile-pose`. Issue #74; the turret's frame rule is issue #111. Findings: [`aim-angles.md`](../findings/aim-angles.md).

### aim-pose-actions: the action pose's actions, the tower troop and other screen angles (issue #74, second pass)
- decision: no change to the renderer. The three callers of `FUN_0094f314` are `ActionRunForcedAnimationOnce` (with `PointToInstigator`), `ActionChefTower` and `ActionHunterNetAttack`; their pose stays undrawn (#134). A beam's turn is worked out on screen by the client, and the renderer's `SceneRenderer.beam` already takes it on its camera's screen. The tower troop keeps facing the target told.
- source:
    - libg: `FUN_00fc7528`, the slot after `FUN_00fc74a0` in its vtable: `PlaybackDuration` `+0xec`, `PointToInstigator` `+0xf0`, `CustomStateNumber` (default 1) `+0xf4`, `ForcedDuration` `+0xf8`; `FUN_00fc75b8` registers `logic.data.actions.LogicActionRunForcedAnimationOnceData`
    - libg: Capstone disassembly `0x00fabbc4` to `0x00fabf38`, the `LogicActionChefTowerData` loader (class string at `0x00fac514`): `PancakeThrowDuration` `+0x164`, `PancakeThrowDelay` `+0x168`, `PancakeStartOffset` `+0x16c`, `ContributionPercentForAltAnimation` `+0x170`, `PancakeThrowDelayTreshold` `+0x174`, `WaitPancakeThrowAfterAttackTime` `+0x178`, `CookingDoneAction` `+0x188`, as `FUN_010ae238` reads its data; `FUN_010ae93c` picks the friendly object nearest the target from `FUN_00e3c460`'s list, attacking ones first; `FUN_01084d7c` sets that object's `+0xf8` toward a point
    - libg: Capstone disassembly before `0x00fba270`, the `LogicActionHunterNetAttackData` loader: `Cooldown` `+0xec`, `ActionOnCooldownReady` `+0x100`, `ActionOnPrepareShot` `+0x108`, `TrapCastTime` `+0x128`, `ForbidNetShotIfAttackWithin` `+0x12c`, as `FUN_010b70bc` reads its data
    - libg: the row getters `FUN_00ee03ac`, `FUN_00ee03d8`, `FUN_00ee0404` (follow `+0x2f8` while `+0x573` is set), `FUN_00ee0468` (the last row of the chain's `+0x576`), `FUN_00ee04e0`, `FUN_00ee04f8`; the set-up `FUN_00936e58`'s `ATTACHED_TOP`
    - libg: the callers of `FUN_00957ffc` (`FUN_0092a994`, `FUN_00951b84`, `FUN_0094f314`, `FUN_0095c9b8`, `FUN_0095d170`, `FUN_0096a610`, `FUN_00a9c39c`, `FUN_00ce4938`); the callers of `atan2f` (`0x0197d5c0`) and `FUN_01394e04` from `0x00920000` to `0x00980000`: `FUN_0092fcc4`, `FUN_009554b0`, `FUN_0095d2e8`, `FUN_0095e944`, `FUN_0092b7ac`, `FUN_009311e8`, `FUN_00934104`, `FUN_00951828`, `FUN_00961ea8`
    - table: `csv_logic/actions.toml` (16.635.3): the 21 `ActionRunForcedAnimationOnce` rows, 3 with `PointToInstigator` (`ronin_play_deflect_animation`, `GiantHero_Play_Slap_Animation_Right`, `_Left`); `ChefTower_CookingAction` on `ChefTowerKing`; `Hunter_EV1_net_attack` on `Hunter_EV1`
- version: code 16.402.20, sha256 `0319b8ec399eabd0...`; data 16.635.3
- method: Ghidra queries over a private copy of the analysed project (DECOMPILE, FUNC, XREFS, PTRS, FIND); Capstone disassembly of the same file for the two loaders; the rows' actions followed through `actions.json`'s references.
- confidence: Known on 16.402.20 for the three actions and which fields they read, and that `FUN_0092a994`, `FUN_0092fcc4` and `FUN_0095d2e8` turn a clip on screen; approximated on this build. Known (data, 16.635.3) for the rows. Believed that the Chef's posed object is its tower, and that a tower troop faces by a facing angle in game units: which graphics draw a princess tower's troop was not read. Not read: the classes behind `FUN_0092fcc4` and `FUN_0095d2e8`, the fourth call to `FUN_00947694` (`0x009e67e8`), `FUN_009329e8` and `0x0093e408` (code Ghidra holds in no function), and code outside `0x00920000` to `0x00980000`.
- notes: tracked as `camera`, `facing`, `tower-attacks` and `beams`. The pose's drawing waits on issue #134. Findings: [`aim-angles.md`](../findings/aim-angles.md).

### turret-rule: how the client poses a `turret` child
- decision: the King's turret takes the client's frame and mirror for the angle of the target told, in whole degrees (`Turret.frame`, `Turret.mirrored`), its matrix `a` 1 or −1, and its place on the clip's first frame plus a push of `TurretMovement / (TurretMovement × t + 1)` along `(−sin, cos)` of the angle (`Turret.push`, `SceneRenderer.turretMatrix`). `t` runs from 0 on the tick a projectile of the tower's row is first told on its side, and from 100 s plus the ticks since the tower was first told before any (`Stage.shots`). The roster bake carries `turretMovement` for a tower row with `HasRotationOnTimeline` and its `projectile` into `arena.json`.
- source:
    - libg: `FUN_00940d44` at `0x00940f28`: with no directional clip set (gfx `+0x308`) and outside the deploy range, `FUN_00ee1288` (row byte `+0x588`) set calls `FUN_009455cc`
    - libg: the character row loader, Capstone disassembly `0x00ee302c` to `0x00ee3168`: `HasRotationOnTimeline` read by `FUN_00f0c4a0` and stored at `+0x588` after the next name, `AttacksAir`, is loaded (the loader's one-late booleans, as `deploy` has it); `TurretMovement` (string `0x00428406`) read by `FUN_00f0c420` and stored at `+0x59c`
    - libg: `FUN_009455cc`, decompile and Capstone disassembly `0x009455cc` to `0x00945810`: the turret from `+0x478` (by virtual `+0x200`) or found by name `turret` (virtual `+0x148` of the clip at `+0x10`); the angle `FUN_00944f78`; `r` = row `+0x59c` as an int, `t` = gfx `+0x330`; `sincosf(angle × 0.017453294)`; `n` = turret `+0xbe` (short); `k = (4n − 4) × angle / 360`; unmirrored when `k ≤ (4n − 4) >> 1` or `k ≥ 4n − 5`, else `4n − 5 − k`; frame `(k + 1) >> 1`, 0 if `≥ n`; `FUN_01342234` (frame), `FUN_0133c570` (±1.0 to display object `+0x10`); `+0x20` = `+0xa18` − sin × f, `+0x24` = `+0xa1c` + cos × f; the same for the turret under the shadow holder `+0x338` (`+0x480`); then `+0x330` += the time step
    - libg: `FUN_01342234`: a frame is applied only when `0 ≤ frame < +0xbe`, so `+0xbe` is the frame count
    - libg: the set-up `FUN_00936e58` at `0x009379b8` to `0x00937a54`: finds `turret` by name in the clip, sets it to frame 0 and stores its `+0x20`, `+0x24` at the gfx's `+0xa18`, `+0xa1c`; for a `HasRotationOnTimeline` row it then calls the clip's virtual `+0xd0`, where other rows look up the label `attack` (not followed)
    - libg: the tower skin swap `FUN_00940470` (from `FUN_0093f4e4`): keeps the swapped turret's place at `+0xa18`, `+0xa1c` and its handle at `+0x478`, or at `+0x480`
    - libg: `FUN_00936c0c` (from the gfx constructor `FUN_00936860` and `FUN_009393ac`): `+0xa18`, `+0xa1c` = 0 and `+0x330` = 100.0
    - libg: `FUN_00946ab4`, slot `+0x38` of the gfx vtable whose address point `0x0198cd30` the constructor `FUN_00936860` stores: `+0x330` = 0
    - libg: `FUN_010c619c`, the attack's fire routine, at `0x010c6ca0`: the attacker's graphics (`+0x58`), virtual `+0x38`, with the new projectile, after `FUN_0108c2a8` adds it to the world; a scan of every `ldr` of `+0x38` followed by a `blr` in `0x01070000` to `0x010e0000` found no other with the graphics (`+0x58`) loaded in the six instructions before it; calls outside that range, or on a pointer loaded further back, were not looked for
    - libg: `FUN_00940d44`: the update's time step, its first argument, is seconds: it adds `× 1000.0` of it to the millisecond clock at `+0xc7c`
    - libg: `FUN_009516a4`, by `shadow-alpha-cap`: `+0x338` is the shadow holder
    - table: `buildings`: `KingTower` `HasRotationOnTimeline` true, `TurretMovement` 5, `Projectile` `KingProjectile`; `ChefTowerKing` the same; `Cannon` 15, `Xbow` 10
    - asset: `sc/building_tower.sc` `KingTower_blue`, `KingTower_red`: `turret` of 36 frames at (0, −57) and (0, −33) on every frame (read from the bake); `building_basic_cannon.sc`, `building_xbow.sc`: their exports name a `turret` child
- version: code 16.402.20, sha256 `0319b8ec399eabd0...`; data 16.635.3
- method: Ghidra queries over a private copy of the analysed project (DECOMPILE, FUNC, XREFS, IMM, PTRS, FIND, and two commands added to the private copy of the query script: a disassembly with ADRP pairs resolved, and a scan for virtual calls at an offset); a Capstone disassembly of the same binary where Ghidra holds no code after a string's destructor it takes for one that does not return. The bake run to a scratch folder: only `arena.json` and its manifest line moved.
- confidence: Believed when written that the King's graphics have no directional clip set (`+0x308`), so that the update reaches the call; since issue #118 (`turret-clip-hold`), Known that the set-up fills `+0x308` for a row with `UseAnimator`, which the King's rows do not set. Known on 16.402.20 for the call path, the gate's column, the frame, mirror and push, `TurretMovement` as the push, the timer's start, growth and reset from the fire routine; approximated on this build. Believed that the set-up reads the turret's place on the clip's first frame (on this art, every frame has the same place). Derived: who fired, as the API does not tell a projectile's source; and the push on whole ticks. Not checked on a frame here, and not compared with a real client's frame.
- notes: tracked as `turret-aim` and `timeline-turn`. Issue #111; `timeline-turn`'s rows are issue #118. Findings: [`aim-angles.md`](../findings/aim-angles.md), "The turret's rule".

### turret-clip-hold: how the client holds the clip of a row that turns its turret
- decision: a `HasRotationOnTimeline` row drawn by one clip holds its first frame, unmirrored, with its `turret` child, and its silhouette's, posed by `Turret` from the last heading told (`Scene.Units.turretPose`), towards the other side before any. The push's timer runs from 0 at a new projectile of the row's `Projectile`, given to the nearest of its side's rows that fire it, those attacking first, and from 100 s plus the ticks since the unit was first told before any. The roster bake carries `turretMovement` and `projectile` for a `HasRotationOnTimeline` row with no `UseAnimator` into `roster.json`. A row with `UseAnimator` keeps turning by its directional clips (`facing`).
- source:
    - libg: the clip wrapper `FUN_00e165fc` (made by `FUN_00e16bd0`), vtable `0x01a0c908`, its display object at `+0x10`: slot `+0xc0` (`0x00e16a04`) sets the play state `+0x4d` to 0 and `+0x88` to 0; slot `+0xd0` (`0x00e16a34`) sets `+0x4d` to 2 and `+0x88` to 0; slot `+0x138` (`0x00e16a54`) returns `+0x4d` < 2; slot `+0xb8` (`0x00e167c4`) is `FUN_01342234`, which shows a frame and sets `+0x4d` to 2
    - libg: the set-up `FUN_00936e58`, Capstone disassembly `0x00937a58` to `0x00937ac0` and `0x00937da4`: slot `+0x1a8` with 0 (`FUN_01343f3c`, an entry of the table at `+0xa0`) compared by `FUN_01530838` (strcasecmp) with the string at `0x01b477b0` (no reference Ghidra holds, filled at run time); on a match slot `+0x1e0` (`FUN_013437b8`) and a jump to `0x00937da4`; otherwise `FUN_00ee1288` (row `+0x588`) set calls slot `+0xd0` and jumps to `0x00937da4`, past the label look-ups (`attack`, `deploy`, `hide`, `idle`, `trap_active_start`); `0x00937da4` sets the scale (slot `+0x38`) and the clip's matrix (`FUN_0093d2e0`)
    - libg: `FUN_01367d94`: a pooled clip is set by `FUN_01341f50(clip, 0, −1, 0)` (frame 0 shown, played on); a new one is made by `FUN_01363b54`, not followed
    - libg: `FUN_00940d44` at `0x00940f28` to `0x00941400`: for row `+0x588`, `FUN_009455cc` and on to `0x00941404`, the pump (row `+0x98`) and trap (`FUN_00ee07cc`) branches, `bVar5` false so no play range (slot `+0xb0`), then `0x00941730`: scale and `FUN_0093d2e0`; XREFS: `FUN_009455cc`'s only caller is `0x00940f44`
    - libg: `FUN_00936e58`: `+0x308` = a new `GO_SPRITE` object when `FUN_00ee0468(row)`; `FUN_00ee0468` (`0x00ee0468`): row `+0x2f8` if set, recursively, else the row's byte `+0x576`
    - libg: the character row loader, Capstone disassembly: `UseAnimator` (string `0x003c6d35`) read by `FUN_00f0c4a0`, stored at `+0x576` after the next name, `TargetOnlyBuildings`, is loaded (`0x00ee2f58` to `0x00ee2f74`); `AttachedCharacter` resolved and stored at `+0x2f8` (`0x00ee2290` to `0x00ee22b4`)
    - table: `characters`: `BrokenCannon`, `BrokenCannon_crazy_2`, `BrokenCannon_crazy_3`, `Cannon_crazy_1_spawn_mini_broken_cannon_cart` and `Cannon_EV1` set `HasRotationOnTimeline` and `UseAnimator`, and no `AttachedCharacter`; `Cannon_crazy_1` to `_3` set no `UseAnimator`. `buildings`: `Cannon` (`TurretMovement` 15, `Projectile` `TowerCannonball`), `Xbow` (10, `xbow_projectile`), `Xbow_crazy_1` to `_3`, `ClanWarsTowerXbow` and the King's rows set no `UseAnimator`
    - asset: `sc/building_basic_cannon.sc` `building_cannon`, `building_enemy_cannon`; `sc/building_xbow.sc` `building_xbow_attack1_1`, `building_xbow_red_attack1`: 19 frames, every one the same (a base shape and the `turret` at one place), and a `turret` of 19 frames (read from the bake)
- version: code 16.402.20, sha256 `0319b8ec399eabd0...`; data 16.635.3
- method: Ghidra queries over a private copy of the analysed project (DECOMPILE, PTRS, XREFS); Capstone disassembly of the same binary for the vtable's slots, the set-up after the decompiler stops and the loader; the bake run to a scratch folder.
- confidence: Known on 16.402.20 for the stop, its gate, the update's branch, the `UseAnimator` gate for `+0x308` and the slot meanings; approximated on this build. Believed: that the test before the stop does not hold for these rows, that a new clip starts on frame 0, and that no other code plays the clip; none of the three changes what is drawn on this art, as every frame of the body is the same. Other writers of `+0x308` were not searched. Derived: the angle from the heading told, who fired, the push on whole ticks. Not checked on a frame here, and not compared with a real client's frame.
- notes: tracked as `timeline-turn`. Issue #118. Findings: [`aim-angles.md`](../findings/aim-angles.md), "`timeline-turn`'s rows".

### arena-camera-report: the camera reported to the host
- decision: after each refresh the plugin reports, through `PresentationPlugin.arenaProjection`, the projection `ArenaCamera` built for it, the same one `SceneRenderer.paint` draws with: pixel = origin + scale x position per axis, from the view's left and bottom edges, with both scales negative in side 1's view. It is reported for refreshes that are not painted too, and none before the first tick of a battle. With no location it is the host's whole rectangle, drawn as such.
- source:
    - crforge: the fork's `ArenaProjection` and `PresentationPlugin.arenaProjection` (crforge fork `7a922a3b`, timtruthful/crforge#4), and its `BattleWorkspace.unproject` and `BattleRenderer.entityAt`, which map the mouse back through it and pick the nearest character whose radius holds the point
    - code: `plugin/src/main/java/crforgerender/ArenaCamera.java`, the camera `arena-camera` describes, moved out of `SceneRenderer.paint` unchanged
- version: crforge fork `d12a73e1`; data 16.635.3
- method: unit tests (`ArenaCameraTest`) put battle positions across and past the arena through libGDX's `Matrix4.setToOrtho`, as the painter does, and check the reported projection gives the same pixel and maps that pixel back to within one game unit; `SceneTest.reportsItsCamera` checks the plugin reports it, when the art is baked.
- confidence: Known that the report is what the painter draws with. It is only as right as `arena-camera`'s factors, the client's (16.402.20).
- notes: tracked as `host-input`. The camera's framing was later replaced by the client's replay framing (`hud-020` in [`hud.md`](hud.md)); the report carries whatever `ArenaCamera` frames. The host picks on the ground point, so a click on art drawn above a position, a flyer's lifted body or a tall sprite's head, can miss it; the API then carried no drawn extent to fix that. The plugin now answers the pick from its art: `art-pick` (issue #44).

### art-pick: the plugin answers the host's pick from its art
- decision: the plugin answers a hover or click with the character whose own art the last paint drew under the pixel (`CrForgeRenderPlugin.entityAt`), the last painted first, or none (-1, as the host's own pick answers none). Own art is a character's body, the top its row draws over it, a tower's sprites, a 3D actor's image and a stand-in; not its shadow, its effects or its bar. A character is a troop, a building or a tower, as the host's pick takes them. Each item's box is the bounds of every point the painter draws for it, lift included (`DrawnArt`), and the pixel goes back to the arena through the projection `arena-camera-report` gives the host. Chosen over a host lift by flying height, which would fix a flyer and not a tall sprite's upper part.
- source:
    - crforge: `PresentationPlugin.entityAt(float pixelX, float pixelY)` and `NO_ENTITY`, which the host's hover and inspect click ask first, falling back to its own `BattleRenderer.entityAt` on the ground point when the plugin answers none (crforge fork `7239fbc2`, timtruthful/crforge#6)
    - code: `plugin/src/main/java/crforgerender/DrawnArt.java`, `SceneRenderer.paint` and `draw`, `Scene.isOwnArt`
- version: crforge fork `7239fbc2`; data 16.635.3
- method: unit tests: `SceneTest.ownArtIsWhatAPickTakes` (which items are own art, a flyer's lifted), `DrawnArtTest` (the last painted box wins, an empty item takes nothing, and a pixel on a lifted box maps back to it through the reported projection, both sides' views). That `SceneRenderer` feeds each box the points it draws needs a GL context and is not unit tested, and no live hover was tried (renders are staging's).
- confidence: Believed. The pick is the host's debug tool, not a client rule, so there is no game rule to match. A box is the art's bounds, not its pixels: a clear corner of a shape counts as drawn.
- notes: tracked as `host-input`. On no art the host picks on the ground point as before, so a click beside a unit's art can still pick it by its radius.

### arena-layers: paint order
- decision: ground, then the ruins, then effect parts on `Background1` to `Base`, then the characters' silhouettes (`shadow-layer`, issue #91), then the ground effects; then the decos among what walks, by depth, ties to the deco; then what flies; then `Above` parts; then bars. All 278 decos of this location are on the `Object` layer, and `arena_art` refuses any other, so a later arena cannot be mis-ordered silently: of `decos.csv`'s rows, 186 are on `Above`, `Ground` or `Base`, and none is placed here.
- source:
    - table: `csv_logic/decos.csv`:`Layer`
    - findings: W-16's layer table (`docs/findings/effects-composition.md`, "Layers")
- version: 16.635.3; `libg` 16.402.20
- method: W-16's order, with the depth sort the renderer already holds for entities.
- confidence: Known for the groups' order; Believed for depth among decos, W-16's G1. `SortValue` is not read: no deco of this location sets one.
- notes: tracked as `z-order`.

### tower-art: the towers' clips
- decision: each tower's export pair comes from its row: `BlueExportName`, `RedExportName`, `BlueTopExportName`, `RedTopExportName`, in `FileName`. A princess tower paints base, troop, top. Tower skins and prestige are not baked: this is the `Default` set.
- source:
    - table: `csv_logic/characters/princesstower.toml`, `king_tower.toml`
    - findings: CRRL `arena-art-tower-skins`
- version: 16.635.3
- method: read from the rows by `tower_art`; looked at on the composite.
- confidence: Known for the exports. Believed for base, troop, top, CRRL's hypothesis in `arena-art-troop-attach`, unread in code.

### tower-troop: the troop on a princess tower
- decision: `AttachedCharacter` (`TowerPrincess`) in `sc/chr_princess.sc`, directional clips by W-05's rule on where it looks: the target it holds, or the heading told. `attack1` while the tower's state is `ATTACKING`, on the tower's own `HitSpeed` and `LoadTime`, by the first slice's `attackFrame` rule, so a child as long as the clip and on for all of it shows the scheduled frame (`roster-nested`). It is lifted half its row's `AttachedCharacterHeight` in game units.
- source:
    - table: `csv_logic/characters/princesstower.toml`:`BUILDING.PrincessTower`, `CHARACTER.TowerPrincess`
    - asset: `sc/chr_princess.sc`, `princess_tower_attack1_*`: 40 frames at 24 fps, `action_frame` 26
    - crforge: desktop/src/main/java/org/crforge/desktop/battle/BattleAdapter.java, a tower's state, target and heading
- version: 16.635.3
- method: measured against the battle: `tools/render/make_arena_artifacts.py` writes `tower-alignment.txt`. The lift was chosen by eye, so that the troop stands in the deck behind the top.
- confidence: see the findings for the measure. Lift: chosen.
- notes: tracked as `tower-troop-attach` and `attack-timer`.

### king-tower: the King's frames, turret and ruler
- decision: frame `idle` while asleep; from the first tick the row's condition holds, `start` to `stop` at the clip's 30 fps, then `stop`. The clip's child `turret` shows the frame of its aim by the client's turret rule (`turret-rule`, since issue #111; before, a half-turn bucket of its 36 frames), mirrored for the other half. Asleep it looks at the other side. The child `king_dummy` is replaced by `King_blue` or `King_red` in `sc/chr_king.sc`, at the tower's frame. These frames are scheduled, so a child as long as the clip and on for all of it, in either clip, shows the frame, and any other runs from the wake (`roster-nested`).
- source:
    - table: `csv_logic/characters/king_tower.toml`: `Condition`, `ActionDuration` 3300, `HasRotationOnTimeline`
    - asset: `sc/building_tower.sc` `KingTower_blue`, `KingTower_red`: labels `idle` 0, `start` 1, `stop` 97; child names `turret`, `king_dummy` (read by the bake)
    - asset: `sc/chr_king.sc` `King_blue`, `King_red`: 98 frames, the same labels
    - crforge: core/src/main/java/org/crforge/core/battle/unit/BattleExpressionEnvironment.java, the condition's answers: its own king below maximum, or its side down to fewer than two princess towers
    - crforge: core/src/main/java/org/crforge/core/battle/unit/TowerEntity.java: the first two ticks' visits, and the first visit seventy ticks after the condition, which the turret waits for, one tick more as measured on the committed battle
    - findings: CRRL `arena-art-king-composition`, for the swap at `king_dummy`; `sprite-animation-turret-child`, for frames over a half turn
- version: 16.635.3; CRRL's code addresses are of its 7.1.1 read, and were not re-read
- method: drew frames 0 to 97 and turret frames across both colours. The turret runs from up through right to down: 97 frames at 30 fps is 3233 ms against the row's 3300 ms.
- confidence: Known for the art and the condition as the battle answers it. The wake is derived from a tick's frame; the API gives no activation. Mirroring the turret alone was Believed here (CRRL's `sprite-animation-turret-aim`); since issue #111 it is Known on 16.402.20 code (`turret-rule`).
- notes: tracked as `king-activation`, `turret-aim`, `king-attack`. No child of these clips is moved by `roster-nested` on this art: read from the bake, `turret` and `king_dummy` are replaced when painted, and `King_blue`'s and `King_red`'s child is on for only part of the clip.

### tower-ruin: what a destroyed tower leaves
- decision: from the tick a tower leaves the frame, or is told with no hit points as a king tower is, the death effect's lasting particle at the tower's place, under what walks: `Tower_destroyed_ground1` or `Tower_destroyed_ground2`.
- source:
    - table: `legacy_vfx/effects.json`: `TowerExplode`, `King_player_die`, `King_enemy_die`
    - table: `legacy_vfx/emitters.json`: `Tower_destroyed_ground`, `KingTower_destroyed_ground`, one particle living 800,000 ms
    - crforge: core/src/main/java/org/crforge/core/battle/unit/TowerEntity.java: a king tower stays in the list dead
    - findings: W-16 ("`MaxLife` of 800,000 ms means permanent"); CRRL `arena-art-tower-ruins`
- version: 16.635.3
- method: resolved by `tower_ruin`, which refuses two different ruins for one effect.
- confidence: Known for the art and that a removal is on the battle's tick. Believed that the particle stays for the rest of a battle.
- notes: tracked as `tower-destruction`.

### tower-bar-offsets: where the client puts a tower's bar
- decision: superseded by `hud-021` in [`hud.md`](hud.md), which read the point and the replay framing on 16.402.20; the tracked gap `tower-bars-under-panels` is now an approximation.
- source:
    - libg: client 16.402.20 (the analysed Ghidra project; this entry first called it 7.1.1, and named `FUN_00ee5388` as the loader), the character row loader's stores from `0x00ee2e74`, storing `HealthBarOffsetY`, `HealthBarOffsetYBlue`, `HealthBarOffsetYRed`, `HealthBarOffsetY2v2Blue` and `HealthBarOffsetY2v2Red` at 0x55c to 0x56c; `FUN_00ee1688`, which returns the first plus Blue or Red by a flag, and the 2v2 one by another; its one caller `FUN_00936e58`, which adds the result to the y of a point read from the entity's sprite by a virtual call, then places the bar
    - table: `csv_logic/characters/king_tower.toml` (`HealthBarOffsetYBlue` 170, `HealthBarOffsetYRed` -30), `princesstower.toml` (62, -12)
    - table: `csv_client/client_globals.csv`: `REPLAY_BACKGROUND_Y_SIZE` 1200, `REPLAY_BACKGROUND_Y_OFFSET` 250, `BATTLE_HUD_TRANSPERANCY_PERCENT` 50, none of whose strings has a direct reference in the binary
    - findings: CRRL `cr-t098-hud.md` §1 and §2, which named the loader and the columns
- version: data 16.635.3; code 16.402.20, older than the data
- method: Ghidra queries over a private copy of the analysed project: FIND on the column and global names, IMM on the field offsets, DECOMPILE of the getter and its caller.
- confidence: Known for the sum and the side it picks, on 16.402.20; that the flag means the viewer's own side is Believed, from its use in choosing the blue or red art in the same caller. The point read from the sprite and the replay framing are read in `hud-021` and `hud-020` in [`hud.md`](hud.md), with the Believed parts those entries list.

