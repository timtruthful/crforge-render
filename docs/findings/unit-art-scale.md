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
| A character's body | The row's `Scale` is read as a percentage: the loader stores it × 0.01 at row `+0x4cc` (getters `0x00ee04c4`, and `0x00ee04cc` through the row at `+0x2f8`). On creation it is kept at `+0x32c` and set as the body node's scale, the same value on both axes. The node is the one a row without directional clips adds its clip to, and it goes into a sub-layer | `FUN_00936e58` at `0x00938444` to `0x00938468`; `FUN_0133c564` writes the matrix's `a` and `d`; `FUN_00951604` adds the clip |
| Each update | The body node's scale is set again to `+0x32c` times a chain of factors (below) | `FUN_00940d44` |
| A row with directional clips (issue #197) | A row with `UseAnimator` on the last row of its `AttachedCharacter` chain (`FUN_00ee0468`, row `+0x576`; 484 of the 514 character rows in 16.635.3; the 30 without are towers, bombs, eggs, a drill's dig and mode dummies) gets a set of directional clips instead (`+0x308`, made by `FUN_00935fd0` through `FUN_0094a310`, which keeps the row's `Scale` × 0.01, `+0xc40`, at the set's `+0x28`). Each update picks the clip for the state and angle (`FUN_0094a7f8`), resets its matrix and sets its own `a` and `d` (the clip wrapper's slots `0x40` and `0x48`, `0x00e16744` and `0x00e1674c`, which reach `FUN_0133c570` and `FUN_0133c578` on its display object) to that `Scale` × the logic's grow percent × 0.01 × the chain, `a` signed by the mirror. The grow percent (the logic's slot `0xf0`, `+0x13c`) is 100 from the character's constructor and moves only for a row with `GrowSize` and `GrowTime`, which no 16.635.3 character row sets. The clip goes into the gfx's own node, `GO_SPRITE` (`FUN_0093d2e0` → `FUN_009516a4(gfx + 0x10)`), whose own scale stays 1. So the clip's units are again `Scale` / 100 of the layer's, times the chain | `FUN_00936e58` at `0x009377d8` to `0x009378a0` (Capstone); `FUN_0094a7f8`; vtables `0x01a0c908` and `0x01a35908` (the character logic's, `0x01084c5c` returning `+0x13c`); `0x0107dfa8` stores `0, 100` at `+0x138`; `0x01080d94` grows it; the row loader at `0x00ee23c8` (`GrowSize` to `+0x330`) and `0x00ee2898` (`GrowTime` to `+0x444`) |
| The position | The gfx object's own node is placed by the mapping, lifted by half its height along | `FUN_00951b84` |
| The sub-layers | The layer adds its 14 sub-layers with no matrix set | `FUN_0095625c` |

So with no buff that scales it, one of the clip's units is `Scale` / 100 of the layer's units, and so of the ground's art units. That is what `placement-scale` and `camera` assumed. The towers on their pads and units on their tiles now follow from the client's code, not only from the two asset files.

### What scales a body beyond its row (issue #75)

Issue #75 read the four factors #43 left at 1. Two of them are 1 in every battle: the sub-layers and a projectile's base. Two are not 1. The buff factor is drawn. The owner chain gives an attached character its carrier's factor; it is drawn since the fork tells a character's carrier (issue #152). A buff with a filter grows the body through the gfx's own node (issue #197, below), and a `Scale` override is still open.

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

**The owner chain: an attached character takes its carrier's factor (Known in code; drawn, issue #152).** The update starts from the gfx's own factor, then reads the logic object's `+0x180`. When that object has a gfx (its `+0x58`) that answers yes on slot `0x1c0`, it multiplies in that gfx's factor and goes on from that object. Slot `0x1c0` of the character gfx's table returns 1 (`FUN_00934764`). So the body takes the product of the factors of the character and of each holder up the chain.

| Step | What the client does | Where |
|---|---|---|
| The field | The character's decoder reads `+0x180` as a reference to another game object | `FUN_0107e6f4` (`FUN_0108bfe0`, type 5) |
| Set | When a character is spawned from another character, `+0x180` takes the spawner if the spawner's row has the flag at `+0x3a5` and two flags of the spawn request (`+0x64`, `+0x67`) are clear | `FUN_0108aac8` at `0x0108b620` (getter `FUN_00ee0710`) |
| Copied | A copy of a character takes the original's `+0x180` | `FUN_0108d9a8` |
| Cleared | When the object it holds leaves the battle, `+0x180` is cleared, and the character is marked at `+0x173` | `FUN_01081da4` |
| Read for draw order | Each part of a type-5 object's gfx takes its `+0x180` holder's sort key, through the same slot `0x1c0` test ("A carried character sorts with its holder", below) | `FUN_00951b84` |

**Believed:** that row `+0x3a5` is `SpawnAttach`. The column's string has no reference in the analysed code, so the loader's store was not found. The reading is that a character spawned with this flag keeps a link to its spawner, and in 16.635.3 exactly the carriers have `SpawnAttach`: `Ram` (rider `RamRider`), `GoblinGiant` and `GoblinGiant_EV1` (their `SpearGoblinGiant` rows), `IceWizardHero` (its floating cube), `RoyalHogs_crazy_2` (`MountedArcher`) and some mode variants. `FUN_0108e6fc` also writes `+0x180` (its second argument, at whose position the object is placed). **Believed** to be the projectile's own field: it sits beside the projectile row getter `FUN_0108e020`, and `FUN_0108f618` clears it after a hit. If so, it is not a character's.

So an attached character's body (a Spear Goblin on a Goblin Giant, a Ram's rider) also takes `Scale` / 100 of each body-scaling buff on its carrier. This factor is not 1 in a battle. It applies whenever the carrier holds `ElectroGiant_EV1_Pulse_Debuff`, and the fork models these carriers' attached children. Since issue #152 the presentation API's `EntityFrame.carrierId` tells the id of the character a rider is attached to: the fork sets it for a character a `SpawnAttach` spawner attached to itself, from the attach until that carrier leaves, and the renderer multiplies the carrier's factor in (below).

