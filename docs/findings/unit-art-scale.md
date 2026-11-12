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

So with the chain at 1, one of the clip's units is `Scale` / 100 of the layer's units, and so of the ground's art units. That is what `placement-scale` and `camera` assumed. The towers on their pads and units on their tiles now follow from the client's code, not only from the two asset files.

### What the read leaves open (**Believed** or **Unknown**; issue #75)

- **The chain of factors on the body's scale:** for each owner up a chain, a float at `+0x24` of an object held at the gfx's `+0x5e0`, or 1 when there is none. What that object is was not read. **Believed** 1 for an ordinary unit in a battle, since it is read only when set. The shadow's holder takes the same chain (`FUN_0093ce70`).
- **The sub-layers' own matrices:** they are added with none set, and the constructor that makes them (`FUN_00955d04`) was not read for a scale. **Believed** identity.
- **Other scale writes:** the direct calls to the scale setters `FUN_0133c564`, `FUN_0133c570` and `FUN_0133c578` from `0x00920000` to `0x00970000` were listed. None but the two above touches a character's body. Scale set through a display object's virtual slot `0x30`, as the replay framing sets the layer's, was not traced everywhere.
- **Projectiles:** a projectile's own node is scaled to a float at `+0x310` × its row's `Scale` × 0.01 × (1 + a growth with height, at most 0.5) (`FUN_009545e0`, at `0x00954c34`). The growth is the one `projectile-pose` already draws. The float at `+0x310` was not read: its writers are in `FUN_00933b84`, `FUN_00933ea8` and `FUN_009342c8`. The renderer takes it as 1.
- **The 3D route for the ground:** when a settings test (`FUN_00c8fec8`) passes and the layer holds a 3D scene (`+0x110`), the same export is handed to a 3D object, and `FUN_009578e4` gives that object the same 15 and 12 (`FUN_008c3bc0`). How that object draws it was not read. **Believed** that it keeps the 2D route's proportions, as it is given the same factors. The renderer follows the 2D route.
- **The layer's parent and the screen:** the replay framing scales the whole layer to the stage (`hud-020`), ground and units together, so it changes no proportion between them.

### Aim angles, a lead (**Known** for the helper, not its use)

`FUN_0094f314` takes two game positions, maps both through the layer's mapping, and returns the angle between the two **screen** points, plus 90, modulo 360. So the client works out at least this angle on screen, where the renderer works aims out in game units (`camera`'s aim-angle note). Its callers were not read, so which aims use it is not known: issue #74.

## What the renderer does

- `ArenaCamera.ART_PER_UNIT_X` and `ART_PER_UNIT_Y` are now `15 / 500` and `12 / 500`, the client's factors, in place of the fitted 0.0298 and 0.024125. A unit therefore moves by at most about 0.7 percent of its distance from the arena's centre across, and 0.5 percent along. The arena is now 768 art units along, which is what the replay framing's 250 above and 182 below assume (`hud-020`). At the old factors it was 772.
- Sprites stay at one art unit a clip unit times the row's `Scale` (`Scene.Units`, under the location's camera). That rule is unchanged, and it now has a source.
- At 720 by 1280 under the replay framing the arena is drawn at pixels x 72 to 648 and y 194 to 1013 from the bottom (`ArenaCameraTest`). A clip unit is 1.07 pixels there, against the first slice's 1.6.

The grid's fit on `goblin_bgr` was not drawn again at the client's factors: renders are the staging validation's. At 0.03 and 0.024 the grid's outer lines move by up to 1.8 art units across and 2 along from where the fit put them. That is under a tenth of a tile, within what a fit by eye could miss.
