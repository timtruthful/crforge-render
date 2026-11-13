# The 3D actors after the first

**Question:** after `MinionGiant` ([`3d-first-actor.md`](3d-first-actor.md)), which of the other forms that need 3D can be drawn with what that slice built, in order of how little more each needs? What does each of the rest still need?

**Answer:** four more forms now draw in 3D, through six baked rows: the evolved Electro Giant (`ElectroGiant_EV1`), the hero Ice Wizard (`IceWizardHero` and its floating ice chunks, `IceWizardHeroFloatingCube`), the hero Valkyrie (`ValkyrieHero`), and the hero Tombstone's skeletons (`TombstoneHeroSkeleton`). The first slice already had everything they need except two rules:

- **Several meshes on one skin.** Every hero model splits its character into meshes (body, eyes, weapon) that share one vertex set and one skin, each mesh with its own material. The bake now takes them as parts of one mesh, and the plugin draws each part with its material's diffuse texture (Known, from the data).
- **The face from the left and right joints.** The first slice read the face from the head to the upper lip, and only MinionGiant has a lip joint. The face is now read from the rest pose's `L_` and `R_` joint pairs. On every rig converted here, every pair lies on one line, and on MinionGiant this gives the same front as the lip (Believed: that `L_` is the character's own left).

**Then two more, whose attack is an ASM `Random` state (#62):** the Ronin (`Ronin`) and the hero Goblins (`GoblinHero`, with its clone's row `GoblinHero_Base` and the unarmoured `Goblin_dummy` its ability sends). How the client draws a `Random` state, what a `Selector` selects on and how a `Sequence` chains were read in client code ([below](#random-selector-and-sequence-states)). A `Random` state now bakes and draws, with the client's odds from the trace-seeded stream, not the client's own draws. **No `Selector` form is drawn:** the hero Knight and hero Dark Prince select on `EquipState`, which nothing read is known to set, and the hero Electro Wizard and evolved Angry Barbarians on `PropState`, which the battle's logic sets but crforge does not carry ([#86](https://github.com/timtruthful/crforge-render/issues/86)). `Sequence` states are reached by no battle state.

**Then three more, whose attacks follow their row's attack sequence (#63):** the evolved Giant (`Giant_EV1`, `Attack` to `Attack4`), the hero Berserker (`BerserkerHero` and `BerserkerHero_BearForm`, `Attack` to `Attack3`) and the hero Bowler (`BowlerHero`, `Attack` to `Attack3`, the first drawn actor with `HideMesh` hides). crforge's presentation API now tells each attacker's attack sequence index (`EntityFrame.attack()`, fork `02f70e6e`), and how the client turns that index into an ASM state, and when it changes the state shown, was read in client code ([below](#attack-sequences)). Their 3D projectiles stay stand-ins (#66).

The bake also refuses two things it used to let through silently: a prefab whose model has a `MaterialOverride`, and a material with another blend mode. **Material overrides are now resolved** (issue #64, [below](#material-overrides)): an override is drawn when its `.rmat` chain gives `uber_pbr` and states no field 6, laid over the mesh's embedded material as client 16.402.20 does, and refused otherwise. That lets two more rows bake, but neither of their forms draws yet. **Then the hero Wizard's ground row (#72):** field 6 is now read in client code as the `.rmat`'s blend mode, and an effect override whose shader is `vfx_mask2` and whose blend mode is alpha or additive alpha is drawn with the game's shader sums ([below](#the-hero-wizards-wings)). `WizardHero` bakes, with its wings, but no trace plays it, and its flying row is still refused (#66). **None of the 17 other forms is drawn,** each for a reason listed below, and each is a tracked gap with an issue. Shading, scale and the rest of the first slice's approximations apply unchanged to the new actors (the `3d-*` rows of [`../parity/README.md`](../parity/README.md)). **Nothing is compared with the real game.**

**Version.** Assets and tables 16.635.3 (client 16.635.7), crforge fork `d12a73e1` (`02f70e6e` for the attack sequences). No code was read for the first four forms, nor, before #87, for the hidden meshes or the material overrides. The `Random`, `Selector` and `Sequence` rules, and what the client does with a `HideMesh` event and a material override (#87), were read in client 16.402.20, so they are approximated. **A correction:** the hidden meshes' and material overrides' work said that client 16.402.20 lacks the ASM's strings and the overrides' fields. It does not: its `libg`, in the Ghidra project, defines `AnimClip`, `AsmAsset`, `HideMesh`, `GeometryNames`, `EndFrame`, `HasEndFrame`, `Geometries` and `MaterialOverride`, each read by its own code, and it runs the ASM ([below](#random-selector-and-sequence-states)); the text file of its strings that was searched misses them. How the client parses a `.rmat`, and what its field 6 and the blend modes are in GL, were read for #72 ([The hero Wizard's wings](#the-hero-wizards-wings)). What that code does with a `HideMesh` event and an override has since been read ([#87](https://github.com/timtruthful/crforge-render/issues/87); [Hidden meshes](#hidden-meshes-known-from-client-code-approximated-for-16635), [Material overrides](#material-overrides)). Every rule comes from game data, from the first slice's or W-05's findings (W-05's code reads are of client 16.402.20, so rules taken from them are approximated), or from geometry. Provenance: [`../provenance/3d-more-actors.md`](../provenance/3d-more-actors.md), cited as `actor3d-1nn`.

**What was run here.** For #72: reads of client 16.402.20 in Ghidra; a read of the `vfx_mask2` shaders and of the wings' `.rmat` files in the package; a census of the variable types in all 1,900 `.rmat` files; the bake with `WizardHero` added, twice (once into scratch space, writing the lock, then into the committed folder against it), with the 14 earlier rows' outputs unchanged byte for byte; the shader port compiled and linked as GLSL ES 1.00 in a headless browser's WebGL; the bake's and the plugin's unit tests. For #87: reads of client 16.402.20 in Ghidra; a census of the 40 `HideMesh` events in `assets.scdb`; the bake's unit tests. The bake was not run here: no row it draws has an override, and `BowlerHero`'s hides have both frames, which the rule treats as before, so the change should not move its output (not checked). For #63: reads of client 16.402.20 in Ghidra, and a scan of its row loader for the struct offsets of the columns that code reads; the bake with the four new rows, twice (once into scratch space, writing the lock, then into the committed folder against it), with the same output, and the ten earlier actors' outputs unchanged byte for byte; the bake's and the plugin's unit tests. No trace was written then. For #104: the new trace `traces/3d-sequences.json`, written by the battle core, a replay of it on the battle core alone, and its cue log ([The attack sequences' trace](#the-attack-sequences-trace)). For #127: the new trace `traces/3d-wings.json`, written by the battle core, a replay of it on the battle core alone, and its cue log ([The hero Wizard's trace](#the-hero-wizards-trace)). For #62: reads of client 16.402.20 in Ghidra; a census of the state types in the ASM of every row with a prefab; the bake with the Ronin and the hero Goblins' three rows, twice, with the same output, and the six earlier actors' outputs unchanged; the bake's and the plugin's unit tests; the new trace `traces/3d-random.json`, written by the battle core, a replay of it on the battle core alone, and its cue log. Before that: a census of every row with a `PrefabAsset` against the bake's gates, using the bake's own functions. The bake, twice, into scratch space outside the repository, with the same output both times. The bake's and the plugin's unit tests. The new trace, written by the battle core, and a replay of it on the battle core alone. The new trace's cue log. **Not run here:** the plugin's GL path, any render, any scene hash. Renders and scene hashes belong to the staging validation ([`../staging.md`](../staging.md)), whose `renderForms3d`, `renderRandom3d` and new `renderSequences3d` gates are the first runs of these actors through GL.

## Every 3D form against the bake

The census ran `prefab_parts`, `asm_states` and then the whole per-actor bake over each row a 3D form reaches (`actor3d-101`). A form is drawn only when every 3D row it shows as a troop passes, and the battle's state picks its ASM states without a choice the API does not tell.

### Drawn now

In order of how little each needed beyond the first slice:

| Form | Rows drawn | Beyond the first slice | What is not drawn of it |
|---|---|---|---|
| Electro Giant, evolved | `ElectroGiant_EV1` | Only the face rule. One mesh; `Idle`, `Walk`, `Attack` (`action_frame` 15) and `Deploy`, all `AnimClip` | `Deploy`'s `Effect`. Its 2D parts (`SpawnEffect` `vfx_electrogiant_evo_deploy`, `DeathEffect`, the reflect) do not play (`3d-2d-parts`) |
| Ice Wizard, hero | `IceWizardHero`, `IceWizardHeroFloatingCube` | Several meshes: the wizard's body and eyes (2 materials), and six ice chunks (1 material) | `Attack`'s `Audio`; every chunk state's `Effect`. Its shot `IceWizardHeroProjectile` and its 2D effects stay stand-ins (`3d-2d-parts`) |
| Valkyrie, hero | `ValkyrieHero` | Several meshes: weapon, body, eyes (2 materials) | Its ability states `SkillLoop` and `Custom1` are never chosen (below); `Attack`'s `Effect` and `Audio`; its 2D parts |
| Tombstone, hero | `TombstoneHeroSkeleton` | Several meshes: weapon and body (1 material) | The Tombstone itself (`TombstoneHero`, a building whose prefab holds no model) and `TombstoneHero_Monster_Passive` stay stand-ins. Its tomb's model is `TombstoneHero_visual_dummy` (then `TombstoneHero_broken_visual_dummy`), a character the battle shows as a building, whose `Idle` is a `Random`: the plugin draws only troops in 3D, so it stays a stand-in (#66), and the census of `actor3d-101` did not list it; `TombstoneHero_Monster_Active` bakes, but no trace reaches it |
| Ronin | `Ronin` | `Attack` is a `Random` state over `Attack_01` and `Attack_02`. Three meshes (two weapons and the body), 1 material | Its ability state `Custom1` (a `Random` over the deflect clips) is baked but never chosen; every `Audio` and `Effect` event; its 2D parts |
| Goblins, hero | `GoblinHero`, `GoblinHero_Base`, `Goblin_dummy` | `Attack` is a `Random` state over `Attack01` and `Attack02`. Three parts (the weapon and two of the body's mesh), 2 materials (`main`, `eye`); `Goblin_dummy` is the unarmoured model on the same clips. No trace reaches `GoblinHero_Base` (a clone) or `Goblin_dummy` (the ability's second wave) | The flag the last goblin leaves (`GoblinHero_Flag_Building`, a building whose rig has no left and right joints) stays a stand-in (#66); `Deploy`'s `Audio`; its 2D parts |
| Giant, evolved | `Giant_EV1` | Its `AttackSequence` 0 to 3 picks `Attack` to `Attack4` ([below](#attack-sequences)); `Attack2` is `Attack`'s clip again with its own events. One mesh | `Attack2` to `Attack4`'s `Effect` and `Audio` events, among them the rage punches' effects (the fourth's `DamageEffect` `vfx_giant_evo_rage_explosion` is the battle's, under `3d-2d-parts`); every other `Audio`; its 2D parts |
| Berserker, hero | `BerserkerHero`, `BerserkerHero_BearForm` | Its `AttackSequence` 0 to 2 picks `Attack` to `Attack3`, each its own clip. Four parts (two weapons, eyes, body), 2 materials | Every `Audio` event; no `Deploy` state (it shows `Idle`, the default); its 2D parts |
| Bowler, hero | `BowlerHero` | Its `AttackSequence` 0 to 2 picks `Attack` (the bowl) and the ability's `Attack2` and `Attack3`; the boulder (`Weapon_LOD1`) is hidden by each attack's `HideMesh` ([Hidden meshes](#hidden-meshes-known-for-the-data-approximated-for-the-frames)). Three parts, 2 materials | Its three projectiles stay stand-ins (#66); `Attack2`'s and `Skill`'s `Audio`; no `Deploy` state; its 2D parts |

Each new actor's row, prefab and ASM, as baked:

| Row | Model node scale | Clips (frames at 30 fps) | Default state | Its `Loop`s |
|---|---|---|---|---|
| `ElectroGiant_EV1` | 0.67 | idle 61, walk 42, attack 43, deploy 30 | `Idle` | `Walk` only |
| `IceWizardHero` | 0.87 | idle 60, walk 25, attack 41 | `Idle` | `Walk` only |
| `IceWizardHeroFloatingCube` | 0.83 | idle 60, walk 25, attack 41, and three ability clips | `Idle` | `Walk` only |
| `ValkyrieHero` | 0.74 | idle 60, walk 22, attack 33, run 20, ability attack 15 | `Idle` | `Walk`, `SkillLoop`, `Custom1` |
| `TombstoneHeroSkeleton` | 0.47, at (0.025, 0.008, 0) | idle 50, walk 25, attack 30 | `Idle` | `Walk` only |
| `Ronin` | 0.8 | idle 38, walk 30, attack01 34, attack02 34, deflect02 22, deflect03 29 | `Idle` | `Walk` only |
| `GoblinHero`, `GoblinHero_Base`, `Goblin_dummy` | 1.0, at (0, 0.147, 0) | idle 35, walk 22, attack01 32, attack02 32, drop 34 | `Idle` | `Walk` only |
| `Giant_EV1` | 0.85, at (0, -0.098, 0) | idle 50, walk 52, attack01 43, attack02 43, attack03 32, deploy 30 | `Idle` | `Walk` only |
| `BerserkerHero` | 1.1 | idle 60, walk 24, attack01 15, attack02 15, attack03 19, bear skill 34 | `Idle` | `Walk` only |
| `BerserkerHero_BearForm` | 1.1 | bear idle 60, walk 22, attack01 16, attack02 16, attack03 22, skill 34 | `Idle` | `Walk` only |
| `BowlerHero` | 0.68 | basic idle 40, walk01 38, normal attack 41, ability attack 02 32, ability attack 01 38, ability 63 | `Idle` | `Walk` only |

**The evolved Electro Giant falls from the sky.** Its `Deploy` clip reaches 15.7 model units above its origin, so its offscreen image is sized for that on every frame and has fewer pixels for its body than its idle size would need. The scale it is drawn at is unchanged. Giant_EV1's deploy clip does the same (14.3).

### Not drawn: what each still needs

| Form | 3D rows | Refused or left out for | Issue |
|---|---|---|---|
| Knight, hero | `KnightHero` | `Idle`, `Walk`, `Attack` and `Deploy` are `Selector`s on `EquipState` (no shield or shield, each attack a `Random` beneath), which nothing read is known to set ([below](#selector)) | [#62](https://github.com/timtruthful/crforge-render/issues/62) |
| Dark Prince, hero | `DarkPrinceHero`, `_Walking`, `_Mount` | `Idle`, `Walk`, `Attack` and `Skill` are `Selector`s on `EquipState`, which nothing read is known to set; behind them, most of its `_NoShield` states hide the shield for the whole state, which now bakes, but `Skill_NoShield` and the mounted `Dash` states hide it from before their clips' start, which the bake refuses ([Hidden meshes](#hidden-meshes-known-from-client-code-approximated-for-16635)); the mount bakes, but its `Charge` and `Dash` states are not chosen | #62, [#65](https://github.com/timtruthful/crforge-render/issues/65), #66 |
| Electro Wizard, hero | `ElectroWizardHero` | `Idle` and `Walk` are `Selector`s on `PropState`, which the battle sets and crforge does not carry | #62, [#86](https://github.com/timtruthful/crforge-render/issues/86) |
| Angry Barbarians, evolved | `AngryBarbarian_EV1`, `AngryBarbarian_EV1_2` (the card's second barbarian, missing from the first census) and the projectile | `Idle`, `Walk` and `Attack` are `Selector`s on `PropState`, as the Electro Wizard's. Its `Attack2` hide (`weapon2_lod1`, frames 14 to 31) would now bake. The projectile's model node is turned | #62, #86, #65, #66 |
| Elite Archer, hero | `EliteArcherHero`, `_Dummy` | Its override (the eyes) resolves; then `Attack` and `Attack2` hide the arrow from frame 17 until the state changes, which the client carries into the attack's next entry and the bake refuses; the dummy's model node is turned | #65, #66 |
| Giant, hero | `GiantHero` | Its override sets a normal map and no diffuse texture. The client lays it over the embedded material (#87), so it now passes with the body's own diffuse; the row is not among the bake's rows, and whether it then bakes, and a trace that plays it, are not done | [#64](https://github.com/timtruthful/crforge-render/issues/64) |
| Musketeer, hero | `MusketeerHero`, `MusketeerTurret` | Its override (`mat_hero_musketeer_lod1` on the weapon and body) sets a normal map and no diffuse, and now passes as the Giant's; the row is not among the bake's rows; the turret's model node is turned | #64, #66 |
| Wizard, hero | `WizardHero`, `WizardHero_air` | `WizardHero` bakes, its wings drawn with their `vfx_mask2` effect materials ([The hero Wizard's wings](#the-hero-wizards-wings), #72); `traces/3d-wings.json` plays it on the ground ([The hero Wizard's trace](#the-hero-wizards-trace)), and staging's `renderWings3d` is its first render. `WizardHero_air`'s model node is turned, so the form, which flies, is still a stand-in on the ground (`3d-forms`) | #66, [#72](https://github.com/timtruthful/crforge-render/issues/72) |
| Mini P.E.K.K.A, hero | `MiniPekkaHero` | Its override (all four meshes) sets a normal map and no diffuse, and now passes as the Giant's; the row is not among the bake's rows | #64 |
| Ice Golemite, hero | `IceGolemiteHero` | Its override sets a normal map and no diffuse, and now passes as the Giant's; the row is not among the bake's rows. Its `Attack` is a `Random` over clips, which now bakes | #64 |
| Balloon, hero | `BalloonHero`, `SkeletonTrooper`, its bomb and projectile | The balloon's model node is turned, and its override (the pilot) sets rim light and no diffuse, which now passes with the pilot's own diffuse; a 3D flyer still on the ground; the skeleton trooper's `Deploy` hides the wings for the whole state, which now passes, but it is not among the bake's rows; the bomb and projectile have turned model nodes | #66, #64, #65 |
| Barbarian Barrel, hero | `BarbLogBarbarianHero`, `_Naked`, its projectiles | Both overrides (the eyes) resolve. `BarbLogBarbarianHeroNaked` bakes; `BarbLogBarbarianHero`'s `Idle`, `Attack` and `Walk` are `Selector`s on `PropState` (#86). The barrel projectiles pass the gates, but the plugin draws only troops as 3D actors | #62, #86, #66 |
| Mega Minion, hero | `MegaMinionHero` | Bakes, but its `Attack` marks `action_frame1`, not `action_frame`, so the attack cannot be timed by the established rule; its `Warp` has a marker with no frame (`actor3d-106`). A 3D flyer still on the ground | #66 |
| Mirror, evolved | none: a spell | Its only art is `evo_prefab_mirror_battle`; how the client shows it is not read | #66 |

`MinionGiant` is the first slice's. With the nine drawn here, 10 of the 24 forms draw in 3D (the Tombstone only its skeletons, the Goblins without their flag, the Bowler without its projectiles, whose siege projectile has five model nodes, #66), and the other 14 are stand-ins (`3d-forms`, `3d-remaining`).

## Random, Selector and Sequence states

Read in client 16.402.20 (`actor3d-113` to `actor3d-116`), so each rule is approximated for 16.635. The ASM keeps four kinds of state with sub-states, each a list of other states by name: `Random`, `Sequence`, `Selector` and `AbilitySpeedSelector` (no ASM of a row with a prefab uses the last).

### Random

- **What it draws from (Known, code).** On entry, one entry of its `SubStates` list, from the client's one global generator (`x * 0x15a4e35 + 1`), the same that picks idle breaks and run variants ([`event-emission.md`](event-emission.md), "Presentation randomness"). Its seed is not read.
- **Its weights (Known, code).** The data has no weights. The list is kept as written, repeats included, and the draw is an index: `(int)(bits * (n - 1) / 32767 + 0.5)` from 15 random bits. So with two entries each is drawn half the time. With three, rounding makes the first and last a quarter each and the middle a half: the Ronin's `Custom1` (`Deflect_03`, `Deflect_02`, `Deflect_03`) shows each deflect half the time.
- **When it draws again (Known, code).** The battle gives the 3D actor's ASM a state and a frame on every update. A state that does not loop is entered again when that frame goes back, and so a `Random` draws again. In an attack the frame goes back once a hit, when the follow-through gives way to the next wind-up. A `Random` with `Loop` draws again each time its entry ends, never the same index twice running; none reached here has `Loop`.
- **What the plugin does.** Each entity draws from its own trace-seeded stream (W-13, `visual-random`), with the client's odds: one draw on entering the state, and in an attack one a hit, shown from that hit's wind-up through its follow-through. Each entry keeps its own clip and `action_frame` (the Ronin's 11 and 10, the Goblins' 14 and 13), timed by the first slice's attack rule (`3d-attack`). **The draws are not the client's,** whose generator is shared and whose seed is unknown, so only the odds match. The bake refuses a `Random` with `Loop` or over anything but clips. An entry's `BaseSpeed` (the Ronin's `Attack_01` has 1.3) is not applied, as no state's is: the attack is timed to the battle's attack timer.

### Selector

- **What it selects on (Known, code).** An int parameter of the actor's ASM, `Parameter`, by index into the remapping's `AnimationParams`: 0 `EquipState` (`Origin` 0, `Shield` 1, `Prop` 2), 1 `MountState` (`Unmounted` 0, `Mounted` 1, set to 1 at first), 2 `PropState` (`Origin` 0, `Prop` 1 to `Prop3` 3). Every parameter starts at its `DefaultValue`, 0 where none is given. The Selector enters the first entry whose `SwitchValues` value equals the parameter, or entry 0 when none does, and changes entry as soon as the value changes.
- **Who sets the value (Known, code and data).** By name, from three places: the battle's logic action `ActionSetAnimationModifier`, the client's mount code (a parameter set to 1 while a prefab's mount point has its rider, and 0 when it has none, named by a string whose text was not found: `MountState` by its meaning, but not read), and one more client path that sets `PropState` to 1 under conditions not read.
- **`PropState` (the hero Electro Wizard, the evolved Angry Barbarians and the hero Barbarian Barrel's barbarian).** Set by their rows' `ActionSetAnimationModifier`, every 50 ms, from a unit tag or a battle variable. crforge treats the action as inert, and the presentation API reports no parameter, so the renderer cannot know it. Deriving it from tags would re-do the battle's logic. A tracked gap: [#86](https://github.com/timtruthful/crforge-render/issues/86).
- **`EquipState` (the hero Knight and hero Dark Prince).** No 16.635 row sets it, and no 16.402.20 code was found that sets it by that name. The mount code's parameter, whose name was not found, could be it: the Dark Prince's prefab has a mount point with a rider, the Knight's none. Or 16.635 code may set it from something such as the shield, which the hero Knight's row gains through its ability. **Not established**, so both stay stand-ins: #62 stays open for it.

### Sequence

**How it chains (Known, code).** It enters its first entry, then each next one as the last ends; past the end, with `Loop` it starts again, without it the state has ended. Its length is the sum of its entries'. All eleven `Sequence`s in the ASMs of rows with a prefab are, or sit under, a `Victory` state (the hero Goblins', Giant's, Ice Golemite's, Mini P.E.K.K.A's, Musketeer's and Wizard's), which no battle state reaches, so none is baked.

## The rules added

### Several meshes (Known)

On every hero model the census converted, the meshes are each on their own node, on the one skin, and every primitive names the same position, normal, texture coordinate, joint and weight accessors: one vertex set, with each mesh's triangles a separate index list and material (`actor3d-102`). The Ice Wizard's body and eyes, for example, are 4,844 and 80 triangles over 4,324 shared vertices.

So the bake reads the vertices once, and keeps each primitive's indices as a part with its mesh node's name and its material. The plugin poses the one vertex set as before and draws each part with its material's diffuse texture. A model whose meshes do not share their vertices, or with a mesh off the skin, is refused.

Every part is shown, except where an ASM state's `HideMesh` event hides it (below). No baked actor's prefab has a `Geometries` entry, and only BowlerHero (baked since #108) has a reachable state with a `HideMesh` event (its Attack, Attack2 and Attack3 hide the boulder between both frames), so every other drawn actor shows every part on every frame (Believed that nothing else hides a mesh: no other code that hides one was looked for).

**Materials.** Each part's material is `uber_pbr` with `blendMode` 4, as MinionGiant's is. Blend mode 4 is `opaque`: client 16.402.20 reads a material's `blendMode` name into `premultiplied` 0, `additive` 1, `multiply` 2, `screen` 3, `opaque` 4, `alpha` 5 and `additive_alpha` 6, and takes 4 for a name it does not know (`FUN_0140c024`, called by the model reader `FUN_013fa660`; approximated for 16.635). It is drawn opaque, as the first actor was, and a material with another blend mode is refused (`actor3d-105`). The eyes' material sets `ambientIntensity` 0 and `directRadianceStrength` 0.1, values the stand-in shading does not apply, so the glowing eyes are lit like skin (`3d-shading`).

### Facing (Believed)

The first slice read the front from `head_s` to `uplip_a_s`. Of the rigs converted here, only MinionGiant has `uplip_a_s`. So the front is now read from the rest pose: the character's right is the mean of each `R_x` joint minus its `L_x` on the ground, and its front is up times its right (`actor3d-103`).

- On all 14 rigs the census converted, every pair lies within the 1 degree the bake allows (on the eight first measured, to 0.1 degree), with 3 to 33 pairs a rig, and the front is the model's -y.
- On MinionGiant it agrees with the lip rule: -y.
- The rig is taken to name the character's own left and right. That is a rigging convention, not read from the game.

The bake refuses a rig with no pair, or a pair more than 1 degree off the others. MinionGiant's front was read as (0.0000022, -1) by the lip and is now exactly (0, -1). Its yaw moves by about 0.0001 degree, so its scene hash may move when staging regenerates it.

### Hidden meshes (Known from client code, approximated for 16.635)

An ASM state's `HideMesh` event names geometries and, on most battle ASMs, the frames it hides them between. BowlerHero's `Attack`, for one: `{"Event":"HideMesh","GeometryNames":["Weapon_LOD1"],"HideMesh":true,"HasEndFrame":true,"EndFrame":35,"Frame":19}`, with `action_frame` also 19, so the boulder leaves the hand at the release (`actor3d-108`).

**What the client does (read in 16.402.20, issue #87; `actor3d-121`).** The event's fields are `Frame` (a float the data leaves out where it is 0, as it leaves out every default), `NotLooped`, `GeometryNames`, `HideMesh`, `EndFrame` and `HasEndFrame`. An `AnimClip` state checks each event against its clip's frame on every update, frame by frame of the clip whatever the state's `BaseSpeed`:

- When the frame passes `Frame` (the last frame was before it, this one is at or past it; on entering the state, an event at the clip's first frame fires at once), each named part is set to show if `HideMesh` is false and to hide if it is true. A hide is recorded.
- `EndFrame` counts only with `HasEndFrame`. When the frame passes it, a recorded hide is undone: the part shows again from that frame on, so `EndFrame` is the first frame shown.
- When the actor changes to another state, every hide still recorded is undone. Entering the same state again, as each hit of an attack does (`actor3d-114`), does not undo it.

So a hide with both frames hides its part from `Frame` up to, not including, `EndFrame`. A hide with no end frame hides it from `Frame` until the actor leaves the state, through any number of entries of that state.

- **The bake** takes each event as one hide for each geometry it names, on the state's clip's frames as the markers are:
    - with an end frame, `from` the event's `Frame` (0 where absent) `to` its `EndFrame`;
    - with none, at the clip's first frame (`Frame` absent or equal to the state's `StartFrame`), for the whole state: `from` 0 `to` the clip's frame count. That is the client's rule exactly: the part is hidden on every frame of the state, every time it is entered, and shown once the actor is in another state. `SkeletonTrooper`'s `Deploy` hides its wings so (Known from code, approximated).
    - The name must be exactly one part's name, and `to` must not pass the clip's end, or the actor is refused.
- **The names are the parts' names.** The bake keeps one part per mesh, named by its node. On the three models with framed hides that convert (`BowlerHero`'s `Weapon_LOD1`, `Eye_LOD1`, `Bowler_LOD1`; `AngryBarbarian_EV1`'s `weapon2_lod1`, `weapon1_lod1`, `elitebarbarians_lod1`; `SkeletonTrooper`'s four), every name an event gives is one part's name, letter for letter (Known). The client resolves the names by name too.
- **The plugin** skips a part's triangles on the frames it is hidden. Which frame shows is already in the scene's text, so the scene hash holds this too.
- **The frames are approximated** only for the version: the rule is 16.402.20's, and the data 16.635's. The client's frame is continuous and the plugin's a whole clip frame, so a part hides on the first drawn frame at or past `Frame` in both.
- **Still refused, and why** (tracked gap, #65):
    - an event with no end frame that hides later than the clip's first frame. The client keeps the part hidden into the state's next entry, so on the second hit of `EliteArcherHero`'s `Attack` the arrow is hidden from frame 0, not 17. A hide by the clip's frames cannot say that; the plugin would have to carry it from one entry of a state to the next. This holds back `EliteArcherHero` (`Attack`, `Attack2`: from frame 17), and, behind their other gates, the hero Balloon's death bomb's `Idle` (from 75) and the evolved Mirror's `Deploy` (from 26, on `asm_evo_mirror`, not a `_battle` ASM).
    - an event with no end frame whose `Frame` is before the state's `StartFrame` (the Dark Prince's `Skill_NoShield`, no frame in a clip starting at 10, and the mounted one's four `Dash` states, at 11). The client fires it on the state's first update rather than on entering it, and whether a frame is drawn between the two is not read, so it is refused rather than placed. The Dark Prince's other `_NoShield` states (`Idle`, `Walk`, `Attack`, on foot and mounted, at the clip's first frame) and the mounted `Charge_NoShield` (frame 9 in a clip starting at 9) pass as whole-state hides.
    - an event whose `HideMesh` is not true (it shows its parts; only collection ASMs have them, which no battle state reaches), or that names no geometry, or whose end frame is not after its start.
- **An event in a state the battle cannot reach is left alone**, as every other event there is: the Dark Prince's `_NoShield` states are reached only through its `Selector` (#62).

Of the 40 `HideMesh` events in the package, 22 are on battle ASMs (named `_battle`). 5 of those have both frames: BowlerHero's three, `AngryBarbarian_EV1`'s `Attack2` and `BalloonHero`'s `Attack` (`weapon_lod1` and `weapon_fx_s`, 22 to 40; the balloon is refused for its turned model node first). 8 hide at their clip's first frame with no end and pass as whole-state hides: `SkeletonTrooper`'s `Deploy`, and seven of the Dark Prince's `_NoShield` states. 3 hide later with no end (the Elite Archer's two, the death bomb's), and 6 have no frame in a clip that starts later (the Dark Prince's), all refused as above.

`BowlerHero` is the first drawn actor with hides, since its attack sequence is drawn (#63): each of its three attacks hides the boulder from its `action_frame`. `AngryBarbarian_EV1` is still held back by its `Selector` (#62). `SkeletonTrooper` now passes the hide gate but is not among the bake's rows; it is part of the hero Balloon's form, whose balloon is refused (#66).

### Gates added

- **A material override is refused** (`actor3d-104`). A prefab's model component can list `Geometries`, each with a `MaterialOverride` `.rmat`; drawing the model's embedded material instead would draw a material the game does not. The first slice did not check this; no baked actor has one, so nothing drawn was wrong. Since #64 the override is resolved instead, and refused only for what it resolves to ([Material overrides](#material-overrides)).
- **A marker with no frame** is listed as not baked instead of stopping the bake (`actor3d-106`).

### Choosing the state, and what it leaves out

States are chosen by the first slice's rule (`3d-state`), with `Random` states resolved as above: the battle's state to a 2D slot, the slot through the remapping, and a missing state falls back to the default.

- **The evolved Electro Giant shows `Deploy` while deploying**, the first baked actor that has one.
- **An attack of a row drawn by its attack sequence shows its step's state** ([Attack sequences](#attack-sequences)), not always `Attack`; the scene names it (`Attack2`).
- **A `Random` state shows one of its entries,** drawn as above; the scene names the entry (`Attack_01`), not the `Random` state.
- **Ability states are never shown.** Valkyrie's `SkillLoop` (slot 16) and `Custom1` (24), and the ice chunks' `Custom1` to `Custom3`, are reached by slots the battle's state never names. `CASTING` maps to slot 12, `Skill`, which these lack, so a casting hero shows its default. The forms' trace uses no ability, so it shows none of this (#66). The hero Berserker and the hero Bowler do have a `Skill` state, and the attack sequences' trace casts both abilities, so it is the first to reach `Skill` through this mapping; that the client shows `Skill` while a hero casts is as Believed as the rest of the state rule (`3d-state`).
- **Both `Idle` and `Walk` loop as their ASM says.** Every new actor's `Idle` but `WizardHero`'s (baked since #72) has no `Loop`, as MinionGiant's, so it plays once and holds its last frame (`3d-idle-loop`). `WizardHero`'s and `MiniPekkaHero`'s `Idle` do say `Loop`, and `WizardHero`'s loops. That shows the flag is set where the authors meant it to loop, but it does not say what the client does without it.

## Attack sequences

Issue #63. Read in client 16.402.20 (`actor3d-118`, `actor3d-119`), so the rule is approximated for 16.635. The battle's side is crforge's: the sequence index the API tells is the one its targeting holds, moved by the battle's own rules and actions (the Bowler's `ActionSetAttackSequenceIndex` on starting an attack, the Berserker's berserk, the evolved Giant's rage). The renderer only shows it.

- **Which state an index picks (Known, code).** The client's character graphics update, in the attacking branch, reads the row's `AttackSequence` list at the battle's index and takes AnimState slot 5 + that entry when it is 1 to 3, and the attack's own slot 2 otherwise. Through the remapping, slots 2, 6, 7 and 8 are `Attack`, `Attack2`, `Attack3` and `Attack4`. On all four rows the list is 0, 1, 2 (and 3), so step n shows the (n + 1)th attack. **That a 3D actor's ASM state is picked by this slot is Believed, not read:** the code read is W-05's character graphics update, which picks the clip slot for every character (its message for a slot with nothing, "Do not have animator for animation state %d", names the slots animation states, but `UseAnimator` is set on 484 rows, almost all 2D, so it does not mark a 3D path). Where the 3D actor's state comes from is not read (`actor3d-114`); the plugin's whole state rule already rests on the remapping's `AnimState` being this slot (`3d-state`, `event-emission-005`).
- **When it applies (Known, code; the 3D condition Believed).** Only for a row with an `AttackStateCount` under 2, more than one `AttackSequence` entry, and an animation at slot 6 or 7. A row with `AttackStateCount` 2 or more takes another branch, by cycle count, and a row with `ResetHitTimerWhenNoTarget` another way of switching; neither is drawn, and the bake refuses such a row rather than draw it by this rule (no 3D form has either). For a 3D actor, "an animation at slot 6 or 7" is taken to mean its ASM has the state the remapping names there (Believed: how the client builds a 3D actor's per-slot table is not read). A row without the list, as every earlier actor, shows `Attack` whatever the index.
- **When the state shown changes (Known, code).** The client holds the step it shows. **A correction (#105):** this said the step was kept across states and never reset, and that the plugin starts it at 0 (Believed). The client in fact lets go of it on any update outside an attack, setting it to -1 ([`attack-clips.md`](attack-clips.md), `attack-clips-003`). While none is held, it reads the step list outside its bounds (`attack-clips-004`). While attacking, when the battle's index differs, it times the battle's step's clip on the attack timer within its cycle (`t mod HitSpeed`), as a first attack is timed (`3d-attack`); once that gives a frame past 0, that is once the new clip's wind-up has begun, it shows the new step. Until then it shows the step before, on the whole timer, through its follow-through and rest frame. With different `action_frame`s the step before may already be winding up when it gives way.
- **What the plugin does.** Exactly that, once a tick: each actor holds its shown step and lets it go outside an attack. While none is held, it draws the battle's step, the first step's when the battle tells none; the client's slot there is not established. In a first cycle that is the clip's rest frame until the wind-up takes the step. The bake writes the row's `AttackSequence` into the actor, only for a row the rule applies to, so the earlier actors' bytes are unchanged. Every step's state must be a baked clip state with an `action_frame`, or the bake (and the plugin) refuses the actor. An index outside the list, or none, leaves the shown step as it is (the client would report it as an error).

What it leaves out, each tracked:

- **The timer is the battle's, told** (`attack-timer`, `w22-attack-timer`): the plugin times every attack frame, and so the switch, by the attack timer the frame tells, so a retarget or a speed change is followed. A start delay, which the client also adds to the timer in this branch, is not added. The Bowler's ability steps have `HitSpeedMultiplier` 130, by which the battle's timer steps 65 ms a tick on them instead of 50 (crforge's `AttackTimerAdvance`); the told timer follows. Between ticks, the client interpolates the timer, and checks that the switch does not cross a cycle; the plugin draws ticks.
- **No trace plays the evolved Giant.** crforge's battle core refuses its row, so no battle can play it ([The attack sequences' trace](#the-attack-sequences-trace); `attack-sequences`, [#104](https://github.com/timtruthful/crforge-render/issues/104)). The hero Berserker and the hero Bowler have a trace, `traces/3d-sequences.json`, whose render and scene hash are staging's.
- **The 2D roster** now picks its attack clips by the same branch, read in full for #105 ([`attack-clips.md`](attack-clips.md)). Its frame rules for a mode other than `None` and for `VisualHitSpeed`, read there, are not used here either; none of these four rows has either.
- **The hero Berserker's change of form.** Its ability changes the unit's row to `BerserkerHero_BearForm` and back; the plugin keeps the unit's shown step and state through the change. Whether the client makes the graphic anew, and so starts it at step 0, is not read.
- **The ASM events of the new attacks** (`Effect`, `Audio`) are not played, as no ASM event is (`3d-2d-parts`).

## Material overrides

Issue #64. A battle prefab's model component can list `Geometries`, each naming one of the model's meshes and the `MaterialOverride` `.rmat` laid over the material embedded in the model. Ten rows the 3D forms reach have one. The bake now resolves each override and draws it where the result is established, and refuses it, naming why, where it is not (`actor3d-111`).

**What a `.rmat` holds (Known; from client code since #72).** A FlatBuffer with no schema in the package, read by client 16.402.20's parser `FUN_013c5bac` ([The hero Wizard's wings](#the-hero-wizards-wings), `actor3d-125`). Its root holds the parent `.rmat`'s path, a list of variables, the shader name (read only from a `.rmat` with no parent, so only a chain's last names one) and field 6, the blend mode. Each variable has a name, a type and a value: a float, a vector of 2 to 4 floats, a texture (its path, empty where a base material only declares the slot, `actor3d-109`, and two sampler numbers) or a bool. A value the table leaves out is 0. Read from all 1,900 `.rmat` files: every chain is one to three files long. `sc3d/shared/materials/base_pbr.rmat` names `uber_pbr` and declares every texture slot empty, and the heroes' overrides are its children. Field 6 is 5 or 6 on almost every effect material, and unset on 177 of the 186 `uber_pbr` ones; unset, the parser turns blending off. (Until #72 this was Believed, by matching the numbers to the glTF blend-mode names; that match was wrong for 3, 4 and unset, as the wings' section corrects.) The 9 `uber_pbr` materials that set it are glass, bubbles, masks and an invisible material, and the bake still refuses an `uber_pbr` override that states it, since the plugin draws `uber_pbr` opaque only. Tracked gap: these 9 would be refused as overrides: `sc3d/characters/archerqueen/materials/mat_archerqueen_invisible` (3, premultiplied), `sc3d/characters/hero/hero_berserker/mat_hero_berserker_bear_mask` and `mat_hero_berserker_bear_mask_lod1` (5, alpha), `sc3d/external_lookdev/test/mat_test2` (5), `sc3d/props/elixir_pump/materials/mat_prop_elixir_pump` and `mat_prop_elixir_pump_glass` (5), `sc3d/rulers/loong/default/materials/mat_bubble`, `mat_glass` and `mat_glass2` (6, additive alpha). No 3D-form row names one of them as an override today. The hero Wizard's wings (`mat_wizard_hero_wings_inner` 6, `mat_wizard_hero_wings` 5) are `vfx_mask2` effect materials, now drawn with their blend modes (#72).

**Which mesh (Known from client code).** `GeomIndex` (absent for 0) is the mesh's index in the model, and `Name` is that mesh's node. On all 18 entries both agree. Client 16.402.20 applies each override by `GeomIndex` alone (`FUN_008e9420`), so `Name` does not choose the mesh. The bake still refuses an entry where they disagree, as a check on its reading of the model (`actor3d-110`).

**What the client does (read in 16.402.20, #87; `actor3d-122`).** For each `Geometries` entry whose `MaterialOverride` is a material, the model component sets it on mesh `GeomIndex` (`FUN_008e9420`, `FUN_008beb14`):

- If the material's shader is `uber_pbr` or `toon`, it makes an instance of the override and lays it over the mesh's embedded material (`FUN_008bef24`). For each of the override's variables that the embedded material also has with the same type:
    - a texture the override leaves empty takes the embedded one;
    - any other value takes the embedded one where the override's value equals a fixed 16-byte block (`0x01b36580`). That block is in zero-filled data and no code writing it was found, so it is believed to be zero: an unset value.
- Any other shader's material is used as it is, with nothing taken from the embedded one.
- The one instance is set on every primitive of the mesh, laid over the embedded material of its first primitive.

So an override **is laid over** the embedded material, not a replacement for it (Known from code, approximated for 16.635). Which shader name the client checks for a child `.rmat` that names none, its parent's or none, is not read; the bake takes the chain's, as below (Believed).

**The rule.** Follow the override through its parents: the shader is the one the chain names, and each texture slot and each other value is taken from the nearest `.rmat` that states it (Believed for the shader; the parser builds a child over its base material, `actor3d-125`). An `uber_pbr` override is drawn only when no `.rmat` on the chain states field 6. A `vfx_mask2` override is drawn with its own field 6, which must be 5 or 6 ([The hero Wizard's wings](#the-hero-wizards-wings)). Any other shader is refused. Its texture slots are laid over the embedded material's as the client does: each slot the chain gives a path keeps it, and each other takes the embedded one. The part is drawn with the resulting diffuse texture, as an embedded material is; one with none from either is refused. A mesh overridden by one `.rmat` is one material per embedded material it is laid over. The stand-in shading draws only the diffuse, so only the texture overlay changes what is drawn; the values laid over are not applied (`3d-shading`).

| Row | Overrides (geometry) | Resolves to | Now |
|---|---|---|---|
| `EliteArcherHero` | `Eye_LOD1` (3): `mat_heroes_glowy_eyes` | `uber_pbr`, diffuse `chr_hero_glowy_eye_diff.ktx` | Bakes; held back by `HideMesh` (#65) |
| `BarbLogBarbarianHeroNaked` | `Eye_LOD1` (2): `mat_heroes_glowy_eyes_pupils` | `uber_pbr`, diffuse `chr_hero_glowy_eye_pupil_diff.ktx` | Bakes; not drawn, because its form's other barbarian is refused |
| `BarbLogBarbarianHero` | the same | the same | `Idle` is a `Selector` (#62) |
| `GiantHero` | `Main_LOD1` (0): `mat_hero_giant_lod1` | `uber_pbr`, only `normalTex` `chr_basic_eye_n.ktx` | Passes, with the body's own diffuse (#87); not among the bake's rows |
| `MusketeerHero` | `weapon_LOD1` (0), `main_LOD1` (1): `mat_hero_musketeer_lod1` | the same as the Giant's | Passes, as the Giant's; not among the bake's rows |
| `MiniPekkaHero` | all four meshes: `mat_hero_minipekka_lod1` | the same | Passes, as the Giant's; not among the bake's rows |
| `IceGolemiteHero` | `Icegolem__LOD1` (0): `mat_override_normal_map` | the same | Passes, as the Giant's; not among the bake's rows |
| `BalloonHero` | `pilot_lod1` (1): `mat_rimlight_heroes_collection_fixed_rotation` | `uber_pbr`, rim light values, no texture | Refused for its turned model node (#66); the override itself passes, with the pilot mesh's own diffuse |
| `WizardHero`, `WizardHero_air` | `wings_LOD1` (0), `innerWing_LOD1` (1): the wing materials; `Eye_LOD1` (3): `mat_heroes_glowy_eyes` | wings: `vfx_mask2`, blend modes 6 and 5; eyes: `uber_pbr`, diffuse `chr_hero_glowy_eye_diff.ktx` | `WizardHero` bakes, its wings drawn as effect materials ([#72](https://github.com/timtruthful/crforge-render/issues/72)); no trace plays it. The flying one's model node is turned (#66) |

Four of the overrides carry only one texture, `chr_basic_eye_n.ktx`. Through the untested vkFormat 165 decode, it is one value, 127, in every channel and pixel: a neutral normal map laid over the body's own material, as the client's rule has it. Whether each of these rows then bakes was not run: they are not among the bake's rows, and each form has its own other gaps (the findings' form table).

**What did not change.** No actor the bake draws has an override. The whole bake, run before and after this change into scratch space, gives the same outputs and the same lock, byte for byte (measured on the base before the `HideMesh` change, #73; the resolution adds nothing to an actor without overrides). No new row is drawn, so no form, no trace and no cue log changes.

## The hero Wizard's wings

Issue #72. The hero Wizard's battle prefabs (`WizardHero`, `WizardHero_air`) override two of the model's four meshes with effect materials. Mesh 0, `wings_LOD1`, takes `mat_wizard_hero_wings_inner`, and mesh 1, `innerWing_LOD1`, takes `mat_wizard_hero_wings`; the names cross over, as the prefab gives them. Both have the parent `sc3d/shared/materials/vfx_mask2_base.rmat`, which names the shader `vfx_mask2`. **`WizardHero` now bakes and draws its wings with the game's own shader sums and blend modes** (`actor3d-125` to `actor3d-127`). `traces/3d-wings.json` plays it on the ground ([The hero Wizard's trace](#the-hero-wizards-trace), #127), for staging's `renderWings3d` gate; one render of it was looked at for #127. `WizardHero_air` is still refused for its turned model node (#66), so the form is still listed as not drawn.

**Field 6 is the blend mode (Known from code, approximated for 16.635).** The `.rmat` parser was found: `FUN_013c5bac`, which reports `Could not find base material "%s".` (`actor3d-125`). It reads the root table as the bake does. With a parent (field 1), it builds the material over that base material. Without one, it takes the shader named in field 5. Field 6 is a `uint32`. Below 7, the parser maps it through five tables of the client's into the material's blend state: the equation, then the source and destination factors for colour and for alpha. Absent, the equation is 0, which turns blending off. In the client's GL code (`FUN_0156de1c`), an equation of 0 disables `GL_BLEND` (Believed: the call is read as `glDisable` from how it is used), and otherwise it calls `glBlendEquationSeparate` and `glBlendFuncSeparate` through its own enums (`FUN_01578670`, `FUN_01578694`). The colour part of each value:

| Field 6 | Colour blend | Used by |
|---|---|---|
| absent, 0 | off (opaque) | 177 of the 186 `uber_pbr` materials |
| 1 | `ONE, ONE` (add) | |
| 2 | `DST_COLOR, ONE_MINUS_SRC_ALPHA` (multiply) | |
| 3, 4 | `ONE, ONE_MINUS_SRC_ALPHA` (premultiplied) | `mat_archerqueen_invisible` (3) |
| 5 | `SRC_ALPHA, ONE_MINUS_SRC_ALPHA` (alpha) | `mat_wizard_hero_wings`, and most effect materials |
| 6 | `SRC_ALPHA, ONE` (additive alpha) | `mat_wizard_hero_wings_inner`, and most other effect materials |

**A correction.** The earlier reading (#64, #87) matched field 6 to the names a glTF material's `blendMode` takes (`premultiplied` 0 to `additive_alpha` 6), and assumed that an unset field 6 was a FlatBuffer default of 4, `opaque`. The `.rmat` numbers are their own. 5 and 6 do mean alpha and additive alpha in both. But a `.rmat` 4 blends (premultiplied), 3 is not `screen`, and an unset field 6 is opaque because the parser turns blending off, not because 4 is a default. The glTF path, read now too (`FUN_013fa660`'s tables at `0x443998`, `0x4439b4`, `0x4439d0`), is: `premultiplied` `ONE, ONE_MINUS_SRC_ALPHA`; `additive` `ONE, ONE`; `multiply` `DST_COLOR, ONE_MINUS_SRC_ALPHA`; `screen` `ONE, ONE_MINUS_SRC_COLOR`; `opaque` off; `alpha` `SRC_ALPHA, ONE_MINUS_SRC_ALPHA`; `additive_alpha` `SRC_ALPHA, ONE`.

**The blend mode is the override's own (Known from code).** The parser sets the blend state from the `.rmat` it parses, whether or not field 6 is there, after building over the base. A child without field 6 is opaque, even over a blended base. The bake therefore takes the chain's first `.rmat`'s field 6.

**How a `vfx_mask2` material draws (Known from the shader; `actor3d-126`).** `sc3d/shaders/vfx_mask2.frag.shader` holds 16 compiled variants of one GLSL ES 3.0 fragment shader, over four keywords: `MASK_2_DISSOVE` (so spelled), `DISTORTION`, `DISSOLVE` and `COLOR_AS_ALPHA`. `vfx_mask2.vert.shader` holds 4 vertex variants, over `GPU_SKINNED` and `BILLBOARD`. The skinned one without billboard is a plain skinned transform that passes the texture coordinate through. The fragment, with `t` the scene time (`u_lightDirectionTime.w`) and `uv` the mesh's coordinate:

- `d` (with `DISTORTION`) = `distortionTex` at `uv * distortionTex_UV.xy + distortionTex_UV.zw + dist_speedxy_wmain_wmask.xy * t`, dotted with `dist_rgba_selector`; otherwise 0.
- `main` = `mainTex` at `uv * mainTex_UV.xy + mainTex_UV.zw + main_speedxy * t + d * dist_speedxy_wmain_wmask.z`.
- `mask` = `clamp(pow(dot(maskTex at uv * maskTex_UV.xy + maskTex_UV.zw + mask_speedxy_pow_mul.xy * t + d * dist_speedxy_wmain_wmask.w, mask_rgba_selector), mask_speedxy_pow_mul.z) * mask_speedxy_pow_mul.w, 0, 1)`.
- The colour is `main * mainColor`. With `COLOR_AS_ALPHA` it is instead `mainColor`, its alpha times `main.x`. Either way its alpha is then multiplied by `mask`.
- With `DISSOLVE`, the alpha is also multiplied by `smoothstep(disv_edge_hardness, 1 - disv_edge_hardness, clamp(dot(dissolveTex at uv * dissolveTex_UV.xy + dissolveTex_UV.zw + disv_speedxy * t, disv_rgba_selector) + 1 - 2 * disv_amount, 0, 1))`. With `MASK_2_DISSOVE` as well, that factor is first mixed towards 1 by `maskTex2.x` at the bare `uv`.

The shader does no lighting. Its colour goes out as it is, blended by the material's blend mode.

**The wings' values (Known from the data).** Each wing states its own `mainTex` ramp, `maskTex`, `dissolveTex`, `distortionTex` (both `t_noise_03`) and `maskTex2` (`t_mask_23`), with their UV, speed, dissolve and selector values; the rest come from `vfx_mask2_base`. Both set `enableDissolve` and `enableMask2Dissolve`; neither sets `color_as_alpha` or `enableBillboard`. The inner wing material (on `wings_LOD1`) is additive alpha, with ramp `t_ramp_001` and mask `t_mask_208` read in its alpha channel. The other (on `innerWing_LOD1`) is alpha, with ramp `t_ramp_002` and the wing's own mask `t_wizard_hero_wing` read in red. Their textures scroll: the dissolve noise at `disv_speedxy` (1, 0.005) and (0.8, 0.005), and the distortion noise at (0.5, 0) a unit of time. Nothing read changes these values in battle: the baked ASM states' only events are `Audio` events (on `Attack`, `Deploy` and `Skill`). Other run-time material changes the client may make are not read (`3d-remaining`'s run-time material effects).

**What is drawn.** The bake resolves each wing override, refuses one whose blend mode is not 5 or 6, refuses a billboard, and writes the shader's keywords, its 14 uniforms and the textures the variant samples (`effect_material`). The plugin draws the opaque parts as before, then each effect part in the model's order. It uses a port of the fragment shader (all 16 variants as one, each keyword a switch, the same sums in the same order), blended by the material's mode. The parts are depth-tested against the body but write no depth. The offscreen image now holds colour premultiplied by alpha, so an additive part over nothing still shows, and it is laid over the arena as such.

**What is approximated or not established (`3d-effect-materials`).**

- **Which bool sets which keyword is Believed.** The material's bools (`color_as_alpha`, `enableDissolve`, `enableMask2Dissolve`, `enableBillboard`) are matched to the keywords by name. No mapping was found in the package, and the keyword names are not among the client's strings. No bool names `DISTORTION`; the bake sets it where the chain gives `distortionTex` a texture. On the wings that moves the ramp's and the mask's coordinates by up to 0.1.
- **The time.** The shader's `t` is `u_lightDirectionTime.w`, whose source was not read. The plugin passes the battle's time in seconds, from its tick, so the scroll's speed and phase are approximated.
- **Sampling.** Each texture variable carries two more numbers (fields 1 and 2 of its value). The parser passes them to the texture's sampler, and their meaning was not read. They are 1, 1 on the noise and 0, 0 on the ramps and masks. The plugin samples every texture linearly, repeating, at its level 0, as it does a diffuse.
- **Fields 7 and 8 of a `.rmat`.** The parser reads field 7 (default 2) into `FUN_01416a74` and field 8 (default 0) into another of the material's setters. What they are (perhaps the cull mode, or depth) was not read. Neither wing states either. The plugin draws the wings double-sided, as it draws every part.
- **Order.** The client's order for transparent meshes was not read. The plugin draws them after the opaque parts, in the model's order (the inner wing material first), within the actor's own image.
- **The decode.** `t_wizard_hero_wing` is vkFormat 171 (ASTC 8x8) and the rest 165 (ASTC 6x6): both UNORM, decoded by the bake's untested ASTC decoder (`roster-art`).
- **Seen only in part.** For #72 nothing was rendered: the shader port was compiled and linked as GLSL ES 1.00 in a headless browser's WebGL. `traces/3d-wings.json` now plays the Wizard on the ground ([#127](https://github.com/timtruthful/crforge-render/issues/127)), and one render of it was looked at: the wings draw, as flames, only while it deploys, and their scroll and the two blend modes' parts could not be told apart in it ([The hero Wizard's trace](#the-hero-wizards-trace)).

**What else changed.** The 3D image's composite is now premultiplied (`ONE, ONE_MINUS_SRC_ALPHA`, faded by scaling all four channels). The opaque actors' images hold alpha 1 inside and 0 outside, so only their filtered edges change: they are no longer darkened by being multiplied by their alpha twice. The 14 earlier rows' baked outputs are byte for byte as before.

## The trace

`traces/3d-forms.json` (written by `:harness:writeActorTrace`, which also writes `minion-giant.json` again, byte for byte the same) (`actor3d-107`):

- **Side 0** has the Electro Giant in the evolution slot and the Ice Wizard in a hero slot. It plays the Electro Giant at the back left, then Skeletons, Ice Spirits, the Ice Wizard and Bats on the right, then the Electro Giant again, now evolved.
- **Side 1** has the Valkyrie and the Tombstone in its hero slots and plays both.

Each side plays its cards in order as soon as the tick, the hand and the elixir allow. The deal is the first under which every play is given.

Replayed on the battle core alone (**Known**):

| Row | Deploys | Then | Gone |
|---|---|---|---|
| `ValkyrieHero` | tick 321 | walks the left lane and attacks | 912 |
| `IceWizardHero` and `IceWizardHeroFloatingCube` | 359 | walk the right lane together, attacking on the way | 833 |
| `TombstoneHero` and its `TombstoneHeroSkeleton`s | 342; skeletons in pairs from 361 | the skeletons walk until they are killed | the building on 612 |
| `ElectroGiant_EV1` | 864 | deploys for 19 ticks, walks the right lane, attacks from 1350 at side 1's right princess tower | killed on 1906 |

The trace ends on tick 2400. **Nothing in it looks wrong for the simulation.**

Its cue log (`traces/3d-forms.cues.txt`) is committed with it. No other cue log changed. Its scene hash is staging's to write, through the new `renderForms3d` gate.

### The Random forms' trace

`traces/3d-random.json` (`actor3d-117`) has the Ronin and the hero Goblins, and a renderer gate of its own, `renderRandom3d`. Side 0 plays the Ronin in the left lane and its hero Goblins in the right; side 1 plays a Knight in the left lane. Replayed on the battle core alone (**Known**): the Ronin deploys on tick 111, attacks from 279 and is gone on 420, about 7 s of attacking at a `HitSpeed` of 1.3 s; four `GoblinHero`s deploy on 112, three attack from 248, 260 and 268 (`HitSpeed` 1.1 s), and all are gone by 318, the last leaving its flag. The trace ends on 2000. **Nothing in it looks wrong for the simulation.** Its cue log is committed with it; no other cue log changed. Its scene hash is staging's to write.

### The attack sequences' trace

`traces/3d-sequences.json` (`actor3d-123`, #104) plays the hero Berserker and the hero Bowler, and has a renderer gate of its own, `renderSequences3d`. Side 1 has the Berserker and the Bowler in its hero slots and plays both in the right lane. It taps the Berserker's ability once the Berserker attacks side 0's tower, and the Bowler's once the Bowler attacks it with its plain roll. Side 0 plays Skeletons beside the Bowler as its ability starts. Ability taps are given as plays are: in order, once the tick has come and the slot's button can be tapped.

Replayed on the battle core alone, with the sequence index the API tells (**Known**):

| Row | What it does | Index while attacking |
|---|---|---|
| `BerserkerHero` | deploys on tick 242, walks the right lane, attacks side 0's right princess tower from 403 | 0, 1, 0, … one step a hit |
| `BerserkerHero_BearForm` | the ability, tapped on 420, casts from 421 (`CASTING`) and changes the row on 422; attacks from 450, a hit every 4 ticks under its buff's `HitSpeedMultiplier` 300, held at 1 hit point by its `UNKILLABLE` tag | 0, 1, 0, … |
| `BerserkerHero` again | back on 492, at 1 hit point; dies on 507 | 1, then 0 |
| `BowlerHero` | deploys on 221, attacks the tower from 494 with its plain roll; the ability, tapped on 520, casts from 521 to 570 | 0; then 2 (the close roll) from 573 at the Skeletons, 1 (the far roll) from 583 at the tower once they are gone, and 0 again from 670 as the ability ends; dies on 753 |

So the trace shows the Bowler's `Attack`, `Attack2` and `Attack3`, and the Berserker's `Attack` and `Attack2` in both forms, each once the plugin's rule switches to it ([Attack sequences](#attack-sequences)). It is also the first to cast: both heroes are in `CASTING`, which the plugin draws as `Skill` (above). The trace ends on 1000. **Nothing in it looks wrong for the simulation.** Its cue log (`traces/3d-sequences.cues.txt`) is committed with it; no other cue log changed. Its scene hash is staging's to write.

What it does not show, each tracked:

- **The evolved Giant.** crforge's battle core refuses `Giant_EV1` and halts the battle the moment one would be made (`actor3d-124`; the crforge-side refusal is [#114](https://github.com/timtruthful/crforge-render/issues/114)). Reproduced again on crforge a8877a5f, data 16.635.3, by `writeActorTrace`'s script with the Giant in side 0's evolution slot, played, cycled through four cards and played again (evolved):

  ```
  java.lang.IllegalStateException: the battle stopped on tick 638: UnsupportedOperationException: Giant_EV1 sets columns the battle does not model: [AttackSequenceList]
  ```

  Its fourth entry sets `CustomOnKillDeathEffectOverride`, empty, and crforge refuses any entry field it neither reads nor counts as presentation. So no battle the core plays can show the Giant's rage or kill steps. This is crforge's to model; the renderer only shows what the battle computes (`attack-sequences`).
- **The Berserker's `Attack3`.** crforge's `ActionBerserk`, which it marks traced line for line against the client, flips the index 0, 1, 0, 1, so its third step is never reached in this battle; whether any client battle reaches it was not read.

### The hero Wizard's trace

`traces/3d-wings.json` (`actor3d-128`, #127) plays the hero Wizard on the ground, so its wings' effect materials ([The hero Wizard's wings](#the-hero-wizards-wings)) are drawn, and has a renderer gate of its own, `renderWings3d`. Side 0 has the Wizard in a hero slot and plays it at the back of the left lane; side 1 plays Skeletons in the left lane from tick 300. The Wizard's ability is never tapped, so it stays `WizardHero` throughout and never becomes `WizardHero_air`, which is still refused for its turned model node (#66).

Replayed on the battle core alone (**Known**): `WizardHero` deploys on tick 111 and walks the left lane from 130; it attacks from 321, as side 1's three Skeletons deploy (all gone on 337), walks again from 338, attacks side 1's left princess tower from 430 and is gone on 519. No other 3D actor is in the battle. The trace ends on 700. **Nothing in it looks wrong for the simulation.** Its cue log (`traces/3d-wings.cues.txt`, 34 cues) is committed with it; no other cue log changed. It holds no cue of the Wizard's own: its row's ASM has only `Audio` events, which are not played (`3d-asm-events`), as for the other hero rows. Its scene hash is staging's to write.

**What its render showed (`actor3d-128`).** `:harness:renderWings3d` (and `renderSequences3d`) were run once offscreen, without `-Pcrforge.updateGolden`, into scratch space outside the repository; `renderWings3d` drew every frame and then stopped, as it should, on the missing committed scene hash, which stays staging's to write. Looked at, zoomed, at ticks 115 to 500:

- **The hero Wizard draws**, a cream robe and hat with blue at the hem as its diffuse texture has, walking up the left lane seen from above and behind, then attacking.
- **The wings show only while it deploys.** On ticks 115 to 125 (`Deploy`, clip `hero_wizard_drop`) both wings are drawn, bright yellow to orange flames at its sides, the colours of their ramps (`t_ramp_001`, `t_ramp_002`). From tick 140 on (`Walk`, `Attack`) nothing of them shows. That is the data's (**Known**): in the baked clips the wings' joints `L_wing_s` and `R_wing_s` are scaled to 0.01 on every frame of `basic_idle`, `walk` and `attack`; `drop01` scales them from 1 to 0.01, and `ability` from 0.01 to 1. So on the ground the wings are seen only on deploying; the ability, which unfolds them, belongs to `WizardHero_air`, a stand-in (#66).
- **No dark fringe** was seen on the Wizard's edges, nor on the hero Bowler's in `3d-sequences` (purple, its boulder and glowing eyes drawn, in `Walk` and the siege's `Attack3`).

**Still not established from it:** that the wings scroll (they show for only about 15 ticks, while the clip moves them, so the stills cannot tell the textures' scroll from the pose); which light comes from the inner, additive wing (`mat_wizard_hero_wings_inner`, 6) and which from the outer, alpha one (`mat_wizard_hero_wings`, 5), as at this size they cannot be told apart; and that no 3D actor's edge is darker than before, as no render from before the premultiplied composite was compared. These stay under `3d-effect-materials`.

## What else stays as it was

- **The first slice's approximations** apply to every new actor: shading, team colour, scale, lift, z-order, shadow, death, blends, idle loop, ASM events, camera and light (the `3d-*` rows).
- **Their 2D parts** are still not baked: the roster bake skips every row a 3D form reaches (`3d-2d-parts`). So the Ice Wizard's shot is a white stand-in dot, the Tombstone building a stand-in square, and no deploy or death effect plays.
- **The pose is in the scene's text** as before, so the scene hash holds it (`3d-pose-hash`).
