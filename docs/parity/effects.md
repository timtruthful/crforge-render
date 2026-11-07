# Parity: the 2D effects

Part of the [parity list](README.md), whose states this uses. Assets and data 16.635.3, client 16.635.7; **every rule from code is client 16.402.20, so nothing below can be better than `approximated`**, and no entry is compared with the real game. Provenance ids are in [`../provenance/effects.md`](../provenance/effects.md).

## What is drawn

| Subject | State | What holds | What is not, and what is missing | Provenance |
|---|---|---|---|---|
| `effect-art` | approximated | Every clip is the file's, unchanged, by the same decode as the roster's. No reference left unresolved in the bake | Pixel accuracy has no reference, as `archer-art`. Colours were looked at by eye | `effects-bake` |
| `effect-playback` | approximated | W-16's clock on 50 ms a tick: components by `Time`, `Loop`, `ForcedLength`, nesting, enemy versions. A flip of the view switches what plays to the new view's versions, clocks held, as unit art switches (`team-art`): the flip is the viewer's, not the game's | `Scale` passed to `SWF` is read as a plain product. `FlashWidth` and `PivotClip` offsets are not applied. `EnemyVersion` by side is Believed. On a flip, a component whose place in the other version holds another kind keeps its own art, and sizes stay as started. A loop with no `ForcedLength` ends once nothing it started shows: a looping clip never ends, so only loops drawn by particles end, such as a footstep's or a throw's fired from a one-shot moment, and a buff's `PreContinuousEffect` so drawn hands over as it ends. The client's lifetime for these was not read | `effects-bake` |
| `particle-motion` | approximated | Speed, inertia, height, floor, size, opacity, turn and frame, by the 16.402.20 routines, held to worked numbers by a test | Never seen running. Non-`Inertia` rows step 50 ms where the client steps a display frame, so their turn and any rate-dependent motion differ | `effects-particles` |
| `spawn-angle` | approximated | A particle's direction is its own draw plus its spawn's angle, and its owner's facing only for a row with `ParticleAngleRelativeToParent`, the 16.402.20 rule. The logic-side spawns' angles are read: 0 for a death, the hit's direction, the flight, the attacker's heading | Graphics-side spawns, `SpawnEffect`, footsteps, wind-up, buffs' effects, trails, area effects and `ContinuousEffect`, take 0: their spawn call's angle argument was not traced. Which entity the client passes as a logic-side spawn's owner was not read; the entity the effect is placed at is taken | `effects-particles` |
| `particle-random` | tracked-gap | Each run draws from its own trace-seeded stream, so the same trace shows the same particles, and the battle cannot notice | The client's exact particles. Unmatchable by W-13's decision; **permanent** (W-16 G8) | `effects-random` |
| `spawn-effect` | approximated | Fires on an entity's first tick, the logic path W-05 read | W-05's two graphics paths are not separated. A row value and a special spawn parameter gate the logic path, unread by the API | `effects-bake` |
| `projectile-launch` | approximated | Fires as a projectile first appears, at it | Its source is not told. The row is inferred from side, the row's `Projectile` and distance. A row firing it as a second weapon is not found. `ProjectileEffectSpecial` is not told | `effects-projectile-launch` |
| `projectile-trail` | approximated | Runs from a projectile's first tick until it leaves, attached | A particle's own `TrailSWF` is `particle-features` | `effects-trail` |
| `projectile-impact` | approximated | `HitEffect` at the last aim as a projectile leaves, or a flying body's `DeathEffect`. Angle from the flight | A removal with no impact looks like an impact. The flag is read as `ProjectileRange` alone. Fires one tick's aim out of date for a homing target that moved in its last tick | `effects-projectile-end` |
| `flying-body-hits` | tracked-gap | Nothing | Each victim of a rolling body (Log, Barbarian Barrel) has its own `HitEffect` as it passes. Needs a hit event that names the projectile | `effects-projectile-end` |
| `area-particles` | approximated | Emitters of `ScaledEffect`, `LoopingEffect`, `OneShotEffect` run from an area effect's first tick and stop as it leaves. A row drawn only by particles, such as `Zap`, loses its stand-in | The `Scaled` fit to the radius applies to clips (`area-effects`), not to emitters: what the client scales an emitter by was not read. `HitEffect` and `SpawnEffect` on area rows are not fired | `effects-bake` |
| `wind-up` | approximated | `AttackStartEffect` as the attack rule enters its stretch, each cycle | On the derived timer (`attack-timer`). W-05 left the repeat latch open, so firing every cycle is a choice. Its attack-speed scale and the sequence variants are not applied | `effects-bake` |
| `footsteps` | approximated | `MoveEffect` as the run clip passes either label | On the derived phase (`run-clip-phase`). `LoopMoveEffect` rows (4) fire nothing | `effects-bake` |
| `continuous-effect` | approximated | Runs from a unit's first tick out of deploying until it leaves. **Believed** (W-05) | Its lifetime in the client was not traced | `effects-bake` |
| `tower-explosion` | approximated | A tower's `DeathEffect` as it leaves, without its ruin particle | The ruin is the arena's (`fm/crv-arena`, `tower-destruction`), and is absent until that lands. W-05's G8 effect on tower fall behind a flag is unknown | `effects-death` |
| `effect-lift` | approximated | An effect shows as high as its owner's body: a projectile's height through the projection, a flyer's `FlyingHeight` the same way, at the tick | The body tweens its height between ticks and the effects hold the tick's. The Bowler's bounce above its height is not followed | `effects-hook` |
| `effect-order` | approximated | Effects paint after entities in their group, by W-16's layer order, then firing order. `Base` to `GroundAbility` share the ground group | W-16's G1: the client's sort inside `Object`. `SortingOffset` is unread. A particle's order among others and the attached-child rule are not applied | `effects-hook` |

