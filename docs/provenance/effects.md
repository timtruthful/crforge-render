# Provenance: W-22 step 4 part 2, the 2D effects

Findings: [`../findings/effects.md`](../findings/effects.md). Gaps: [`../parity/effects.md`](../parity/effects.md). Asset hashes are in `tools/bake/effects.lock.json`.

**Code source for every `libg` entry.** The analysed Ghidra project at `~/tools/cr-ghidra-proj`, read through `clash-royale-rl/tools/ghidra/q.sh` on a private copy, plus `python3 -I` scans of `clash-royale-rl/captured/libg.decrypted.so`, sha256 `0319b8ec399eabd0ae3a442629850bb5a67380a8740c1589c19787f85a90fa1d`: **client 16.402.20, older than the assets, and never seen running.** Each entry names an anchor; addresses in brackets hold only for that capture. A migration must re-check these against new data, and can re-read them only from a new capture.

**Data source.** `split_3.apk` of `Clash Royale_160635007.xapk`: client 16.635.7, fingerprint 16.635.1, data lock 16.635.3.

### effects-bake: what is baked
- decision: `tools/bake/bake_effects.py` walks the roster's reached rows and the two towers, keeps the moment columns, follows each effect's components, nested effects and enemy versions, and writes `effects.json`, `sc/fx_<file>.json` and atlases apart from the roster's output. Sound-only components are dropped; another package is refused against `effects.lock.json`.
- source:
    - table: `legacy_vfx/effects.json`, `legacy_vfx/emitters.json`, `csv_logic/` rows
    - asset: the 45 `.sc` files and atlases in the lock
    - findings: W-16's composition, W-11's walk through `bake_roster.py`
- version: 16.635.3
- method: run on the package; `tools/bake/test_bake_effects.py`; a second bake gave all 91 outputs identical, and a changed lock was refused with nothing written.
- confidence: Known.
- notes: 338 rows, 637 effects, 882 emitters, 265 MB, no reference left unresolved. The manifest's `notDrawn` sizes each gap. Not committed, as the roster's bake is not: `committed-assets` covers it.

### effects-spawner: the logic-side spawn
- decision: logic-fired effects are those reaching the world's effect listener.
- source:
    - libg: the object at world `+0x90`, called at vtable `+0x48` with x, y, z, effect, owner and angle [`FUN_0108f978` and 24 other callers]. Found by scanning for the load and the indirect call
- version: 16.402.20
- method: instruction scan, then decompile read.
- confidence: Known.

### effects-projectile-launch: `ProjectileEffect` fires at launch, at the projectile
- decision: fire on a projectile's first tick, at its position.
- source:
    - libg: accessor with the special flag, a load pair at row `+0x108`, `+0x110` [`FUN_00ee0438`], whose caller spawns at its second argument's position, a row value `+0x348` on it taking precedence [`FUN_01085244`], called straight after the projectile is added to the world in the attack's fire routine and the burst routine [`FUN_010c619c`, `FUN_010ac32c`]
    - table: `ProjectileEffect` on 52 character and 5 building rows
    - crforge: `core/.../pathfinding/target/HitApplication.java`, the sim's own launch; presentation-api `EntityFrame` for what is told
- version: 16.402.20; data 16.635.3
- method: decompile read. Which entity fired is inferred from side, row's `Projectile` and distance.
- confidence: Known for the moment on 16.402.20; `approximated` here. The burst routine's condition on a stored value, and the special variant, are not applied.

### effects-projectile-end: `HitEffect` and `DeathEffect` at the end point
- decision: when a projectile leaves, fire `HitEffect` at its last aim, or `DeathEffect` on a flying body (`ProjectileRange` set).
- source:
    - libg: the impact routine [`FUN_0109188c`], accessors at row `+0xa8` and `+0x130` [`FUN_00f5ad8c`, `FUN_00f5b088`], the flag [`FUN_00f5a908`]: `ProjectileRange` positive and more fields, not all named
    - table: `csv_logic/projectiles*.toml`: all 14 rows with `DeathEffect` set `ProjectileRange`
- version: 16.402.20; data 16.635.3
- method: decompile read, row check.
- confidence: Known for the routine; Believed for reading the flag as `ProjectileRange` alone.
- notes: per-victim `HitEffect` of a flying body, as it rolls, is not fired: `flying-body-hits`.

### effects-trail: `TrailEffect`
- decision: start on a projectile's first tick, attached; stop when it leaves.
- source:
    - libg: the projectile graphics object's two sites, holding the handle at `+0x314` [`FUN_00955b98`, `FUN_009545e0`], accessor at row `+0x128` [`FUN_00f5b080`]
- version: 16.402.20
- method: decompile read.
- confidence: Known for start and attachment; its follow flag was read as given on the effect's row.

