# Provenance: 3D pipeline

Decisions and facts from [`../findings/3d-pipeline.md`](../findings/3d-pipeline.md).

**Sources for every entry.** Asset paths are inside `split_3.apk` of `Clash Royale_160635007.xapk`, under `assets/`. `scdb:` means a row of `assets/assets.scdb`.

**Version for every entry.** Client 16.635.7; `assets/fingerprint.json` version 16.635.1; crforge data 16.635.3. libg items come from the older analysed Ghidra project and are guides, not facts about this build.

**Method for every entry.** `python3 -I` with `zipfile`, `lzma` and `sqlite3` for tables and scenes. `.glb` `FLA2` was parsed and clips read with danila-schelkov/gltf-combiner @ca6f0bb (GPL-3.0, scratch only, not vendored). `.ktx` level 0 was decoded with astcenc 5.3.0 after the KTX2 parsing in `clash-royale-rl/tools/ktx2_astc_to_png.py`. Scripts were scratch work under `/home/user/firstmate/data/crv-r17/tools/` and were not committed.

**To re-run on a new version:** walk from the row in P-001, re-run the censuses, and diff against these entries.

### P-001: A hero resolves from its row to a prefab
- decision: a 3D unit's art starts at `PrefabAsset`; the battle prefab supplies model, ASM, light and HUD pivot.
- source:
    - table: `csv_logic/characters/hero_form/bowler_hero.toml`:`EXT.BowlerHero`
    - table: scdb:`sc3d/characters/hero/hero_bowler/hero_prefab_bowler_battle`
- confidence: Known.
- notes: `Base = "CHARACTER.Bowler"` supplies the rest of the row. 45 prefab roots across `hero_form` tomls; closure is 226 `.glb`, 87 scenes, 65 `.rmat`, 64 `.ktx`, 40 ASMs, 35 timelines, 11 emitters.

### P-002: Model layout
- decision: read `FLA2` for structure and `BIN` for data; two vertex streams per `meshDataInfos`.
- source: asset: `sc3d/characters/hero/hero_bowler/model/hero_bowler_lod1_rig.glb`
- confidence: Known.
- notes: stream 0, stride 20: `a_pos`, `a_boneindex`, `a_boneweights`. Stream 1, stride 12: `a_normal`, `a_tangent`, `a_uv0`. 39 of the 45 hero prefab model references name `lod1`; all 36 distinct models are `FLA2` + `BIN`, v2.

### P-003: Clip layout
- decision: clips bind by node name and are read by frame; `uintAccessor` selects the continuous packed encoding.
- source: asset: `sc3d/characters/hero/hero_bowler/animation/hero_bowler_normalattack.glb`, `hero_bowler_basicidle.glb`
- confidence: Known for layout and rates; Believed for the rotation normalisation the spike applied.
- notes: normal attack is 41 keyframes at 30 fps. Hero ASM census: 215 continuous, 1 raw; 214 at 30 fps, 1 at 24, 1 with no animation block.

### P-004: Textures
- decision: textures are KTX2 ASTC, decoded per format; sRGB only where the vkFormat says so.
- source: asset: `sc3d/characters/hero/hero_bowler/material/hero_bowler_main_diff.ktx` (172, 512x512, 10 levels), `hero_bowler_main_mra.ktx` and `hero_bowler_main_spec.ktx` (171, 256x256, 9 levels)
- confidence: Known.
- notes: 96 textures on hero models: 46 vk171, 26 vk165, 24 vk172. vk165 was not decoded.

### P-005: Materials and overrides
- decision: embedded `.glb` material by default, then `MaterialOverride`, then run-time `MaterialAsset` effects; `.rmat` shader found through its parent chain.
- source:
    - asset: `sc3d/characters/hero/hero_bowler/effect/materials/mat_bowler_hero_ability_projectile_glow.rmat` (parent `sc3d/shared/materials/vfx_mask_base.rmat`)
    - table: scdb:`sc3d/characters/hero/hero_bowler/effect/vfx_glow_mat_bowler_ability_active`
    - table: scdb:`sc3d/characters/hero/hero_bowler/effect/timeline/tml_hero_bowler_mat_pulse`
