# How a character's shadow is drawn

**Question:** what is the shadow under a troop in the real game, and what do `ShadowScaleX`, `ShadowScaleY`, `ShadowSkew`, `ShadowX` and `ShadowY` do?

**Answer:** on the client's high quality route, a shadow is **the unit's own clip drawn a second time**, on the current frame, as a flat shape. Its matrix comes from those five columns. Every shape goes into one half-resolution target, and that target is laid over the ground in one colour from the location's row, so shadows that overlap do not darken each other.

**All code results describe client 16.402.20, not this build** (W-05's version caveat). The package's code is encrypted. Tables, shaders and art are 16.635, and the columns and the shader the code names are still in that package, but that does not show the code is unchanged, and nothing here has been compared with the real client on screen. The renderer's shadows are `approximated` for that reason ([parity](../parity/README.md)). Provenance: [`character-shadow.md`](../provenance/character-shadow.md).

## The rule

### The columns (**Known**, code)

The character row's loader reads these, in this order. Ghidra's analysis leaves this code unreferenced, so `FIND ShadowScaleX` shows only the deco loader, a separate class that stores its own copies. The character's reads were found by scanning for the instructions that build the string's address.

| Column | Stored as |
|---|---|
| `ShadowScaleX` | value x 0.01 |
| `ShadowScaleY` | value x 0.01, and **0 takes `ShadowScaleX`** |
| `ShadowX`, `ShadowY` | the value, unscaled |
| `ShadowSkew` | value x 0.01 |

### The matrix (**Known**, code, but for one field)

When a unit's clip changes, its shadow holder takes the same clip and carries its frame across. Then:

| Field | Value |
|---|---|
| Width | the clip's current width x `ShadowScaleX`, so its sign holds a mirror |
| Height | `-(ShadowScaleY x |the clip's current height|)` |
| Lean | `ShadowSkew`, set directly and **not** multiplied by the clip's scale |
| Offset | `ShadowX`, `ShadowY`, times the owner's scale chain |
| Colour transform | reset to white, no add |

So a positive `ShadowScaleY` **turns the clip upside down**, with the head falling down the screen from the feet, and a negative one leaves it upright. 52 character rows are negative, 35 of them flyers, and those shapes sit under the unit the way up they are drawn. 29 flyers are positive.

**Believed:** the lean is the matrix's `c`, the share of the clip's y added to x. The code writes the field at offset 8 of what a virtual getter returns. That the getter returns the matrix follows from width and height being at offsets 0 and 12 of the same block (`a` at +0x10, `d` at +0x1c of the display object, both read). The getter itself was not read for the clip's class.

Scene code plays clip jumps on both holders: the "action_frame" jump is applied to the body, then to the shadow (**Known**).

### The layer (**Known**, code)

The scene's 14 layers are an array, and the shadow holder's add routine picks one:

- Normally `ShadowGameObjects` (5).
- When a scene flag is set, a child of the object in `Shadow` (4).

**Believed:** that object is the "special class" W-16 saw, and this route is the one that feeds the target below. The flag's writers were not read. Nor was what a shape in `ShadowGameObjects` looks like with the flag off, as the holder's colour is plain white there. This renderer assumes the flag is on.

Both are under `Ground` (8), and over `Background1` to `Base` (0 to 3). So a shadow never covers a `Ground` effect, and lies over what those lower layers hold.

**Believed:** the location's ground lies under the shadows. The client adds the location's export to the battle layer (`FUN_009589a4`, [`unit-art-scale.md`](unit-art-scale.md)), and which of the 14 it lands in was not read. On `PvP_goblin` that export covers the whole arena with opaque art, so with it over the shadow layers no shadow could ever show, while the client builds a shadow target and gives each location its own shadow colour. The same holds for a tower's ruin, whose layer was not read either; this renderer paints both under the shadows (`shadow-layer`).

### The target and its colour (**Known**, code and shader)

| Step | Rule | Source |
|---|---|---|
| Target size | Half the screen's width and height | code |
| Into it | Coverage only. **Believed:** the composite reads the target's alpha alone, and the stage also registers `custom_alpha_only` and `custom_sprite_shadow`. Which draws the shapes was not read | code, shaders |
| Out of it | `u_c x min(sum of 4 samples of target alpha, 1)`, at `+offset`, `(-x, +y)`, `-offset`, `(+x, -y)` | `custom_shadow.frag` |
| `u_c` | `R/510, G/510, B/510, A/128` | code, composite routine |
| `u_offset` | `100 / (d x ShadowOffsetX x width)`, `100 / (d x ShadowOffsetY x height)`, in shares of the target | code |
| `d` | `SHADOW_BLUR_DISTANCE x 0.01`, 170 on this build, so 1.7 | code stores the global's value x 0.01 at the field the composite reads. **Believed** the same object: the two were matched by field offset |
| R, G, B, A, offsets | `locations.csv`: `ShadowR`, `ShadowG`, `ShadowB`, `ShadowA`, `ShadowOffsetX`, `ShadowOffsetY` | code names them; data |

**Believed:** the composite blends as premultiplied alpha, `ONE, ONE_MINUS_SRC_ALPHA`. `u_c`'s form fits that, and it looks right by eye. The pipeline's blend state was not read. A further flag is set when the colour is not a grey, and its meaning was not read.

`PvP_goblin` has 0, 30, 0, 55, 100, 200: 43% darkening with a slight green.

### The other route (**Known**, code; not drawn here)

A quality test picks the route: a settings pair equal to 2 and non-zero. If it fails, or if the row has `ShadowCustomLow`, the holder shows a different clip instead: the row's `ShadowCustom` or `ShadowCustomLow` export, or the literal `lores_blob_shadow`, scaled by a row value x 1/1200. Which setting the test reads, and so which route a given device takes, was not read. This renderer takes the high route, which is the one the columns serve. A 3D form passes the same five values to its own routine, not read here.

## What the renderer does

- `tools/bake/bake_roster.py` writes each drawing row's five columns, and one location's look with the blur global. Two source files joined the lock.
- `Scene.Silhouette` holds the values, and they are part of the scene text, so the determinism hash covers them.
- `ShadowPass` draws them through a half-size target and composites, with the package shader's formula. `Scene` paints them after the location's ground, a tower's ruins and effect parts on `Background1` to `Base`, and before everything else. The renderer runs the shadow pass where the first silhouette falls in that order. Until issue #91 they were painted first of all, so a location's opaque ground covered every one; the stand-in ground, drawn before the scene, never did.

The scene counts 40 game units a clip unit, and on a location's camera that is one art unit a clip unit, the client's scale (`placement-scale`, [`unit-art-scale.md`](unit-art-scale.md)). Offsets and the lean are in the same clip units, so they move with the body.

## Data, this build (**Known**)

| Rows | Count |
|---|---|
| `characters` with `ShadowScaleX` | 504 of 514 |
| `characters` with negative `ShadowScaleY` | 52 |
| `buildings` with `ShadowScaleX` | 104 of 151 |
| Baked roster rows with a silhouette | 173 of 304 |
| Baked rows left out for art of their own | `Bat`, `Bat_EV1` (`ShadowCustomLow`), `Cannon_EV1` (`BlueShadowExportName`) |

Baked rows with no columns draw no shadow: the loader leaves a width of 0.

## Open, each tracked

See [parity](../parity/README.md): `shadow`, `shadow-look`, `shadow-custom`, `shadow-shrink`, `shadow-placement`, `shadow-alpha`. Comparing against a real recording remains the missing reference (W-07, W-08).
