# The first 3D actor: MinionGiant

**Question:** can one unit whose form needs 3D be drawn from the game's own `.glb`, `.ktx`, prefab and ASM, posed from the battle's state each tick, at the height the battle gives, inside the existing 2D scene? What do the other 3D forms still need?

**Answer:** yes, for one unit end to end. `MinionGiant` is baked from its row, prefab, model, three clips, ASM and diffuse texture by a committed, locked bake (`tools/bake/bake_3d.py`, `:plugin:bake3d`). The plugin chooses its ASM state from the battle's state, its clip frame from the tick clock by the same rules the 2D roster uses, and its turn from the battle's heading. It skins the mesh on the processor, draws it offscreen through the game's actor-environment camera, and lays the image into the 2D draw order at the flyer's lift. So a shot at the MinionGiant now ends where its origin is drawn, at its feet, where before it ended 1,500 game units above a square on the ground. Where on a 3D body the client ends a shot is not read. The pose is in the scene's text, so the scene hash holds it.

What is not matched is listed in the parity list under `3d-*` ([`../parity/README.md`](../parity/README.md)). Above all: **the shading is a stand-in** for `uber_pbr`, **the scale is W-17's estimate, not a read value**, and **nothing is compared with the real game**.

**Version.** Assets and tables 16.635.3 (client 16.635.7), crforge fork `e7eecc41` or later. No code was read for this work; every rule here comes from game data, from W-05's and W-17's findings (W-05's code reads are of client 16.402.20, so rules taken from them are approximated), or from geometry. Provenance: [`../provenance/3d-first-actor.md`](../provenance/3d-first-actor.md), cited as `actor3d-nnn`.

**What was run here.** The bake, from the raw package into scratch space outside the repository. The plugin's unit tests and the bake's. The new trace, written by the battle core. A replay of that trace on the battle core alone, to see what the MinionGiant does in it. A processor-side splat of the baked mesh through the plugin's own pose and view code, to check its orientation and texture mapping. **Not run here:** the plugin's GL path, any render through the host, and the `renderActor` gate. Renders and scene hashes belong to the staging validation ([`../validation.md`](../validation.md#the-staging-branch-retired)), whose `renderActor` gate is the first run of the GL path.

## Why MinionGiant

W-11 named it the smallest test, and W-17's findings make it the most tractable of the 24 forms:

| Need (from W-17) | MinionGiant | Tag |
|---|---|---|
| Assets | 1 prefab, 1 model, 3 clips, 4 textures, 1 ASM: the fewest of any 3D form (W-11: 11 3D assets; `IceGolemite_hero` is next with 18) | Known |
| ASM | 3 states, all `AnimClip`. No `Random`, `Selector` or `Sequence` state, which need the presentation seed or choices the API does not tell (W-13) | Known |
| Events | 2 `Marker`s and 3 `Audio`. No `HideMesh`, no `Effect` | Known |
| Material | One embedded `uber_pbr` material, no `MaterialOverride` in the prefab, no run-time material effect | Known |
| Textures | Diffuse vkFormat 172 (ASTC 8x8 sRGB), the format W-17 decoded. The normal map is vkFormat 165, which W-17 had not decoded; it is not drawn here | Known |
| Battle | A base card, so a trace needs no hero or evolution slot. It **flies** (`FlyingHeight` 3000), so it is one of the four 3D flyers whose shots at them end above their stand-in: the gap the 3D work was asked to close | Known |
| Shape of the bake | It takes the remaining parts of W-17's list unchanged: the converter, skinning, clips by frame, the actor camera | Known |

`BowlerHero`, W-17's spike, was the other candidate. It needs a hero slot in the trace, a `HideMesh` event, three attack sequences the API cannot choose between, and it walks, so drawing it would not close the flyer gap.

## The pipeline

### Row, prefab, model and ASM (Known)

- `characters/minion_giant.toml`, `CHARACTER.MinionGiant`: `PrefabAsset = "sc3d/characters/miniongiant/chr_prefab_miniongiant_battle"`, `FlyingHeight = 3000`, `HitSpeed = 1700`, `LoadTime = 900`, `DeployTime = 1000`, `UseAnimator = true` (`actor3d-001`).
- The prefab (an `assets.scdb` scene) has a root at the origin, a `model` node at `pos` (0, 0.25, 0) with scale 0.75 holding the model (5001) and ASM (5003) components, a `hudoffset` pivot at z 2.14, and a `sun` light. Z is up, as W-17 found (`actor3d-002`).
- The ASM `asm_chr_miniongiant_battle` has `Idle` (default, `TransInTime`/`TransOutTime` 0.1), `Attack` (`Marker action_frame` at 13, two `Audio`), and `Walk` (`Loop: true`, blends 0.2, `Marker action_frame1` at 1, one `Audio`). Only `Walk` says `Loop` (`actor3d-003`).

The bake refuses a prefab with more or fewer than one model node, a turned model node, a root off the origin, and a reachable ASM state that is not an `AnimClip`. So a later version that changes any of these stops the bake rather than drawing something else.

### Converter (Known for what was run; the licence footing is the captain's, below)

The game's `.glb` keeps its structure in an `FLA2` FlatBuffer chunk, which no standard reader takes (W-17). `gltf-combiner` (danila-schelkov, GPL-3.0, commit `ca6f0bb`) turns a model and a clip into a standard glTF 2.0 file. The bake fetches its source archive at that commit, holds it to the lock's sha256, and **runs it as its own Python process**, a three-line invocation of its `build_combined_gltf`. The bake never imports it, nothing links it, and neither it nor its source is in this repository or the plugin's jar. This is the footing the captain accepted for it under W-12 and the audio bake uses for vgmstream: an offline tool, never linked. Everything after it is read by this repository's own code from **standard glTF** (Khronos glTF 2.0 and KTX 2.0 specifications), so no knowledge of `FLA2` lives here (`actor3d-004`).

- **Its own command line is not used.** It always rewrites texture coordinates (`fix_texcoords=True`), and on this model that overflows an int16 and stops it. With the rewrite off, the coordinates read as glTF's normalized int16 lie between 380 and 32,541 of 32,767, inside [0, 1], so no rewrite is needed (**Known**, for this model: the bake would refuse nothing, so a model whose coordinates do not fit would draw wrongly; recorded as `3d-uv`).
- **Its output does not depend on the Python stack.** The three converted files were byte for byte the same under Python 3.12 with its own pinned numpy 2.2.5 and under Python 3.14 with numpy 2.3.4, so the bake's one Python runs it, with `tools/bake/requirements-3d.txt` (**Known**, on this model).
- **Constant rotation tracks come out 32,767 times too long.** Of 1,062, 1,098 and 2,240 rotation keys in idle, walk and attack, 0, 18 and 96 are not unit length, all on channels whose value never changes (`neck_s` in walk; lip joints in attack), and each is about 32,767 long: raw int16 values. A quaternion scaled by a positive number is the same rotation once normalised, so normalising every key is exact, not an estimate. This explains the "scaled by 32,767" nodes W-17's spike normalised (**Known**). Translation and scale tracks were checked: none is out of range.
- The converter writes the clip's one animation twice. The bake refuses two that differ.

### Clips by frame (Known for the keys; Believed for the loop length)

Every channel's keys sit on k/30 s, so a clip is baked as one local pose per frame and nothing is interpolated: idle 18 keys, walk 18, attack 32, all at 30 fps (`actor3d-005`). The bake refuses a key off the frames and a non-`LINEAR` sampler. Between ticks the frame holds, as a 2D clip's does (W-13).

### Choosing the state and frame

| Rule | Source | Tag |
|---|---|---|
| The battle's state gives the 2D clip token the roster already uses (`Scene.Units.action`), and the token its clip slot by W-05's table: run 0, idle 1, attack 2, deploy 5, ability 12, ability idle 17. Since #135 the token follows the client's state table ([`state-clips.md`](state-clips.md)) | W-05 slot table | Approximated (code read on 16.402.20) |
| The slot is looked up in the client's AnimState remapping (`VANILLA_3D_ACTOR_ANIMATION_REMAPPING`): 0 `Walk`, 1 `Idle`, 2 `Attack`, 5 `Deploy` | W-05 and W-06 read the integer as this slot number | Believed |
| A state the ASM lacks takes its default. MinionGiant has no `Deploy`, so while deploying it shows `Idle`, as a 2D row's missing deploy clip falls back to idle | W-05: the client does this for a 2D deploy clip | Approximated |
| `dash1` and `jump1` took `Walk`, as the 2D roster's fall back to `run1`. Since #66 they take the client's run variants, else `Idle` for a dash and `Walk` for a jump ([`3d-more-actors.md`](3d-more-actors.md)) | the roster's own choice, then client 16.402.20 | Approximated |
| A clip restarts when the ASM state changes, not when the battle's state does: `MOVING` to `INGAME_PATHFIND` keeps walking for a row with `IngamePathfindVisible` | chosen | Approximated |
| `Attack`: the clip's frame is scheduled to the battle's attack timer, told on the frame (`attack-timer`; derived when this was written), by `ClipClock.attackFrame`, with the ASM's `action_frame` as the label, so frame 13 shows on the tick the battle's timer reaches `HitSpeed` | W-05's 2D attack rule, applied to the ASM's marker | Approximated |
| A `Loop` state wraps at its clip's length, the time of its last key (glTF's), so key 17 of walk is never shown on its own | glTF 2.0 time semantics | Believed |
| A state with no `Loop` plays once and holds its last key. `Idle` has none, so a MinionGiant standing still holds its pose after 0.57 s | the ASM's data, taken at its word | Believed; the client may loop its default state (`3d-idle-loop`) |
| `TransInTime` and `TransOutTime` blends are not applied: a state change cuts | not implemented | Tracked gap (`3d-blend`) |

### Facing (Believed)

The model's face was first read from its own skeleton: from the head joint (`head_s`) to the upper lip's middle joint (`uplip_a_s`) in the default state's first frame. On MinionGiant that points along the model's -y. The lip is assumed to be on the front of the face. **Superseded** by the rest-pose rule of [`3d-more-actors.md`](3d-more-actors.md#facing-believed) (`actor3d-103`), which needs no lip joint (no other baked rig has one) and gives MinionGiant the same front, exactly -y. The actor then turns about the vertical so its face points along the battle's heading, held when the battle tells none, and before the first one facing the other side, as a 2D unit does. The turn is continuous, not snapped to the 16 or 32 directions of 2D art. Checked by eye on the splat: at a heading away from the viewer the back shows, and at a heading towards the viewer the face (`actor3d-006`).

### Camera and light (Known for values; Believed for the rotation order)

The actor environment `VANILLA_3D_ACTOR_ENV`, `prefab_arn_default`, holds an orthographic camera on a `camera_root` turned -36.8 degrees about x, at `pos` (0, 0, 20) under it, and a `MainLight` with intensity 2, white, ambient (132, 115, 106) (W-17, `actor3d-007`).

The engine's Euler order and a node's forward axis are not read. The bake uses **R = Rx · Ry · Rz with +y forward and +z up** because it is the one combination tried under which the camera, at the place its nodes give it, (0, 11.98, 16.01), **looks straight at the actor's origin**, and the main light points down. The first order tried (z, then y, then x, forward -z) turned the light upwards. The bake refuses an environment for which either no longer holds, so the inference is checked on every bake. The result: the camera looks along (0, -0.6, -0.8), 36.8 degrees off vertical, from the viewer's side of the actor. The light shines along (-0.66, 0.38, -0.65).

Under an orthographic camera an actor's image does not depend on its place in the arena, only on its pose and turn (W-17). So the camera is the viewer's: whichever side is at the bottom of the view, the actor is drawn from the viewer's side, and the other side's view turns its heading half round. The 2D art's mirroring does not apply.

The prefab's own `sun` light is not used. W-17 noted the two differ; this follows the environment `VANILLA_3D_ACTOR_ENV` names (`3d-light`).

### Drawing and compositing

- **Skinning** is glTF's: each node's local transform multiplied down the tree, each vertex blended over its four joints' world matrix times inverse bind matrix, on the processor in plain float arithmetic and `StrictMath`. Then the model node's offset and scale, then the turn (`Pose3d`). Normals use the matrices' upper 3x3, renormalised: exact for rotation and uniform scale, slightly off under a non-uniform scale, which the attack clip holds on some joints (`3d-shading`).
- **Offscreen**, through the environment camera, into a square target with its own depth buffer. The square is sized to hold every vertex of every frame of every clip, which the bake measures, and its pixels to about the size it shows. Then **the image is one item in the 2D draw order**, in the group of walking and flying bodies, sorted with them (W-17's recommendation, `actor3d-008`).
- **Placement:** the image's centre is the actor's origin, at the entity's place, raised by **half the row's `FlyingHeight`**: the battle sets a flyer's height to that row value, and this is the same lift the 2D flyers, the projectiles and the health bars use (`flying-lift`). That is what brings a homing shot to the actor, ending at its drawn origin, at its feet. The API's `height` is for projectiles only, so a flyer's height comes from its row, as for 2D flyers. Its health bar takes the same lift.
- **Scale: 1 model unit is 1,000 game units across the arena** (`ActorPainter.GAME_UNITS_PER_MODEL_UNIT`). Under the location's camera (`camera` in the parity list), where a game unit along the arena is shorter on screen than one across it, the image keeps its own proportions on screen, as a 2D clip does. Not read: it is W-17's estimate from `CollisionRadius` 750 against the body's half-width. With the prefab's 0.75 the idle body is 2.0 model units tall, so about 2 tiles (**Known** from the baked pose; the tile is the estimate). `VANILLA_3D_PPM` (100) was not used, because how its pixels relate to the 2D stage is not established (`3d-scale`).
- **Shading is a stand-in** for `uber_pbr`: the diffuse texture, decoded to linear, times the ambient colour plus the main light's colour times intensity times N·L over π, back to sRGB. Not applied: specular, metalness and roughness (`mraTex`), the normal map, reflection (`reflectioinTex`), fresnel and rim, the team tint (`teamColorTex`, `u_color`), and the shader's own gamma polynomial. Both sides' MinionGiants therefore look the same (`3d-shading`, `3d-team-colour`).

### The trace

`traces/minion-giant.json` (written by `:harness:writeActorTrace`): side 0 plays a MinionGiant in the left lane at tick 170, side 1 a Musketeer at tick 330. Replayed on the battle core alone (**Known**): it deploys from tick 191 (`DEPLOYING`, 19 ticks), flies (`air`) towards the princess tower (141 ticks `MOVING`), attacks it from tick 351 (97 ticks), and is killed on tick 448, with 250 ticks of projectiles in flight while it lives. So the trace shows deploy, walk, attack, death and shots at a 3D flyer. **Nothing in it looks wrong for the simulation.**

Its cue log (`traces/minion-giant.cues.txt`) is committed with it; its scene hash is staging's to write, as `renderActor` is a staging gate.

## What the other 23 forms still need

**Followed by [`3d-more-actors.md`](3d-more-actors.md),** which draws five more rows of four forms and lists, form by form, what each remaining one is refused for. The table below is this slice's view; that page's is current.

Each is a tracked gap (`3d-remaining` and the `3d-*` rows of the parity list). From W-11's list and W-17's findings, against what this slice covered:

| Need | Forms | Status |
|---|---|---|
| More than one model node, attachments or a turned model node | Many hero prefabs (W-17: 45 prefab roots across the hero closure) | The bake refuses them today |
| `Random` (9 on hero ASMs), `Selector` and `Sequence` states | Heroes | Need the presentation seed (W-13) and a rule for each type. Since read in code: `Random` states now draw, and `Selector`s on `EquipState` (the shield) and on `PropState` (the value the battle sets, told since crforge's API 1.4) ([`3d-more-actors.md`](3d-more-actors.md#random-selector-and-sequence-states)) |
| `AttackSequenceList` and `Attack2` to `Attack4` | `BowlerHero` and others | Need the API's attack sequence index (`attack-sequences`). Since exposed and read in code: `Giant_EV1`, `BerserkerHero` and `BowlerHero` now draw their attack sequences ([`3d-more-actors.md`](3d-more-actors.md#attack-sequences)) |
| `HideMesh` events (40 across hero ASMs) | `BowlerHero` among them | Since [`3d-more-actors.md`](3d-more-actors.md#hidden-meshes-known-from-client-code-approximated-for-16635): one with both frames hides its part between them, one with no end frame at its clip's first frame for the whole state (client 16.402.20's rule); one with no end frame later in the clip is refused |
| `Effect` and `Audio` ASM events (397 and 334) | Heroes, and MinionGiant's own `Audio` | Not played: the ASM's sounds are not cued (`3d-asm-events`) |
| `MaterialOverride` (12 of 41 hero battle prefabs) and run-time `MaterialAsset` effects | Heroes | Need the `.rmat` chain W-17 resolved and the override stack |
| vkFormat 165 textures (26 on hero models) | Heroes; MinionGiant's normal map | 6x6 ASTC by its byte count; not decoded into anything drawn |
| Several meshes or skins in one model | Heroes (Bowler: 3 meshes) | The bake takes exactly one today |
| Forms with a 2D body and 3D parts (23 mixed forms) | All heroes and three evolutions | A rule for which part draws in which pass |
| `Mirror_EV1`, the one strict 3D form | — | Its only art is a prefab |
| The 3D flyers `BalloonHero` and `WizardHero_air` | — | Still stand-ins on the ground; shots at them still end above them (`3d-forms`). `MegaMinionHero` now draws in 3D with this lift (#66) |
| Shading, scale, pass order, shadows | All, MinionGiant included | `3d-shading`, `3d-scale`, `3d-z-order`, `3d-shadow` |
| Deploy and death | All | A 3D actor vanishes on the tick it dies, with no death clip (none of MinionGiant's ASM states is one) (`3d-death`) |
| The 2D rows a 3D form reaches | MinionGiant: `MinionGiant_Projectile` (art in `sc/chr_miniongiant.sc`) and its effects `vfx_miniongiant_deploy`, `_die`, `_hit`, `_projectile_trail`, all 2D `legacy_vfx` effects | The roster bake skips every row a 3D form reaches, so its shot draws as a white stand-in dot and these effects do not play. Widening the roster bake to them, and re-locking it, is the next step (`3d-2d-parts`) |