What the renderer takes on trust from the fork, and was not compared with the client:
- **Believed:** that the fork's attach is the client's `+0x180`. Both rest on `SpawnAttach`, which is itself **Believed** to be row `+0x3a5`. The spawn request's two flags (`+0x64`, `+0x67`) that also gate the client's set were not identified, so a spawn they would leave unattached is not known.
- **Not compared:** the client's copy (`FUN_0108d9a8`) gives a copy of a rider its original's `+0x180`. The fork gives a clone of a carrier riders of its own, attached to the clone. Whether the two agree for a Clone spell on a carrier was not checked.
- The fork refuses a rider that carries riders, so every chain it tells is one link long. The renderer walks the chain all the same.

#### A carried character sorts with its holder (**Known**, code; drawn, issue #75)

#43's reading of `FUN_00951b84` as a lift by the holder's height was wrong. That function is a gfx part's place (slot `+0x160` of the part's table at `0x0198d7d0`). It maps the part's position, its height included, through the layer's mapping and sets the node there. Then it works out the part's **sort key**, a float at `+0x90`: the screen height of the same point at height 0, plus the part's own offset at `+0xa4`. The battle layer's sub-layer sorts its children by that key, through slot `+0x168`, which returns `+0x90` (`FUN_00956a88`, which swaps children with `FUN_01353964`). Between the two steps, for a type-5 object (a character) whose logic holds a holder at `+0x180` with the character graphics (slot `0x1c0`), the key is the holder's own: `FUN_0094dc48` of the holder's gfx, its slot `+0x168`. For a flying character with no holder (slot `+0x108` of its logic), the key is raised by 4 × a float the client holds at `PTR_DAT_01a7ef80`.

