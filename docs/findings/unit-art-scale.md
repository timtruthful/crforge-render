# How big a unit's art is against the arena

**Question (issue #43):** the camera drew a unit's art at one art unit a clip unit, placed by factors fitted on `goblin_bgr`'s grid. Nothing in the game said a clip unit is an art unit: that came from towers sitting on their pads, which is consistency between two asset files. What does the client do?

**Answer:** the client draws the ground's clip in its battle layer at scale 1, and a character's clip in the same layer at its row's `Scale`, so **a clip unit is an art unit**, times the row's `Scale`. It places both by one mapping, 15 layer units across and 12 along for every 500 game units, exactly. The fitted factors, 0.0298 and 0.024125, were within 1 percent of that, so the renderer now takes the client's 0.03 and 0.024.

**All code results are of client 16.402.20, not this build** (W-05's version caveat): 16.635.x code is encrypted, while art and tables are 16.635. So the rule is `approximated`, and nothing here was compared with a real client's frame. Provenance: `arena-camera` and `unit-art-scale` in [`../provenance/w22-arena-towers.md`](../provenance/w22-arena-towers.md). Addresses are Ghidra addresses (ELF vaddr + 0x100000) on `clash-royale-rl/captured/libg.decrypted.so`, sha256 `0319b8ec399eabd0...`.

## The rule

### One space for ground and units (**Known**, code)

| Step | What the client does | Where |
|---|---|---|
| The mapping | `x × 0.002 × 15`, `(y × 0.002 − z × 0.001) × 12`, plus the layer's origin, mirrored for the other side. The two factors are the floats at `0x0043cdc0` and `0x0043cdc4`, read from the binary: 15.0 and 12.0 | `FUN_00957ffc`, `FUN_009583bc`; `hud-020` read the same mapping |
| The origin across | `-15 ×` half the arena's columns of 500, so `x` 9000 is at 0 | `FUN_009578e4` |
| The ground | On the 2D route, the location's export is made and added to the battle layer with no scale set. For the mirrored view it is turned half a turn, at scale 1. A name ending `.ktx` takes a texture route instead, which `goblin_bgr` does not | `FUN_009589a4` (`FUN_0130cc50`, `FUN_01352994`, `FUN_0133e8b4(180, 1, 1)`) |
| The decos | Placed by the mapping, then added to one of the layer's 14 sub-layers | `FUN_0095868c` |
| A character's body | The row's `Scale` is read as a percentage: the loader stores it × 0.01 at row `+0x4cc` (getters `0x00ee04c4`, and `0x00ee04cc` through the row at `+0x2f8`). On creation it is kept at `+0x32c` and set as the body node's scale, the same value on both axes. The node is the one the clip is added to, and it goes into a sub-layer | `FUN_00936e58` at `0x00938444` to `0x00938468`; `FUN_0133c564` writes the matrix's `a` and `d`; `FUN_00951604` adds the clip |
| Each update | The body node's scale is set again to `+0x32c` times a chain of factors (below) | `FUN_00940d44` |
| The position | The gfx object's own node is placed by the mapping, lifted by half its height along | `FUN_00951b84` |
| The sub-layers | The layer adds its 14 sub-layers with no matrix set | `FUN_0095625c` |

So with no buff that scales it, one of the clip's units is `Scale` / 100 of the layer's units, and so of the ground's art units. That is what `placement-scale` and `camera` assumed. The towers on their pads and units on their tiles now follow from the client's code, not only from the two asset files.

### What scales a body beyond its row (issue #75)

Issue #75 read the four factors #43 left at 1. Two of them are 1 in every battle, one is not, and part of the last is still open.

#### The buff factor (**Known**, code)

The object at the gfx's `+0x5e0` is the character's **buff list** as its graphics see it. The renderer now applies it.

| Step | What the client does | Where |
|---|---|---|
| Made | In the character gfx's constructor, when the logic hands over a list (`FUN_010940fc`: a flag at the character's `+0x30` and a count above 3, then a pointer two steps in). The object is 0x28 bytes: the list, an array of child objects with its count at `+0x14`, the gfx, and two floats at `+0x20` and `+0x24`, both 1.0. The gfx constructor before it (`FUN_00936c0c`) clears `+0x5e0`, and the destructor clears it again. Nothing else writes `+0x5e0` | `FUN_00936860` at `0x00936b9c` to `0x00936ba0`, `FUN_00935628`; `FUN_009393ac` |
| Each frame | The gfx's update keeps one child per list entry: the buff graphics object that plays a buff's effects ([`effects.md`](effects.md), "Status effects"). It makes children for new entries and deletes children for entries that are gone, then recomputes the two floats | `FUN_00935788`, called at `0x0093b61c`; `FUN_009348c8`, `FUN_00934f74`; `FUN_00935bd8` |
| The two floats | Starting from 1.0, for each entry whose buff row is set: `+0x20` × row `+0x250` / 255, and `+0x24` × row `+0x100` × 0.01 when that is not 0 and the row does not name both of the strings at `+0x1e0` and `+0x1f0` | `FUN_00935bd8` |
| The columns | Row `+0x100` is `Scale`: the buff loader stores its scalar columns in the order its column names are referenced. Its getter confirms `TopEffectVerticalOffset` at `+0xa8`, `DamageReduction` `+0xc0`, `HitSpeedMultiplier` `+0xe0`, `SpeedMultiplier` `+0xe4`, `HitFrequency` `+0xe8`, `SpawnSpeedMultiplier` `+0xec` and `CharacterCrownTowerDamagePercent` `+0xf0`. After those come `CrownTowerDamagePerHit`, `CrownTowerDamagePercent`, `AudioPitchModifier` and `Scale`, stored at `+0xf4` to `+0x100`. `+0x250` is `ShadowAlpha` (the getter). `+0x1e0` and `+0x1f0` are `FilterFile` and `FilterExportName`, the filter the buff graphics object makes from the same two accessors | loader `FUN_00edb148` (its references to the column strings, `0x00edb2a4` to `0x00edb304`), getter `FUN_00edc170`, `FUN_00edae3c`, `FUN_00edae44` |
| Where `+0x24` goes | Into the chain wherever the creation and the update multiply it in: the body node by `+0x32c`, the top clip by `+0x328` (through slot `0x30`), the shadow's holder, the node at `+0x338` by the chain alone, and a node scaled by `+0xc40` through a virtual slot `0x38` whose class was not read | `FUN_00940d44`, `FUN_00936e58`, `FUN_0093ce70` |

So a character's body is its row's `Scale` × the product of `Scale` / 100 over the buffs it holds whose row has a `Scale` and does not name both filter columns. In 16.635.3, five buff rows have a `Scale`. One scales the body: `ElectroGiant_EV1_Pulse_Debuff`, at 80, which an action of the ElectroGiant evolution's applies (`actions.json`) and which has `EnableStacking`. The other four name a filter (below): `GrowthBoost` 130, `PrinceRageBuff2` and `PrinceRageBuff3` 110, and `Barbarian_EVO_Rage` 105.

**The owner chain (Believed, not drawn).** The update multiplies in the same factor from an owner's gfx as long as the logic object's `+0x180` holds one whose `+0x58` gfx answers yes on its virtual slot `0x1c0`. What `+0x180` is (an attached character's carrier is the likely reading) was not read. The renderer applies only the entity's own buffs: tracked in `placement-scale`.

#### A buff with a filter scales through it (**Known** for the rule; **not drawn**)

For a buff whose row names both filter columns, the buff graphics object animates a scale itself. While its filter runs, each frame:

- It takes `v` = the instance's time spent or time left, whichever is smaller (`FUN_01086f1c`, on the instance's `+0x8` and `+0xc`). `v` is eased from the previous frame's value by the frame's share of the tick.
- It works out `s = 1 + min(v × 0.0025, 1) × (Scale − 100) / 100`. So the scale grows over the buff's first 400 ms and shrinks back over its last 400 ms.
- It sets `s` through slot `0x30` on the node of every part the gfx registered (the gfx's part list at `+0x290`, entries made by `FUN_0094d4ec`) whose byte at `+0x2d` is 0. It does this only when the filter's clip has children.
- When the filter ends, it sets 1 (`FUN_00934f74`, `FUN_0092ef6c`).

Which parts have `+0x2d` set was not read, so whether this replaces the body node's own scale or scales a node above it is not known. The renderer does not draw this growth. That is the visible part of Rage on the Prince's and the Barbarian evolution's buffs, and of `GrowthBoost`: tracked in `placement-scale`.

#### The sub-layers (**Known**: identity)

The battle layer's constructor makes its 14 sub-layers at `+0xa0` to `+0x108`. Twelve are plain sprites (`FUN_01352778`) over the display object's constructor, which sets the matrix from `0x003b4540` to `1, 0, 0, 1`, the identity (`FUN_0133c4d4`). Sub-layer 7 is a `FUN_0096969c` object, built on the same constructor as a gfx's part nodes (`FUN_00950c20`, not read). In one mode of the layer (its flag bit 0), sub-layer 4 is a `FUN_0096b2e0` object, itself a plain sprite at the top. `FUN_0095625c` takes each from its parent and adds it to the layer with no matrix set (`FUN_0133c928`, `FUN_01352994`). Neither the constructor nor `FUN_00956088`, which it calls, sets a sub-layer's scale. **Believed** for sub-layers 7 and 4, whose own constructors were not read to the end.

#### A projectile's base factor (**Known**: 1)

A projectile's gfx (0x320 bytes, the factory's type 4) stores 1.0 at `+0x310` in its constructor, and again in `FUN_00955470`, a reset that also clears `+0x308`. No other store to `+0x310` is in the class's code, `0x00954598` to `0x00955b8f`. So the factor `FUN_009545e0` multiplies in is 1 (`FUN_00954598`, `FUN_0094fc88`).

The three functions #43 named as its writers (`FUN_00933b84`, `FUN_00933ea8`, `FUN_009342c8`) are a different class: the factory's sprite object for types below 4 other than 1, 0x328 bytes, named `GO_SPRITE`. There `+0x310` holds an effect's handle.

#### Other scale writes (**partly read**)

The display object's virtual slots `0x30`, `0x38` and `0x40` are `FUN_0133c564` (both axes), `FUN_0133c570` (`a`) and `FUN_0133c578` (`d`), read from the battle layer's table at `0x0198dfd8`. In the code read, slot `0x30` sets these:

- the top clip, by `+0x328` × the chain;
- the `ATTACHED_TOP` node, by `+0xc40`, the `Scale` at the end of the row's `+0x2f8` chain;
- the filter's scale, above.

Scale set through slot `0x30` was still not traced across all the scene code.

**An override of `Scale` (Unknown).** `+0x32c` and `+0x328` take the row's `Scale`, or, when `FUN_01082908` finds an object for the character, that object's virtual slot `0x58`. `FUN_01082908` looks the row up through player-side tables (`FUN_01093d2c`, `FUN_00e43334`, `FUN_00e37430`). What it finds is a tower skin set's names for the row (`hud-028`), whose slot `0x58` returns 1.0 for a set's `KingTower` and `PrincessTower` names; what a set's other answers (a row whose `SkinType` is neither, looked up in a map) return was not read. The renderer takes the row's `Scale`: tracked in `placement-scale`.

#### Still as #43 left them

- **The 3D route for the ground:** when a settings test (`FUN_00c8fec8`) passes and the layer holds a 3D scene (`+0x110`), the same export is handed to a 3D object, and `FUN_009578e4` gives that object the same 15 and 12 (`FUN_008c3bc0`). How that object draws it was not read. **Believed** that it keeps the 2D route's proportions, as it is given the same factors. The renderer follows the 2D route.
- **The layer's parent and the screen:** the replay framing scales the whole layer to the stage (`hud-020`), ground and units together, so it changes no proportion between them.

### Aim angles (**Known** on 16.402.20; issue #74)

`FUN_0094f314` takes two game positions, maps both through the layer's mapping, and returns the angle between the two **screen** points, plus 90, modulo 360. Its three callers only aim a timed action pose. A unit's facing, a `turret` child and a projectile's turn take their angles in game units, as the renderer does: [`aim-angles.md`](aim-angles.md).

## What the renderer does

- `ArenaCamera.ART_PER_UNIT_X` and `ART_PER_UNIT_Y` are now `15 / 500` and `12 / 500`, the client's factors, in place of the fitted 0.0298 and 0.024125. A unit therefore moves by at most about 0.7 percent of its distance from the arena's centre across, and 0.5 percent along. The arena is now 768 art units along, which is what the replay framing's 250 above and 182 below assume (`hud-020`). At the old factors it was 772.
- Sprites stay at one art unit a clip unit times the row's `Scale` (`Scene.Units`, under the location's camera). That rule is unchanged, and it now has a source.
- A body is also multiplied by `Scale` / 100 of each buff the battle tells on it whose row scales the body (issue #75; `Scene.Units.buffFactor`). The effects bake writes those rows' `Scale` as `buffScales` in `effects.json`: in 16.635.3, `ElectroGiant_EV1_Pulse_Debuff` at 80. Each instance told counts, so stacked instances multiply. **Believed**: that the client's list holds one entry per stacked instance, as the API tells them; how the logic keeps a stack was not read. Troops, buildings and towers take it, projectiles and area effects do not. **Believed** for buildings and towers: the factory gives the character gfx to every logic type but 1, 4, 6 and those below 4, and which types buildings and towers are was not read. The shadow is drawn at the body's scale, so it takes the factor too, as the client's shadow holder does.
- At 720 by 1280 under the replay framing the arena is drawn at pixels x 72 to 648 and y 194 to 1013 from the bottom (`ArenaCameraTest`). A clip unit is 1.07 pixels there, against the first slice's 1.6.

The grid's fit on `goblin_bgr` was not drawn again at the client's factors: renders are the staging validation's. At 0.03 and 0.024 the grid's outer lines move by up to 1.8 art units across and 2 along from where the fit put them. That is under a tenth of a tile, within what a fit by eye could miss.
