# W-22 step 4, part 2: the game's 2D effects

Assets and tables: client 16.635.7, data 16.635.3. **Code rules: client 16.402.20**, the only readable `libg`. Crforge fork `b2c663a9`. Sources are in [`../provenance/effects.md`](../provenance/effects.md), gaps in [`../parity/effects.md`](../parity/effects.md).

## Answer

**The renderer now plays real effects from the battle's ticks.** Deploy dust, muzzle flashes, projectile trails, impacts, explosions, deaths, tower blasts, spell particles and footsteps come from `legacy_vfx/effects.json`, `emitters.json` and the `.sc` art, unchanged. The battle with the plugin still equals the battle alone on every tick, and the scene hashes hold across fresh JVMs.

**That is not parity.** Nothing here has been compared with the real game, since no recording exists. Every timing and motion rule below was read in 16.402.20 code and applied to 16.635 assets, so each is `approximated`, never `matched`. Particle outcomes are deliberately not the client's: they come from a trace-seeded stream (W-13).

**Not drawn yet:** every status effect, because the API has no per-entity buffs. A separate API change is adding them, with death and strike events. Until it lands, deaths and melee strikes are inferred from tick differences, with the failure cases listed below.

See it: [`moments.png`](../renders/effects/moments.png).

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
| `AttackStartEffect` | The attack rule enters its wind-up, each cycle | W-05's rule, on the derived timer. The repeat latch is not traced |
| `MoveEffect` | The run clip passes `action_frame1` or `action_frame2` | W-05's rule, on the derived clip phase |
| `ContinuousEffect` | A unit's first tick out of deploying, until it leaves | Believed (W-05) |
| `DamageEffect` | **Temporary.** A melee attacker's derived timer reaches the period, and within a tick the unit at its target point loses hit points or shield | Inferred. Replaced when the API tells strikes |
| Unit and building `DeathEffect` | **Temporary.** An entity leaves in any state but morphing or following-removed, at its last tick's position | Inferred. Replaced when the API tells deaths |
| Tower `DeathEffect` | A tower leaves. Its lasting ruin particle is skipped: the arena draws ruins (`fm/crv-arena`) | Inferred |

An effect fired on tick T shows from T's scene. At a battle's first tick told nothing fires, as a step back's first tick may be far into the battle.

## Effect playback

W-16's rules, on a fixed 50 ms per tick: an integer clock, components started in list order once it reaches their `Time`, `Loop` never ends by itself, `ForcedLength` ends it or restarts it. A nested effect inherits position and scale. `EnemyVersion` is chosen when the owner is not the side at the bottom of the view (**Believed**, as for unit art).

## Particles

W-16 left how a particle moves unread. **Known (code, 16.402.20)**, in the constructor and step routine reached from the emitter fields' accessors. Times are milliseconds.

| What | Rule |
|---|---|
| Space | Scene units, 500 game units each. The client's screen is `x × 15`, `(y − z / 2) × 12` pixels. That agrees with the plugin's 40 game units a clip unit, chosen by eye earlier, within its straight-down camera |
| Direction | `ParticleRandomAngle`: min plus a draw. Otherwise evenly by spawn index over the range. Plus the base angle: flight or heading |
| Speed | `ParticleMinSpeed` plus a draw × the effect's scale. **Falls by `Inertia × dt × 0.001`, and stops at 0** |
| Position | Starts at radius `(min + draw) / 2` along the direction, plus `ParticleStartX × 0.1` and an area offset. Moves by `speed × direction × dt × 0.0001` |
| Height | `ParticleStartZ × 0.1 + (vz + g × t / 2) × t × 0.001`, with `vz = VelocityZ × 0.1` and `g = ParticleGravity × 0.0001` |
| Floor | **Only `NoBounce` rows have one, at 0: others fall through.** The name misleads, and this is as read. Landing multiplies speed and height velocity by 0.65, or stops all with `StopOnBounce`, and restarts the height clock |
| Size | `(1 + RandomScale draw) × 0.01 × scale × (StartScale + age × (EndScale − StartScale) / life)` |
| Opacity | `age / FadeInDuration`, times the share left of `FadeOutDuration` at the end of life |
| Turn | `RotateToDirection`: the direction, plus `RotateSpeed × 0.01` degrees per step |
| Frame | `LoopParticleClip`: its own rate, looping. `PlayParticleClipOnce`: its own rate, held. **Otherwise spread over the particle's life** |
| Step | With `Inertia`, fixed 16 ms steps with the remainder carried, three a tick. Without it, one 50 ms step (W-16, W-13's delta) |

A first emitter frame label also makes the clip play; that label's string is not in the capture's static data, so it is a gap. Between ticks a particle tweens as an entity does, and its clip frame holds.

## What was run

All on software GL (llvmpipe), on this machine, with Gradle `--no-daemon`, one at a time.

| Check | Result | Tag |
|---|---|---|
| Battle with the plugin against the battle alone | Equal on every tick of `roster-battle`, `archer-duel` and all 25 sweep replays, for both views where run | Known |
| Scene hashes | Set, then held in fresh JVMs: `archer-duel`, `roster-battle`, and the sweep | Known |
| Bake | A second bake gave all 91 outputs identical. A changed lock was refused with nothing written | Known |
| Bake reach | 338 rows, 634 effects, 875 emitters, 45 `.sc` files, 265 MB, no reference unresolved | Known |
| Effects on screen in the sweep | 409 of 634, by effect name | Known |
| Rows with a column whose effect showed, by column | `SpawnEffect` 107 of 107 characters and 11 of 11 buildings. `DeathEffect` 153 of 155 and 22 of 24. `TrailEffect` 71 of 71. `HitEffect` 78 of 86. Projectile `DeathEffect` 4 of 4. `MoveEffect` 26 of 26. `ContinuousEffect` 18 of 18. `ProjectileEffect` 19 of 22 and 4 of 4. `AttackStartEffect` 2 of 2 and 0 of 2. Area `OneShot` 16 of 18, `Looping` 9 of 11, `Scaled` 15 of 22 | Known, and loose: effects shared between rows count for each. `DamageEffect` is left out, as ranged rows share theirs with impacts, so this does not show the melee inference working for a given row |
| Stand-ins | `Zap`, `LighningSpell`, `DarkMagicAOE` and `Vines_AeO` are not among the sweep's. 31 area effect and 6 projectile rows still are; `coverage.tsv` from `rosterSweep` lists them | Known for this sweep; why each of the four went was not checked row by row |
| Looked at by eye | Ten ticks of `roster-battle`: `moments.png`. Nothing compared with the game | Known |

The pixel hash is reported, not held, as W-20's gate 3 says.

## Limits

- Code is 16.402.20 throughout: a strong guide for 16.635, not proof. The data fields it reads all exist on this build.
- `.sc` checks show exports exist, not that they look right. Colours come from the files; the ones here were looked at by eye only.
- Sort order inside a paint group is firing order, W-16's G1.
