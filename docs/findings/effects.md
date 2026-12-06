# W-22 step 4, part 2: the game's 2D effects

Assets and tables: client 16.635.7, data 16.635.3. **Code rules: client 16.402.20**, the only readable `libg`. Crforge fork `e7eecc41`, whose API tells statuses, deaths and strikes. Sources are in [`../provenance/effects.md`](../provenance/effects.md), gaps in [`../parity/effects.md`](../parity/effects.md).

## Answer

**The renderer now plays real effects from the battle's ticks.** Deploy dust, muzzle flashes, projectile trails, impacts, melee hits, explosions, deaths, tower blasts, spell particles, footsteps and buffs' effects come from `legacy_vfx/effects.json`, `emitters.json` and the `.sc` art, unchanged. The battle with the plugin still equals the battle alone on every tick, and the scene hashes hold across fresh JVMs.

**That is not parity.** Nothing here has been compared with the real game, since no recording exists. Every timing and motion rule below was read in 16.402.20 code and applied to 16.635 assets, so each is `approximated`, never `matched`. Particle outcomes are deliberately not the client's: they come from a trace-seeded stream (W-13).

**Deaths, strikes and statuses are the battle's own.** The API tells each death with its place and cause, each attack's own hit with attacker and victim, and each entity's buffs, so none of these is inferred. A buff's colour filter now recolours its unit ([`effects-colour.md`](effects-colour.md)). Its hit and removal effects are drawn on moments derived from what the API tells ("A buff's moments" below), and its mark is still not drawn: [`../parity/effects.md`](../parity/effects.md).

See it: [`moments.png`](../renders/effects/moments.png). The still and the hashes in its `summary.txt` are from before the review fixes, so they are not the committed scene hashes.

## This closes W-05's gap G6

W-05 and W-16 left open when `ProjectileEffect`, `DamageEffect`, `DeathEffect` and `HitEffect` fire. A bounded read found the logic-side effect spawner, a listener held by the world and called with a position and an effect, and followed its callers. **All four fire from logic code, not from clip progress. Known (code, 16.402.20).**

| Column | When | Where | Tag |
|---|---|---|---|
| `ProjectileEffect` | As a projectile is created, in the attack's fire routine | At the **new projectile**, not the attacker. A value on the projectile's row can replace it | Known (code) |
| `HitEffect` (projectile) | In the impact routine | At the projectile's **end point**, or its current position on one call path | Known (code); the path choice is Believed |
| `DeathEffect` (projectile) | In the impact routine, instead of `HitEffect`, on rows with `ProjectileRange` and more conditions | At the end point | Known (code); exact condition Believed |
| `TrailEffect` | Started by the projectile's graphics object, handle held | Attached to the projectile | Known (code) |
| `DamageEffect` | Put in the damage packet by the attack's fire routine, and read when the packet is applied to the victim | The victim. The last spawn call was not traced | Known (code) for the path; **Believed** for the position |
| `DeathEffect` (unit) | The object's death routine, after it marks itself dead | The object's own position | Known (code); the guard above it was not recovered |

Two corrections to earlier tickets:

- **The W-05 field map is off by 8 bytes for two columns.** `DamageEffect` is at `+0x128`, its special at `+0x130`, and `DeathEffect` at `+0x1d0`. The accessors show this directly: a load pair at `+0x128`, and a load at `+0x1d0`.
- **`DeathEffect` has an override chain.** The object's own value, then a buff's `DeathEffectOverride`, then the row. So some deaths need the status API.

## Moments, and how each is told

