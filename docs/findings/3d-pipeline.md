# W-17: the 3D pipeline

How `.glb`, `.rmat`, `.ktx`, prefabs and ASMs work together, what it takes to draw one hero, what the shaders require, and whether the result can composite into a 2D scene.

**Version.** Client 16.635.7; `assets/fingerprint.json` version 16.635.1; crforge data 16.635.3, crforge `4256de7`. The libg read used the older analysed Ghidra project, so libg-derived claims are labelled and are guides only. Provenance: [`../provenance/3d-pipeline.md`](../provenance/3d-pipeline.md), cited below as `P-nnn`.

## Answer

- **One hero can be drawn from the game's data alone (Known for geometry, skinning, animation and textures).** A throwaway software renderer drew `BowlerHero` from its table row, at idle and at two frames of its attack. The boulder disappears at the `action_frame`, as the ASM's `HideMesh` event says. The result is recognisably the character.
- **Correct material is specified but not yet proven (Believed).** The shaders are readable GLSL ES 3.00, so the lighting does not have to be guessed. The spike only approximated it, and there is no reference image to score against, because W-07 and W-08 are parked.
- **Compositing into 2D is feasible (Believed; only the mechanism is Known).** The hero renders to RGBA and goes over any background. The game's own battle actor camera is orthographic, so a unit's image does not depend on its arena position. The spike composited over a flat colour only, not a real arena. The scale between 3D units and 2D stage pixels, and the real pass order, are **Unknown**.
- **Recommendation to W-19:** render each 3D actor offscreen with the orthographic camera, then draw the RGBA image as one item in the 2D draw order. This matches what the game's data suggests and needs no shared depth buffer in a first version.

## How the formats connect

```
table row (PrefabAsset)
  -> prefab scene (assets.scdb JSON): node tree + components
       model component -> .glb (FLA2 + BIN): mesh, skeleton, embedded materials
            material -> shader name + variables + .ktx textures -> .shader (GLSL variants)
            Geometries.MaterialOverride -> .rmat -> parent .rmat ... -> shader name + .ktx
       ASM component -> AssetASMData JSON: states -> clip .glb + events
       light component -> direction, colours
  -> effect prefabs -> MaterialAsset .rmat, timelines, particles
```

| Item | What it holds for a hero | Tag | Source |
|---|---|---|---|
| Table row | `bowler_hero.toml` `[EXT.BowlerHero]`: `PrefabAsset`, `SpawnEffect`, `DeathEffect`, three `AttackSequenceList` entries | Known | P-001 |
| Prefab | `hero_prefab_bowler_battle`: `model` node (scale 0.68, model and ASM), `sun` light, `hudoffset` pivot at z 2.31. Z is up | Known | P-001 |
| `.glb` model | `glTF` v2 with chunks `FLA2` + `BIN`. Nodes have parent indices. Lod1 has 65 nodes, 3 meshes, 1 skin of 57 joints and 3,965 vertices. The hero's materials are embedded in it, not in `.rmat` | Known | P-002 |
| `.glb` clip | Same skeleton, by node name, no mesh. 215 of 216 clips on the hero ASMs use the run-length "continuous packed" encoding | Known | P-003 |
| `.ktx` | KTX2 with no supercompression, with mips. vkFormat 171 and 172 (ASTC 8x8 UNORM and sRGB) and 165 (see note) | Known | P-004 |
| `.rmat` | FlatBuffer of named variables, texture paths and a parent `.rmat`. All 1,900 resolve to a shader through that chain, which closes the question W-11 left open | Known | P-005 |
| ASM | `AssetASMData`: `AnimClip`, `Sequence`, `Random` and `Selector` states, blend times, `BaseSpeed`, and `Marker`, `HideMesh`, `Audio`, `Effect` events by frame | Known | P-006 |

Note on vkFormat 165: 26 hero textures use it. By the table in `tools/ktx2_astc_to_png.py` it is a UNORM ASTC format of a smaller block size, but the spike only decoded 171 and 172, so it is untested.