## From the battle's events and statuses

Fork `e7eecc41` tells these; nothing here is inferred.

| Subject | State | What holds | What is not, and what is missing | Provenance |
|---|---|---|---|---|
| `death-moment` | approximated | **Against the sim:** `DeathEffect` on each death told, at where it died, the tick it died. A buff's `DeathEffectOverride` replaces it. The rule is the 16.402.20 death routine | `KamikazeEffect` and `DestroyAtLimitEffect` are not chosen by cause, so a kamikaze plays the row's death effect. A unit that leaves at its limit plays nothing, as the API tells no death | `effects-death` |
| `damage-moment` | approximated | **Against the sim:** `DamageEffect` on each strike told, at the victim, and `DamageEffectSpecial` for a special hit where the row has one. The rule is the 16.402.20 damage packet | The position is Believed: the last spawn call was not traced. A rolling body's hits are not strikes (`flying-body-hits`) | `effects-damage` |
| `status-effects` | approximated | A buff's `Effect` once, `PreContinuousEffect` then `ContinuousEffect`, and `TopEffect`, as the 16.402.20 buff object plays them, from the buffs the API tells each tick | That they stop with the buff is Believed. `MarkEffect`, `HitEffect`, `RemoveEffect` and `SwitchTeamContinuosEffect` are not read by that object, so their moments are unknown, and they do not play. Two buffs of one name are one. The owner's attack speed scaling of a lasting effect is not applied | `effects-buffs` |
| `clone-look` | tracked-gap | The API tells which characters are clones | The client draws a clone recoloured, a `Filter`-like tint (`effect-filters`) | `effects-buffs` |

## Not drawn

The bake counts these in `effects-manifest.json`'s `notDrawn`.

| Subject | State | Known | Missing | Provenance |
|---|---|---|---|---|
| `effect-filters` | tracked-gap | 16 reached `Filter` components. Colour animation of the parent, W-16's rule | `Scene.Sprite` carries alpha only, so a tint needs a colour on it. W-16's G7 for targeting. This includes freeze and damage flashes | `effects-bake` |
| `prefab-effects` | tracked-gap | Forms needing 3D are out of the walk, so no reached effect has one | The 3D step (W-16 G3, G4) | `effects-bake` |
| `screen-shake` | tracked-gap | 62 reached effects set `ShakeScreen`. W-16: scale by 0.001, longest wins | The camera is the host's rectangle; no shake is applied | `effects-bake` |
| `particle-features` | tracked-gap | `Shadow` on 43 reached emitters, tail length 99, `TrailSWF` 23, `SpecialEffect` 19, `AngularSpeed` 8, `ParticleSpecificFollow` 4, `FrameFromAngle` 2, `ResourceFromAngle` 1, `Modifiers` 1. All in the read routines except `Modifiers` | Not implemented: fields are loaded and ignored, so these rows look simpler than they are | `effects-particles` |
| `particle-clip-label` | tracked-gap | A first-frame label also starts a particle's clip | The label's string lies outside the capture's static data | `effects-particles` |
| `emitter-replace` | tracked-gap | 4 reached components set `EmitterReplaceType`, played as named. **Believed** tower skins | W-16's G6: what fills them | `effects-bake` |
| `other-columns` | tracked-gap | The bake keeps only the columns above | Not fired, no moment established: `ChargeEffect`, `DashEffect`, `DashStartEffect`, `DashHitEffect`, `LandingEffect`, `MorphEffect`, `ShieldLostEffect`, `TargetedHitEffect`, `TargettedDamageEffect1` to `3`, `FlameEffect1` to `3`, `LoadAttackEffect*`, `DamageLevelTransitionEffect*`, `AppearEffect`, `HideEffect`, `SpawnCharacterEffect`, `SpawnPathfindEffect`, `IngamePathfind*Effect`, `AbilityPendingEffect`, `KamikazeEffect`, `DragEffect`, `TargettedEffect`, `PingpongDeathEffect`, `ReflectedAttack*`. So Tesla, Inferno and Electro beams are absent | none yet |
| `effect-sound` | tracked-gap | A component's `Sound` is left to the audio increment | Sound-only components are dropped from this bake | `effects-bake` |
| `effect-step-back` | tracked-gap | A new `battleStarted` empties what plays | As `step-back-history`: effects running at the tick stepped back to are absent. So are lasting ones | `effects-hook` |