### effects-continuous: a unit's `ContinuousEffect`
- decision: start a character's or building's `ContinuousEffect` on its first tick out of deploying, attached to it whatever its effect's row says; stop it when it leaves.
- source:
    - libg: the character graphics routine that plays the row's `ContinuousEffect` [`FUN_0093fcc8`, called from `FUN_00936e58`; accessor `FUN_00ee0664`] spawns it at the unit through [`FUN_0092dedc`] with the unit as owner and 1 as the flag after the owner. Trails [`FUN_00955b98`] and a buff's lasting effects [`FUN_009348c8`] pass 1 there, and a buff's one-off `Effect` passes 0, so the flag reads as attached to the owner
    - table: `effects.json`: 14 of the 19 character and building `ContinuousEffect` rows name an effect without `FollowParent`: ChampionGuard (`Guardienne_steps`), ElectroSpirit, ElixirGolem1, ElixirGolem2, FireSpirits, GoblinDemolisher_kamikaze_form (`Goblin_Demolisher_Steps_Idle`), Golem, HealSpirit, IceSpirits, IceSpirits_EV1, InfernoTower, Phoenix, PhoenixNoRespawn, SkeletonKing (`ram_steps`)
- version: 16.402.20; data 16.635.3
- method: decompile read of the call and its arguments, compared across the spawn's call sites; `EffectsTest`.
- confidence: Known for the call and its arguments; Believed for the flag's meaning, which is from comparing call sites, not from reading `FUN_0092dedc`. Its lifetime is Believed (W-05).

### effects-damage: `DamageEffect`
- decision: fire the attacker's effect at the victim on each strike the API tells: `DamageEffectSpecial` for a special hit where the row has one, else `DamageEffect`.
- source:
    - libg: accessor with the special flag, a load pair at row `+0x128`, `+0x130` [`FUN_00ee0450`], passed by the fire routine into the damage packet [`FUN_010ca3d4`, packet `+0x18`], read when the packet is applied [`FUN_010cb29c`, after the drain `FUN_010caeec`]
    - crforge: fork `e7eecc41`, presentation-api `StrikeFrame`, `TickFrame.strikes`; desktop `TickEventLog.attackHitLanded`
- version: 16.402.20; data 16.635.3; fork `e7eecc41`
- method: decompile read; `EffectsTest`.
- confidence: Known for the path; Believed for the position, since the last spawn call was not traced.

### effects-death: `DeathEffect`
- decision: fire on each death the API tells, at the place it tells, with a buff's override first.
- source:
    - libg: the virtual accessor with an object value, then a buff's value, then the row's at `+0x1d0` [`FUN_01082898`, `FUN_00ee047c`], and the routine marking the object dead and spawning at its position through the listener [`FUN_0108d5c4`]
    - table: `DeathEffectOverride` on 3 reached buff rows
    - crforge: fork `e7eecc41`, presentation-api `DeathFrame`, `DeathCause`, `TickFrame.deaths`
- version: 16.402.20; data 16.635.3; fork `e7eecc41`
- method: decompile read; `EffectsTest`. The routine's guard and callers were not recovered.
- confidence: Known for the routine and, from the sim, for the moment; the rule stays 16.402.20's.

### effects-buffs: a buff's effects
- decision: from the buffs the API tells each tick, play a buff's `Effect` once as it appears, `PreContinuousEffect` then `ContinuousEffect` and `TopEffect` attached, with their scale columns, and stop the lasting ones as it goes.
- source:
    - libg: the buff loader's names and stores, `Effect` `+0x90`, `MarkEffect` `+0x98`, `TopEffect` `+0xa0`, `TopEffectVerticalOffset` `+0xa8`, `ContinuousEffect` `+0x150`, `LoopContinuousEffect` `+0x158`, `PreContinuousEffect` `+0x160`, its exclusive time `+0x168`, `RemoveEffect` `+0x180`, `DeathEffectOverride` `+0x1b0`, `HitEffect` `+0x248`, scales `+0x260` to `+0x270` [stores from `0xedb148`]; the buff graphics object's constructor, which loads `+0x90`, `+0xa0`, `+0x150`, `+0x158`, `+0x160` [`FUN_009348c8`], and its update switching to the lasting effect [`FUN_00934f74`]
    - crforge: fork `e7eecc41`, presentation-api `StatusFrame`, `EntityFrame.statuses`, `isClone`
- version: 16.402.20; data 16.635.3; fork `e7eecc41`
- method: `python3 -I` scan of the loader's names and stores, decompile read; `EffectsTest`.
- confidence: Known for start and switch; Believed that they stop with the buff, since the destructor was not read; Believed for the top lift's scale. `MarkEffect`'s only getter caller is the preload, so its moment is open.