**Which material wins (Believed).** A hero's body uses the `.glb`'s embedded `uber_pbr` material unless the prefab's `Geometries` gives a `MaterialOverride`; 12 of 41 hero battle prefabs contain one. Effects can swap a material for a time through a `MaterialAsset` component and animate its fields, as in `vfx_glow_mat_bowler_ability_active` and `tml_hero_bowler_mat_pulse` (`MaterialEffect.mat.fr_weight`). So correct material needs a run-time override stack as well as the static data (P-005). The static override is now resolved by the 3D bake. Client 16.402.20 lays an `uber_pbr` override over the embedded material, each texture or value it leaves unset taken from the embedded one, so the bake draws the override's diffuse where it sets one and the embedded diffuse where it does not ([`3d-more-actors.md`](3d-more-actors.md#material-overrides), issues #64 and #87).

## What drawing one hero requires

1. Resolve the row to the prefab, then the model and ASM. Battle prefabs use `lod1` models.
2. Parse `FLA2`, then read the two vertex streams from `BIN`. Weights are packed in one `uint32` (11, 11 and 10 bits).
3. Decode the textures. ASTC is not assumed on desktop GL (Believed), so plan to transcode at build time.
4. Evaluate the clip at a frame, multiply down the node tree, and apply inverse bind matrices.
5. Apply ASM events: `HideMesh` hides a named geometry between two frames. `Marker action_frame` marks the release.
6. Shade with the matching shader variant, the scene uniforms and the object uniforms.
7. Apply the prefab's node scale and the sim's position and heading.

Spike result: world height 1.54 units at idle, feet at z near 0. The image is outside this repo because it shows game art: `/home/user/firstmate/data/crv-r17/out/bowler.png`.

**What the spike did not do (Known):** normal mapping, reflection, shadows, blend transitions, attachments, effects, and the true ambient term. It used nearest-neighbour texture sampling. It also normalised rotations, because some unflagged nodes come out of the reader scaled by 32,767. That fixed the pose visibly, but the rule is not independently verified.

## What the shaders require

139 `.shader` files are FlatBuffers holding SPIRV-Cross GLSL ES 3.00 source per keyword combination (Known, P-007).

| Requirement | Detail | Tag |
|---|---|---|
| Hero coverage | All 64 embedded materials in the hero prefab closure use `uber_pbr`. That closure's 65 `.rmat` files reach `vfx_mask` (49), `uber_pbr` (13), `vfx_mask2` (3). The closure starts at hero rows only, so it is a floor for all 3D forms | Known |
| Variants | `uber_pbr.frag`: 256, from `CLIP_PLANE`, `FRESNEL`, `LOD1`, `NEW_UBER`, `RIMLIGHT`, `SHADOWMAP`, `SHADOWMAP_SHADOW_SAMPLERS`, `TINT`. `uber_pbr.vert`: 4, from `GPU_SKINNED`, `SHADOWMAP`. How a material's `constants` and booleans select a variant is **Unknown**: `enablNewUber` probably sets `NEW_UBER`, but `AMBIENT` and `NORMAL` are not keywords | Known / Unknown |
| Inputs | Scene block (`u_invView`, `u_projectionView`, `u_shadowProjectionView`, light direction and time, camera position, light colour, ambient, skybox). Object block (`u_color`, `u_clipPlane`, `color_mul`, `color_add`). Material block | Known |
| Skinning | `boneTexture`, three texels per bone, read with `texelFetch`, so a float texture and integer vertex attributes are needed | Known |
| Texture channels | From one variant: `teamColorTex` r scales specular, g selects emissive, b selects the team tint by `u_color`. `mraTex` r metalness, g roughness, b occlusion | Known for that variant |
| Team colour | `VANILLA_3D_ACTOR_COLORS` (`0x0B318D`, `0xA90707`) is **Believed** to feed `u_color`. On Bowler only 1.8% of `teamColorTex` texels have b above 0.5 | Believed |
| Output | Gamma is a polynomial of square roots at the end of the shader, so the framebuffer must not apply sRGB again | Known |
| Context | GLSL ES 3.00 with std140 blocks. crforge uses libGDX 1.14.2 on LWJGL3 and its launcher sets no GL emulation, so W-19 needs a GL3-class context, and a translation of the `#version` line if a desktop profile is used. Not run | Believed |

## Compositing into a 2D scene

**Evidence for a 3D actor in a 2D battle:**

- `VANILLA_3D_ENABLE` is true, and `VANILLA_3D_ACTOR_ENV` names `prefab_arn_default`: an **orthographic** camera (`OrthoWidth` 27.8, `OrthoHeight` 49.39, about 9:16, 36.8 degrees off vertical, on a `camera_root`) and a main light (Known, P-008).
- **`cam_in_battle` is not the hero's camera.** The ticket suggested it might be. 0 of 41 hero battle prefabs contain a camera. All 82 `cam_in_battle` nodes sit in other `sc3d/characters` prefabs, such as `chr_prefab_archer`, Believed to be Merge Tactics (Known, P-008).
- `VANILLA_3D_PPM` is 100 and `VANILLA_3D_PPM_OF_SHADOW` is 50, `IMPOSTOR_ATLAS_SIZE_*` is 1024 and 2048, and the `impostor_proxy` shaders sample a screen-projected texture. Together these suggest actors may be drawn into an atlas and then used as images (Believed, P-009).
- `depth_fixup.vert` draws billboards using `u_battleCamRight` and `u_battleCamUp`, with no colour output. **Believed** to give sprites depth, so 3D can be occluded correctly (P-009).
- `shadow_2d_composite`, `planar_shadow` and `blob_shadow` exist. **Believed:** shadows have a separate half-resolution route, and `VANILLA_3D_SKEW_SHADOW_ENABLE` is false on this build (P-009).

**Why offscreen works:** under an orthographic camera, a unit's image depends only on clip, frame, heading and state, never on arena position (Known, by geometry). That also serves principle 2, because each image is a function of trace-derived inputs.

**Open, each a tracked gap:**

| Unknown | How to close it |
|---|---|
| Stage pixels per 3D unit | Believed 1 unit is about 1 tile: `CollisionRadius` 750 against a body half-width near 0.54. Calibrate against a 2D unit's drawn size. Table `Scale` (118 on Bowler) has no known effect on 3D |
| Exact pass order and whether heroes really use the atlas | A libg read found only shader-name tables and no pass names. A deeper read, or a real-client capture, is needed |
| Heading to yaw | The spike rotated the model 180 degrees by eye to show its front. It depends on the camera's rotation order, which is itself inferred |
| Which light | The prefab `sun` and the env's `MainLight` differ, and the spike used `sun` |
| Ambient scale, `sc3d_render_output_flipped`, bloom (`render_pipeline_settings` turns it on only at `DeviceCap` 2) | Decide a device tier under W-14, then check on real output |
| Pixel fidelity | No reference exists while W-07 and W-08 are parked, so score only by data and shader conformance |

## For other tickets

- **W-12 (licence decision needed):** the spike ran `gltf-combiner` @ca6f0bb, **GPL-3.0**, from scratch space only. Nothing from it is in this repo. A distributed renderer must not vendor it without a ruling, and W-12 should also rule on writing our own reader after reading its code. `astcenc` was fetched from ARM's release (5.3.0); its licence was not checked here. `flatbuffers` is also a dependency of the spike.
- **W-13:** clips are 30 fps against 20 ticks/s, so 1.5 frames per tick (214 of 216 clips; 1 at 24 fps, 1 with no animation block). The one at 24 fps is the hero Barbarian Barrel's roll, `hero_barbarianbarrel_withbarrelon_roll`, which the 3D bake now bakes at its own rate ([`3d-more-actors.md`](3d-more-actors.md), `actor3d-139`). Blends last about 0.2 s, or 4 ticks, so a pose needs the previous state. 9 `Random` states on hero ASMs draw from the presentation seed; the plugin gives each entity its own trace-seeded stream ([`3d-more-actors.md`](3d-more-actors.md#random-selector-and-sequence-states)). Bowler's attack clip reaches `action_frame` at 19/30 s, while its row has `HitSpeed` 2500 and `LoadTime` 2000. How a clip is timed against those is **Unknown**.
- **W-02 and W-04:** a hero needs clip state, including the `AttackSequence` choice, and heading, and the ability's material effects.
- **W-16:** hero VFX use `vfx_mask` `.rmat` particles and prefab timelines.
- **W-20:** the pose can be hashed as data even if pixels vary by GPU.