| Moment | How the renderer knows | Tag |
|---|---|---|
| `SpawnEffect` | An entity's first tick | Known (code) for one of the three paths W-05 found; the others are not separated |
| `ProjectileEffect` | A projectile's first tick, from the nearest of its side's rows that fire it, attackers first | Derived. Only the row matters, so a wrong entity of the same row is harmless |
| `TrailEffect` | A projectile's first tick, until it leaves | Derived |
| `HitEffect`, projectile `DeathEffect` | A projectile leaves: at its last aim | Derived. A removal with no impact looks the same |
| `ScaledEffect`, `LoopingEffect`, `OneShotEffect` | An area effect's first tick, until it leaves. Its emitters are played here, and its `SWF` parts stay with the roster | Derived; `Looping` Believed |
| `AttackStartEffect` | The attack rule enters its wind-up, each cycle: the timer is in the stretch and was not on the tick before, or was in another cycle's. On a unit's first tick told, a timer already in the stretch enters it, as no tick came before | W-05's rule, on the battle's attack timer told on the frame (`attack-timer`), followed on every tick whatever the state. The repeat latch is not traced |
| `MoveEffect` | The run clip passes `action_frame1` or `action_frame2` | W-05's rule, on the derived clip phase |
| `ContinuousEffect` | A unit's first tick out of deploying, until it leaves, attached to it | Believed (W-05) for the lifetime. Attached: Known (code) for the spawn's arguments, Believed for the flag's meaning |
| `DamageEffect` | A strike the API tells, at the victim. `DamageEffectSpecial` for a special hit where the row has one, as the client's accessor falls back | Known (sim) for the moment; the position is Believed, as above |
| Unit and building `DeathEffect` | A death the API tells, at where it died, whatever its cause. A buff's `DeathEffectOverride` replaces it | Known (sim) for the moment. A kamikaze's end plays its `KamikazeEffect` and no death effect ([`effects-colour.md`](effects-colour.md)) |
| `DestroyAtLimitEffect` | A `DestroyAtLimit` row (Phoenix Egg) gone with no death told, at where it was last told: the 16.402.20 spawn routine plays it as the row's `SpawnLimit` is used up | Known (code) for the rule; the leave as the limit is Derived from the API's contract |
| `LandingEffect`, from a jump | The first tick a unit is told out of `JUMPING`, at it: the 16.402.20 state setter plays it as the unit leaves logic state 5 | Known (code) for the moment |
| `DashStartEffect` | A dash moment `WINDUP_STARTED` the API tells: the 16.402.20 targeting update plays it as it loads the dash wind-up timer from a timer at or under 0 | Known (code); the tick is the fork's |
| `LandingEffect`, from a dash | A dash moment `LANDED` the API tells: the movement update's dashing branch plays it as it lands the dash, with the landing's damage, while a row with a landing time is still held | Known (code); the tick is the fork's |
| `ChargeEffect` | A unit told `MOVING` with a charge progress of 10000 or more, whose art has a clip for the charge's slot (a 2D row's `charge1`, a 3D actor's `Charge` state), after a tick it was not: the 16.402.20 character graphics update plays it as it takes slot 3 from another | Known (code) for the rule; the slot's clip as `charge1` is Believed (W-05) |
| Tower `DeathEffect` | A tower's death the API tells. Its lasting ruin particle is skipped: the arena draws ruins (`fm/crv-arena`) | Known (sim) |
| A buff's effects | Its row in an entity's statuses appearing and going: below | Known (code) |
| A buff's `HitEffect`, `RemoveEffect` | A hit derived from an instance's time told; an instance told last tick and not now: "A buff's moments" below | Known (code) for the rules; the moments are derived |

**Where the graphics hooks place what they play (Known, code, 16.402.20).** The jump's and the dash's `LandingEffect` and `DashStartEffect` are handed to the unit's graphics through its hook `+0x80`, and `ChargeEffect` through its hook `+0xc0` at scale 1. Both spawn at the unit's logic position with the unit as owner and are not attached: such an effect stays where it started unless its own `FollowParent` is set, which none of these 16.635 effects sets. A `ChargeEffect` whose effect sets `Loop` is spawned attached instead, and its stop was not read; none loops on 16.635, so the plugin always plays it once (tracked gap). The spawn's angle argument was not identified (`spawn-angle`). Provenance `effects-dash-charge`.

An effect fired on tick T shows from T's scene. A battle's first tick told may be far into the battle, after a step back, so nothing that comes from something appearing fires on it: no `SpawnEffect`, no `ProjectileEffect` and no buff's one-off `Effect`. Deaths and strikes cannot fire on it either, since the API's first frame carries none. What lasts starts from its start. Clip-driven moments are not held back: a footstep needs a previous tick's pose, so none fires, but `AttackStartEffect` fires if a unit's attack timer is in the wind-up stretch on that tick, as no tick came before.

## Status effects

**Known (code, 16.402.20).** A buff on a unit has a graphics object, made as the buff appears, updated each frame, and gone with the buff. The buff loader's name and store sequence gives the columns, and the constructor's loads agree.