So a rider is drawn at its carrier's place in the paint order, not at its own. This is draw order, not placement: the part's position is its own. The renderer now sorts a character the battle tells as carried (`EntityFrame.carrierId`) at the end of its chain of carriers, its place along the arena and whether it flies (`Scene.sortHolder`). A carrier that is a projectile or an area effect, or that the tick did not tell, ends the chain, as for the buff factor. What it does not follow:
- **Ties.** A rider and its carrier have the same key. How the client's sort orders equal keys was not established (the decompiled comparison is unclear). The renderer keeps its own tie rule, the lower id first, so a rider, made after its carrier, is drawn over it.
- **The flyers' raise.** The client raises a free flyer's key by 4 × that float and sorts it with the others. The renderer keeps its stand-in, every flyer over every walker (`z-order`). The float's value and the sub-layer each part goes to were not read.
- **The parts' own offsets** (`+0xa4`): parts within an entity keep the renderer's order (`z-order`).

#### A buff with a filter scales through it (**Known**, code; drawn, issue #197)

For a buff whose row names both filter columns, the buff graphics object animates a scale itself. While its filter runs, each frame:

- It takes `v` = the instance's time spent or time left, whichever is smaller: `FUN_01086f1c` returns `min(|a|, |a − b|)` of the instance's `+0x8` and `+0xc`, **Believed** its time left and its whole time. `v` is eased from the previous frame's value by the frame's share of the tick (`FUN_00934f74`: the previous value is kept at the object's `+0x30`; **Believed** 0 when the object is made, as its constructor's store there was not read).
- It works out `s = 1 + min(v × 0.0025, 1) × (Scale − 100) / 100`. So the scale grows over the buff's first 400 ms and shrinks back over its last 400 ms (**Believed**: the instance counts milliseconds).
- It sets `s` through slot `0x30` on the node of every part the gfx registered (the gfx's part list at `+0x290`, entries made by `FUN_0094d4ec`) whose byte at `+0x2d` is 0. It does this only when the filter's clip has children.
- When the filter ends, it sets 1 (`FUN_00934f74`, `FUN_0092ef6c`). Each buff of the list does this in turn, so where several run, the last one's `s` holds.

**Which parts (Known).** `+0x2d` is 0 when an entry is made (`FUN_0094d4ec` clears `+0x27` to `+0x2e`). Only `FUN_0093ea74` sets it, to 1, on the parts it makes. Those parts are hung on another part looked up by name. Every other registered part takes the filter's scale. On a character these are the parts the gfx's constructor registers: `GO_SPRITE` (the gfx's own node at `+0x10`, the one placed by the mapping), `BASE_SPRITE` (the body node at `+0x138`), `TOP_SPRITE` (a new node), and `ATTACHED_TOP`, which `FUN_00936e58` registers when the row has one (`FUN_00936860`, strings at `0x003e7e04`, `0x003e7e0e`, `0x00433332`, `0x003dacd8`). The shadow's holder (`+0x338`) is kept at the `GO_SPRITE` entry's `+0x18`, not its `+0x10`, and its add routine puts it in a shadow sub-layer, not under `GO_SPRITE` ([`character-shadow.md`](character-shadow.md), "The layer"), so it is not scaled.

**The gate (Known).** `FUN_0092ef6c` acts only when the 16-bit field at `+0x4e` of the filter's clip is not 0. That field is a sprite's child count: the sprite's constructor clears it, its add-child reads it, and its render loops over that many children at `+0x50` (`FUN_01352778`, `FUN_01352994`, `FUN_01352f60`). The bake's `filter_rage` and `filter_growth` hold a child on every frame, so the gate passes for all four buffs.

**How it combines with the body's own scale (Known, issue #197).** `FUN_0133c564` replaces a node's `a` and `d`; it does not multiply them. Issue #75 read the update's `Scale` × chain as set on `BASE_SPRITE` and concluded that a body under a filter is drawn at `s` without its `Scale`, which did not look intended. That holds only for a row without directional clips. A row with `UseAnimator` ("A row with directional clips" above; the Prince's and the evolved Barbarian's rows have it) carries its `Scale` × chain on its directional clip's own matrix, and the clip is a child of `GO_SPRITE`, whose scale the update never sets (the gfx's frame update `0x00939b08` to `0x0093b6c0` calls the update, `FUN_00940d44`, then the buff list's, `FUN_00935788`). Issue #75's sweep looked for slot `0x30` calls and the three direct setters, and so missed the clip wrapper's slots `0x40` and `0x48`. So the filter's `s` on `GO_SPRITE` multiplies: **the body is drawn at `Scale` × chain × `s`**. The Prince's `PrinceRageBuff2` and `_3` (110) grow a `Scale` 92 body to 1.012, and `Barbarian_EVO_Rage` (105) grows `Barbarian_EV1`'s `Scale` 56 to 0.588: a growth of 10 and 5 percent, as the rows' columns read. The shadow's holder is another node, so the shadow does not grow.

**Where it reaches in 16.635.3.** `Barbarian_EVO_Rage` comes from `Barbarian_EV1`'s `BuffAfterHits`, the evolved Barbarians' units. The rage buffs 2 and 3 come from `PrinceBuff`'s `BuffAfterHits`, a row only the `PrinceBuff` card summons, which is `NotVisible`; the Ladder Prince's row has none. No reached row names `GrowthBoost`. No committed trace plays the evolved Barbarians.

**What the renderer does.** The effects bake writes each buff row with a `Scale` and both filter columns whose filter it baked and whose every frame places a child as `filterScales` (in 16.635.3 `PrinceRageBuff2`, `PrinceRageBuff3` 110 and `Barbarian_EVO_Rage` 105), and the reached character and building rows without `UseAnimator` as `bodyNodeRows` (25 rows in 16.635.3: buildings, bombs, the King's towers, an egg and the drills' digs). For a troop, building or tower not in that list, `Scene.Units.filterGrowth` works out `s` from the buffs told: each one's `v` from its `remainingMs` and `totalMs`, eased from the previous tick's by the frame's share (from 0 for a buff not told before), the last filter buff told winning, and multiplies the body by it. The shadow, the top and the projectile shadow keep the body's scale before it. **Approximated, tracked in `placement-scale`:** that the instance's `+0x8` and `+0xc` are its time left and whole time, and that they count milliseconds, are **Believed**; a buff that never runs out (`-1`) gives no growth by the same formula; the list's order is taken as the order the fork tells the buffs in; the client eases from the previous frame, the renderer from the previous tick; the filter is taken to run as long as the buff is told (`status-tints`). **Not drawn:** for a row in `bodyNodeRows` the client sets its body node to `s` alone, dropping `Scale` and the chain, and a `TOP_SPRITE` or `ATTACHED_TOP` takes `s` in place of its own scale; no 16.635.3 row that can carry a filter buff has a body node, a top or an attached top, so neither is drawn.

#### The sub-layers (**Known**: identity)

The battle layer's constructor makes its 14 sub-layers at `+0xa0` to `+0x108`. Twelve are plain sprites (`FUN_01352778`) over the display object's constructor, which sets the matrix from `0x003b4540` to `1, 0, 0, 1`, the identity (`FUN_0133c4d4`). Sub-layer 7 is a `FUN_0096969c` object: `FUN_00950c20`, the constructor of a gfx's part nodes, which is a plain sprite (`FUN_01352778`) with fields cleared and no matrix set. Its own constructor then clears fields only. In one mode of the layer (its flag bit 0), sub-layer 4 is a `FUN_0096b2e0` object, a plain sprite at the top that holds a render target for sprite shadows. Its constructor and the four functions it calls (`FUN_0096b3f4` shaders, `FUN_0096b510` and `FUN_0096b66c` render targets, `FUN_0096ba78` a thread) set no matrix. `FUN_0095625c` takes each from its parent and adds it to the layer with no matrix set (`FUN_0133c928`, `FUN_01352994`). Neither the constructor nor `FUN_00956088`, which it calls, sets a sub-layer's scale. All 14 are at identity.

#### A projectile's base factor (**Known**: 1)

A projectile's gfx (0x320 bytes, the factory's type 4) stores 1.0 at `+0x310` in its constructor, and again in `FUN_00955470`, a reset that also clears `+0x308`. No other store to `+0x310` is in the class's code, `0x00954598` to `0x00955b8f`. So the factor `FUN_009545e0` multiplies in is 1 (`FUN_00954598`, `FUN_0094fc88`).

The three functions #43 named as its writers (`FUN_00933b84`, `FUN_00933ea8`, `FUN_009342c8`) are a different class: the factory's sprite object for types below 4 other than 1, 0x328 bytes, named `GO_SPRITE`. There `+0x310` holds an effect's handle.

#### Other scale writes (**Known** for the battle's scene code)

The display object's virtual slots `0x30`, `0x38` and `0x40` are `FUN_0133c564` (both axes), `FUN_0133c570` (`a`) and `FUN_0133c578` (`d`), read from the battle layer's table at `0x0198dfd8`. In the code read, slot `0x30` sets these:

- the top clip, by `+0x328` × the chain;
- the `ATTACHED_TOP` node, by `+0xc40`, the `Scale` at the end of the row's `+0x2f8` chain;
- the filter's scale, above.

Besides slot `0x30`, the update scales a directional clip through its wrapper's slots `0x40` and `0x48` (`FUN_0094a7f8`, "A row with directional clips"). The sweep below did not look for those slots.

Issue #75 then swept the scene code, `0x00920000` to `0x00980000`, with a Capstone disassembly. It looked for every virtual call through slot `0x30` (a `ldr` of `#0x30` from a table followed by a `blr`, 47 sites) and every direct call of the three setters. Besides the three above and the projectile's own (`FUN_009545e0`, `FUN_009554b0`), the scale writes are:

- an effect particle's (`FUN_009311e8`, `FUN_0092f2c0`);
- a scattered piece's random scale (`FUN_0095a11c`);
- a `turret` child flipped by ±1 on `a` (`FUN_009455cc`, the facing's mirror);
- an effect's mirror (`FUN_0092b49c`);
- the HUD's badge and other UI in `0x0097xxxx`.

The other slot `0x30` sites are another class's slot, called with no float before the object is deleted (`FUN_0094ab94`, `FUN_0094b410`, `FUN_0094e088`). So nothing else in that range scales a body node. Code outside that range that might reach a body node through these slots was not swept.

**An override of `Scale` (Unknown).** `+0x32c` and `+0x328` take the row's `Scale`, or, when `FUN_01082908` finds an object for the character, that object's virtual slot `0x58`. `FUN_01082908` looks the row up through player-side tables (`FUN_01093d2c`, `FUN_00e43334`, `FUN_00e37430`). What it finds is a tower skin set's names for the row (`hud-028`), whose slot `0x58` returns 1.0 for a set's `KingTower` and `PrincessTower` names; what a set's other answers (a row whose `SkinType` is neither, looked up in a map) return was not read. Issue #75 read the lookup's three paths, all on the player's side (`FUN_01093d2c`): the object at `+0x1a8` of a table `FUN_00ec7bf0` returns, through its `+0x68` slot `0x48`; the player's entry from `FUN_00e339d0`, a list at the player's `+0x2e8`, through a map at its `+0x10` (`FUN_012d2408`); and the player's `+0x1b0`, `+0x18`, `+0x1c8` slot `0x48`. Which objects those hold for a troop's row was not read. The renderer takes the row's `Scale`: tracked in `placement-scale`.

#### Still as #43 left them

- **The 3D route for the ground:** when a settings test (`FUN_00c8fec8`) passes and the layer holds a 3D scene (`+0x110`), the same export is handed to a 3D object, and `FUN_009578e4` gives that object the same 15 and 12 (`FUN_008c3bc0`). How that object draws it was not read. **Believed** that it keeps the 2D route's proportions, as it is given the same factors. The renderer follows the 2D route.
- **The layer's parent and the screen:** the replay framing scales the whole layer to the stage (`hud-020`), ground and units together, so it changes no proportion between them.

### Aim angles (**Known** on 16.402.20; issue #74)

`FUN_0094f314` takes two game positions, maps both through the layer's mapping, and returns the angle between the two **screen** points, plus 90, modulo 360. Its three callers only aim a timed action pose. A unit's facing, a `turret` child and a projectile's turn take their angles in game units, as the renderer does: [`aim-angles.md`](aim-angles.md).

## What the renderer does

- `ArenaCamera.ART_PER_UNIT_X` and `ART_PER_UNIT_Y` are now `15 / 500` and `12 / 500`, the client's factors, in place of the fitted 0.0298 and 0.024125. A unit therefore moves by at most about 0.7 percent of its distance from the arena's centre across, and 0.5 percent along. The arena is now 768 art units along, which is what the replay framing's 250 above and 182 below assume (`hud-020`). At the old factors it was 772.
- Sprites stay at one art unit a clip unit times the row's `Scale` (`Scene.Units`, under the location's camera). That rule is unchanged, and it now has a source.
- A body is also multiplied by `Scale` / 100 of each buff the battle tells on it whose row scales the body (issue #75; `Scene.Units.buffFactor`). The effects bake writes those rows' `Scale` as `buffScales` in `effects.json`: in 16.635.3, `ElectroGiant_EV1_Pulse_Debuff` at 80. Each instance told counts, so stacked instances multiply. **Believed**: that the client's list holds one entry per stacked instance, as the API tells them; how the logic keeps a stack was not read. Troops, buildings and towers take it, projectiles and area effects do not. **Believed** for buildings and towers: the factory gives the character gfx to every logic type but 1, 4, 6 and those below 4, and which types buildings and towers are was not read. The shadow is drawn at the body's scale, so it takes the factor too, as the client's shadow holder does. An attached character also takes its carrier's factor (the owner chain above; issue #152): `buffFactor` multiplies in each holder's own buff factor, not its row's `Scale`, up `EntityFrame.carrierId` through the entities the last tick told. As the client goes on only through a holder with the character gfx, a carrier that is a projectile or an area effect ends the chain, as do a carrier the tick did not tell and one already counted.
- A troop's body under a running filter buff grows by the filter's `s`, over its `Scale` and buff factor, and its shadow does not (issue #197; `Scene.Units.filterGrowth`, "A buff with a filter scales through it" above). `SceneTest.filterGrowthRule` and `filterGrowthOnTheBody` hold the rule, the last buff winning, the easing and a body-node row left alone.
- A character the battle tells as carried is sorted at its carrier's place in the paint order (`Scene.sortHolder`; "A carried character sorts with its holder" above). `SceneTest.carriedSortsWithCarrier` holds it.
- At 720 by 1280 under the replay framing the arena is drawn at pixels x 72 to 648 and y 194 to 1013 from the bottom (`ArenaCameraTest`). A clip unit is 1.07 pixels there, against the first slice's 1.6.

The grid's fit on `goblin_bgr` was not drawn again at the client's factors: renders are the staging validation's. At 0.03 and 0.024 the grid's outer lines move by up to 1.8 art units across and 2 along from where the fit put them. That is under a tenth of a tile, within what a fit by eye could miss.
