# Provenance: the 3D actors after the first

Findings: [`../findings/3d-more-actors.md`](../findings/3d-more-actors.md). Builds on [`3d-first-actor.md`](3d-first-actor.md) (`actor3d-nnn`) and [`3d-pipeline.md`](3d-pipeline.md) (W-17, `P-nnn`).

**Sources for every entry.** Asset paths are inside `split_3.apk` of `Clash Royale_160635007.xapk`, under `assets/`. `scdb:` means a row of `assets/assets.scdb`. Every source the bake reads is hashed in `tools/bake/3d.lock.json`, and its outputs in `3d-manifest.json`.

**Version for every entry.** Data 16.635.3, client 16.635.7, crforge fork `d12a73e1`. No `libg` code was read for `actor3d-101` to `actor3d-112`; `actor3d-108` and `actor3d-111` searched a text file of 16.402.20's strings, which misses the strings they looked for (corrected there). `actor3d-113` to `actor3d-116`, `actor3d-118` and `actor3d-119` were read in client code, as their section says; `actor3d-118` to `actor3d-120` use crforge fork `02f70e6e`, whose presentation API tells the attack sequence index. Rules carried from W-05 were read on client 16.402.20 and are marked so.

**Method for every entry.** `tools/bake/bake_3d.py`, run with `python3 -I` on Python 3.13 and the pinned modules of `tools/bake/requirements.txt` and `requirements-3d.txt`, into scratch space outside the repository; run twice, the second time against the written lock, and the two manifests were equal. A census script outside the repository ran the bake's own `prefab_parts`, `asm_states` and `bake_actor` over every row with a `PrefabAsset`. The bake's rules are held by `tools/bake/test_bake_3d.py`; the plugin's by `plugin/src/test/java/crforgerender/Actor3dTest.java`.

### actor3d-101: the census of the 3D forms against the bake's gates
- decision: bake the forms whose rows pass every gate with no new rule but several meshes and the rest-pose face (`actor3d-102`, `actor3d-103`), and whose ASM states the battle's state chooses without an unread choice; leave every other form a tracked gap naming its gate.
- source:
    - table: every `csv_logic` row with a `PrefabAsset`, merged through its `Base` chain (`bake_roster.Rows`)
    - table: scdb: each row's prefab, its model component (`Geometries`) and its ASM
    - finding: `coverage-inventory.md` (W-11: the 24 forms that need 3D)
- method: the census, then `bake_actor` on each candidate. Results are the tables of the findings, "Every 3D form".
- confidence: Known for what each gate says of each row.

### actor3d-102: several meshes on one skin and one vertex set
- decision: read every mesh node of a converted model; refuse unless there is one skin, each mesh is on one node on that skin, and every primitive names the same `POSITION`, `NORMAL`, `TEXCOORD_0`, `JOINTS_0` and `WEIGHTS_0` accessors. Each primitive's indices are one part, drawn with its own material's diffuse texture.
- source:
    - asset: `sc3d/characters/hero/hero_icewizard/model/hero_icewizard_lod1_rig.glb` (meshes `icewizard_lod1`, `eye_lod1`; one skin of 78 joints; both on accessor 3 for `POSITION`; materials `main`, `eyes`)
    - asset: `hero_valkyrie_lod1_rig.glb` (3 meshes, 2 materials), `hero_tombstone_skeleton_lod1_rig.glb` (2 meshes, 1 material), `hero_berserker_lod1_rig.glb` (4 meshes, 2 materials), `hero_icewizard_icechunks_lod1_rig.glb` (6 meshes, 1 material), each through the converter
