# How effects are composed (W-16)

**Question:** how do `effects.json`, `emitters.json`, `MovieClipEmitterData` and layers compose into what is shown, and what is unspecified?

**Answer:** there are two separate systems. Almost all battle effects use the 2D one, and its composition is now largely specified.

- **2D (`legacy_vfx`).** An effect is a flat list of timed components. Each component draws into one of 14 fixed scene layers, and their stacking order is read from code. An emitter is a data-defined particle spawner over `.sc` clips.
- **3D (`MovieClipEmitterData`).** These rows are not reached from `emitters.json`. They are reached only through prefab scenes, and just **27 of 1,683** are reachable from battle `PrefabAsset` values.
- **Still unspecified.** The order of objects inside a layer, the 3D particle runtime, what fills per-component overrides, and how 2D and 3D layers mix. [Each is a tracked gap below](#parity-gaps-for-w-14).

Random outcomes are a settled policy, not a gap in method: W-13 uses a trace-seeded stream, so the real client's exact particles will not be matched.

Provenance: [`../provenance/effects-composition.md`](../provenance/effects-composition.md).

## Version and evidence

| Input | Version |
|---|---|
| Assets and tables | `split_3.apk` of `Clash Royale_160635007.xapk`: client 16.635.7, `assets/fingerprint.json` version 16.635.1. Data agrees with crforge lock 16.635.3 ([W-10](version-migration.md)) |
| Code | **`libg` 16.402.20 only**, the prior analysed Ghidra project. It is not this client |
| Card pool | W-06's pool, reused rather than rebuilt. It slightly over-counts ([W-06](data-triggers.md#version-and-method)) |

**How to read the tags.** **Known (data)** was measured on this build. **Known (code)** was read in the 16.402.20 decompile only and never seen running, so for 16.635 it is a strong guide, not proof. The data fields it reads all still exist on this build.

Nothing was rendered or compared with the real client (W-07 and W-08 are parked). CRRL ticket 108 was never started: its issue holds only the title and question, so it gave nothing to reuse. CRRL's tower ruin note was re-verified (below).

## The 2D composition

```
sim moment -> row column -> effect
                              |- variant: EnemyVersion / PrestigeVersion{,2,3}
                              |- effect fields: Scale, Loop, ForcedLength, FollowParent, ShakeScreen, ...
                              '- RenderableComponents[], each started at its own Time
                                    |- SWF             one .sc clip, drawn in its Layer
                                    |- ParticleEmitter emitters.json row -> many .sc clips, in its Layer
                                    |- Effect          a nested effect; its children choose their own layers
                                    |- Filter          recolours the parent unit; not drawn in a layer
                                    '- Prefab          3D scene (no handling in the code read)
                                 any of them may also start a Sound
```

Worked example from this build (**Known, data**): `ArcherDeploy` has a sound-only `SWF` in `Object` and a nested `Deploy_ground_fX_mediumSize` component. That effect starts four emitters at 300 ms, in `Ground`, `Ground`, `Shadow` and `Object`. One of them, `knight_deploy_dustPuff1`, spawns 12 particles at once, each choosing among clips `d1` to `d4` of `sc/effects.sc` and living 800 to 1,300 ms.

### Size of the system (Known, data)

| Measure | All | In the card pool |
|---|---|---|
| Effects | 2,443 | 1,522 |
| Components: `ParticleEmitter` | 5,262 | 2,757 |
| `SWF` (of all 1,718, 1,211 have no clip, so are sound-only per W-06) | 1,718 | 1,149 |
| `Effect` (53 of all 564 name no effect, so are sound-only or empty) | 564 | 462 |
| `Filter` | 123 | 74 |
| `Prefab` | 9 | 8 |
| Emitters | 2,465 | 1,525 |

Effects hold 0 to 18 components. Nesting is at most 3 levels deep and has no cycles. Nine effects have no components at all, such as `shakescreen`.

### Effect playback (Known, code)

- **Clock.** The effect keeps an integer elapsed time, advanced by each update's delta. This confirms W-06's belief that `Time` is milliseconds.
- **Start.** A component starts once `elapsed >= Time`, in list order within an update. A negative `Time` (6 in the pool) therefore starts at once.
- **End.** A `Loop` effect never reports finished. Otherwise, with `ForcedLength` it ends when elapsed reaches that length. Without it, it ends when every component has started and finished.
- **Loop with `ForcedLength`.** Elapsed resets to 0 and the effect restarts at that length.
- **Follow.** With `FollowParent`, position is recopied from the parent every update. A follower's y is nudged by ±0.01, with the sign set by a scene flag.
- **Offset from the parent.** `ParentLookAtOffsetRadius` offsets along the parent's facing. If `PivotClip` names a child of the parent's clip (for example `attack_pivot`), that child's position is used instead.
- **Screen shake.** `ShakeScreen` and `ShakeMaxIntensity` are scaled by 0.001. The scene keeps only the longest requested shake rather than adding them.
- **Variants.** `EnemyVersion` is resolved at load and falls back to the effect itself. Emitters have their own `EnemyVersion` (13 rows), chosen by a flag on the effect. **Believed** that flag is the side.

### Components (Known, code unless noted)

| Type | What it does |
|---|---|
| `SWF` | Creates the clip in its layer. Scale is `RenderableScale` × a value passed in by the effect. `FlashWidth` and the text fields pass through (13 components set text, such as `GetMana`) |
| `ParticleEmitter` | Creates the emitter in its layer. A per-component override can replace its file and export |
| `Effect` | Creates a nested effect. **Its component `Layer` is not used on this path** (505 of the 543 `Effect` components with a `Layer` also name an effect), because its children use their own |
| `Filter` | See below. **Its `Layer` is not used either**, which explains why 3 filters leave it blank |
| `Prefab` | **The 16.402.20 loader has no branch for it.** Handling on 16.635 is **Unknown** (gap G3) |

**Filters are colour animation, not drawn art.** This answers W-15's `filter_*` handoff. Each update, the filter sets its clip to a frame from elapsed time, reads the colour of the clip's first child, and combines it into each render part of the parent unit:

- multiply channels are multiplied together;
- add channels are summed, clamped at 255;
- an optional flag also combines a transform.

Duration comes from the clip's frames and rate, unless overridden, and it may loop. Parts can be restricted by name. How `filter_target` and others are chosen beyond the effect row is not settled, and `Filterable` is loaded but its consumer was not read (**Unknown**).

### Layers: the stacking order (Known, code)

W-05 and CRRL left z-order open. Half of it is now answered: **scene layers are fixed sprites, attached in numeric order.** **Believed** later children draw on top, which is ordinary display-list behaviour, though the draw loop was not read.

| # | Layer | Components in pool |
|---|---|---|
| 0 to 2 | `Background1`, `Background2`, `Background3` | 0 |
| 3 | `Base` | 838 |
| 4 | `Shadow` (its object is a special class in one scene mode) | 54 |
| 5 | `ShadowGameObjects` | 0 |
| 6 | `Reflection` | 0 |
| 7 | `IllegalPlace` (a special class, attached only conditionally) | 0 |
| 8 | `Ground` (also the fallback for blank or unknown names) | 463 |
| 9 | `GroundAbility` | 148 |
| 10 | `Object` | 1,928 |
| 11 | `Above` | 985 |
| 12 | `HealthBars` | 1 |
| 13 | `Overlay` | 0 |

Layer counts are per component and include nested and sound-only rows. Thirty components have no `Layer` and 3 are blank, so all fall back to `Ground` where a layer is used at all.

Two results may surprise a renderer author:

- **`Base` is below `Shadow` and `Ground`.** It is not "just under the unit", and 320 of the `Effect` components set it to no effect (above).
- **The layer name is the only stacking control on a component.** Emitters add `SortingOffset` (21 rows, 7 in the pool), which is passed to each particle. What reads it was not found.

**What is not answered: order inside a layer.** Layer sprites use a plain add-child, so insertion order is the default, and that is what a first renderer can do. Whether `Object` is re-sorted by screen y was not found, though the ±0.01 follower nudge suggests a sort or tie-break on y exists (**Believed**). See gap G1.

### Emitters (Known, code; fields Known, data)

| Stage | Rule |
|---|---|
| Emitter lifetime | Random in `[max(MinLife,1), MaxLife]` ms. The emitter finishes when that has passed and no particle remains |
| Count limit | `ParticleCount`, at most 100 live. On a low quality setting it is divided by 4 (minimum 1) unless `NoLowEndOptimization` is set |
| Spawning | While under the limit, spawn, then wait a random `ParticleMinInterval..MaxInterval`. 907 of 2,465 rows set no interval, so all particles spawn in one update |
| Each particle | Random export, and random speed, velocity Z, life, angle, radius and rotation between each min and max. Also `ParticleStartZ`, `RandomScale` and shadow fields |
| Life cycle | Scale runs from `StartScale` to `EndScale` by age. Fades, gravity, bounce and tails are per-particle fields |
| Stepping | **With `Inertia` set, a particle steps in fixed 16 ms substeps with the remainder carried. Without it, it takes one step of the full delta.** 645 of 1,525 pool emitters set `Inertia` |
| Special cases | `SpecialEffect` `RainFall` and `PathFollow` use other classes, on only 3 rows, none in the pool. `Modifiers` is on 38 rows (10 in the pool). Trails use `TrailSWF` (33 pool emitters), not traced further |
| Shadow | A `Shadow` emitter also uses layer 8 for particle shadows |

**Consequences (Known):**

- **Particle motion depends on the delta history.** This is the same class of problem W-15 found for nested clips. W-13's rule needs to name a fixed delta for particles too.
- **Spawning draws from two random sources in the client:** a game-side stream and libc `rand()`. 1,330 of 1,525 pool emitters use randomness in at least one common field. W-13 replaces both with its trace-seeded stream.
- **`MaxLife` of 800,000 ms means permanent.** 79 emitters last at least 100 s. CRRL's tower ruin note holds on this build: `TowerExplode` leads to `Tower_destroyed_ground`, a single particle living 800,000 ms from `sc/building_tower.sc`. Long-lived particles like this matter for step-back rebuilds, since their state must survive from far earlier in the battle.

### Art resolution (Known, data; corrects W-06's breakdown)

All 117 named `.sc` files parse. Of 5,198 distinct effect or emitter to export references, **15 do not resolve**, and none is in the name-reached pool:

| Kind | Names |
|---|---|
| Effect (10) | `Monk_ability_reflection_10` to `16`, `clan_war_collection_day`, `lumberjack_evolution_portal_outro`, `vfx_hero_buff_stun` |
| Emitter exports (5) | Three `vmc_hero_death_elixir_*`, one each on `boost_growth` and `boost_level_up` |

W-06 gave the same total of 10 effects, but as 9 monk plus 1 clan row. Here it is 7 monk plus 3 others.

**Monk is a real risk, despite "not in the pool".** `Monk_ability_reflection_*` is composed in code from a prefix ([W-06](data-triggers.md#unmapped-and-refused)), so name reachability cannot see it. Numbers 10 to 16 could be asked for at runtime and have no art (gap G5).

Four emitters name no exports, including `healer_ring_effect`. **Believed** they spawn nothing, since the spawn path exits on an empty name.

## The 3D composition

`MovieClipEmitterData` is a separate particle system, named `wendelstein` in `libg`. It is not an alternative form of `emitters.json`.

```
row or effect -> prefab scene -> component 5004 { Particle, Layer, BlendMode, FollowScale, MinDeviceCap, ... }
                                       '-> MovieClipEmitterData -> movieclip[] -> .sc exports
                     |-> 5006 nested prefab     5008 MovieClip drawn directly (with Delay, Loop)
                     |-> 5014/5016 timelines    5012 bone attachment    5002 sound    5013 delays
ASM state event { Event: Effect, Effect: <prefab>, Frame } -> same scenes
```

| Measure | Result |
|---|---|
| Rows | 1,683, all `emitterDataVersion` 6, all valid JSON |
| Referenced by | **Only** `ScrollRuntimeScene` assets (708 of them); 1,467 rows named by path |
| Paths that look like auto-chess or rulers | 854 of 1,683, by name match (**Believed** Merge Tactics) |
| Reached from battle `PrefabAsset`, through scenes, timelines and ASMs | **27**: 11 evolution, 10 hero, 3 general, 2 `ronin_vanilla`, 1 bomber |
| If `HighresImageFilename` previews count too | 219, nearly all `_meta_` intro and idle clips. **Believed** not battle (they were not traced to a screen) |
| Reached rows' features | 12 of 27 use `blendMode` 2, 7 use keyed curves, 3 use trails, 1 loops |

**Schema (Known, data).** `emitter` has lifetime, jitter, gravity, `emitterDelay`, `emitterLoop` and a component list. Classes are `SpawnRate`, `SpawnBurst`, `SpawnPlanar`, `SpawnCone`, `SpawnLocation`, `SpawnVelocityComponent`, `Deceleration`, `Drag`, `Ground`, `CurlNoise` and `TangentVelocity`. `render` has scale, colour, alpha, gradient, stretch, trail and angle fields.

- Some colour and alpha values are arrays of keyed numbers under `_l0` and `_b0`. Their format is **Unknown** but they appear to be curves (**Believed**).
- Times look like seconds here (`lifetime: 0.75`), whereas `legacy_vfx` uses milliseconds (**Believed**).
- `MinDeviceCap` on components means content varies by device (**Known** field; **Believed** meaning). Choosing a tier is a fidelity decision for W-14.

**Bridges between the systems (Known, data).** A `legacy_vfx` effect reaches 3D through `Prefab` components (8 in the pool). Going the other way, some `emitters.json` rows use 3D-era `vmc_` clips such as `sc/vfx_hero_generic.sc`, and those are ordinary 2D emitters.

The runtime was not read here. Only the type's registration strings were found, and W-17 owns how scenes composite. So 3D particle behaviour is specified as data only (gap G4).

## What remains unspecified

**Firing moments are out of scope here and still open.** W-05 handed "when do `SpawnEffect`, `ProjectileEffect`, `DamageEffect` and `DeathEffect` fire" to this ticket. It was not attempted: this read found how an effect plays once started, not what starts it. The W-05 notes say a scan by field offset was too noisy, so this needs its own bounded read of the effect's owners. Recommend a follow-up ticket rather than guessing from column names (gap G2).

## Parity gaps for W-14

`docs/parity/` does not exist yet, so these are proposed entries, each `tracked-gap`.

| Id | Subject | What is known | What is missing |
|---|---|---|---|
| G1 | Order inside a scene layer | 14-layer order, plain insertion, a y nudge on followers, `SortingOffset` carried by particles | Whether and how `Object` sorts; the draw loop |
| G2 | Effect firing moments | Column names; `MoveEffect` and `AttackStartEffect` from W-05 | Trigger of deploy, projectile, hit and death effects |
| G3 | `Prefab` effect components | 9 rows, data only | Code on this build; the older build has no branch |
| G4 | 3D particle runtime | Data schema, reached set of 27 | Solver, curve format, `MinDeviceCap` choice, `Layer` values 1 and 2 |
| G5 | Unresolved art | 15 references above | Whether Monk 10 to 16 can be requested. Render a visible placeholder if so |
| G6 | Per-component overrides and `EmitterReplaceType` | The effect holds per-component file and export slots; 18 rows use `Base` or `Debris` | What fills them. **Believed** tower skins |
| G7 | Filter targeting | The colour rule above | `Filterable`, and name restriction sources |
| G8 | Particle and effect randomness | All draw sites located | Exact client outcomes. Unmatchable by the W-13 decision, so this stays a permanent, tracked gap |
| G9 | Low-end and device tiers | Divide by 4, `NoLowEndOptimization`, `MinDeviceCap` | Which tier is the fidelity target. The quality flag was not traced |
| G10 | Undefined fields | Names only: `OutputEvent`, `ChronosSetFlags` (read at load, consumer not traced) | What they do |

## Handoffs

- **W-13:** name a fixed delta for effects and particles, including the 16 ms substep for `Inertia` particles. Step-back must rebuild effect state, including permanent ruins.
- **W-04/W-20:** a presentation trace needs effect start and each component's start, since `Time` is data and the rest derives from it.
- **W-17:** 2D layer and 3D compositing order. No code here says which 2D layers a 3D actor sits between. The object-layer enum exists in `libg`, unread.
- **W-14:** seed the list with G1 to G10.
- **W-22:** a first slice can draw `SWF` and `ParticleEmitter` components in the 14-layer order with no 3D. In the pool, 8 of about 4,450 components are `Prefab`.

## Limits

- Code is 16.402.20, and nothing was seen running. Effects added since then may use paths this read did not meet, as `Prefab` shows.
- Each table measures the listed row population. Pool counts inherit W-06's name-following over-count, and exclude names built at runtime.
- `.sc` checks confirm that exports exist, not that they look right.
- Only the effect, emitter, filter and layer paths were read. SWF renderable internals, trails, particle draw and the scene update loop were not.
