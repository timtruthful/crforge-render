# Provenance: character shadows

Findings: [`../findings/character-shadow.md`](../findings/character-shadow.md). Gaps: [`../parity/README.md`](../parity/README.md).

Addresses are Ghidra addresses (ELF vaddr + 0x100000) on `clash-royale-rl/captured/libg.decrypted.so`, client 16.402.20, sha256 `0319b8ec399eabd0...`. Stable anchors are the strings. Every libg entry carries W-05's version caveat.

### shadow-columns: what the five columns are
- decision: `Roster.shadow` reads them as percents and clip units, with a 0 height taking the width.
- source:
    - libg: string `ShadowScaleX`, character row loader at 0xedeba0..0xedec68: `+0x4d0` x0.01, `+0x4d4` x0.01 and a compare with 0 falling to `+0x4d0`, `+0x4d8` raw, `+0x4dc` raw, `+0x4e0` x0.01. Question: how are they stored? Getters 0xee04a4, 0xee04ac, 0xee04b4, 0xee04bc, 0xee05a0.
    - libg: deco's own copy at `FUN_00f20a9c`, `FUN_00f2054c`, which is not this path
    - table: `csv_logic/characters`, `csv_logic/buildings`: the five columns
- version: code 16.402.20, tables 16.635.3
- method: Ghidra reports no reference from the character loader, so ADRP+ADD pairs building the string's address were scanned for, and the code around them decoded by hand. Callers of the getters were found by scanning for branches. The scripts are simple, and are described here rather than committed: scan for `adrp` to the string's page followed by `add` of its low 12 bits on the same register.
- confidence: Known on 16.402.20.

### shadow-matrix: a silhouette's matrix
- decision: `Scene.Units.silhouette`: width and height carry the body's scale and mirror, height negated. Lean and offset take 40 game units a clip unit, not the row's scale, and do not mirror.
- source:
    - libg: `FUN_0093ce70`, caller of those getters: `FUN_009516a4` puts the clip in the holder at +0x338, carrying the frame; `FUN_00951d7c` applies the matrix. Question: what does the client do with the columns?
    - libg: `FUN_0133c564`, `FUN_0133c578`, `FUN_0133cc04`, `FUN_0133cc0c`: matrix at +0x10 of a display object, `a` first, `d` at +0x1c
    - libg: `FUN_0094692c`: the action frame jump goes to both holders
- version: 16.402.20
- method: decompiled and read. The lean's being `c` follows from the block's layout, the getter on the clip class was not read.
- confidence: Known but for the lean's field, Believed.

