# Parity: the 2D effects

Part of the [parity list](README.md), whose states this uses. The data version of its assets is the [list's](README.md#entries); **every rule from code is client 16.402.20, so nothing below can be better than `approximated`**, and no entry is compared with the real game. Provenance ids are in [`../provenance/effects.md`](../provenance/effects.md).

## What is drawn

### `effect-art`

**State:** approximated

**What holds:** Every clip is the file's, unchanged, by the same decode as the roster's. No reference left unresolved in the bake

**What is not, and what is missing:** Pixel accuracy has no reference, as `archer-art`. Colours were looked at by eye

**Provenance:** `effects-bake`

### `effect-playback`

**State:** approximated

**What holds:** W-16's clock on 50 ms a tick: components by `Time`, `Loop`, `ForcedLength`, nesting, enemy versions. A flip of the view switches what plays to the new view's versions, clocks held, as unit art switches (`team-art`): the flip is the viewer's, not the game's

**What is not, and what is missing:** `Scale` passed to `SWF` is read as a plain product. `FlashWidth` and `PivotClip` offsets are not applied. `EnemyVersion` by side is Believed. On a flip, a component whose place in the other version holds another kind keeps its own art, and sizes stay as started. A loop with no `ForcedLength` ends once nothing it started shows: a looping clip never ends, so only loops drawn by particles end, such as a footstep's or a throw's fired from a one-shot moment, and a buff's `PreContinuousEffect` so drawn hands over as it ends. The client's lifetime for these was not read

**Provenance:** `effects-bake`

### `particle-motion`

**State:** approximated

**What holds:** Speed, inertia, height, floor, size, opacity, turn and frame, by the 16.402.20 routines, held to worked numbers by a test. Every row lands at 0 but a `NoBounce` row, which falls through. A bounce scales the direction, not the speed

**What is not, and what is missing:** Not compared with the game: seen only in renders. Non-`Inertia` rows step 50 ms where the client steps a display frame, so their turn and any rate-dependent motion differ

**Provenance:** `effects-particles`

### `particle-spawn`

**State:** approximated

**What holds:** The 16.402.20 emitter: live particles capped at `ParticleCount`, at most 100, and none without one; each step either counts the wait down or spawns, a new particle stepped by the time the wait ran over; a full emitter's wait back to 0. Held by `ParticleRulesTest`

**What is not, and what is missing:** Steps are 50 ms ticks where the client steps a display frame, so spawn times fall on ticks. The client's lowest device tier caps at a quarter of the count, at least one, unless `NoLowEndOptimization`: not drawn, and what sets that tier was not read (`particle-low-end`)

**Provenance:** `effects-particles`

### `effect-size-vs-game`

**State:** tracked-gap

**What holds:** Each effect's size, reach and duration follow the 16.402.20 rules and the 16.635 tables, as the rows above say. Pieces no longer sink below the ground (issue #28)

**What is not, and what is missing:** Never compared with the real game, as no recording exists. After watching renders, the operator reported that death, deploy and tower-destruction effects look bigger than in the game (#28). The floor was one cause and is fixed. Whether size or reach still differs is not established: `effect-playback`'s plain `Scale` product, `area-particles`' emitter scale, and the on-screen size of a particle's art are the open inputs. Needs a game recording; follow-up #35

**Provenance:** `effects-particles`

### `particle-low-end`

**State:** tracked-gap

**What holds:** Drawn as a device above the lowest tier, with each emitter's full count

**What is not, and what is missing:** On the lowest tier the client keeps a quarter of `ParticleCount`, at least one, so a row without a count spawns there. Which devices get that tier was not read

**Provenance:** `effects-particles`

### `spawn-angle`

**State:** approximated

**What holds:** A particle's direction is its own draw plus its spawn's angle, and its owner's facing only for a row with `ParticleAngleRelativeToParent`, the 16.402.20 rule. The logic-side spawns' angles are read: 0 for a death, the hit's direction, the flight, the attacker's heading

**What is not, and what is missing:** Graphics-side spawns, `SpawnEffect`, footsteps, wind-up, buffs' effects, trails, area effects, `ContinuousEffect`, landings, `DashStartEffect` and `ChargeEffect`, take 0: their spawn call's angle argument was not traced. Which entity the client passes as a logic-side spawn's owner was not read; the entity the effect is placed at is taken

**Provenance:** `effects-particles`

### `particle-random`

**State:** tracked-gap

**What holds:** Each run draws from its own trace-seeded stream, so the same trace shows the same particles, and the battle cannot notice

**What is not, and what is missing:** The client's exact particles. Unmatchable by W-13's decision; **permanent** (W-16 G8)

**Provenance:** `effects-random`

### `spawn-effect`

**State:** approximated

**What holds:** Fires on an entity's first tick, the logic path W-05 read; a unit a card play holds to its mark (a row with directional clips and `UseAnimator`) fires it as its drop starts, at the mark (`deploy`, [`../findings/deploy.md`](../findings/deploy.md))

**What is not, and what is missing:** A row value and a special spawn parameter gate the logic path, unread by the API. Units other makers make (spawns, actions, abilities) fire it on their first tick: their marks are not followed (`deploy`). A `UseAnimator` row with no drop clip is not held. A Graveyard skeleton's spawn action sets `IgnoreEffects`, whose effect was not read: it shows its row's `Graveyard_appear` (issue #173, [findings](../findings/area-scale.md#tracked-gaps)). Follow-up: [#177](https://github.com/timtruthful/crforge-render/issues/177) (other makers' marks)

**Provenance:** `effects-bake`, `deploy-clip-start`, `deploy-clip-mark`

### `projectile-launch`

**State:** approximated

**What holds:** Fires as a projectile first appears, at it

**What is not, and what is missing:** Its source is not told. The row is inferred from side, the row's `Projectile` and distance. A row firing it as a second weapon is not found. `ProjectileEffectSpecial` is not told

**Provenance:** `effects-projectile-launch`

### `projectile-trail`

**State:** approximated

**What holds:** Runs from a projectile's first tick until it leaves, attached

**What is not, and what is missing:** A particle's own `TrailSWF` is `particle-features`

**Provenance:** `effects-trail`

### `projectile-impact`

**State:** approximated

**What holds:** `HitEffect` at the last aim as a projectile leaves, or a flying body's `DeathEffect`. Angle from the flight

**What is not, and what is missing:** A removal with no impact looks like an impact. The flag is read as `ProjectileRange` alone. Fires one tick's aim out of date for a homing target that moved in its last tick

**Provenance:** `effects-projectile-end`

### `flying-body-hits`

**State:** tracked-gap

**What holds:** Nothing

**What is not, and what is missing:** Each victim of a rolling body (Log, Barbarian Barrel) has its own `HitEffect` as it passes. Needs a hit event that names the projectile

**Provenance:** `effects-projectile-end`

### `area-particles`

**State:** approximated

**What holds:** Emitters of `ScaledEffect`, `LoopingEffect`, `OneShotEffect` run from an area effect's first tick and stop as it leaves. A row drawn only by particles, such as `Zap`, loses its stand-in

**What is not, and what is missing:** Emitters run at the effect's scale, as the `SWF` parts now do (`area-effects`: 16.402.20's area graphics give a `ScaledEffect` run no radius, issue #173); what else the client scales an emitter by was not read. An area's `HitEffect` plays on each hit pass the API tells (fork API 1.5, `effects-area-hit`), at scale 1: what the area graphics' virtual `+0x80` scales the run by was not read. `SpawnEffect` on area rows is not fired: its reader was not found ([#202](https://github.com/timtruthful/crforge-render/issues/202); `audio-037` in [`../provenance/audio.md`](../provenance/audio.md))

**Provenance:** `effects-bake`, `effects-area-hit`

### `wind-up`

**State:** approximated

**What holds:** `AttackStartEffect` as the battle's attack timer enters its stretch from the tick before, each cycle, and on a unit's first tick told if its timer is already in it

**What is not, and what is missing:** On the battle's timer, told (`attack-timer`), followed whatever the state, so a retarget it keeps the timer through starts no new wind-up and a speed buff moves the stretch. W-05 left the repeat latch open, so firing every cycle is a choice. Its attack-speed scale and the sequence variants are not applied

**Provenance:** `effects-bake`

### `footsteps`

**State:** approximated

**What holds:** `MoveEffect` as the run clip passes either label, within one run of its clock: a turn goes on in the new direction's clip, and a restart, as a unit changes between two states that show the run clip, passes none

**What is not, and what is missing:** On the derived phase (`run-clip-phase`). `LoopMoveEffect` rows (4) fire nothing

**Provenance:** `effects-bake`

### `continuous-effect`

**State:** approximated

**What holds:** Runs from a unit's first tick out of deploying until it leaves, **Believed** (W-05). Attached to the unit whatever its effect's row says: the 16.402.20 character graphics routine spawns it with the unit as owner and the flag trails and buffs' lasting effects pass. 14 of the 19 character and building rows name an effect without `FollowParent`

**What is not, and what is missing:** Its lifetime in the client was not traced. The flag is read as attached by comparing call sites, not from the spawn routine (**Believed**)

**Provenance:** `effects-continuous`

### `tower-explosion`

**State:** approximated

**What holds:** A tower's `DeathEffect` as it leaves, without its ruin particle

**What is not, and what is missing:** The ruin is the arena's (`tower-destruction` in [`README.md`](README.md)), drawn under it. W-05's G8 effect on tower fall behind a flag is unknown

**Provenance:** `effects-death`

### `effect-lift`

**State:** approximated

**What holds:** An effect shows as high as its owner's body: a projectile's height through the projection, a flyer's `FlyingHeight` the same way, at the tick. A particle that does not follow its parent keeps the height it spawned at, as it keeps its place, so a trail traces its projectile's arc

**What is not, and what is missing:** The body tweens its height between ticks and the effects hold the tick's. The Bowler's bounce above its height is not followed

**Provenance:** `effects-hook`

### `effect-order`

**State:** approximated

**What holds:** Effects paint after entities in their group, by W-16's layer order, then firing order. `Background1` to `Base` share the group under the characters' silhouettes, and `Shadow` to `GroundAbility` the ground group over them (issue #91)

**What is not, and what is missing:** W-16's G1: the client's sort inside `Object`. `SortingOffset` is unread. A particle's order among others and the attached-child rule are not applied

**Provenance:** `effects-hook`

## From the battle's events and statuses

Fork `e7eecc41` tells these; nothing here is inferred.

### `death-moment`

**State:** approximated

**What holds:** **Against the sim:** `DeathEffect` on each death told, at where it died, the tick it died. A buff's `DeathEffectOverride` replaces it. The rule is the 16.402.20 death routine. A kamikaze's end is `kamikaze`, a spawner leaving at its limit is `limit`

**What is not, and what is missing:** The API tells no death for a leave at the limit, so that leave plays `limit`'s effect and no `DeathEffect` here. Whether the client's removal at the limit also plays the death effect was not read

**Provenance:** `effects-death`

### `kamikaze`

**State:** approximated

**What holds:** **Against the sim:** a death told with cause `KAMIKAZE` of a `Kamikaze` row plays its `KamikazeEffect` (3 reached rows) and no death effect, a buff's override neither, by the 16.402.20 fire routine and death effect getter. The other 10 kamikaze rows play nothing of their own

**What is not, and what is missing:** The client plays it as the kamikaze attack fires; the API tells the death, which for the Skeleton Balloon (`KamikazeTime` 500) may come later. The place is where it died. The sound still follows its own rule (`audio-death` in [`audio.md`](audio.md))

**Provenance:** `colour-kamikaze`

### `landing`

**State:** approximated

**What holds:** A jump's `LandingEffect` on the first tick a unit is told out of `JUMPING`, at the unit as then told: the 16.402.20 state setter hands it to the unit's graphics as the unit leaves logic state 5. Whichever rows the sim tells in `JUMPING` play it: 12 reached rows name a drawn effect, among them the river jumpers (`JumpHeight` 4000: Hog Rider, Royal Hog and its evolution, Prince, Dark Prince, Ram, the Voodoo Hog). Which rows the sim puts in `JUMPING` was not checked here. Held by `ColourTest`

**What is not, and what is missing:** The tick is the first one told after the jump, not the setter's call, so it can show up to one tick late. The place is the unit's told position: the graphics hook spawns it at the unit, its owner, not attached (Known, code); the spawn's angle argument was not identified (`spawn-angle`). A unit gone while still `JUMPING` plays none. A dash's `LandingEffect` is `dash-charge`

**Provenance:** `effects-landing`, `effects-dash-charge`

### `dash-charge`

**State:** approximated

**What holds:** The moments the API tells since fork PR #14: a dash wind-up's start plays the row's `DashStartEffect` (Assassin, Boss Bandit, Mega Knight and its evolution), a dash's landing its `LandingEffect` (the same four), both on the fork's tick, at the unit as told; a charge plays `ChargeEffect` as a `MOVING` unit's told charge progress reaches 10000 or more after a tick it did not, where the art it shows has a clip for the charge's slot (Prince, Dark Prince, Battle Ram and its evolution, Ram, the evolved Royal Recruits). As the 16.402.20 graphics hooks spawn them: once, at the unit, its owner, not attached, so none follows the unit, as no such effect sets `FollowParent`. **A dash's `DashEffect`** (Assassin, Boss Bandit, Champion Guard; the Mega Knight's is a sound alone) is held from the first tick a unit is told `DASHING` until it is told otherwise, kept to it by its own `FollowParent`, as the 16.402.20 graphics update spawns it while the logic state is 3 and stops it after (`dash-leap-002`). Held by `EffectsTest`

**What is not, and what is missing:** The ticks are the fork's, not the client's; whether a dash cut short lands is the fork's call. The charge clip as a 2D row's `charge1` is Believed (W-05). Tracked gap: a `ChargeEffect` whose effect sets `Loop` is spawned attached, by the code, and its stop was not read; none loops on 16.635, so the plugin always plays it once and does not follow the attached path. The spawn's angle argument was not identified (`spawn-angle`), nor the run's virtual `+0x38` the charge's hook calls. The six charge effects' `SWF` parts with a `TextInstanceName` draw without their text (the bake's `notDrawn` "SWF text"). A forced custom state shown while charging would replay `ChargeEffect` in the client; not followed. Slot 16, taken before the charge, is not followed (#134). Not compared with the game

**Provenance:** `effects-dash-charge`

### `dash-filter`

**State:** approximated

**What holds:** **Rule from client 16.402.20 code ([findings](../findings/dash-leap.md)).** The row's `DashFilter` (`filter_mega_knight_jump` for the Mega Knight, `filter_bandit_charge` for the Assassin and Boss Bandit) loops on the unit, its colour and matrix, on each tick the battle tells its dash wind-up timer above 0 (`EntityFrame.dashTimers`, fork PR #23): made as it first is, deleted as it is not or as the unit leaves. So a wind-up the battle clears early, a step a buff scales and the timer the dash's start reloads for a row without `DashLandingTime` show as crforge holds them (that reload lasts one tick: crforge clears it on the next targeting visit in `DASHING`, as 16.402.20's targeting update clears it in logic state 3)

**What is not, and what is missing:** The owner's virtual `+0x170` that skips the alpha multiply is not read: the alpha dips as the clip says. `filter_mega_knight_jump_evolution` is in no file of 16.635.3: the evolution shows none (the bake's gap). Not compared with the game

**Provenance:** `dash-leap-001`

### `limit`

**State:** approximated

**What holds:** A `DestroyAtLimit` row's `DestroyAtLimitEffect` as it leaves with no death told, at where it was last told: the 16.402.20 spawn routine, once the row's `SpawnLimit` is used up, marks the object to go and spawns the effect at it through the world's effect listener. The bake keeps the column only on rows with `DestroyAtLimit`: Phoenix Egg (`egg_phoenix_die`) is the one. Held by `ColourTest` and the bake's test

**What is not, and what is missing:** That a leave with no death told is the limit is taken from the API's contract, which tells such a leave as no death: a morph or plain removal of the row would play it too. One tick later than the client's at most. The place is the last tick told, not the removal's

**Provenance:** `effects-limit`

### `hit-nudge`

**State:** approximated

**What holds:** On each strike told, the victim row's `DamageExportName` clip for its push on screen plays from its start: its matrix only, a squash and push easing back over its frames, as 16.402.20 applies it. **No colour flash**: the client's hit path applies no colour

**What is not, and what is missing:** The direction is Believed away from the hitter (the hit routine's caller is virtual and was not found). The API tells attack hits only, so a spell's or a buff's damage nudges nothing. The client sets the clip at the hit and advances it by display frames; here it starts on the strike's tick and steps 50 ms. The shadow does not take the nudge. The drop's clip plays in the same slot, and a hit replaces it (`deploy` in [`README.md`](README.md))

**Provenance:** `colour-hit-nudge`, `deploy-clip-slot`

### `damage-moment`

**State:** approximated

**What holds:** **Against the sim:** `DamageEffect` on each strike told, at the victim, and `DamageEffectSpecial` for a special hit where the row has one. The rule is the 16.402.20 damage packet

**What is not, and what is missing:** The position is Believed: the last spawn call was not traced. A rolling body's hits are not strikes (`flying-body-hits`)

**Provenance:** `effects-damage`

### `status-effects`

**State:** approximated

**What holds:** A buff's `Effect` once, `PreContinuousEffect` then `ContinuousEffect`, and `TopEffect`, as the 16.402.20 buff object plays them, from the buffs the API tells each tick. Its colour is `status-tints`

**What is not, and what is missing:** That they stop with the buff is Believed. Two buffs of one name are one. The owner's attack speed scaling of a lasting effect is not applied

**Provenance:** `effects-buffs`

### `buff-hit-effect`

**State:** approximated

**What holds:** A buff row's `HitEffect` at the carrier on each hit of its damage over time, by the 16.402.20 buff tick and damage packet: a hit each `HitFrequency` over 50 visits, or once on the first visit for a negative one, for a row with damage. The visits are derived from the instance's whole time less its time left, which a refresh keeps; the visit that spends an instance hits as it goes. 24 rows, all Vines snares

**What is not, and what is missing:** The API tells no buff hit: the moment is derived, matching the sim's visit as read, and is **Believed** to be the sim's. Damage is the row's base column above 0: level, crown-tower and building percents are not applied. Placed at the carrier at 100%, at no angle (`spawn-angle`). Not drawn: rows with `HitTickFromSource`, whose count follows the source's age, not told, and buffs that never run out; no row with a `HitEffect` is either

**Provenance:** `effects-buff-moments`

### `buff-remove-effect`

**State:** approximated

**What holds:** A buff row's `RemoveEffect` at the carrier, by `RemoveEffectScale`, as an instance is told last tick and not now, once per instance, by the 16.402.20 removal handler. None as the carrier's death is told. 21 rows: 20 Vines snares and `Hunter_crazy_2_Invisibility`

**What is not, and what is missing:** The API tells no removal, so one is read from the statuses and is **Believed** to be the handler's: the client's list clear (Believed the death) and the death-spawn rows' removal play nothing, and no row with a `RemoveEffect` has a death spawn. That the API tells each instance apart is **Believed**

**Provenance:** `effects-buff-moments`

### `buff-moments`

**State:** tracked-gap

**What holds:** `MarkEffect` is stored at buff `+0x98` and is **Believed** never played, so nothing is drawn for it (29 rows, all `Healing`): a scan of the whole code segment finds no call to its getter but the preload's, and no read of it is found in the logic or the battle graphics, including the code outside any function (findings, "A fourth pass"). A buff with damage and no `HitEffect` plays a default the tables' root holds at `+0xec0` on each hit. It is the client's fallback damage effect: an attack row with no `DamageEffect` plays it too, unless its `UseFallbackDamageEffect` is false, and no row sets that column. `SwitchTeamContinuosEffect` (`+0x218`) is played by the buff object only behind a flag

**What is not, and what is missing:** Not drawn: the default's name (no fixed-offset store was found in the code decompiled, and the six other store sites belong to other objects; 26 rows with damage and no `HitEffect`, Poison, Tornado and Earthquake among them), and `SwitchTeamContinuosEffect`'s flag. A third pass found no default hit effect named in the globals tables. A read of `MarkEffect` through a computed offset, or outside the logic and battle graphics, is not ruled out. The buff removal handler also plays a buff's `ProjectileEffect` (`+0x178`), which no 16.635.3 row sets. Follow-up: [#202](https://github.com/timtruthful/crforge-render/issues/202)

**Provenance:** `effects-buffs`, `effects-buff-moments`, `colour-buff-filter`

### `status-tints`

**State:** approximated

**What holds:** A buff row's `FilterFile` and `FilterExportName` (32 reached rows: Freeze, Poison, Rage, Invisibility and others) loop on the unit's body, or a tower's art, while the API tells the buff, frame by its clock's share of the clip, by the 16.402.20 filter object. Several compose: multiplies multiply, adds add, held to 255

**What is not, and what is missing:** The loop and transform flags at buff row `+0x139` and `+0x138` are Believed unset. A buff's `ShadowAlpha` (5 rows, Invisibility among them) is not applied, and the shadow takes no look, so an invisible unit keeps a full shadow. The filter on a group's other members (a flag on the owner's row) is not applied. The client's alpha skip is not applied. Clocks step 50 ms a tick where the client's step a display frame, so a filter shows every few of its frames, and holds between ticks. Never seen running

**Provenance:** `colour-filter`, `colour-buff-filter`

### `clone-look`

**State:** approximated

**What holds:** An entity the API tells as a clone loops `filter_hologram_character`, or its row's `CustomCloneFilter`, on its body: the 16.402.20 character and projectile graphics

**What is not, and what is missing:** The file is Believed `sc/effects.sc`. The clone test is Believed the one `isClone` answers. The client's `Hologram`-named rows are not looked for

**Provenance:** `colour-clone`

## Beams

### `beams`

**State:** approximated

**What holds:** A clip with a `FlashWidth` and a target turns to it and stretches along its x by the distance over the width, its own scales dropped, by the 16.402.20 clip component; the target is kept to its entity as told. `TargetedHitEffect` (Tesla, Electro Wizard, Zappies; Battle Ram's is not a beam) plays at the attacker on each strike told, aimed at the victim. `AttackStartEffect` is aimed at what its unit targets

**What is not, and what is missing:** **Believed** moments: the readers of these columns were not traced. Under a location's camera the turn and the distance are taken on its screen, in clip units after its factors across and along (with no location, on the plugin's straight-down screen), as the client takes them on its layer after the mapping (`FUN_0092a994`, [`aim-angles.md`](../findings/aim-angles.md), issue #74). The pivot clip offset (`PivotClip`, `attack_pivot`), `ParentLookAtOffsetRadius` and `TargetEffectY` are not applied, so a beam starts at the unit's feet. A wind-up's target is the entity told at the unit's target place, else the place

**Provenance:** `colour-beams`, `colour-beam-moments`, `aim-pose-actions`

### `beam-stages`

**State:** approximated

**What holds:** `TargettedDamageEffect1` to `3` (Inferno Tower, Inferno Dragon and its evolution, Mighty Miner) last from the first strike on a victim until the attacker stops attacking, either leaves or it strikes another; stage 2 once the battle's attack timer passes `VariableDamageTime1`, 3 once it passes both, crforge's window walk on the timer told (`attack-timer`), so a retarget and a speed buff are followed

**What is not, and what is missing:** `DamageLevelTransitionEffect*` and `FlameEffect*` at a stage change do not play (`other-columns`)

**Provenance:** `colour-beam-moments`

## Not drawn

The bake counts these in `effects-manifest.json`'s `notDrawn`.

### `effect-filters`

**State:** approximated

**Known:** 16 reached `Filter` components recolour the entity their effect is placed at, for their clip's length or looping with their effect, through the colour channel on `Scene.Sprite`

**Missing:** The owner is Believed the entity the effect is placed at. W-16's G7: restriction to named parts and `Filterable` are not applied. The transform flag (effect `+8`) is not applied. Its `Layer` is unused, as in the client

**Provenance:** `colour-effect-filter`, `colour-channel`

### `other-filters`

**State:** tracked-gap

**Known:** The character graphics also make a looping `LoopingFilter` (14 rows in the data), with the transform flag, and the deploy base animation (the `DashFilter` is `dash-filter`'s) (`DeployBaseAnimExportName`, `filter_deploy_unit_*`)

**Missing:** Not drawn: not part of this increment

**Provenance:** `colour-filter`

### `prefab-effects`

**State:** tracked-gap

**Known:** Forms needing 3D are out of the walk, so no reached effect has one

**Missing:** The 3D step (W-16 G3, G4)

**Provenance:** `effects-bake`

### `screen-shake`

**State:** tracked-gap

**Known:** 62 reached effects set `ShakeScreen`. W-16: scale by 0.001, longest wins

**Missing:** The camera is the host's rectangle; no shake is applied

**Provenance:** `effects-bake`

### `particle-features`

**State:** tracked-gap

**Known:** `Shadow` on 43 reached emitters, tail length 99, `TrailSWF` 23, `SpecialEffect` 19, `AngularSpeed` 8, `ParticleSpecificFollow` 4, `FrameFromAngle` 2, `ResourceFromAngle` 1, `Modifiers` 1. All in the read routines except `Modifiers`

**Missing:** Not implemented: fields are loaded and ignored, so these rows look simpler than they are

**Provenance:** `effects-particles`

### `particle-clip-label`

**State:** tracked-gap

**Known:** A first-frame label also starts a particle's clip

**Missing:** The label's string lies outside the capture's static data

**Provenance:** `effects-particles`

### `emitter-replace`

**State:** tracked-gap

**Known:** 4 reached components set `EmitterReplaceType`, played as named. **Believed** tower skins

**Missing:** W-16's G6: what fills them

**Provenance:** `effects-bake`

### `other-columns`

**State:** tracked-gap

**Known:** The bake keeps only the columns above, `LandingEffect`, `DestroyAtLimitEffect`, `DashStartEffect`, `ChargeEffect` and `DashEffect` among them (`landing`, `limit`, `dash-charge`)

**Missing:** Not fired, no moment established: `DashHitEffect`, `MorphEffect`, `ShieldLostEffect`, `FlameEffect1` to `3` (the inferno's muzzle, a turn-only beam), `LoadAttackEffect*`, `DamageLevelTransitionEffect*`, `AppearEffect`, `HideEffect`, `SpawnCharacterEffect`, `SpawnPathfindEffect`, `IngamePathfind*Effect`, `AbilityPendingEffect`, `DragEffect`, `TargettedEffect`, `PingpongDeathEffect`, `ReflectedAttack*`

**Provenance:** none yet

### `card-play-effect`

**State:** approximated

**Known:** **Rule from client 16.402.20 (#178, #191).** On the tick the API tells a play (`TickFrame.plays`), before what appears on it, the `Effect` of the spell row it put down (the form's row, as `deploy-timer-play`; a Mirror's, the repeated card's) starts at the placed point, following nothing, at no angle and scale 1; then, for a Mirror's hand card, the Mirror's own (`deploy_mirror`), as the play routine and its caller spawn them with no owner. **Its version is the client's rule:** the world's effect listener [`FUN_00950258`] takes the effect's `EnemyVersion` when the playing player is not the viewing one, here the side at the bottom of the view. Only Lightning's `spell_lightning_deploy` and Mirror's draw on 16.635.3: the other spell rows' effects, `CharacterDeploy` on every troop play and the Graveyard's `Spell_graveyard_cast` (issue #173) among them, are sound only, which their sound plays (`audio-spell-cast`). `traces/card-plays.json` (gate `renderCardPlays`) plays both sides' Lightning and a Mirror repeating one. Held by `EffectsTest` and `CardPlaysTest`

**Missing:** The card's two bits (bits 17 and 18 of the card word, **Believed** its star level) pick `PrestigeVersion`, `2` or `3`; crforge does not model star levels, so level 0 is drawn (no prestige version; on 16.635.3 `spell_lightning_deploy`'s `PrestigeVersion` is itself). Neither drawn effect has another `EnemyVersion`, so the version rule changes no picture yet. Draw order against the play's units is **Believed** (their graphics are made after the spawn). A Mirror with no card told before it spawns only its own, which no trace shows. From data 17.456.261206 the evolved Mirror (`Mirror_EV1`, now in use) and a Mirror in the hero slot can be played; which row's effect the client spawns for either (the repeated card's evolved form, the Mirror's evolved row) is not read, and no trace plays one (#234). Plays are resolved by the deploy timers, so nothing spawns without a HUD bake

**Provenance:** `effects-card-play`

### `effect-sound`

**State:** tracked-gap

**Known:** A component's `Sound` is left to the audio increment

**Missing:** Sound-only components are dropped from this bake

**Provenance:** `effects-bake`

### `effect-step-back`

**State:** tracked-gap

**Known:** A new `battleStarted` empties what plays. At its first tick told, what lasts starts from its start: a unit's `ContinuousEffect`, a projectile's trail, an area effect's emitters, a buff's lasting effects

**Missing:** As `step-back-history`: one-off effects running at the tick stepped back to are absent, and lasting ones restart instead of going on from where they were

**Provenance:** `effects-hook`
