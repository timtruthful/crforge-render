# Provenance: the 3D actors after the first

Findings: [`../findings/3d-more-actors.md`](../findings/3d-more-actors.md). Builds on [`3d-first-actor.md`](3d-first-actor.md) (`actor3d-nnn`) and [`3d-pipeline.md`](3d-pipeline.md) (W-17, `P-nnn`).

**Sources for every entry.** Asset paths are inside `split_3.apk` of `Clash Royale_160635007.xapk`, under `assets/`. `scdb:` means a row of `assets/assets.scdb`. Every source the bake reads is hashed in `tools/bake/3d.lock.json`, and its outputs in `3d-manifest.json`.

**Version for every entry.** Data 16.635.3, client 16.635.7, crforge fork `d12a73e1`. No `libg` was read for this work, except a string search of 16.402.20's for `actor3d-108`. Rules carried from W-05 were read on client 16.402.20 and are marked so.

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
- notes: the first actor's bake had no such gate. MinionGiant has no `Geometries`, so it was not drawn wrongly; the gate closes the hole for any later row.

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
    - code: `libg` of client 16.402.20 has no `HideMesh`, `AnimClip`, `AsmAsset` or `GeometryNames` string, so no 3D actor code to read
- method: a census script outside the repository read every ASM in `assets.scdb` for `HideMesh` events (40; 22 on `_battle` ASMs, 5 of them with both frames), then ran the bake's own `prefab_parts`, `asm_states`, `read_model`, `read_clip` and `check_hides` over `BowlerHero`, `SkeletonTrooper`, `EliteArcherHero`, `DarkPrinceHero`, `DarkPrinceHero_Walking`, `AngryBarbarian_EV1` and the six baked rows. BowlerHero passes with its three hides; SkeletonTrooper is refused for its frameless hide; the others are refused by their earlier gates; the six baked rows pass with no hide. No bake was run.
- confidence: Known for the data and the names. Approximated for the frames: whether `EndFrame` is the first frame shown again or the last hidden is not read, nor whether a frame counts at the clip's 30 a second when a state's `BaseSpeed` is not 1 (as for the markers). Unknown what an event with no `Frame` or no `EndFrame` does, so it is refused rather than guessed.