### shadow-layer: over the location's ground, below `Ground`
- decision: paint group `UNDER` (the location's ground, ruins, and effect parts on `Background1` to `Base`), then `SHADOW`, then `GROUND`. `SceneRenderer.paint` runs `ShadowPass` at the first silhouette in that order. Before issue #91 `SHADOW` came first of all, and the location's ground, added in `GROUND`, covered every silhouette.
- source:
    - libg: `FUN_00956a40`: scene+200, which is layer 5 of the array at scene+0xa0, or the stage under layer 4 when scene+0x1b8 is set. `FUN_009569f0` checks the array's bound of 14
    - libg: `FUN_00f22490`: Shadow 4, ShadowGameObjects 5, Ground 8
    - findings: W-05 and W-16's layer tables
    - libg: `FUN_009589a4`, `FUN_01352994`: the location's export added to the battle layer. Which sub-layer was not read
- version: 16.402.20
- confidence: Known for the layer. **Believed** that it is drawn in index order (W-05's G9). **Believed** that the location's ground and a ruin lie under it: their layers were not read, and an opaque ground over the shadow layers would hide every shadow the client composites.

### shadow-composite: half-size target, one colour
- decision: `ShadowPass`, with `custom_shadow.frag`'s formula.
- source:
    - asset: `sc3d/shaders/custom_shadow.frag.shader`, `custom_shadow.vert.shader`
    - libg: `FUN_0096beb8`: `u_c` and `u_offset` from the row at +0xaa0 by its six getters. `FUN_0096b66c`: size x 0.5. `FUN_0096c3e8`: slot 0x14 is `custom_shadow`
    - libg: `FUN_00f483a4`: the row's six columns
    - libg: string `SHADOW_BLUR_DISTANCE`, loader 0xef4c58..0xef4cc4: x0.01 stored at +0x2fc, the offset the composite reads from `FUN_00f16210`'s object
    - table: `csv_logic/locations.csv`, `csv_client/client_globals.csv`
- version: code 16.402.20, shader and tables 16.635; the shaders not re-checked on 17.456.261206 (`client-files-pin`)
- method: read. Blend `ONE, ONE_MINUS_SRC_ALPHA` chosen from `u_c`'s form and looked at.
- confidence: Known for the formula, Believed for `d`'s object and the blend.

### shadow-alpha-cap: the body's alpha in the mask, capped by the composite
- decision: `SceneRenderer.silhouette` writes the body's alpha into the mask, and `ShadowPass` caps the composite's sum at 1, so any alpha of 0.25 or more is full darkness inside the shape and only the fringe, under one half-size texel, softens. A hidden unit's shadow (alpha 0.5) is as dark as a visible one's inside.
- source:
    - libg: `FUN_009516a4` points the shadow holder (character +0x338, slot +0xc0) at the body's own display object: the pointer is shared, not copied
    - libg: `FUN_00951d7c` sets that object's shadow matrix and resets its colour transform to opaque white
    - libg: `FUN_0093ce70` computes `a = fade^2 x v`, with fade from `FUN_0093c0ac` and `v` 0 when a flag bit at +0xb0 is set, else a float at +0x5e0->+0x20, or 1. When `a < 1` it sets that alpha on the same object (vtable +400)
    - asset: `sc3d/shaders/custom_sprite_shadow.frag.shader` writes `texture.x x v_alpha`; `custom_shadow.frag.shader` composites `u_c x min(sum of 4 taps, 1)`
- version: code 16.402.20 (the capture above), shaders 16.635.7
- method: read
- confidence: Known for the formula and the cap. **Believed** that the body and its shadow share one object, from the shared pointer. Which battle states set fade and `v` was not tied.

### shadow-location: one location's colour
- decision: `PvP_goblin`, the bake's `SHADOW_LOCATION`, always. It is `Arena1`'s `PvpLocation`, and the location the arena work draws.
- source:
    - table: `csv_logic/locations.csv`, row `PvP_goblin`: 0, 30, 0, 55, 100, 200
    - table: `csv_client/client_globals.csv`, `SHADOW_BLUR_DISTANCE`: 170
- version: 16.635.3; held on data 17.456.261206 (`move-recheck`)
- confidence: Known for the values. The choice of location is a stand-in: `BattleStart` names none.

### shadow-route: the high quality route alone
- decision: every row's silhouette, but for rows with `ShadowCustomLow` or a `Blue`/`RedShadowExportName`, which the bake leaves out and lists as gaps. `ShadowCustom` alone does not leave a row out: the test is on `ShadowCustomLow`.
- source:
    - libg: `FUN_0093ce70`, `FUN_00877a6c`, `FUN_00eddeb4`, `FUN_00eddef4`, string `lores_blob_shadow`
    - libg: `FUN_00ee50ec`: names the export columns. Their consumer was not read
- version: 16.402.20
- confidence: Known for the branch. Which setting it reads was not read.
- notes: `ShadowCustomLow`, `BlueShadowExportName` and `RedShadowExportName` rows are dropped only in the bake (`character_shadow` writes no silhouette field), and the runtime draws whatever silhouette the roster carries without re-checking.

### shadow-project: reading the Ghidra project
- notes: the path steering named for the analysed project was hollow at first, 52 KB with no program database. The first queries used a copy of a finished project from another worker's scratch directory, read only there. Its binary is the capture above. No game code is committed.