- confidence: Known for the data; Believed for the precedence.
- notes: all 1,900 `.rmat`: `vfx_mask` 1,676, `uber_pbr` 186, `vfx_fresnel_simple` 15, `crystal` 5, `toon` 5, `vfx_mask2` 4, `outline` 3, `depth_only` 2, `emissive_only` 2, `shadow_as_alpha` 2. Found by matching strings against shader names, not by a schema. 0 of 1,437 `.glb` contain `.rmat`.

### P-006: ASM drives clip and events
- decision: ASM state and event frames drive clip choice, `HideMesh`, markers and sounds.
- source:
    - table: scdb:`sc3d/characters/hero/hero_bowler/animation/asm_hero_bowler_battle`
    - table: scdb:`sc3d/vanilla/animation_states_remapping`
- confidence: Known.
- notes: `Attack`: `action_frame` 19, `HideMesh` `Weapon_LOD1` frames 19 to 35. All 215 ASMs: `Effect` 397, `Audio` 334, `Marker` 218, `HideMesh` 40, `PlayMovieClip` 4 events. See also `data-triggers-010` and `-011`.

### P-007: Shader container and requirements
- decision: use the shipped GLSL as the specification of shading.
- source: asset: `sc3d/shaders/uber_pbr.frag.shader`, `uber_pbr.vert.shader`, `planar_shadow.vert.shader`
- confidence: Known for contents; Unknown for selecting a variant from a material.
- notes: FlatBuffer after a 4-byte prefix; keyword names and one source per combination (256, 4, 8). Texture channel use was read from the first `uber_pbr.frag` variant only. 128 of 256 variants sample `normalTex` and `reflectioinTex`.

### P-008: Battle actor camera and light
- decision: use the orthographic camera and light in the vanilla actor environment, not `cam_in_battle`.
- source:
    - table: `csv_client/client_globals.csv`:`VANILLA_3D_ENABLE`, `VANILLA_3D_ACTOR_ENV`, `VANILLA_3D_ACTOR_COLORS`, `VANILLA_3D_ACTOR_ANIMATION_REMAPPING`
    - table: scdb:`sc3d/vanilla/maps/arn_default/prefab_arn_default`
    - table: scdb:`sc3d/characters/archer/chr_prefab_archer` (`cam_in_battle`, `Fov` 1, rotation -56)
- confidence: Known for the values; Believed that this environment is what battles use for heroes.
- notes: census of all `ScrollRuntimeScene` component 5011: 82 `cam_in_battle`; none in the 41 hero battle prefabs.

### P-009: Compositing evidence
- decision: recommend offscreen RGBA actors drawn in 2D order, for W-19 to rule on.
- source:
    - table: `csv_client/client_globals.csv`:`VANILLA_3D_PPM`, `VANILLA_3D_PPM_OF_SHADOW`, `VANILLA_3D_SKEW_SHADOW_ENABLE`, `IMPOSTOR_ATLAS_SIZE_LOW`, `IMPOSTOR_ATLAS_SIZE_HIGH`, `UNIFIED_RENDERING_ENABLED`
    - asset: `sc3d/shaders/depth_fixup.vert.shader`, `impostor_proxy.vert.shader`, `impostor_proxy.frag.shader`, `shadow_2d_composite.frag.shader`, `planar_shadow.frag.shader`, `blob_shadow.frag.shader`
    - table: scdb:`sc3d/shared/settings/render_pipeline_settings`
    - libg: strings `depth_fixup`, `shadow_2d_composite`, `impostor_proxy`, `UseImpostorProxy`, `PrefabComponentImpostorRenderer`. Question: how do 3D passes order against the 2D stage? It showed only that these are registered as shaders and components; no pass order was recovered.
- confidence: Believed.
- notes: 24 component 5018 rows exist; only 3 set `UseImpostorProxy`. Whether heroes use the atlas is unproven.

### P-010: Renderer context facts
- decision: W-19 must plan for a GL3-class context.
- source:
    - crforge: `gradle/libs.versions.toml:21` (gdx 1.14.2)
    - crforge: `desktop/src/main/java/org/crforge/desktop/DesktopLauncher.java:140`
- confidence: Known for the version; Believed for the need. Not run; no Gradle build.