### effects-particles: particle motion, size, opacity and frame
- decision: the rules in the findings' table. A particle's direction is its own angle draw plus the emitter's base angle, always, and plus its owner's facing only when the row sets `ParticleAngleRelativeToParent`: a projectile owner's own angle, else the unit's facing. The base angle is the spawn call's angle argument: 0 for a unit's death, the hit's direction for `DamageEffect`, the flight's delta for a projectile's `HitEffect` or `DeathEffect`, the attacker's heading for `ProjectileEffect`. Graphics-side spawns take 0 (`spawn-angle`).
- source:
    - libg: emitter fields by their own accessors, anchored by the strings `ParticleMaxSpeed`, `ParticleStartZ`, `LoopParticleClip`, `PlayParticleClipOnce`, `RotateToDirection`, `FadeOutDuration`, `Inertia`, `NoBounce`, `InverseSpeed`, `RandomScale`, each named by decompiling its accessor; emitter constructor [`FUN_00930b90`], spawn [`FUN_009311e8`], particle constructor [`FUN_0092f2c0`], step [`FUN_0092fcc4`, `FUN_009306a4`], fixed steps [`FUN_0093094c`], landing [`FUN_00931d08`], world to screen [`FUN_00957ffc`]
    - libg, the direction: the emitter constructor keeps its spawn's angle argument as the base angle at emitter `+0xd8` [`FUN_00930b90`]; the particle spawn adds the owner's facing only `if (owner != 0 && FUN_00f56d5c(row))` [`FUN_009311e8`], `FUN_00f56d5c` being the `ParticleAngleRelativeToParent` accessor; the listener's angle argument is 0 in the death routine [`FUN_0108d5c4`] and the attacker's heading at the launch [`FUN_01085244`]. Graphics-side spawns go through [`FUN_0092dcb0`], whose angle argument was not traced
    - libg, the live cap: the emitter constructor keeps `ParticleCount` [`FUN_00f56ccc`] at emitter `+0x38`, takes a quarter of it, at least 1, when the device object's `+0x198` is 0 and `NoLowEndOptimization` [`FUN_00f57038`] is unset, then caps it at 100 [`FUN_00930b90`]; the spawn returns nothing once the live count at `+0x84` equals it, and spreads even angles by `index × range / cap` [`FUN_009311e8`]. `+0x198` is **Believed** a device tier, 0 lowest: it is compared with 0 and 2 elsewhere [`FUN_0087076c`, `FUN_00877a6c`], and where it is set was not read
    - libg, the spawn order: the emitter's update steps every particle, calls the spawn routine only while its age at `+0xa0` is under its life at `+0x8`, then adds the step's time to its age [`FUN_009319e8`]. The spawn routine counts the wait at `+0x74` down by the step's time when it is 1 or more, and otherwise spawns, passing the time over, and adds `+0x60` plus a draw of `+0x64 − +0x60` (`ParticleMinInterval`, `ParticleMaxInterval` [`FUN_00f56cfc`, `FUN_00f56d0c`]) until the wait is above 0 or the cap is reached; with no room it sets the wait to 0 [`FUN_00931b90`]. The spawn steps the new particle by that time with no emitter [`FUN_009311e8` calling `FUN_0093094c(particle, time, 0)`], and the step calls the landing only with an emitter [`FUN_009306a4`]
    - libg, the floor: the particle constructor zeroes the floor at particle `+0x1e0` with the 8 bytes at `+0x1dc`, then sets it to `0xc9742400` (−1,000,000.0) when its `param_16` is 0 [`FUN_0092f2c0`]; the spawn passes `FUN_00f56fd0(row) & 1` there [`FUN_009311e8`], and `FUN_00f56fd0` returns `(NoBounce ^ 0xffffffff) & 1`, the flag negated [`FUN_00f56fd0`, the only reference to the string `NoBounce`]. The step clamps the height to that floor and calls the landing when it reaches it from above [`FUN_009306a4`]
    - libg, the bounce: the step passes direction x, direction y, height velocity and speed by pointer [`FUN_009306a4`]; the landing multiplies only the first three by 0.65, or zeroes them with `StopOnBounce`, and restarts the height clock [`FUN_00931d08`]
    - table: `legacy_vfx/emitters.json`
- version: 16.402.20; data 16.635.3
- method: decompile read; `EffectsTest` holds the motion to hand-worked numbers, and `ParticleRulesTest` the live cap, the spawn order, the floor and the bounce.
- confidence: Known on 16.402.20.
- notes: the floor was first read the wrong way round (only `NoBounce` rows landing), as the negation in its accessor was missed; corrected for issue #28. Two constants [`DAT_0043cdc0`, `DAT_0043cdc4`] are 15 and 12 in the file; the area offset and the buff top lift use the same two through globals whose value is only at run time, read as equal (**Believed**).

### effects-random: the stream
- decision: each run has a `SplittableRandom` seeded from the effect's name, owner, tick, place and how many fired that tick. Nothing draws from the battle's source.
- source:
    - findings: W-13's trace-seeded stream; W-16's G8, permanent
- version: not version-bound.
- method: `EffectsTest`, the scene hashes.
- confidence: Known that it is deterministic; it does not reproduce the client's outcomes.

### effects-hook: the boundary
- decision: `crforgerender.effects` knows no scene and no art; `EffectsHook` gives it ticks and clip moments and paints its parts through `Scene.Overlay`.
- source:
    - findings: W-16's layer table for the order within a paint group
- version: not version-bound.
- method: `Scene`'s paint groups take one call; other increments' files are untouched.
- confidence: Known.
