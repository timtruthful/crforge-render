# Provenance: the first 3D actor

Findings: [`../findings/3d-first-actor.md`](../findings/3d-first-actor.md). Builds on [`3d-pipeline.md`](3d-pipeline.md) (W-17, `P-nnn`).

**Sources for every entry.** Asset paths are inside `split_3.apk` of `Clash Royale_160635007.xapk`, under `assets/`. `scdb:` means a row of `assets/assets.scdb`. Every source the bake reads is hashed in `tools/bake/3d.lock.json`, and its outputs in `3d-manifest.json`.

**Version for every entry.** Data 16.635.3, client 16.635.7. No `libg` was read for this work. Rules carried from W-05 were read on client 16.402.20 and are marked so.

**Method for every entry.** `tools/bake/bake_3d.py`, run with `python3 -I` on Python 3.14 and the pinned modules of `tools/bake/requirements.txt` and `requirements-3d.txt`, into scratch space outside the repository. Its rules are held by `tools/bake/test_bake_3d.py`; the plugin's by `plugin/src/test/java/crforgerender/Actor3dTest.java`.

**To re-run on a new version:** `./gradlew :plugin:bake3d -Pcrforge.xapk=<file> -Pcrforge.python=<python>`. A changed source refuses against the lock; re-run with `--write-lock` after reviewing which, and diff the manifest's outputs.

### actor3d-001: MinionGiant is the first actor, from its row
- decision: bake `CHARACTER.MinionGiant`'s prefab; take `FlyingHeight`, `HitSpeed`, `LoadTime` and `DeployTime` from the row for the lift and the attack schedule.
- source:
    - table: `csv_logic/characters/minion_giant.toml`:`CHARACTER.MinionGiant` (`PrefabAsset`, `FlyingHeight` 3000, `HitSpeed` 1700, `LoadTime` 900, `DeployTime` 1000)
    - finding: `coverage-inventory.md` (W-11: smallest 3D form, 11 assets)
- confidence: Known.

### actor3d-002: the prefab's model node places and scales the model
- decision: one model node, unturned, at its `pos` and `scl` under a root at the origin; refuse anything else.
- source: scdb:`sc3d/characters/miniongiant/chr_prefab_miniongiant_battle` (`model`: pos (0, 0.25, 0), scl 0.75, components 5001 and 5003; `hudoffset` z 2.14; `sun`)
- confidence: Known for the data. Believed that the node's transform applies as glTF's would.

### actor3d-003: the ASM's states, loops, markers and the remapping
- decision: bake the `AnimClip` states the remapping reaches; `Loop` from the state; markers by frame; refuse a reachable state of any other type.
- source:
    - table: scdb:`sc3d/characters/miniongiant/animation/asm_chr_miniongiant_battle`
    - table: `csv_client/client_globals.csv`:`VANILLA_3D_ACTOR_ANIMATION_REMAPPING`; scdb:`sc3d/vanilla/animation_states_remapping`
    - finding: `event-emission.md`, "`AnimState` (Believed)" and the slot table (client 16.402.20)
- confidence: Known for the data; Believed for slot numbering.

### actor3d-004: gltf-combiner runs offline, as its own process, from a locked archive
- decision: fetch `https://github.com/danila-schelkov/gltf-combiner/archive/ca6f0bbc90c2ae04163a3c29f30e98917ddee98a.tar.gz`, hold it to sha256 `cbbd3cc8...e17130`, run `build_combined_gltf(model, clip, fix_texcoords=False)` in a separate `python -I` process; read only its standard glTF output.
- source:
    - asset: `sc3d/characters/miniongiant/model/chr_minion_giant_lod1_rig.glb`, `animation/chr_minion_giant_{idle,walk,attack}.glb`
    - tool: gltf-combiner `ca6f0bb`, GPL-3.0, not vendored, not linked, not in the jar
    - decision: W-12 (captain): the GPL converter stays offline-only and never linked, as vgmstream does for the audio bake (`audio-bake.md`)
- method: the three outputs compared byte for byte under Python 3.12 with numpy 2.2.5 and Python 3.14 with numpy 2.3.4: identical.
- confidence: Known for what was run.
- notes: its command line always rewrites texture coordinates and overflows on this model, so it is not used. Unread coordinates lie in [0, 1] as normalized int16 (380 to 32,541 of 32,767).

### actor3d-005: a clip is one pose a frame; rotations are normalised
- decision: refuse keys off k/30 s and non-`LINEAR` samplers; normalise every rotation key.
- source: the converter's output for the three clips above (18, 18, 32 keys at 30 fps; 0, 18 and 96 rotation keys about 32,767 long, all on constant channels)
- confidence: Known. Normalising a positively scaled quaternion leaves its rotation unchanged.

### actor3d-006: the face is from the head joint to the upper lip's (superseded by `actor3d-103`)
- decision: the model faces from `head_s` to `uplip_a_s` on the ground plane, in the default state's first frame; it turns to the battle's heading.
- source: the model's skeleton (head (0.011, -0.874, 1.962), lip (0.011, -1.329, 2.022): facing -y)
- confidence: Believed (that the mouth is the front). Checked by eye on a processor splat outside the repository.

### actor3d-007: the camera and light, with the rotation order checked by aim
- decision: R = Rx · Ry · Rz, +y forward, +z up, for the environment's nodes; refuse an environment whose camera does not look at the origin or whose main light does not point down.
- source:
    - table: `csv_client/client_globals.csv`:`VANILLA_3D_ACTOR_ENV`
    - table: scdb:`sc3d/vanilla/maps/arn_default/prefab_arn_default` (`camera_root` rot (-36.8, 0, 0); `camera` pos (0, 0, 20), rot (-90, -179.9999, 0), ortho; `light` rot (-60, -179.9999, -41), `MainLight`, intensity 2, ambient (132, 115, 106))
- confidence: Known for the values; Believed for the order: it is the one tried that makes the camera aim at the origin (within 0.01) and the light point down.

### actor3d-008: the actor is drawn offscreen and laid in the 2D order at the flyer's lift
- decision: skin on the processor; render through the camera into a square target with depth, sized to the bake's bounds; draw the image centred on the entity's place, lifted by half `FlyingHeight`; 1 model unit = 1,000 game units.
- source:
    - finding: `3d-pipeline.md` (W-17: offscreen orthographic actors; 1 unit about 1 tile, Believed)
    - finding: `projectile-pose.md` (half of a height shows up the screen, client 16.402.20)
    - crforge: the battle sets a flyer's height to its row's `FlyingHeight` (as the 2D `flying-lift` entry records)
- confidence: Believed for the route; the scale is an estimate (`3d-scale`).

### actor3d-009: the actor's trace
- decision: `traces/minion-giant.json`, a fixed script: MinionGiant at tick 170 for side 0 in the left lane, Musketeer at tick 330 for side 1.
- source: crforge `ScenarioWriter` and `BattleSession`, as `WriteTrace` writes the Archer duel; `harness/src/main/java/crforgerender/harness/WriteActorTrace.java`
- method: `:harness:writeActorTrace`, then a replay on the battle core alone with a throwaway probe outside the repository: deploys 191 to 209, moves 141 ticks, attacks from 351 for 97 ticks, killed on 448.
- confidence: Known.
