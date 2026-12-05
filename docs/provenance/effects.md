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
- version: 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: run on the package; `tools/bake/test_bake_effects.py`; a second bake gave all 91 outputs identical, and a changed lock was refused with nothing written.
- confidence: Known.
- notes: 338 rows, 637 effects, 882 emitters, 265 MB, no reference left unresolved. The manifest's `notDrawn` sizes each gap. Committed under `plugin/baked/effects/` via git-lfs (`committed-assets`).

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
- version: 16.402.20; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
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
- version: 16.402.20; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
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

### effects-landing: a jump's `LandingEffect`
- decision: a unit told in `JUMPING` and then in any other state fires its row's `LandingEffect` on that tick, at the unit as told, at no angle.
- source:
    - libg: the object's state setter [`FUN_0107f2c8`]: a stored state of 5 with the row's `LandingEffect` (`+0x100` [`FUN_00ee066c`]) set hands that effect to the object's graphics (`+0x58`, vtable `+0x80`) as the new state is stored, as read for the sound (`audio-026` in [`audio.md`](audio.md))
    - table: `LandingEffect` on 12 reached rows that the bake keeps with a drawn effect; the river jumpers have `JumpHeight` 4000
    - crforge: presentation-api `EntityFrame.state`, `EntityState.JUMPING` (the fork's `GridEntityState.JUMPING` is 5)
- version: 16.402.20; data 16.635.3
- method: the sound's read, reused; `ColourTest`, `test_bake_effects`.
- confidence: Known (code) for the moment; the tick is the first told out of the jump. The place: the graphics hook `+0x80` spawns at the unit, its owner, not attached (`effects-dash-charge`, which read it). The spawn's angle argument was not identified.

### effects-dash-charge: `DashStartEffect`, a dash's `LandingEffect` and `ChargeEffect`
- decision: each dash moment the API tells (`TickFrame.dashes`, fork PR #14), in its order, after the tick's entities: `WINDUP_STARTED` fires the entity's row's `DashStartEffect`, `LANDED` its `LandingEffect`, `STARTED` nothing; at the unit as told that tick, else as told the tick before; none on a battle's first tick told. A unit fires its row's `ChargeEffect` on the tick it is told `MOVING` with a charge progress of 10000 or more and its art has a clip for the charge's slot, after a tick it was not (or on its first tick told, when not the battle's first). All three play once at the unit and do not follow it (`Options.NONE`: an effect follows only by its own `FollowParent`). A `ChargeEffect` whose effect sets `Loop` is a tracked gap: the code spawns it attached and its stop was not read; none loops on 16.635, so it always plays once. The bake keeps `DashStartEffect` and `ChargeEffect` on character and building rows.
- source:
    - libg, the moments: as `audio-031` and `audio-032` in [`audio.md`](audio.md): the wind-up in the targeting update [`FUN_010c7e20`, call at `0x010c8988`] and the landing [`FUN_010834e4`, call at `0x01083594`] hand the effect to the object's graphics (`+0x58`, vtable `+0x80`) with no other argument; the charge in the character graphics update [`FUN_00940d44`, `0x00941c60` to `0x00941d28`, `0x00944f2c`]
    - libg, the vtable: the character graphics constructor [`FUN_00939174`] stores `0x0198cd30`, the vtable's address point, the only reference to it (another, `FUN_00936860`); `0x0198cd18` holds two words before it and a null pair. From `0x0198cd30`: `+0x80` is `FUN_0094e784`, `+0xb8` `FUN_0094f200`, `+0xc0` `FUN_0094f11c`
    - libg, the hook `+0x80` [`FUN_0094e784`]: with an effect, takes the logic object's position (`graphics + 8`, its `+0x7c`, `+0x80`, `+0x84` [`FUN_01094298`, `FUN_010942a0`, `FUN_010942a8`]) and spawns through [`FUN_0092dcb0`] with the side's version, the logic object as owner, 0 as the flag after the owner, and stack arguments 0, 1, 1, 0, 1
    - libg, the hook `+0xc0` [`FUN_0094f11c`]: the same position, side and owner, flag 0, through [`FUN_0092dc54`], which calls `FUN_0092dcb0` with stack arguments 1, 1, 1 and the caller's two zeros and then the new run's virtual `+0x38` with 0 (not identified); then sets the run's `+0xb0` to the scale passed, 1.0 here [`FUN_0092ccf0`]
    - libg, the charge's two paths: after `ChargeEffect` [`FUN_00ee0828`], the update tests the effect's byte `+0xad` [`FUN_00f21f3c`]: clear, it calls the hook `+0xc0` with scale 1.0 [`0x00944f2c`]; set, it spawns through `FUN_0092dcb0` itself at the logic object's position with it as owner and 1 as the flag after the owner [`0x00941c8c` to `0x00941d20`]. The effect loader [`FUN_00f217f4`] stores `FollowParent` at `+0xac` and the flag named by the string at `0x004377a4`, `Loop` (the tail of a longer string), at `+0xad`
    - libg, the run [`FUN_0092b7ac`]: with an owner and its last argument set, it places the run at the owner's graphics, then sets its follow byte (`+0xc`) to the flag after the owner, or else the effect's `FollowParent` [`FUN_00f2202c`, `+0xac`]. That this byte keeps the run to its owner is as `effects-continuous` read the flag (Believed)
    - table: on 16.635.3 the bake reaches `DashStartEffect` on `Assassin`, `BossBandit`, `MegaKnight`, `MegaKnight_EV1`; `ChargeEffect` on `BattleRam`, `BattleRam_EV1`, `DarkPrince`, `Prince`, `Ram`, `Recruit_EV1`; a dash's `LandingEffect` on `Assassin`, `BossBandit`, `MegaKnight`, `MegaKnight_EV1`. In the bake's `effects.json` (16.635.3) none of these effects, nor any `LandingEffect`'s, sets `Loop` or `FollowParent`. The six charge effects each hold an `SWF` component with a `TextInstanceName`
    - crforge: fork `e2d3f512` (PR #14): `TickFrame.dashes`, `DashMoment`, `EntityFrame.chargeProgress`, `EntityFrame.CHARGE_COMPLETE`
- version: 16.402.20; fork `e2d3f512`; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: Ghidra 12.1.4 headless decompile and disassembly of the pre-analysed project (`PTRS`, `XREFS`, `DECOMPILE`, `DISASM`); `EffectsTest` (`a_dash_wind_up_plays…`, `a_dash_moment_on_the_first_tick…`, `a_charge_plays_once…`, `a_charge_plays_nothing_where…`), `test_bake_effects`; the effects bake into the committed folder, `committed.py write --only effects`.
- confidence: Known (code, 16.402.20) for the moments, the place (the unit, its owner) and that none of these spawns is attached, so each follows only by its effect's `FollowParent`; the ticks are the fork's. Believed: that the follow byte keeps a run to its owner (as `effects-continuous`), that a 2D row's charge slot is its `charge1` clip (W-05's `_charge1_`), ; a looping attached `ChargeEffect`'s stop was not read, no 16.635 row loops, and the plugin plays it once (tracked gap). Not identified: the spawn's angle argument, which the plugin takes as 0 (`spawn-angle`), and the run's virtual `+0x38` that the hook `+0xc0` calls. A forced custom state shown while charging would replay `ChargeEffect` in the client, as `audio-032` notes; not followed. Slot 16, taken before the charge by status bits not identified, is not followed (#134).
- notes: `dash-charge`, `landing`, `other-columns`. On 16.635.3 the bake gains 10 effects and 8 emitters; `effects.json`, `effects-manifest.json`, `sc/fx_chr_boss_bandit.json`, `sc/fx_effects.json` and `sc/fx_vfx_autochess.json` move, no atlas. The charge effects' `SWF` text parts are drawn without their text (`notDrawn` "SWF text": 6).

### effects-limit: `DestroyAtLimitEffect`
- decision: a unit whose row the bake keeps `DestroyAtLimitEffect` for, gone with no death told, fires it at where it was last told, at no angle. The bake keeps it only on rows with `DestroyAtLimit`.
- source:
    - libg: the object's spawn routine [`FUN_010800bc`], when the row's `SpawnLimit` (`+0x480`) is positive, its spawns left are used up and `DestroyAtLimit` (`+0x3de`) is set, marks the object to go and, if the row's `DestroyAtLimitEffect` (`+0x1d8`) is set, spawns it at the object's position through the world's effect listener, as `effects-spawner`; read for the sound (`audio-025` in [`audio.md`](audio.md))
    - table: `CHARACTER.PhoenixEgg`: `DestroyAtLimit`, `SpawnLimit` 1, `DestroyAtLimitEffect` `egg_phoenix_die`, the one row
    - crforge: presentation-api `TickFrame.deaths`; the API tells a leave at the limit as no death
- version: 16.402.20; data 16.635.3
- method: the sound's read, reused; `ColourTest`, `test_bake_effects`.
- confidence: Known (code) for the rule; that a leave with no death told is the limit is Derived from the API's contract.

### effects-buffs: a buff's effects
- decision: from the buffs the API tells each tick, play a buff's `Effect` once as it appears, `PreContinuousEffect` then `ContinuousEffect` and `TopEffect` attached, with their scale columns, and stop the lasting ones as it goes.
- source:
    - libg: the buff loader's names and stores, `Effect` `+0x90`, `MarkEffect` `+0x98`, `TopEffect` `+0xa0`, `TopEffectVerticalOffset` `+0xa8`, `ContinuousEffect` `+0x150`, `LoopContinuousEffect` `+0x158`, `PreContinuousEffect` `+0x160`, its exclusive time `+0x168`, `RemoveEffect` `+0x180`, `DeathEffectOverride` `+0x1b0`, `HitEffect` `+0x248`, scales `+0x260` to `+0x270` [stores from `0xedb148`]; the buff graphics object's constructor, which loads `+0x90`, `+0xa0`, `+0x150`, `+0x158`, `+0x160` [`FUN_009348c8`], and its update switching to the lasting effect [`FUN_00934f74`]
    - crforge: fork `e7eecc41`, presentation-api `StatusFrame`, `EntityFrame.statuses`, `isClone`
- version: 16.402.20; data 16.635.3; fork `e7eecc41`
- method: `python3 -I` scan of the loader's names and stores, decompile read; `EffectsTest`.
- confidence: Known for start and switch; Believed that they stop with the buff, since the destructor was not read; Believed for the top lift's scale. `MarkEffect`'s only getter caller is the preload, so its moment is open.

### effects-buff-moments: a buff's `HitEffect` and `RemoveEffect`
- decision: play a buff row's `HitEffect` at the carrier on each hit of its damage over time, derived from the instance's time told, and its `RemoveEffect` at the carrier by `RemoveEffectScale` as an instance stops being told, unless the carrier's death is told that tick. `MarkEffect` and the default hit effect are not drawn: `MarkEffect` because 16.402.20 is believed never to play it (the fourth pass), the default because its name is not known.
- source:
    - libg, the list: the character constructor makes the buff list at character `+0x248` [`FUN_0109c460`, `FUN_01099648`]; its update visits instances from the last, calling the instance tick then removing a spent one [`FUN_010c0748`, `FUN_01086c1c`, `FUN_010c0558`]
    - libg, the hit: the instance tick steps the time at instance `+0x8` by 50, counts at `+0x10` while the frequency getter [`FUN_00edaaec`] is above 0 or the raw `HitFrequency` (row `+0xe8`) is negative, hits as the count reaches the frequency over 50 (once, with period 1000, on the first count for a negative one), computes the damage for the period, and with damage above 0 and a hit-points object passes row `+0x248`, or the default when it is 0, into the damage packet [`FUN_01086668`, `FUN_010ca4d8` storing packet `+0x18`]; applying the packet plays packet `+0x18` through the carrier's graphics hook at `+0x58`, slot `+0xc0`, scale 1.0 [`FUN_010cb29c`]. `HitTickFromSource` (row `+0x1a4`) resets the count from the source's age in the same tick [`FUN_01086668`]
    - libg, the removal: the list's removal calls the removal handler [`FUN_010c0558` calling `FUN_010c1884`], which, when row `+0x180` is set, calls the carrier's hook slot `+0xb8` with it and row `+0x270` and scale 1.0 when `+0x270` is set, else slot `+0xc0` with scale 1.0 [disassembly `0x010c1c58` to `0x010c1c7c`, `0x010c1de4`]. The `RemoveEffectScale` stat lookup returns row `+0x270` [`0x00edc3c4` to `0x00edc3d4`]. Both hook slots spawn through the graphics-side spawn with the character as owner, at the character's logic position [`FUN_0094f200` for `+0xb8`, `FUN_0094f11c` for `+0xc0`, both through `FUN_0092dc54` to `FUN_0092dcb0`; the character graphics vtable's address point is `0x0198cd30`]. Corrected in `effects-dash-charge`: this entry first named `FUN_0094eda0` and `FUN_0094ef20`, reading the slots from `0x0198cd18`, two words before the address point; the conclusion, the character as owner, holds. The list's clear [`FUN_010c06b4`] and the death-spawn removal [`FUN_010c259c`] delete instances without the handler
    - libg, the default: [`FUN_00f19dc0`] returns the tables' root `+0xec0`; also used by the attack's fire routine when a row has no `DamageEffect` and row `+0x138` is set [`FUN_010c619c`, `FUN_010c7080`]. Row `+0x138` is `UseFallbackDamageEffect`: the loader beside `DamageEffect`'s reads it as a flag with default true and stores it there [disassembly `0x00ee1f24` to `0x00ee1f4c`, the only reference to the string]; no row in `tables/16.635.3` sets it. Where `+0xec0` is set was not found. A whole-binary instruction scan for the immediate `0xec0` finds stores in the tables' two clears [`FUN_00f157a0`, `FUN_00f158e0`] and at six other sites [`0x00d5e84c`, `0x00e1e498`, `0x00f5fcd4`, `0x01202514`, `0x015d13c8`, `0x01507054`]. Those six were not followed: the `0x00e1e498` site stores to a static, and the `0x00f5fcd4` site stores a 32-bit word, so neither fits the slot. A decompile of every function from `0x00e00000` to `0x01200000` (about 16,000) finds no assignment to `+ 0xec0` or to element `0x1d8` of a word array. How the slot is set is not established
    - libg, the mark: `MarkEffect` is stored at row `+0x98` [loader `0x00edb164` to `0x00edb19c`]; its getter [`0x00edae54`] has one caller, the preload [`FUN_00f6d00c`]; the column's name string [`0x003e5057`] is referenced only by the loader. A decompile of every function in `0x01070000` to `0x01120000` (2,800, the logic) and `0x00920000` to `0x00960000` (738, the buff graphics) finds no read in the form `*(*(instance + 0x18) + 0x98)`. The grep matches only that decompiled form, so a read through a local holding the row is not ruled out
    - libg, the fourth pass (issues #58 and #202): the world's effect listener is the battle screen's object [`FUN_0094fa54`, vtable `0x0198d5e8`; set on the world by [`FUN_010962b8`] from the battle screens [`FUN_00cdd808`, `FUN_00dd4b64`]]. A decompile of all 2,800 functions in `0x01070000` to `0x01120000` for `+ 0x90)` gives the logic's listener calls: slot `+0x48` with an effect in [`FUN_010800bc`] (twice; its row's fields and getters), [`FUN_01085244`] (`FUN_00ee0438`, row `+0x108` or `+0x110`), [`FUN_0108f978`] (an argument from its three callers, not followed), [`FUN_0109ea68`], [`FUN_0109f47c`], [`FUN_010c1884`] (buff row `+0x178`, `ProjectileEffect`, stored by the loader at `0x00edb714`), [`FUN_010c7080`] and [`FUN_010cb29c`], and slot `+0x60` with the unit in [`FUN_01083990`] and [`FUN_010a3d08`]. Of the effects traced, none is a buff row's `+0x98`. The callers of [`FUN_0092dcb0`] outside `0x00920000` to `0x00970000` [`FUN_009a299c`, `FUN_009b0b8c`, `FUN_009d2de0`, `FUN_009d4a80`, `FUN_00bd5870`, `FUN_00bd65c8`, `FUN_00bcdb6c`, `FUN_010b2c78`, `FUN_00ce4fe4`] take named globals, UI and trophy-road names, an action row's `+0xf0` and, in `FUN_009d2de0`, a list entry not followed. A raw scan of every word of `segment_1` (`0x00100000` to `0x0197ed20`) for a `BL` or `B` to the getter [`0x00edae54`] finds one, the preload's [`0x00f6d384`]; the same scan for `DashEffect`'s getter [`0x00ee067c`] finds the preload's and #170's two [`0x0093addc`, `0x0093ae2c`], code outside any function. An instruction scan of `0x00920000` to `0x00970000` and `0x01070000` to `0x01120000` for a load at `+0x98` or a pair load at `+0x90` outside any function finds five loads at `+0x98` [`0x00931eb4`, `0x00939d84`, `0x0096fb38`, `0x010a8fe0`, `0x010b5ac8`]: a vtable slot, a static, an array base and two member clears. The six other `+0xec0` store sites: [`0x00d5e84c`] clears another object's member after a delete, [`0x01202514`] and [`0x01507054`] zero a 32-bit field in constructors, and [`0x00e1e498`], [`0x00f5fcd4`] (a column index) and [`0x015d13c8`] store to statics. The default's getter [`FUN_00f19dc0`] has six callers: the buff tick, the fire routine's two, the play routine [`FUN_0109f47c`] (when the virtual `+0x150` on its first argument gives nothing), and [`FUN_01097be8`] and [`FUN_0109188c`], not read
    - libg, names with no reference: no `adrp`/`add` or `adrp`/`ldr` pair in the program builds the address of `SpawnEffect` [`0x003cf10b`, or its copy at `0x0042c8ac` inside `SpawnCharacterSpawnEffect`], `MoveEffect` [`0x003be8b8`] or `LoopMoveEffect`, and no 8-byte word in memory holds them. The client plays a character's `SpawnEffect` (`deploy`), whose name is the same, so some columns are bound without their name in code, and a name with no reference is not evidence that a column is unread
    - crforge: fork `7239fbc2`, presentation-api `StatusFrame` (`remainingMs`, `totalMs`), `TickFrame.deaths`; core `BuffComponent.visit` and `BuffInstance.step`, `refresh`, `countHit` for the sim's visit, which the derivation matches
    - table: `character_buffs`: `HitEffect` on 24 rows, `RemoveEffect` on 21, `MarkEffect` on 29, counting columns taken from a base row
- version: 16.402.20; data 16.635.3; fork `7239fbc2`
- method: Ghidra 12.1.4 headless decompile and disassembly of the pre-analysed project, a ranged instruction scan for the offsets and the listener calls; `EffectsTest`, and the bake's `test_bake_effects`.
- method (issue #58, second pass): Ghidra 12.1.4 headless, the instruction scans above, and a range decompile that greps each function's C for the offsets.
- method (issue #58, third pass, with #178 and #179): the package's `csv_client/client_globals.csv` and `csv_logic/globals.csv` hold no effect name for a default hit (their effect entries are skins' death effects and `TOUCHDOWN_REF_DEATH_EFFECT`); nothing else was added.
- method (issues #58 and #202, fourth pass): Ghidra 12.1.4 headless on the pre-analysed project, with query commands added for this pass: a decompile grep with context over the logic range, a whole-program `adrp` pair scan, a raw `BL`/`B` word scan of the code segment, and an instruction scan for loads outside any function.
- confidence: Known on 16.402.20 for both rules. **Believed**: that `MarkEffect` is never played (no call to its getter but the preload's anywhere in the code, and no read of it found in the logic or battle graphics; a computed-offset read or one outside those ranges is not ruled out); that the API tells one status per instance and that a status gone from a carrier still told was removed by the handler (a death-spawn row's removal plays nothing in the client but would play here; no row has both); that the clear is the death path; that the default is not empty; that a hit's damage is above 0 whenever the row's base damage is (level and percent scaling are not applied). The hook's placement within the carrier is the graphics-side spawn's, whose angle argument was not traced (`spawn-angle`).

### effects-card-play: a card play's spell `Effect`
- decision: each card play the API tells (`TickFrame.plays`) spawns, as its tick is taken and before what appears on it, the `Effect` of the spell row it put down (the form's row by the resolver, as `deploy-timer-play`; for a Mirror, the repeated card's), then, when the hand card is a Mirror, the Mirror row's own `Effect`: each at the placed point, following nothing, at angle 0 and scale 1, in its `EnemyVersion` when the playing side is not the side at the bottom of the view (the client's rule for the viewing player), and with no prestige version (crforge tells no star level). Nothing spawns at a battle's first tick taken, or with no HUD bake (the plays are resolved by the deploy timers' `CardPlays`). The effects bake keeps, as a `SPELL` section with an `Effect` column, each pool form's row (`Rows.forms`) whose `Effect` draws.
- source:
    - libg, the play: the play routine [`FUN_0109f47c`], after the battle listener's play handler (`+0x58`, vtable `+0xd8`), when the resolved row's `Effect` (`+0x110` [`FUN_00f7e994`]) is set, calls the world's effect listener (`+0x90`, vtable `+0x48`) with the placed point, height 0, the effect, owner 0, `FUN_01093fc0(player)`, 0 and `FUN_00f80604(card)` (the card word's bits 17 and 18), as `audio-030`
    - libg, a Mirror: the play's caller [`FUN_0109ea68`] calls the play routine, then, when the hand card's own row (`FUN_00f80654`) is a Mirror (`+0x179` [`FUN_00f7edfc`]) and that row's `Effect` is set, makes the same listener call with it at the same point
    - libg, the version (issue #191): the world's effect listener is made by [`FUN_0094fa54`] (vtable `0x0198d5e8`) and set by the battle screen [`FUN_00cdd808` at `0x00cdda70`, `FUN_00dd4b64` at `0x00dd4e04`, through `FUN_010962b8`]. Its slot `+0x48` [`FUN_00950258`, at `0x0198d630`; Ghidra had no function there] returns at once for no effect. Otherwise it computes an enemy flag from its seventh argument, the playing player's account id (`FUN_01093fc0`): with a battle screen (`FUN_00ce57cc`, the static `0x01b57038` the screen sets at `0x00cdda80`), false when the id equals the battle's local player's (`FUN_00ce884c()` `+0xa8`, `+0x28` [`FUN_00e39498`]), else not [`FUN_009590b0`], which is true for the screen's own id (`+0x1b0`) and, when [`FUN_00e36e90`] holds, its teammate's; with none, not (id equals the screen's `+0x1b0`). It then calls [`FUN_0092dc54`] with the flag as the sixth argument, its sixth (owner) as the seventh, and its ninth, the card's two bits, as [`FUN_0092dcb0`]'s twelfth. [`FUN_0092dcb0`] swaps the effect for effect `+0x78` [`FUN_00f22124`] when the flag is set. Then, for no owner, it swaps it for `+0x88`, `+0x90` or `+0x98` [`FUN_00f2212c`, `FUN_00f22134`, `FUN_00f2213c`] for a twelfth argument of 1, 2 or 3, when `+0x88` is set. The effect loader [`FUN_00f217f4`] resolves `EnemyVersion` into `+0x78`, falling back to the effect itself [`0x00f21a64` to `0x00f21abc`], and `PrestigeVersion`, `PrestigeVersion2`, `PrestigeVersion3` into `+0x88`, `+0x90`, `+0x98` [`0x00f21e00` to `0x00f21ec0`]
    - libg, not followed: the meaning of the card's bits 17 and 18 ([`FUN_00f80604`], **Believed** the star level), and the slot `+0x40` twin [`FUN_00950170`], which spawns through [`FUN_0092dcb0`] with the same flag
    - crforge: fork `dd64b4f8` (API 1.9): no star level is modelled (its notes say so)
    - trace: `traces/card-plays.json`, written by `:harness:writeCardPlayTrace` ([`WriteCardPlayTrace`]), plays side 0's Knight (tick 100), Lightning on side 1's left princess tower (told on tick 221), side 1's Lightning on side 0's (tick 271), and side 0's Mirror repeating its Lightning (tick 583); `renderCardPlays` holds its scenes, and `traces/card-plays.cues.txt` its cues
    - table: `csv_logic/spells_*.csv` with their TOML rows, read by the roster bake's `Rows`: 304 of 375 rows set `Effect`, equal to crforge's decoded tables (`tables/16.635.3/spells_*.json`) on all 375. Only `spell_lightning_deploy` (`Lightning`, and `Lightning_hero`, which no card lists) and `deploy_mirror` (`Mirror`, and `Mirror_hero`, which no card lists) draw; `CharacterDeploy` (286 rows), `Cast_RainOfArrows`, `Spell_freeze_cast`, `Spell_graveyard_cast`, `log_deploy`, `barb_log_deploy` and `goblin_barrel_spawn` are sound only, and `vfx_mirror_evo_deploy` (`Mirror_EV1`, `NotInUse`) is a Prefab. No effect or emitter either drawn effect reaches names another version
    - crforge: fork PR #9, presentation-api `TickFrame.plays`, `CardPlayFrame` (side, card, form, placed point)
- version: 16.402.20; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: Ghidra 12.1.4 headless decompile of the two functions; `python3 -I` scans of the package with the bake's own `Rows` and `Bake`; the bake, then `committed.py write --only effects`; `EffectsTest`, `CardPlaysTest`, `test_bake_effects.py`.
- method (issue #191): Ghidra 12.1.4 headless decompile and disassembly of the listener, its vtable, the spawn and the effect loader; the trace written by `writeCardPlayTrace`, then `tools/validate/validate.sh --update renderCardPlays cues:card-plays`; `EffectsTest`.
- confidence: Known on 16.402.20 for the two spawns, their order, the point, no owner, and the version: `EnemyVersion` for a player who is not the viewing one, and a prestige version by the card's two bits. The renderer's viewer is the side at the bottom of the view. **Believed**: that the two bits are the star level (drawn as 0, which on 16.635.3 changes nothing); that the spawn draws before the units the play makes, whose graphics are made after it; that a Mirror with no card told before it spawns only its own. Stills of `renderCardPlays` at ticks 222, 272 and 584 show both sides' Lightning and the Mirror's shards.
- notes: `card-play-effect`. The Graveyard's `Spell_graveyard_cast` (issue #173) is sound only.

### effects-area-hit: an area's `HitEffect` on each hit pass
- decision: each `AreaHitPassFrame` the API tells spawns its area row's `HitEffect` at the pass's point, owned by the area as told that tick, else as told the tick before, in that side's version, at scale 1, kept to the area while it is told, every part drawn (no art of the area's draws it). A pass of an area never told spawns nothing. The effects bake keeps an area row's `HitEffect` with its other effect columns.
- source:
    - libg: the area update [`FUN_0107a34c`] plays the row's `HitEffect` (`+0xd8`) on the area's own graphics (`+0x58`, virtual `+0x80`) once per hit pass, after the pass's targets, whether or not it hit anything (`audio-037` in [`audio.md`](audio.md))
    - crforge: fork `b35ce03e` (PR #18, presentation API 1.5): `TickFrame.areaHitPasses`, as `audio-039`
    - table: the 6 rows of `audio-037`
- version: rule 16.402.20; fork `4146b0c1`; data 16.635.3
- method: `EffectsTest.an_area_s_hit_effect_plays_on_each_hit_pass_told_even_as_its_area_leaves`, `test_bake_effects.py`; the effects bake on the package.
- confidence: Known for the moment and the effect. Not read: what the area graphics' virtual `+0x80` scales or attaches the run by; it is spawned here as a death effect is, at scale 1. The effects bake reaches 4 of the 6 rows (`IceSpiritsAOE_EV1`, `SkeletonBalloonEvoDummyAeO_DEATH` and `_EXTRA`, `Wizard_EV1_ShieldLostExplosion`); its walk of the 2D forms does not reach `LoveBuffAOE` or the base `SkeletonBalloonEvoDummyAeO`, which therefore draw nothing on a pass while the sound bake's walk reaches the latter.
- notes: `area-particles` in [`../parity/effects.md`](../parity/effects.md), issue #200.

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
- version: 16.402.20; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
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

## Colour channel: tints, hits, kamikaze and beams

Findings: [`../findings/effects-colour.md`](../findings/effects-colour.md). Same code source and capture as above, read through a private copy of `~/tools/cr-ghidra-proj` and `python3 -I` scans with capstone of the same `libg.decrypted.so`.

### colour-channel: the colour on a sprite
- decision: `Scene.Sprite` carries a `Look`, a colour transform and a clip-space matrix; the painter passes the colour as the clip's parent colour and composes the matrix before the placement. A sprite with none prints as before.
- source:
    - libg: the filter update combines into each render part of the owner, multiplies multiplied over 255 and adds summed and held to 255 [`FUN_0092ebdc`, filter vtable `PTR_FUN_0198c318` slot 3]
    - findings: the art's own colour composition in `SceneRenderer.compose`, unchanged
- version: 16.402.20
- method: decompile read; `ColourTest`, `SceneTest`.
- confidence: Known for the combination; the alpha skip on the owner's virtual `+0x170` is not applied (Believed off).

### colour-filter: the filter object
- decision: a filter's frame is its clock's share of its length over its frames; one that does not loop ends as its clock reaches its length, a looping one wraps; its first child's colour, and matrix where asked, is what it applies. The bake writes each filter clip's first child per frame, keeping the last placed on a frame that does not place it.
- source:
    - libg: constructor [`FUN_0092ea34`]: owner, clip by file and export, loop, transform flag, length (`-1` is frame time × frames × 1000); update [`FUN_0092ebdc`]
    - asset: `sc/effects.sc` filter exports, e.g. `filter_cold` (60 fps, 29 frames, add (0, 53→8, 163), alpha 253)
- version: 16.402.20; data 16.635.3
- method: decompile read; `tools/bake/test_bake_effects.py`, `ColourTest`.
- confidence: Known; Believed for keeping an unplaced child's last transform.

### colour-buff-filter: status tints
- decision: a buff row's `FilterFile` and `FilterExportName` loop on the unit while the API tells the buff.
- source:
    - libg: the buff graphics object's constructor makes a filter from the row's two accessors [`FUN_009348c8`, `FUN_00edae3c`, `FUN_00edae44`], looping unless a byte at row `+0x139` is set, the transform flag from `+0x138`
    - table: `character_buffs*.toml`: 32 reached rows with a filter, e.g. Freeze, ZapFreeze and IceWizardSlowDown `filter_cold`, Poison `filter_poison`, Rage `filter_rage`, Invisibility `filter_invisible`, HealSpiritBuff `filter_heal`
- version: 16.402.20; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: decompile read; `ColourTest`.
- confidence: Known for the filter; Believed that the two flags are unset on 16.635 rows (their columns were not named); Believed that it ends with the buff (the destructor was not read).

### colour-clone: the clone look
- decision: an entity the API tells as a clone loops `filter_hologram_character`, or its row's `CustomCloneFilter`, from `sc/effects.sc`.
- source:
    - libg: the character graphics update builds the name, replaces it with the row's string at `+0x758` if set, and makes a looping filter when the object's virtual `+0x140` holds [function at `0x0093a750`]; the projectile graphics update does the same [`FUN_009554b0`]
    - asset: `filter_hologram_character`: alpha 218, add (0, 100, 100 to 150)
    - table: `CustomCloneFilter` on 1 reached row, `SkeletonKingSkeleton`
    - crforge: presentation-api `EntityFrame.isClone`
- version: 16.402.20; data 16.635.3
- method: decompile read; `ColourTest`.
- confidence: Known for the filter; Believed that `+0x140` is the clone test (it is the test the API's `isClone` answers) and that the file is `sc/effects.sc` (a run-time global names it).

### colour-hit-nudge: a hit moves its victim
- decision: on each strike told, the victim row's `DamageExportName` clip for the push on screen from the attacker to the victim (`_down`, `_left`, `_up`, `_right` by quarters) plays from its start; only its first child's matrix is applied.
- source:
    - libg: the character graphics constructor appends `_down`, `_left`, `_up`, `_right` to the row's string at `+0x800` [`FUN_00936e58`, accessor `FUN_00ee0560`]; the hit routine picks by `((angle + 315 or 135) mod 360) / 90` and resets the clock [`0x0093e3d8`, graphics vtable `0x0198cd18` slot 32]; the update advances the clock and drops the clip past its frames [function at `0x00939dec`]; the matrix is composed and identity colour written [`FUN_0093d2e0`]; the angle routine [`FUN_013946d4`]
    - asset: `filter_damage_*`, `filter_damage_wobble_*` in `sc/effects.sc`
    - table: `DamageExportName` on 255 rows
- version: 16.402.20; data 16.635.3
- method: decompile read, capstone disassembly of the hit routine; `ColourTest`.
- confidence: Known for the clips, the choice by quarters, the clock and that no colour is applied; Believed for the vector (the routine's caller is virtual and was not found): taken as away from the attacker.

### colour-effect-filter: an effect's Filter component
- decision: a `Filter` component recolours the entity its effect is placed at, looping with a looping effect, and ends as its effect stops.
- source:
    - libg: the component starter's type 1 makes a filter on the effect's owner with the effect's loop flag [`FUN_0092c58c`]; the component loader names the types [`FUN_00f65a8c`]
    - table: `legacy_vfx/effects.json`: 16 reached components
- version: 16.402.20; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: decompile read; `ColourTest`.
- confidence: Known for the start; Believed for the owner being the entity it is placed at, and for its end with its effect.

### colour-kamikaze: a kamikaze's end
- decision: on a death told with cause `KAMIKAZE` of a row with `Kamikaze`, play its `KamikazeEffect`, if any, and no death effect.
- source:
    - libg: the kamikaze path of the attack's fire routine sets the object's flag `+0x171` and hands `KamikazeEffect` (character `+0x518`) to the graphics [`FUN_01083018`, called from `FUN_010c619c`]; the death effect getter returns nothing once `+0x171` is set, before a buff's override [`FUN_01082898`]
    - table: `KamikazeEffect` on 3 reached rows; `Kamikaze` on 13
    - crforge: presentation-api `DeathFrame.cause`
- version: 16.402.20; data 16.635.3
- method: decompile read; `ColourTest`.
- confidence: Known for the rule; the moment is the death told, not the fire.

### colour-beams: a beam's turn and stretch
- decision: a clip component with a `FlashWidth` and a target replaces its matrix by a turn to the target and a stretch along x of the screen distance over the width (a turn only for a negative width).
- source:
    - libg: the loader keeps `FlashWidth` at component `+0xb8` [`FUN_00f65a8c`], the starter passes it [`FUN_00f22064`, `FUN_0092a360`], the clip component's update builds the matrix [`FUN_0092a994`]
    - table: 10 reached clip components with a width, e.g. `Tesla_beam` 80, `inferno_beam_lvl1` 170
- version: 16.402.20; data 16.635.3
- method: decompile read; `ColourTest`.
- confidence: Known for the matrix; the pivot offset and height correction are not the client's. The turn and stretch are taken on the camera's screen, as the client's (issue #74, `aim-angles`).

### colour-beam-moments: when a beam has a target
- decision: `TargetedHitEffect` (or `TargetedHitEffectSpecial` for a special hit) at the attacker on each strike, aimed at the victim; `AttackStartEffect` aimed at what the unit targets; `TargettedDamageEffect1` to `3` lasting from the first strike on a victim while the attack holds, its stage by the battle's window walk on the attack timer the frame tells (`w22-attack-timer`).
- source:
    - libg: the loader's stores, `TargetedHitEffect` `+0x220`, `TargetedHitEffectSpecial` `+0x228`, `TargettedDamageEffect` per stage at `+0xb0` of each stage's entry [`0xee2148`, `0xedefb0`]; their readers were not traced
    - crforge: `core/.../battle/unit/AttackSequence.java` `windowAt`; presentation-api `StrikeFrame`, `EntityFrame.hasTarget`, `targetX`, `targetY`
- version: 16.402.20; data 16.635.3
- method: loader scan; `ColourTest`.
- confidence: Believed for the moments, from the columns' names and the beams' source and target.

### colour-2d-blend: how 2D art is blended
- decision: 2D art's colour is premultiplied by alpha: `ArtBatch` draws `texel × (mul.rgb × mul.a, mul.a) + (add.rgb × mul.a × texel.a, 0)` and lays each `.sc` blend value by its stage mode: the low six bits through the client's table (3 multiply, 4 screen, 8 additive, 12 and 15 opaque, the rest normal), each mode by the client's factors (normal `ONE, ONE_MINUS_SRC_ALPHA`; additive `ONE, ONE`, alpha `ZERO, ONE`; multiply `DST_COLOR, ONE_MINUS_SRC_ALPHA`; screen `ONE, ONE_MINUS_SRC_COLOR`; opaque blending off), each adding. A 3D actor's offscreen image is laid as normal art; the HUD bake's glyph atlases, straight, are premultiplied in the shader first. Supersedes `roster-blend-colour` ([`w22-roster.md`](w22-roster.md)).
- source:
    - asset: `sc3d/shaders/builtin_stage.vert.shader` and `builtin_stage.frag.shader` (GLSL inside the file): `BASIC`'s vertex stage gives `v_color = ((a_color × (1, 1, 1, 0)) + (0, 0, 0, 1)) × a_color.w` and `v_color_2 = a_color_2 × a_color.w`, its fragment stage `fragColor = (texel × v_color) + (v_color_2 × texel.w)`; `GRADIENT_MAP`'s fragment stage divides the texel's colour by `max(texel.w, 0.0001)` before its lookup and multiplies the result by `texel.w`
    - libg, the programs: the stage's constructor [`FUN_01355b64`, vtable `0x01a565e0`] loads `builtin_stage_vert` and `builtin_stage_frag` and the other `builtin_stage_*` programs
    - libg, the value: the movie clip loader [`FUN_013411ac`] keeps a byte per child at the clip's `+0x18`; the clip's child setup [`FUN_0133ee08`] reads each through the 16 words at `0x4404e8` by its low six bits (`0x100` at 3, `0x180` at 4, `0x80` at 8, `0x200` at 12 and 15, 0 at the others; a string follows), sets the child's `+0x8` to whether bit `0x40` is clear, and stores the word's bits 7 to 9 into the child's `+0x28` [`FUN_0133cbf0`]
    - libg, the factors: the stage's pipeline builder [`FUN_0135ba4c`] switches on those bits (`and #0x380` at `0x0135bb90`): `0x200` keeps its descriptor's initial words (equations 0 and 0, from `0x3b2b40`); the others set both equations to 1 and a source and a destination pair: mode 0 (1, 1) and (5, 5), mode 1 (1, 0) (from `0x3b1a98`) and (1, 1), mode 2 (6, 6) and (5, 5), mode 3 (1, 1) and (3, 3), mode 5 (4, 4) and (5, 5) [disassembly `0x0135bb90` to `0x0135bc64`]. The client's factor numbers are [`FUN_01578694`]'s (table `0x446d5c`): 0 `ZERO`, 1 `ONE`, 3 `ONE_MINUS_SRC_COLOR`, 4 `SRC_ALPHA`, 5 `ONE_MINUS_SRC_ALPHA`, 6 `DST_COLOR`; equation 1 is `FUNC_ADD` [`FUN_01578670`]. The GL layer [`FUN_0156de1c`] disables `GL_BLEND` when both equations are 0, else calls `glBlendFuncSeparate` with its fields `+0x174`, `+0x17c`, `+0x178`, `+0x180` (source colour, destination colour, source alpha, destination alpha) and `glBlendEquationSeparate` with `+0x16c`, `+0x170`, as `actor3d-125` read
    - libg, the names: the UI schema's `StageBlendMode` [`FUN_0160b5fc`]: `Normal`, `Additive`, `Multiply`, `Screen`, `Opacity`, `Alpha`, `AdditiveAlpha`, 0 to 6; the glTF material names [`FUN_0140c024`] in the same order, whose factor tables are `actor3d-125`'s. The program chosen for a draw [`FUN_0135c120`] adds specialization constant 403 for mode 1, which no `builtin_stage` shader declares
    - asset: the package's 2,484 `.sctx` headers all carry flags 5 (pixel types 204, 208, 212); the baked atlases' colour is at or below alpha on more than 98% of semi-transparent texels (issue #179)
    - libg, the GL copy (issue #190): the GL device's table at `0x01a66c00` (referenced by its constructor `FUN_0156b740`) has the pipeline maker at slot `+0x28` [`FUN_0156c694`], which hands the builder's descriptor to [`FUN_0157fc48`] (it reads the descriptor's shader references at `+0x18` and `+0x28`, as the builder wrote them) and on to [`FUN_0157fe6c`] and the GL pipeline's constructor [`FUN_01586240`]: `operator new(0x208)`, the object at `+0x18`; the descriptor's vector to the object's `+0x120`, its `+0x18` and `+0x28` pairs to `+0x138` and `+0x148`, and `+0x38` to `+0xcc` by 16-byte loads and stores to `+0x158` to `+0x1ec` [`0x015862a0` to `0x01586348`]: every part 0x120 bytes on. The builder's equations are at the descriptor's `+0x4c`, `+0x50`, its source pair at `+0x54`, `+0x58` and destination pair at `+0x5c`, `+0x60` [`FUN_0135ba4c`, its locals `uStack_104` to `uStack_f0`]
    - libg, the vertex (issue #190): the attribute list the builder writes names `a_position` (format word `0x1d`, offset 0), `a_texCoord` (`0x13`, 8), `a_color` (9, 12) and `a_color_2` (9, 16) [`FUN_0135ba4c`; words at `0x3b1710`, `0x3b1f70`, `0x3b1788`, `0x3b1e98`]; the writers store 0x14-byte vertices at the stage's `+0x220` (a scan for loads of `+0x220` from `0x01300000` to `0x01400000` lists 17 functions). The shape writer [`FUN_01350ee4`] packs the add as bytes 4, 5 and 6 of the colour (line `uVar28 = ... | (uVar28 & 0xff) << 0x10`), the mask writer [`FUN_01351c48`] stores the colour `& 0xffffffffffffff`, and [`FUN_0135caec`] builds `w20` from three byte loads at `+4` to `+6` (`orr w20, w9, w25, lsl #16` at `0x0135ce54`): the fourth byte is 0 in each
    - libg, the `.sctx` flags (issue #190): `.sctx` names go to [`FUN_01479fc4`] from [`FUN_01479d64`]; the header's field 6 (vtable slot `+0x10`) is read by [`FUN_014502f8`] (bit 8: the payload's start rounded to 16; bit 1: a chunked decompression stream, `operator new(0x40048)`), [`FUN_0145054c`] and [`FUN_01450eb4`] (bit 1), found by a scan for `ldrh` at `#0x10` from `0x01440000` to `0x01490000` (its other hits, in `FUN_014420ac`, read another table)
    - libg, bit `0x40` (issue #190): the display object's constructor [`FUN_0133c4d4`] stores 1 at `+0x8`; the sprite's render [`FUN_01352f60`], slot `+0x10` of a movie clip's table `0x01a55b30` through [`FUN_0133f55c`] and of the gfx part's table `0x0198d7d0` through [`FUN_00951828`], loads each child from `+0x50` and skips it when `+0x8` is 0 [`0x013530f0`]; its slot `+0x18` [`FUN_01353374`] does the same [`0x013535e0`]
    - libg, a mode down the tree (issue #190): the sprite's render calls each child's render with `(child +0x28 & 0xbff) | param_5`, the flags it was given ORed with the child's own [`FUN_01352f60`]; [`FUN_0133cbf0`] stores the table word's bits 7 to 9 there; the builder switches on `& 0x380`
- version: 16.402.20; shaders and data 16.635.3
- method: Ghidra 12.1.4 headless: the GL names' references, an immediate scan for `0x380`, decompiles and disassembly of the functions named, word reads of the tables; the shader files read as text; `ArtBatchTest`; stills of `renderSlice` looked at, its scene hash held. Issue #190: Ghidra 12.1.4 headless (decompiles, disassembly, a ranged immediate scan, vtable reads), Capstone scans of the same `libg.decrypted.so` for the `+0x220` loads, the `0x14` strides and the flags field's slot, an `operator new` size scan of `0x01550000` to `0x01590000`; a census of every baked clip tree under the OR rule; `ArtBatchTest`, `test_bake_roster`.
- confidence: Known (code 16.402.20, shaders 16.635.3) for the table, the factors, the shader's sums, the GL copy's order, the add's 0 alpha, bit `0x40` hiding the child and the OR down the tree. **Believed**: that the atlases are stored premultiplied rather than premultiplied as they load: the flags' readers found test bits 1 and 8 only, and none converts colour, but bit 4 is not explained and readers outside the scanned range were not ruled out. No still was compared with the real game.
- notes: `blend-modes`. Every 2D pixel moves, no scene: the scene hashes hold, and the committed renders under `docs/renders/` are outdated (issue #175).