- confidence: Known for the data (the converter's standard glTF). Believed that nothing but a `HideMesh` event (`actor3d-108`) hides a mesh: no reachable state of a baked actor has one, and no prefab of one names its geometries.

### actor3d-103: the face from the rest pose's left and right joints
- decision: the character's right is the mean, over every `L_x` joint with an `R_x`, of R_x minus L_x in the rest pose, on the ground; its front is up times its right. Refuse a rig with no pair, or with a pair more than 1 degree off the pairs' mean. Supersedes `actor3d-006`.
- source:
    - asset: the skeletons of eight models first measured: MinionGiant (30 pairs), ElectroGiant_EV1 (29), IceWizardHero (32), TombstoneHeroSkeleton (13), ValkyrieHero (29), Giant_EV1 (27), BerserkerHero (26), DarkPrinceHero_Mount (21). On every one, every pair lies on one line (to 0.1 degree), and the front is the model's -y.
    - asset: through the bake's own check (1 degree), six more: IceWizardHeroFloatingCube (3), BowlerHero (25), MegaMinionHero (31), BerserkerHero_BearForm (26), SkeletonTrooper (25), TombstoneHero_Monster_Active (33); all -y.
    - finding: `3d-first-actor.md`, "Facing": on MinionGiant the head-to-lip rule also gives -y.
- confidence: Believed: that the rig's `L_` and `R_` name the character's own left and right (an animation-rig convention, not read from the game). The two rules agree on the one model that has both.

### actor3d-104: a material override is refused
- decision: refuse a prefab whose model component has `Geometries`: its entries carry a `MaterialOverride` `.rmat` this bake does not resolve, so drawing the model's embedded material would draw another material.
- source: scdb:`sc3d/characters/hero/hero_musketeer/hero_prefab_musketeer_battle` (`Geometries`: `main_LOD1` and `weapon_LOD1`, both `MaterialOverride` `mat_hero_musketeer_lod1`); the prefabs of `WizardHero`, `MiniPekkaHero`, `GiantHero` and `BarbLogBarbarianHeroNaked` likewise; `chr_prefab_miniongiant_battle` and every baked actor's prefab have none
- confidence: Known.
- notes: the first actor's bake had no such gate. MinionGiant has no `Geometries`, so it was not drawn wrongly; the gate closes the hole for any later row. **Superseded by `actor3d-111`** (issue #64): the override is now resolved and refused only for what it resolves to.

### actor3d-105: the one blend mode drawn
- decision: draw a material only when its `SC_shader.blendMode` is 4, as opaque; refuse any other.
- source: the converter's material for every baked actor: `main` and `eyes`, all `blendMode` 4, shader `uber_pbr`
- confidence: Known for the values. What blend mode 4 means is not read; it is drawn as the first actor's material was.

### actor3d-106: a marker with no frame
- decision: a `Marker` event without `Frame` is not baked; it is listed among the state's unbaked events.
- source: scdb: `MegaMinionHero`'s ASM, state `Warp`: `Marker` `action_frame1` with no `Frame`
- confidence: Known for the data; what it marks is not read.

### actor3d-107: the forms' trace
- decision: `traces/3d-forms.json`, a fixed script: side 0's deck has `ElectroGiant` in the evolution slot and `IceWizard` in a hero slot; side 1's has `Valkyrie` and `Tombstone` in its hero slots. Each side's plays are given in order as soon as the tick, the hand and the elixir allow; the deal is the first word under which every play is given. Side 0 plays the ElectroGiant (counting the evolution slot to its `DarkElixirCost`, 1), four cards with the IceWizard among them, and the ElectroGiant again, evolved.
- source:
    - table: `spells_evolved` `ElectroGiant_EV1` (`DarkElixirCost` 1, `SummonCharacter` `ElectroGiant_EV1`); `spells_hero_form` `Valkyrie_hero` (`ValkyrieHero`), `IceWizard_hero`, `Tombstone_hero`
    - crforge: `MatchSide.item` and `count` (an evolution slot's play is evolved once its count reaches the evolved row's `DarkElixirCost`); `ScenarioWriter` writes the slot flags
    - code: `harness/src/main/java/crforgerender/harness/WriteActorTrace.java`
- method: `:harness:writeActorTrace`, which also wrote `traces/minion-giant.json` again, byte for byte the same. Then a replay on the battle core alone with a throwaway probe outside the repository: `ElectroGiant_EV1` deploys on tick 864, walks the right lane, attacks the princess tower from 1350 and is killed on 1906; `IceWizardHero` and its `IceWizardHeroFloatingCube` deploy on 359, walk and attack, and die on 833; `ValkyrieHero` deploys on 321, walks, attacks and dies on 912; the Tombstone hero's building stands from 342 and its `TombstoneHeroSkeleton`s come in pairs from 361.
- confidence: Known.

### actor3d-108: an ASM's `HideMesh` events hide a part between two frames
- decision: a `HideMesh` event in a reachable state with `HideMesh` true, an integer `Frame` and `EndFrame` (`HasEndFrame` true) and at least one geometry is baked as one hide for each name in `GeometryNames`: that part, from `Frame` up to, not including, `EndFrame`, on the state's clip's frames. The name must be exactly one part's (the part named by its mesh node, `actor3d-102`), and `EndFrame` must not pass the clip's frame count. Any other `HideMesh` event in a reachable state refuses the actor. The plugin skips a hidden part's triangles on those frames.
- source:
    - table: scdb:`sc3d/characters/hero/hero_bowler/animation/asm_hero_bowler_battle` (`Attack`: `Weapon_LOD1` 19 to 35, `action_frame` 19; `Attack2`: 13 to 24, `action_frame` 13; `Attack3`: 14 to 28, `action_frame` 14)
    - table: scdb:`sc3d/characters/hero/hero_balloon/animation/asm_hero_balloon_skydiver_battle` (`Deploy`: `skydiver_wings_lod1`, no `Frame`, no `EndFrame`); `asm_hero_magicarcher_battle` (`Attack`, `Attack2`: `WeaponArrow1_LOD1` from 17, no `EndFrame`); `asm_hero_darkprince_battle` and `_mounted_battle` (`_NoShield` states: `Weapon2_LOD1`, no frames but `Charge_NoShield`'s 9); `asm_evo_elite_barbarians_battle` (`Attack2`: `weapon2_lod1` 14 to 31)
    - asset: through the converter, the part names of `hero_prefab_bowler_battle`'s model (`Weapon_LOD1`, `Eye_LOD1`, `Bowler_LOD1`), `evo_prefab_elite_barbarians_battle`'s (`weapon2_lod1`, `weapon1_lod1`, `elitebarbarians_lod1`) and `hero_prefab_balloon_skydiver_battle`'s (`weapon_lod1`, `weapon1_lod1`, `skydiver_wings_lod1`, `skydiver_lod1`); the clip lengths of BowlerHero's `Attack` (41 frames), `Attack2` (32), `Attack3` (38) and `AngryBarbarian_EV1`'s `Attack2` (40)
    - code: corrected by the #62 work. A search of `libg.strings.txt` (16.402.20) found no `HideMesh`, `AnimClip`, `AsmAsset` or `GeometryNames` string, but that file misses them: in the Ghidra project of the same `libg` all four are defined and read by code (`HideMesh`, `GeometryNames`, `EndFrame` and `HasEndFrame` in `FUN_008a3534`). That code is not read yet (#87), so the rule stays as decided here
- method: a census script outside the repository read every ASM in `assets.scdb` for `HideMesh` events (40; 22 on `_battle` ASMs, 5 of them with both frames), then ran the bake's own `prefab_parts`, `asm_states`, `read_model`, `read_clip` and `check_hides` over `BowlerHero`, `SkeletonTrooper`, `EliteArcherHero`, `DarkPrinceHero`, `DarkPrinceHero_Walking`, `AngryBarbarian_EV1` and the six baked rows. BowlerHero passes with its three hides; SkeletonTrooper is refused for its frameless hide; the others are refused by their earlier gates; the six baked rows pass with no hide. No bake was run.
- confidence: Known for the data and the names. Approximated for the frames: whether `EndFrame` is the first frame shown again or the last hidden is not read, nor whether a frame counts at the clip's 30 a second when a state's `BaseSpeed` is not 1 (as for the markers). Unknown what an event with no `Frame` or no `EndFrame` does, so it is refused rather than guessed.

### actor3d-109: what a `.rmat` holds
- decision: read a `.rmat` as a FlatBuffer whose root table holds, by field index: 0 a number (1 in every file), 1 the parent `.rmat`'s package path, 2 the variables, 5 the shader name, 6 a number believed to be the blend mode. Each variable is a table of 0 its name, 1 a type byte and 2 a value table; for type 6, a texture, the value table's field 0 is the texture's package path, empty where a base material only declares the slot. Fields 7 and 8 are not read.
- source:
    - asset: `sc3d/shared/materials/base_pbr.rmat` (fields 0, 2, 5: shader `uber_pbr`, 19 variables; its five texture slots, `diffuseTex` among them, all empty)
    - asset: `sc3d/characters/hero/mat_heroes_glowy_eyes.rmat` (fields 0, 1, 2: parent `sc3d/shared/materials/base_pbr.rmat`; `diffuseTex` `sc3d/shared/eyes/basic/texture/chr_hero_glowy_eye_diff.ktx`, `teamColorTex` `chr_hero_glowy_eye_spec.ktx`)
    - asset: all 1,900 `.rmat` files: root fields (0, 1, 2, 6, 8) on 697, (0, 1, 2, 6, 7, 8) on 544, (0, 1, 2, 6) on 276, (0, 1, 2, 6, 7) on 187, (0, 1, 2) on 180, (0, 2, 5) on 9, and four rarer sets on 7. Chains are 1 (10 files), 2 (1,872) or 3 (18) files long. Field 6 is 6 on 933, 5 on 771, 3 on 1: 5 or 6 on 1,691 of the 1,695 materials whose chain reaches a `vfx_` shader, and on 9 of the 186 that reach `uber_pbr` (glass, a bubble, the Berserker's bear masks, the elixir pump and its glass, a test material, and 3 on `mat_archerqueen_invisible`); the other 177 `uber_pbr` materials leave it unset.
- method: a generic FlatBuffer walk outside the repository; the field meanings are read from the values (paths, names, the shader names W-17 matched), not from a schema. The bake's reader is `read_rmat`.
- confidence: Known for parent, variables, shader and texture paths (each is a readable path or name that W-17's shader resolution and the package's files agree with). Believed that field 6 is the blend mode, and that unset means the opaque mode the embedded materials state as `blendMode` 4: it is unset on every opaque-looking `uber_pbr` material and set on transparent-looking ones, but its numbers are not those of `SC_shader.blendMode`, and no code was read.

### actor3d-110: which geometry an override names
- decision: a `Geometries` entry's `GeomIndex` (absent for 0) is the index of a mesh in the model, and its `Name` is that mesh's node's name. The bake refuses an entry whose `Name` is not the node of mesh `GeomIndex`, two entries for one geometry, and an override on a mesh of several primitives.
- source: scdb: the battle prefabs of the ten rows below, 18 entries; each model through the converter. Every entry's `Name` is the node of mesh `GeomIndex`, for example `MiniPekkaHero`: `sword_LOD1` (absent, 0), `spatula_LOD1` 1, `pancake_LOD1` 2, `main_LOD1` 3, the model's mesh nodes in that order; `WizardHero`: `wings_LOD1` (0), `innerWing_LOD1` 1, `Eye_LOD1` 3. Every overridden mesh has one primitive.
- confidence: Known that the two agree on every entry; Believed which one the client uses, so the bake requires both.

### actor3d-111: resolving a material override (supersedes `actor3d-104`)
- decision: follow the override's `.rmat` through its parents. The shader is the one the chain names; each texture slot takes its path from the nearest `.rmat` that declares it. Draw the override only when the shader is `uber_pbr`, no `.rmat` of the chain sets field 6, and the chain gives a `diffuseTex` path; draw it with that diffuse texture, as an embedded material is drawn. Refuse every other override, naming what it resolved to.
- source: `actor3d-109`, `actor3d-110`; finding `3d-pipeline.md`, "Which material wins" and P-005 (W-17: every `.rmat` reaches a shader through its parents).
- confidence: Known for what each chain declares. Believed that the nearest declaration wins (a base declares each slot empty, and children set the paths). **Not read:** whether an override replaces the model's embedded material or is laid over it. An override that sets its own diffuse texture is drawn with that texture either way, because the stand-in shading draws only the diffuse; one that does not would be untextured if it replaces and keep the embedded diffuse if it is laid over, so it is refused.
- notes: corrected by the #62 work. The 16.402.20 strings file (`libg.strings.txt`) holds no `MaterialOverride`, `GeomIndex` or `Geometries`, but the Ghidra project of the same `libg` defines `MaterialOverride` (read in `FUN_009081f4`) and `Geometries` (`FUN_008e8808`, `FUN_008ec0c0`). That code is not read yet (#87), so the question stays open.

### actor3d-112: the rows refused for overrides, through the resolution
- decision: none of the ten rows #64 names is drawn yet. `BarbLogBarbarianHeroNaked` bakes (`EliteArcherHero`'s override resolves, but its hides are refused); the rest are refused, each for the gate named here.
- source (each override's chain; all chains end at `sc3d/shared/materials/base_pbr.rmat` unless named):
    - `EliteArcherHero`: `Eye_LOD1` (3) `mat_heroes_glowy_eyes`: `diffuseTex` `chr_hero_glowy_eye_diff.ktx`. Its `Attack` and `Attack2` hide the arrow from frame 17 with no end frame (`actor3d-108`), so it is refused (#65).
    - `BarbLogBarbarianHeroNaked` and `BarbLogBarbarianHero`: `Eye_LOD1` (2) `mat_heroes_glowy_eyes_pupils`: `diffuseTex` `chr_hero_glowy_eye_pupil_diff.ktx`. The naked one bakes (`Idle`, `Walk`, `Attack`; `Attack`'s `Effect` not baked); `BarbLogBarbarianHero`'s `Idle` is a `Selector` (#62), so the form is not drawn.
    - `GiantHero` (`Main_LOD1`, 0) `mat_hero_giant_lod1`, `MusketeerHero` (`weapon_LOD1` 0 and `main_LOD1` 1) `mat_hero_musketeer_lod1`, `MiniPekkaHero` (all four meshes) `mat_hero_minipekka_lod1`, `IceGolemiteHero` (`Icegolem__LOD1`, 0) `sc3d/shared/materials/mat_override_normal_map`: each sets only `normalTex`, `sc3d/shared/eyes/basic/texture/chr_basic_eye_n.ktx`, and no diffuse. Refused.
    - `BalloonHero`: `pilot_lod1` (1) `mat_rimlight_heroes_collection_fixed_rotation` sets rim light values and no texture, so it would be refused too; first, its model node is turned (0, 0, 179.9999) (#66). Its model component also has `Color` 10572, which is not read.
    - `WizardHero` and `WizardHero_air`: `wings_LOD1` (0) `mat_wizard_hero_wings_inner` and `innerWing_LOD1` (1) `mat_wizard_hero_wings` reach `sc3d/shared/materials/vfx_mask2_base.rmat`, shader `vfx_mask2`, and set field 6 (6 and 5); `Eye_LOD1` (3) `mat_heroes_glowy_eyes` would pass. Refused for the wings; `WizardHero_air`'s model node is also turned (7.9999986, 0, 0) (#66).
- method: the census script over these rows with the bake's own `bake_actor`. Then the whole bake, into scratch space, before and after the change: the outputs and the lock are byte for byte the same, because no baked actor has an override. This was measured on the base before `actor3d-108` (#73); it was not re-run after the rebase onto it.
- confidence: Known for what each gate says of each row.
- notes: the body overrides' only texture, `chr_basic_eye_n.ktx` (vkFormat 165, a decode that is untested), decodes to one value, 127, in every channel and pixel. That fits a neutral map laid over the body's own material, but it is not evidence of the rule.
## Random, Selector and Sequence states (#62)

**Version for these entries.** Data 16.635.3 as above. Client code 16.402.20, read in the pre-analysed Ghidra project of `libg.decrypted.so` (headless, read-only); addresses are Ghidra's, the ELF address plus `0x100000`. The code is older than the assets, so every rule read from it is approximated.

### actor3d-113: what a Random state draws
- decision: a `Random` state is baked with its `SubStates` list as written, in order and with repeats, each entry an `AnimClip` state baked in its own right. On entering it, the plugin shows entry `(int)(bits * (n - 1) * 3.051851e-05f + 0.5f)` of the n entries, `bits` 15 bits of the entity's trace-seeded stream. A `Random` over anything but `AnimClip` states, or with `Loop` (whose draw on each pass the plugin does not make), is refused; no reached `Random` has `Loop`.
- source:
    - code: `AssetASMStateRandom::getDatabindObjectDef` (string at `00408ad6`, read in `FUN_008a7d04`); its fields are the hierarchical state's only: `SubStates` (`FUN_008a8714`). No weight field: no reference to the string `Weights` was found
    - code: the runtime hierarchical state `FUN_0088c390` keeps the sub-states in list order, repeats included, each by the FNV-1a hash of its name
    - code: the Random runtime state, vtable `0x01983e38`: on entry (`FUN_0088c86c`) it enters entry `FUN_01533f58(0, n - 1)`; on update (`FUN_0088c978`), when that entry finishes, a state with `Loop` draws again from `FUN_01533f58(0, n - 2)`, moving a draw equal to the last index up by one, and one without `Loop` is finished
    - code: `FUN_01533f58(lo, hi)`: the client's one global generator at `0x01ba4498`, `x = x * 0x15a4e35 + 1`, then `min(lo, hi) + (int)((float)(x >> 16 & 0x7fff) * |hi - lo| * 3.051851e-05 + 0.5)`
    - scdb: `Ronin`'s `Attack` (`Attack_01`, `Attack_02`) and `Custom1` (`Deflect_03`, `Deflect_02`, `Deflect_03`); `GoblinHero`'s `Attack` (`Attack01`, `Attack02`); none has `Loop`
- confidence: Known (code) for the rule, approximated for 16.635. The draws are not the client's: its generator is shared with everything else that draws from it, and its seed is not read (W-13, `visual-random`), so only the odds match. With two entries each is drawn half the time; with three, rounding gives the ends a quarter each and the middle a half, so `Custom1`'s `Deflect_03` and `Deflect_02` come a half each.

### actor3d-114: when a state is entered again
- decision: a state that does not loop is entered again, and a `Random` state draws again, where the frame the battle gives it goes back. In an attack, that is once a hit, where the clip's follow-through gives way to the next wind-up; each hit shows its own draw through its follow-through.
- source:
    - code: the ASM player's set-state `FUN_0089008c(player, state, force, ...)`: the same state again does nothing unless `force` is set, in which case the state is left and entered again
    - code: `FUN_008cab4c`, the actor's play-state, calls it with `force` 1
    - code: `FUN_00e12f38(actor, state, frame, ...)`, which the actor's update (`FUN_00e1333c`, `FUN_00e135a4`, from the virtual `FUN_00e14504`) calls with a state and a frame: for the same state, when it loops or the frame has not gone back, it seeks to `(frame + 1.5)` over the clip's rate if the frame moved on by more than 2; otherwise (another state, or a frame gone back in one that does not loop) it plays the state through `FUN_008cab4c` and seeks to `(frame + 0.01)` over the rate
- confidence: Known (code) for the rule. Where the frame `FUN_00e14504` is given comes from is not read, so the plugin's frame stays the first slice's (`3d-attack`); the point at which a hit's draw gives way to the next follows from it.

### actor3d-115: what a Selector selects on
- decision: a `Selector` is not baked; a reachable one is refused, and the form stays a tracked gap (#62), because the value it selects on is not one the battle reports.
- source:
    - code: `AssetASMStateSelector` (`FUN_008a9a0c`, fields `FUN_008a9d6c`): `Parameter`, an int (absent in the data where it is 0, as the data leaves out every default), and `SwitchValues`
    - code: the Selector runtime state, vtable `0x01983fe8`: on entry (`FUN_0088dc24`) it reads parameter `Parameter` of the ASM player (`FUN_00890624`, an int map) and enters the first entry whose switch value equals it; with no value, or none equal, it enters entry 0. On each update (`FUN_0088dd68`) it reads the value again and changes entry when it changed
    - scdb: `sc3d/vanilla/animation_states_remapping` (client_globals `VANILLA_3D_ACTOR_ANIMATION_REMAPPING`), `AnimationParams`, by index: 0 `EquipState` (`Origin` 0, `Shield` 1, `Prop` 2), 1 `MountState` (`Unmounted` 0, `Mounted` 1, `DefaultValue` 1), 2 `PropState` (`Origin` 0, `Prop` 1, `Prop2` 2, `Prop3` 3)
    - code: `FUN_00e12d6c` sets every parameter to its `DefaultValue` (0 where none is given) when the actor is made, through the setter `FUN_008905d4`; `FUN_00e131c0` sets parameters by name (`FUN_008ab570` turns a name into its index)
    - code: who sets them by name: the logic action `ActionSetAnimationModifier` (`Parameter`, `Value`; the client's `FUN_00fca5d8`); the mount code `FUN_00e111fc` and `FUN_00e11318`, 1 when a mount point's rider is attached and 0 when none is, for a parameter named by a global string (`0x01b345d0`, through `0x01a7ec88`) whose initializer was not found, so its name is not read (`MountState` by its meaning; it could be `EquipState`); `FUN_009e691c`, `PropState` 1 under conditions not read. No reference to the string `EquipState` was found, outside the remapping's own enum names
    - table: `ActionSetAnimationModifier` with `Parameter = "PropState"`: `electro_wizard_hero.toml` (0 or 1 every 50 ms, by `UNIT_CUSTOM_TAG_1`), `angry_barbarian_evo.toml` (0 or 1 every 50 ms, by `AngryBarbarian_EV_has_projectile > 0`), `barb_log_hero.toml`. No row sets `EquipState` or `MountState`
    - crforge: `core/src/main/java/org/crforge/core/battle/data/ActionRows.java` @ the fork's `d12a73e1` and later: `ActionSetAnimationModifier` is an `InertAction`, and `EntityFrame` carries no animation parameter
    - scdb: the Selectors reached: `KnightHero` (`Attack`, `Idle`, `Walk`, `Deploy`, parameter 0, `EquipState`), `DarkPrinceHero` and `_Walking` (`Idle`, `Walk`, `Attack`, `Skill`, and the mount's `Charge` and `Dash` to `Dash4`, parameter 0), `ElectroWizardHero` (`Idle`, `Walk`, parameter 2, `PropState`), `AngryBarbarian_EV1` (`Idle`, `Walk`, `Attack`, parameter 2), `BarbLogBarbarianHero` (`Idle`, `Attack`, `Walk`, parameter 2, switch values 1 then 0)
- confidence: Known (code) for the rule. For `PropState`, Known that the battle's logic sets it and that crforge does not carry it. For `EquipState`, Unknown: no 16.635 row sets it, and no 16.402.20 code was found setting it by that name (a scan for code loading the string found none, and a scan for code building the mount code's global string found no initializer); it may stay at 0, be the mount code's parameter, or be set by 16.635 code from the shield (`KnightHero` has `ShieldHitpoints` and an ability that sets its shield); not established.
- notes: a fourth hierarchical type, `AssetASMStateAbilitySpeedSelector` (`AbilitySpeedScale`), selects by the ability's speed; no ASM of a row with a prefab uses it. The census also found `AngryBarbarian_EV1_2` (Selectors on parameter 2), missing from `actor3d-101`'s census.

### actor3d-116: how a Sequence chains
- decision: recorded, not baked: no `Sequence` state is reachable on any form here.
- source:
    - code: the Sequence runtime state, vtable `0x01983ec8`: on entry (`FUN_0088cc28`) it enters entry 0; on update (`FUN_0088cd24`), when an entry finishes, it enters the next; past the last, a state with `Loop` starts again at 0 and one without is finished. Its length is the sum of its entries' (`FUN_0088cee8`)
    - scdb: a census of the ASM of every row with a `PrefabAsset` (a script outside the repository): 11 `Sequence` states, every one a `Victory` or under the `Random` `Victory` (`GoblinHero`, `GoblinHero_Base`, `Goblin_dummy`, `GiantHero`, `IceGolemiteHero`, `MiniPekkaHero`, `MusketeerHero`, `WizardHero`); `Victory` is not in the remapping, so no battle state reaches them. The same census found no `AbilitySpeedSelector`, 7 reached `Random` states and 28 reached `Selector`s
- confidence: Known (code), approximated for 16.635.

### actor3d-117: the Random forms' trace
- decision: `traces/3d-random.json`, a fixed script, written as `actor3d-107`'s: side 0's deck has `Ronin`, and `Goblins` in a hero slot; it plays the Ronin in the left lane and the Goblins in the right. Side 1 plays a Knight in the left lane.
- source:
    - table: `ronin_spell.toml` (`SummonCharacter` `Ronin`); `goblins_hero_spell.toml` (`SummonCharacter` `GoblinHero`)
    - code: `harness/src/main/java/crforgerender/harness/WriteActorTrace.java`
- method: `:harness:writeActorTrace`, which also wrote `traces/minion-giant.json` and `traces/3d-forms.json` again, byte for byte the same; the cue log by `:harness:audioReplay -Pcrforge.updateGolden`, which moved no other log. Then a replay on the battle core alone with a throwaway probe outside the repository: the `Ronin` deploys on tick 111, walks the left lane, attacks from 279 at side 1's princess tower and is gone on 420; four `GoblinHero`s deploy on 112, walk the right lane, three attack from 248, 260 and 268 at that side's right princess tower, and all are gone by 318, the last leaving its `GoblinHero_Flag_Building`, gone on 448; the Knight deploys on 321 and walks to side 0's tower once the Ronin is gone.
- confidence: Known.

### actor3d-118: which ASM state an attack sequence step picks
- decision: while attacking, a row whose client rule is the attack sequence's shows AnimState slot `5 + AttackSequence[index]` when that entry is 1 to 3, else slot 2, through the remapping; the rule applies to a row with `AttackStateCount` under 2, more than one `AttackSequence` entry and a state at slot 6 or 7. A row with `AttackStateCount` 2 or more, or with `ResetHitTimerWhenNoTarget`, is refused by the bake rather than drawn by this rule.
- source:
    - code: the character graphics update `FUN_00940d44` (W-05's, anchored by `action_frame`, `action_frame1` and "Do not have animator for animation state %d"), its attacking branch (slot 2): when the row's `+0x33c` is under 2 it counts the animations at slots 6 and 7 (`+0x30`, `+0x38` of its per-slot table) and, with 2 or more and an attack component, reads `FUN_00ee0fe0(row, index)`, the row's `+0x3c8` int list at the component's `+0x20` (bounds-checked against `+0x3d4`), and takes `entry + 5` when `entry - 1` is 0 to 2, else 2. With `+0x33c` 2 or more it takes another branch, by `(timer - row +0x6b4) / HitSpeed` modulo the number of attack animations, to slots 2, 6 and 7 (not drawn)
    - code: the row loader's string-to-offset stores, found by a scan of ADRP+ADD string loads followed by the next store (a script outside the repository): `AttackStateCount` `+0x33c`, `HitSpeed` `+0x418` (agreeing with `FUN_010c3fec`, which returns the hit speed), `AttackFinishTime` `+0x6b4`, `ResetHitTimerWhenNoTarget` `+0x83c` (a byte), `AttackSequence` (the list at `+0x3c8`, count `+0x3d4`, cleared first), `AttackSequenceMode` `+0x3d8` (`FUN_00edfdfc`: `None` 0, `StaticLoop` 1, `Hittime` 3, `Manual` 4). `FUN_00ee1024` and `FUN_00ee0db4` index the `AttackSequenceList` entries (`+0x2a8`) by the same list at the index, so it maps the index to an entry
    - code: the attack component's `+0x24` is the attack timer (`FUN_010c9408`); `+0x20`, read beside it as the index into the row's sequence, is taken to be the sequence index (Believed: its setter was not read)
    - table: `characters` rows `Giant_EV1` (`AttackSequence` 0 to 3), `BerserkerHero` and `BerserkerHero_BearForm` (0 to 2), `BowlerHero` (0 to 2); `AttackSequenceMode` `None` on each; no `AttackStateCount` or `ResetHitTimerWhenNoTarget` on any of them, nor on the ten earlier actors' rows, which have no `AttackSequence`
    - scdb: `sc3d/vanilla/animation_states_remapping`: slots 2, 6, 7, 8 to `Attack`, `Attack2`, `Attack3`, `Attack4`
- method: Ghidra 12.1.4 queries (`clash-royale-rl/tools/ghidra/q.sh`) over the saved project of client 16.402.20, read-only, and `python3 -I` scans of the same capture.
- confidence: Known (code) for the 2D clip slot, approximated for 16.635. Believed that the 3D actor's AnimState is that slot (as `event-emission-005`, `3d-state`): `UseAnimator` is set on 484 of the 514 character rows, so the "animator" path is not a 3D one, and where the 3D actor's state comes from is not read (`actor3d-114`). Believed for a 3D actor that "an animation at slot 6 or 7" means a state the ASM has there.

### actor3d-119: when the step shown changes
- decision: each actor keeps the step it shows, 0 when made (Believed) and kept across states. While attacking, when the battle's index differs, the battle's step's clip is timed on `timer mod HitSpeed` as a first attack (`ClipClock.attackFrame`); once its frame is past 0 the actor shows that step from that tick. Until then the step before shows, timed on the whole timer.
- source:
    - code: in `FUN_00940d44`'s attacking branch with the row's `ResetHitTimerWhenNoTarget` (`+0x83c`) false: when the graphic's shown step (`+0x4cc`) differs from the index, and the interpolated and current timers are in the same cycle, it times the index's slot's clip with `FUN_0094a9cc` (W-05's attack frame rule) on `timer - cycles * HitSpeed`, with its first-attack flag clear; a frame above 0 makes the index the shown step and adds the cycles to an offset (`+0xa90`); otherwise the shown step's slot is taken (1 to 6, 2 to 7, 3 to 8, else 2). With `ResetHitTimerWhenNoTarget` set, another switch runs, which also lets the step before's clip give way once it has reached its last frame (read in outline only; not drawn)
    - code: `FUN_00940d44`'s attacking setup resets the shown step to the index, and subtracts the offset from the timer, only when `AttackSequenceMode` is not 0 (`FUN_00ee0be8`); for these rows it is `None`, 0, so the shown step is never reset. Where the graphic's `+0x4cc` is first set was not read: it is taken to start at 0 (Believed)
    - code: `FUN_0094a9cc` adds a start-delay term (`param_8`) to the timer it is given; the plugin's attack frames do not (`attack-timer`, #93)
- method: as `actor3d-118`.
- confidence: Known (code) for the 2D rule, approximated for 16.635; for 3D, as `actor3d-118`. The timer is the plugin's derived one, not the battle's (#93); between ticks the client interpolates, and the plugin draws ticks.

### actor3d-120: the attack-sequence forms' bake
- decision: bake `Giant_EV1`, `BerserkerHero`, `BerserkerHero_BearForm` and `BowlerHero`, writing the row's `AttackSequence` as `row.attackSequence` only for a row the rule of `actor3d-118` applies to. Every step's state must be a baked `AnimClip` state with an `action_frame`, or the actor is refused.
- source:
    - table: as `actor3d-118`
    - scdb: their prefabs and ASMs: `Giant_EV1`'s `Attack` and `Attack2` play `evo_giant_attack01` (43 frames), `Attack3` `evo_giant_attack02` (43), `Attack4` `evo_giant_attack03` (32), each `action_frame` 14; `BerserkerHero`'s attack01 to 03 (15, 15, 19), `action_frame` 10; `BerserkerHero_BearForm`'s bear attack01 to 03 (16, 16, 22), `action_frame` 6; `BowlerHero`'s `Attack` (normal attack, 41, `action_frame` 19), `Attack2` (ability attack 02, 32, 13), `Attack3` (ability attack 01, 38, 14), each hiding `Weapon_LOD1` (`actor3d-108`)
    - crforge: `presentation-api/.../AttackFrame.java` @ `02f70e6e` (`sequenceIndex`)
- method: the bake into scratch space with `--write-lock` (29 new sources), then `:plugin:bake3d` into the committed folder against that lock: the two outputs equal file for file, and the ten earlier actors' files unchanged byte for byte.
- confidence: Known for the data.