| Column | When | Where |
|---|---|---|
| `Effect` | Once, as the buff appears | At the owner, by `EffectScale` |
| `PreContinuousEffect` | As the buff appears, if the row has one | Attached to the owner, by `PreContinuousEffectScale` |
| `ContinuousEffect` | As the buff appears without one, or once the first ends or `PreContinuousEffectExclusiveTime` passes. `LoopContinuousEffect` makes it loop | Attached, by `ContinuousEffectScale` |
| `TopEffect` | As the buff appears | Attached, lifted by `TopEffectVerticalOffset` × 2 over the screen's y scale, in scene units |

The lasting ones stop as the buff goes (**Believed**: the object's destructor was not read). At a battle's first tick told, a buff already on shows what lasts, not its one-off `Effect`. One buff of a name plays at a time on an entity. `MarkEffect`, `HitEffect`, `RemoveEffect` and `SwitchTeamContinuosEffect` are not read by this object: the next section has the two the logic plays.

## A buff's moments

**Known (code, 16.402.20)** for the rules; the moments are derived from the statuses the API tells, as the API tells no buff hit and no removal. Issue #58.

The logic keeps a character's buffs in a list (character `+0x248`), each an instance whose row is at instance `+0x18`. The list's update visits each instance from the last to the first [`FUN_010c0748`]: the instance's tick [`FUN_01086668`], then a removal if its time is spent [`FUN_01086c1c`, `FUN_010c0558`].

| Column | When | Where | Tag |
|---|---|---|---|
| `HitEffect` (buff `+0x248`) | On each hit of the buff's damage over time whose damage is above 0. The instance's tick steps its time by 50 ms, then counts one visit toward a hit; the hit comes as the count reaches the hit frequency over 50, and the count starts again. A negative `HitFrequency` hits once, on the first visit | The carrier: the tick puts the effect in the damage packet [`FUN_010ca4d8`, packet `+0x18`], and applying the packet plays it on the carrier's graphics hook at 100% [`FUN_010cb29c`, hook `+0xc0`] | Known (code) |
| `RemoveEffect` (buff `+0x180`) | As an instance is removed through the list's removal [`FUN_010c0558` calling `FUN_010c1884`]: its time spent, or a removal by rule | The carrier, by `RemoveEffectScale` (buff `+0x270`) when set: hook `+0xb8` with the scale, else hook `+0xc0` at 100% | Known (code) |
| `MarkEffect` (buff `+0x98`) | Never, **Believed** (a fourth pass, below): nothing but the preload calls its getter. Before that pass, its getter's only caller is the preload [`FUN_00f6d00c`], and its column name is referenced only by the loader. A decompile of every function in the logic (`0x1070000` to `0x1120000`) and buff graphics (`0x920000` to `0x960000`) ranges finds no read of an instance's row at `+0x98` in the one decompiled form searched. A reader in another form or path was not ruled out | - | Believed (code) |

Two paths remove instances without the removal routine, so they play no `RemoveEffect`: clearing the whole list [`FUN_010c06b4`], and removing the instances of rows with a death spawn [`FUN_010c259c`, row `+0x1c4`]. Which events call them was not read: the clear is **Believed** to be the carrier's death, as the sim's own notes say a death removes nothing.

A buff with damage and no `HitEffect` passes a default instead: an effect the tables' root holds at `+0xec0` [`FUN_00f19dc0`]. The attack's fire routine uses the same default when a row has no `DamageEffect` and its `UseFallbackDamageEffect` (row `+0x138`) is set. That column is read as a flag that defaults to true, and no row in the 16.635.3 tables sets it, so every attacking row without a `DamageEffect` takes the fallback too. So this one effect is the client's fallback damage effect. Its name was not read, so it is not drawn (`buff-moments` in the parity list). No decompiled function from `0xe00000` to `0x1200000` stores to `+0xec0` except the tables' two clears. Six instruction sites elsewhere store at that offset and were not followed. How the slot is set is not established.

**A fourth pass (issues #58 and #202), by the spawns rather than the column.** The logic spawns effects through the world's effect listener (world `+0x90`), as the card play does, and through units' graphics hooks, as the buff hit and removal do. A decompile of all 2,800 logic functions (`0x1070000` to `0x1120000`) for a load of `+0x90` finds the listener called in ten functions. Eight pass an effect: the card play and its Mirror (the spell row's `Effect`), the attack's fire routine (`DamageEffect` or the default), the damage packet's apply, the buff removal handler, and three more. Two of those read the unit's row through other offsets and getters [`FUN_010800bc`, `FUN_01085244`], and the third passes on an effect its three callers give it [`FUN_0108f978`], which were not followed. The other two [`FUN_01083990`, `FUN_010a3d08`] call slot `+0x60` with the unit itself. Of the effects traced, none is a buff row's `+0x98` or the character row's `+0xf8` (`DashEffect`). The callers of the graphics' own spawn [`FUN_0092dcb0`, `FUN_0092dc54`] outside the battle graphics range read before were decompiled too: their effects are named globals, UI and trophy-road names, a 3D action row's `+0xf0`, and in one [`FUN_009d2de0`] an entry of a list that was not followed. None reads either column directly. The removal handler also plays the buff row's `ProjectileEffect` (`+0x178`, set when that column is) through the listener, but no 16.635.3 row sets that column, so there is nothing to draw. Two scans close the gaps those decompiles leave. Ghidra left some code outside any function, and a decompile of every function skips it: the `DashEffect` read #170 found sits in such a stretch. A scan of every word of the code segment for a branch to `MarkEffect`'s getter [`0x00edae54`], whether Ghidra disassembled it or not, finds only the preload's call. The same scan finds both of #170's calls to `DashEffect`'s getter, so it does find calls in that code. An instruction scan of the logic and battle-graphics ranges finds five loads at `+0x98`, and no pair load at `+0x90`, outside any function: a virtual call, a static, an array and two member clears, none of them a buff row. So `MarkEffect` is **Believed** never played in 16.402.20: nothing calls its getter but the preload, and no read of it is found in the logic or the battle graphics. Not ruled out: a read through a computed offset, or code outside those two ranges. The renderer draws nothing for it, as the client is believed to. All 29 rows that set it name `Healing`, the Heal spell's effect, including Rage, the slows and the Tornados, which in the game show no heal effect (**Believed** from the data alone, so it is not used to decide anything).

The default's slot was looked at again. The six other store sites at `+0xec0` belong to other objects: another object's member, cleared after a delete [`0x00d5e84c`], two constructors that zero a 32-bit field [`0x01202514`, `0x01507054`], and three statics [`0x00e1e498`, `0x00f5fcd4`, `0x015d13c8`]. Six functions call the default's getter: the buff tick and the attack's fire routine as before, and the play routine, which falls back to it when a virtual call (`+0x150`) on its first argument gives nothing [`FUN_0109f47c`]; two more callers [`FUN_01097be8`, `FUN_0109188c`] were not read. How the slot is filled is still not established.

**Why a column name with no code reference proves nothing.** A whole-program scan for code that builds a column name's address finds `MarkEffect` and `DashEffect` only in their loaders, and finds nothing at all for `SpawnEffect`, the area column's name. But the character's `SpawnEffect`, which the client plays ([`deploy.md`](deploy.md)), has the same name, so its column too is bound with no reference to the name; and `MoveEffect`, `LoopMoveEffect` and `DeathSpawnDeployTime` have no reference at all. So some columns are bound without their names in code, and the missing reference does not show that the area's `SpawnEffect` is unread.

**How the renderer tells the moments.** The API tells each instance with its time left and its whole time; a refresh adds the same amount to both. So the visits an instance has had are its whole time less its time left, over 50 ms, which matches the sim's own visit: step, count, then remove (crforge `BuffComponent.visit`). A hit fires on a tick whose visit count is a multiple of `HitFrequency` over 50 (at least 1), at the carrier, for rows with a `HitEffect` and a `DamagePerSecond` above 0, or a `CrownTowerDamagePerHit` above 0 on a crown tower. An instance last told with 50 ms or less left, gone now, had its last visit this tick: that visit's hit fires too. An instance told last tick and gone now plays the row's `RemoveEffect`, once per instance, unless the API tells the carrier's death this tick. At a battle's first tick told, neither fires.

Not derived, so not drawn: rows with `HitTickFromSource`, whose count follows the age of the area effect that applied them, which is not told, and buffs that never run out, which tell no time. No row with a `HitEffect` is either in 16.635.3.

**Rows (16.635.3, counting columns taken from a base row).** `HitEffect`: 24 rows, all the Vines snares (`vine_spell_hit_01`), each with `HitFrequency` 1000 and `DamagePerSecond` 60. `RemoveEffect`: 21 rows, 20 Vines snares (`vine_spell_*_trap_end`) and `Hunter_crazy_2_Invisibility` (`Goblin_Bush_Die_Spell`). `MarkEffect`: 29 rows, all naming `Healing`.

## A card play (issue #178)

Code: client 16.402.20; data 16.635.3. Sources: `effects-card-play` in [`../provenance/effects.md`](../provenance/effects.md); row `card-play-effect` in [`../parity/effects.md`](../parity/effects.md).

**What the client does (Known).** The logic's play routine resolves the spell row the card puts down in its form (the row `deploy-timer-play` and `audio-030` take), makes the play's units, hands the play to the battle graphics (its `CastSound`), and then, if that row's `Effect` is set, spawns it through the world's effect listener at the placed point, height 0, with no owner. Its caller then does the same with the hand card's own row's `Effect` when that row is a Mirror. So a Mirror's play spawns the repeated card's row's `Effect`, then the Mirror's.

**What it draws on 16.635.3.** 304 of the 375 spell rows set an `Effect`, but only two draw anything: `spell_lightning_deploy` (Lightning: the clip `spell_lightning_radius_deploy` and eight emitter parts) and `deploy_mirror` (Mirror: one emitter). The rest are sound alone: `CharacterDeploy` on 286 rows, every troop play, and `Cast_RainOfArrows`, `Spell_freeze_cast`, `Spell_graveyard_cast`, `log_deploy`, `barb_log_deploy` and `goblin_barrel_spawn`. `vfx_mirror_evo_deploy`, the evolved Mirror's, is a Prefab and on a row not in use. So the Graveyard's cast (issue #173) draws nothing: its remaining difference is not here. The effects bake now keeps each played row whose `Effect` draws, as a `SPELL` section of its row, from the pool's forms (each visible, in-use hand card's row and the forms its `EvolvedSpells` lists): Lightning and Mirror. Its merged rows equal crforge's decoded tables on `Effect` for all 375 rows.

**Which version it draws (Known, issue #191).** The world's effect listener is the battle screen's object made by `FUN_0094fa54` (vtable `0x0198d5e8`), set on the world by the battle screen. The play's call is its slot `+0x48` [`FUN_00950258`], which takes the point, the effect, the owner (0 here), the playing player's account id (`FUN_01093fc0`: the player's `+0x78` looked up in the battle's players) and the card's two bits. It spawns through the graphics' spawn [`FUN_0092dc54`, then `FUN_0092dcb0`] with an enemy flag, which swaps the effect for its `EnemyVersion` (effect `+0x78`, which the effect loader resolves and falls back to the effect itself). The flag is set when the playing player is not the one viewing the battle: not the battle's local player, and not the screen's own player or, in a two-player team mode, that player's teammate [`FUN_009590b0`]. So a play by the viewing side draws the effect itself, and a play by the other side draws its `EnemyVersion`. The renderer's viewer is the side at the bottom of the view, as for every other effect, so the rule it drew before (**Believed**) is now the client's. The card's two bits (`FUN_00f80604`: bits 17 and 18 of the card word) become the spawn's version level: 1, 2 and 3 take `PrestigeVersion`, `PrestigeVersion2` and `PrestigeVersion3` (effect `+0x88`, `+0x90`, `+0x98`), after the enemy swap. The bits are **Believed** to be the card's star level. crforge does not model star levels (the fork's API 1.9 notes say so), so the renderer draws level 0, the effect without a prestige version. On 16.635.3 `spell_lightning_deploy` names itself as its `EnemyVersion` and `PrestigeVersion`, and `deploy_mirror` names neither, and neither effect's emitters name an `EnemyVersion`. So neither choice changes a picture yet.

**How it is drawn.** On the tick the API tells a play (`TickFrame.plays`), before anything that appears on that tick, the played row's `Effect` starts at the placed point, following nothing, at no angle and scale 1, then a Mirror's own; the plays are resolved as the deploy timers resolve them, which needs the HUD bake. Its version follows the rule above: the effect's `EnemyVersion` when the playing side is not the side at the bottom of the view. `EffectsTest` and `CardPlaysTest` hold the rule.

**Seen in a trace.** `traces/card-plays.json` (gate `renderCardPlays`, cue log `traces/card-plays.cues.txt`) plays it: side 0 plays a Knight, then Lightning on side 1's left princess tower (told on tick 221), side 1 plays Lightning on side 0's left princess tower (tick 271), and side 0's Mirror repeats its Lightning on the same tower (tick 583). Each draws `spell_lightning_deploy` at its point, and the Mirror's play also draws `deploy_mirror`'s shards. The translucent disc under each Lightning, blue for side 0 and red for side 1, is not the play's effect. It is the renderer's stand-in for the `Lightning` area, which names no art (`stand-in-entities` in [`../parity/README.md`](../parity/README.md)).

Still **Believed**: that the spawn draws before the units the play makes, whose graphics are made after it, which was not read; and that a Mirror with no card before it spawns only its own effect, which no trace shows.

## Effect playback

W-16's rules, on a fixed 50 ms per tick: an integer clock, components started in list order once it reaches their `Time`, `Loop` never ends by itself while it shows anything, `ForcedLength` ends it or restarts it, and a restart stops what the last cycle started. A nested effect inherits position and scale, not a buff's loop. `EnemyVersion` is chosen when the owner is not the side at the bottom of the view (**Believed**, as for unit art). An effect placed at an entity keeps to it if it follows: a hit to its victim, a launch to its projectile. It shows as high as that entity's body. A particle that does not follow its parent keeps the place and height it spawned at.

**A flip of the view follows the unit art rule.** The flip is the viewer's, not the game's, so the client has no rule for it. As a unit's body takes the other side's art at once, so does every effect playing: each switches to the version for the new view from where it is, its clocks held, and a component takes the part at its place in that version. Particles sent along a direction on the field keep to the field and turn with it; the others keep to the screen. Flipping back returns the same picture.

## Particles

W-16 left how a particle moves unread. **Known (code, 16.402.20)**, in the constructor and step routine reached from the emitter fields' accessors. Times are milliseconds.

| What | Rule |
|---|---|
| Space | Scene units, 500 game units each. The client's screen is `x × 15`, `(y − z / 2) × 12` pixels. The plugin's camera now takes the same 15 and 12 (`camera`, [`unit-art-scale.md`](unit-art-scale.md)); its scene counts 40 game units a clip unit, which that camera turns into one art unit |
| Direction | `ParticleRandomAngle`: min plus a draw. Otherwise evenly by spawn index over the range. **Plus the spawn's angle, always**: 0 for a unit's death, the hit's direction for `DamageEffect`, the flight for a projectile's `HitEffect` or `DeathEffect`, the attacker's heading for `ProjectileEffect`. Graphics-side spawns take 0 here, as their angle was not read. **Plus the owner's facing only for a row with `ParticleAngleRelativeToParent`**: a projectile's flight, else the unit's heading. The owner is taken as the entity the effect is placed at |
| Speed | `ParticleMinSpeed` plus a draw × the effect's scale. **Falls by `Inertia × dt × 0.001`, and stops at 0** |
| Position | Starts at radius `(min + draw) / 2` along the direction, plus `ParticleStartX × 0.1` and an area offset. Moves by `speed × direction × dt × 0.0001` |
| Height | `ParticleStartZ × 0.1 + (vz + g × t / 2) × t × 0.001`, with `vz = VelocityZ × 0.1` and `g = ParticleGravity × 0.0001` |
| Floor | **Every row lands at 0 except `NoBounce` rows, which fall through.** The client's `NoBounce` accessor returns the flag negated, and the particle constructor drops the floor to −1,000,000 only when that is false. An earlier read missed the negation and had it the other way round, so death, deploy and tower debris sank below the ground and drifted down the screen (issue #28). Landing multiplies the direction and height velocity by 0.65, **not the speed**, so under `Inertia` the speed still falls from its own value. `StopOnBounce` stops all instead. Either restarts the height clock |
| Size | `(1 + RandomScale draw) × 0.01 × scale × (StartScale + age × (EndScale − StartScale) / life)` |
| Opacity | `age / FadeInDuration`, times the share left of `FadeOutDuration` at the end of life |
| Turn | `RotateToDirection`: the direction, plus `RotateSpeed × 0.01` degrees per step |
| Frame | `LoopParticleClip`: its own rate, looping. `PlayParticleClipOnce`: its own rate, held. **Otherwise spread over the particle's life** |
| Step | With `Inertia`, fixed 16 ms steps with the remainder carried, three a tick. Without it, one 50 ms step (W-16, W-13's delta) |
| Live cap | `ParticleCount`, at most 100: **an emitter without one spawns nothing**. Even angles spread over this cap, not the row's count. On the client's lowest device tier, without `NoLowEndOptimization`, the cap is a quarter, at least one, so there a row without a count spawns one at a time; that tier is not drawn here |
| Spawn | The emitter steps its particles, then spawns while it lives, then ages. **A step either counts the wait down by its time or spawns, never both**: with the wait at 0 or below it spawns, steps the new particle by the time the wait ran over (without a bounce), adds `ParticleMinInterval` plus a draw to the wait, and spawns again while that is still at 0 or below and there is room. With no room the wait goes back to 0. The first spawn is at the emitter's start |

A first emitter frame label also makes the clip play; that label's string is not in the capture's static data, so it is a gap. Between ticks a particle tweens as an entity does, and its clip frame holds.

## What was run

All on software GL (llvmpipe), on this machine, with Gradle `--no-daemon`, one at a time.

| Check | Result | Tag |
|---|---|---|
| Battle with the plugin against the battle alone | Equal on every tick of `roster-battle`, `archer-duel` and all 25 sweep replays, for both views where run | Known |
| What the hashes changed for | With every effect sprite taken out, the scene text of `archer-duel` and `roster-battle` hashes to `main`'s values exactly: nothing but effects changed | Known |
| Scene hashes | Set, then held in fresh JVMs: `archer-duel`, `roster-battle`, and the sweep. Last verified in fresh JVMs, with the battle with the plugin equal to the battle alone on every tick, on a commit from before the repository's move to the timtruthful account; that commit (`b51e06a` then, and `7ae96d3` for the earlier proof it replaced) is not in the history since the move rewrote it, and the move's old-to-new commit map does not name either. The proof is `data/crv-effects/proof-b51e06a-fresh-jvm.log` in the operator's data (not in the repo) | Known |
| Bake | A second bake gave all 91 outputs identical. A changed lock was refused with nothing written | Known |
| Bake reach | 338 rows, 637 effects, 882 emitters, 45 `.sc` files, 265 MB, no reference unresolved | Known |
| Effects on screen in the sweep | 429 of 637, by effect name | Known |
| Rows with a column whose effect showed, by column | `SpawnEffect` 107 of 107 characters and 11 of 11 buildings. `DeathEffect` 153 of 155 and 23 of 24. `DamageEffect` 41 of 53 and 3 of 3, `DamageEffectSpecial` 2 of 3. `TrailEffect` 71 of 71. `HitEffect` 78 of 86. Projectile `DeathEffect` 4 of 4. `MoveEffect` 26 of 26. `ContinuousEffect` 18 of 18. `ProjectileEffect` 19 of 22 and 4 of 4. `AttackStartEffect` 2 of 2 and 0 of 2. Area `OneShot` 16 of 18, `Looping` 9 of 11, `Scaled` 15 of 22. Buffs: `Effect` 7 of 7, `ContinuousEffect` 5 of 10, `TopEffect` 1 of 1, `DeathEffectOverride` 1 of 1, and `PreContinuousEffect` 0 of 5, since no replay snares | Known, and loose: effects shared between rows count for each. Of the 48 effects used only as a hit's, 38 showed |
| Stand-ins | `Zap`, `LighningSpell`, `DarkMagicAOE` and `Vines_AeO` are not among the sweep's. 31 area effect and 5 projectile rows still are; `coverage.tsv` from `rosterSweep` lists them | Known for this sweep; why each of the four went was not checked row by row |
| Looked at by eye | Ten ticks of `roster-battle`, with the HUD: `moments.png`, rendered before the review fixes. Nothing compared with the game | Known |

The pixel hash is reported, not held, as W-20's gate 3 says.

## Limits

- Code is 16.402.20 throughout: a strong guide for 16.635, not proof. The data fields it reads all exist on this build.
- `.sc` checks show exports exist, not that they look right. Colours come from the files; the ones here were looked at by eye only.
- Sort order inside a paint group is firing order, W-16's G1.
