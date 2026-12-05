# Provenance: the Mega Knight's leap

Findings: [`../findings/dash-leap.md`](../findings/dash-leap.md) (issues #170, #135, #181). Code source: the 16.402.20 capture's analysed Ghidra project (`~/tools/cr-ghidra-proj`, Ghidra 12.1.4), read-only through a private copy, with headless `DECOMPILE`, `XREFS`, `FIND` and a pseudo-disassembly of stretches Ghidra had not made a function of; the character graphics update `FUN_00940d44` from the decompile taken for #134. Every code rule is 16.402.20, approximated for 16.635. Addresses are Ghidra's.

### dash-leap-001: the wind-up filter
- decision: the row's `DashFilter`, from the client's filter file, loops on the unit with its matrix on each tick the battle tells its dash wind-up timer above 0 (`EntityFrame.dashTimers().windupMs()`, fork PR #23), made as it first is and deleted as it is not, or as the unit leaves.
- source:
    - libg: the character graphics update's filter stretch at `0x0093a750` (decompiled from there): when `FUN_0109433c(entity)` gives a component and `FUN_010c40ec(it)` holds (`+0x48 > 0`), and no filter is held at graphics `+0x9d0`, `FUN_0092ea34(new, owner, file, FUN_00ee0684(row), 1, 1, -1)`: loop 1, transform 1, the clip's own length; else the held filter's virtual `+0x8` deletes it and `+0x9d0` is cleared. `FUN_00ee0684` is the row's getter by the name `DashFilter`
    - libg: the targeting update `FUN_010c7e20`: with `+0x48 < 1` it loads `+0x48` with `FUN_00ee05fc(row)` (row `+0x448`) and hands `FUN_00ee0674(row)` (`DashStartEffect`) to the graphics' `+0x80`; it subtracts `FUN_010c27b8(…, 50)` each visit; at or under 0 it loads `+0x48` with 0 when `FUN_00ee0bb0(row)` (row `+0x6a8`) is above 0, else with `+0x448`, and starts the dash (`FUN_010c7a78`). It also clears `+0x48` on several paths (a target out of range, status bits, logic states 3 and 5)
    - crforge: fork `TargetingVisit` (`t.setDashWindupMs(cfg.dashLandingTime() > 0 ? 0 : cfg.dashCooldown())`) and `UnitRecords` (`DashCooldown`, `DashLandingTime`): row `+0x448` is `DashCooldown`, `+0x6a8` `DashLandingTime`
    - asset: `sc/effects.sc` `filter_mega_knight_jump` (90 frames, 60 fps: shifts within one clip unit, alpha 255 to 151), `filter_bandit_charge` (60 frames); no `filter_mega_knight_jump_evolution` in any file
    - table: `DashFilter` on `MegaKnight`, `MegaKnight_EV1`, `Assassin`, `BossBandit` and 18 event rows
- version: 16.402.20; data and art 16.635.3
- method: decompile and cross-reference reads; a scratch replay's stills. `EffectsTest`-style coverage through `SceneTest` and the effects bake's tests.
- confidence: Known (code) for the filter's condition and flags and for the timer's load, step and clears. The timer is the battle's, told (#181, fork PR #23): a wind-up cleared early, a scaled step and a reload at the dash's start show as crforge holds them. Approximated only as code 16.402.20 against art 16.635.

### dash-leap-002: the dash's held effect
- decision: the row's `DashEffect` plays at the unit, kept to it by its own `FollowParent`, from the first tick it is told `DASHING` until it is told otherwise; its sounds sound as it first shows dashing.
- source:
    - libg: the same stretch, `0x0093ad0c` on: unless `FUN_00edff74(row)` (row `+0x573`, `IsBuilding`), when `FUN_0108280c(entity)` (logic `+0x11c == 3`) holds and graphics `+0x9c0` is -1, `FUN_0092dcb0(manager, FUN_00ee067c(row), x, y, z, flip, owner, 0)` and its handle kept at `+0x9c0`; when it does not hold, `FUN_0092e4a4(manager, +0x9c0)` stops it (its run's virtual `+0x10`) and `+0x9c0` is set to -1. `FUN_00ee067c` returns row `+0xf8`, which the loader `0x00ee1d98` fills from the name `DashEffect`
    - libg: row `+0x573` is `IsBuilding`, as the ghost's placement marker read in [`hud.md`](hud.md) found it
    - table: `legacy_vfx/effects.json` `mega_knight_dashing` (`FollowParent`, a sound alone: `card_legendary_mega_knight/card_legendary_mega_knight_dashing`), `assassin_dashing`, `bossbandit_super_dash`; `DashEffect` on `MegaKnight`, `MegaKnight_EV1` (`mega_knight_evo_dashing`, no sound), `Assassin`, `BossBandit`, `ChampionGuard`
- version: 16.402.20; data 16.635.3; held on data 17.456.261206 (`move-recheck`)
- method: as `dash-leap-001`. `CueRulesTest`, the effects and audio bakes' tests.
- confidence: Known (code). Stopping the run releases its sounds only for an effect with `KillLoopingSoundsOnEnd` ([`audio.md`](audio.md), `audio-040`), which `mega_knight_dashing` does not set: its sound plays out.

### dash-leap-003: which clip a dash shows, and its frames
- decision: a `MOVING` unit whose told wind-up timer is above 0 shows its run variant (`dash1`, else `jump1`) for a row with `JumpHeight`, else idle; a `DASHING` unit its run variant, else `run1`, else idle. A variant clip with the labels takes the table of the findings, from the three timers the battle tells (fork PR #23: `windupMs`, `flightTimeLeftMs`, `landingHoldMs`).
- source:
    - libg: `FUN_00940d44`, the `MOVING` branch (`0x00944f50` on): with a targeting component whose `+0x48 > 0`, slot 4, then slot 1 where `FUN_00ee0604(row)` (row `+0x44c`) is under 1
    - libg: the frame of slots 4 and 13 to 15 (the decompile's `uVar25 - 0xd < 3` and the slot 4 path): in state 3 with `+0x48 > 0`, `charge_start + (charge_end - charge_start) * (+0x448 - timer) / +0x448`; else with entity `+0x1f0 < 1` and movement `+0x218 > 0`, `min(jump_start + (+0x6a4 - +0x218) * (jump_end - jump_start) / +0x6a4, jump_end)`, or from `+0x458 * 50 / +0x46c` without the labels; else with `+0x1f0` set, `min(recover_start + (recover_end - recover_start) * +0x1f0 / +0x6a8, recover_end)`; outside state 3 with `+0x48 > 0` and `+0x44c > 0`, the charge's. The labels are found by name through the clip's virtual `+0xf8`
    - libg: the movement visit `FUN_010ccd94` takes the dash arc's two-thirds and peak from `FUN_00ee0604(row)`, as fork `RouteFollower.dashVisit` does from `jumpHeight`: row `+0x44c` is `JumpHeight`; its flight is timed by `FUN_00ee0b1c(row)` (row `+0x6a4`) against movement `+0x218`, as the fork's against `DashConstantTime`
    - crforge: fork `EntityStateVisit` step 4 (the landing hold counts up by 50 to `DashLandingTime`) and `CharacterEntity` (`LANDING_HOLD_START_MS` 50)
    - crforge: fork PR #23 (`7230f365`), `EntityFrame.dashTimers` (`DashTimerFrame`): the targeting component's wind-up timer, the movement component's dash time for a `DashConstantTime` row and the entity's landing hold, read after the step; its live drive (the PR body) told a Mega Knight's 850 to 50, 750 to 0 then -50, and 100 to 250
    - asset: `sc/chr_mega_knight.sc` `mega_knight_jump1_*` and `sc/chr_mega_knight_evolution.sc` `megaknight_evolution_jump1_*`: 85 frames at 60 fps, labels `charge_start` 0, `charge_end` 13, `jump_start` 14, `jump_end` 53, `recover_start` 54, `recover_end` 84. The `dash1` to `dash4` of `Assassin`, `BossBandit`, `ChampionGuard`, `GoldenKnight` carry none of them
    - table: `MegaKnight` `DashCooldown` 900, `DashConstantTime` 800, `DashLandingTime` 300, `JumpHeight` 3000
    - replay: a scratch Mega Knight replay (not committed): wind-up told at 226, dash at 243, landing at 259, `MOVING` again at 263
- version: 16.402.20; data and art 16.635.3; fork as pinned
- method: decompile reads; the clips' labels read with the roster bake's reader; `SceneTest` ("a dash shows the run variant by its labels").
- confidence: Known (code) for the slots and the frame rule. **Believed** that 16.635's `jump1` is the Mega Knight's variant (the only clip carrying the rule's labels). The timers are the battle's, told (#181). Approximated as code 16.402.20 against art 16.635.

### dash-leap-004: the headless cue path tells what the host tells
- decision: the harness's `HostTicks` builds each frame as `PresentationHost.tellTick` does: the tick's dash moments, the forced animations, the animation parameters and the deploy areas, as well as deaths, strikes and plays.
- source:
    - crforge: fork `desktop` `PresentationHost.tellTick` (`TickFrames.of(frame, deaths, strikes, plays, areas.sides(), events.drainDashes(), events.forcedAnimations(…), events.animationParameters(…))`)
    - repo: `harness/src/main/java/org/crforge/desktop/presentation/HostTicks.java`, which used the four-argument `TickFrames.of`, "no dash moments"
- version: fork as pinned
- method: reading both; the scratch replay's cue log, which had no dash sounds before.
- confidence: Known.

### dash-leap-005: a character at its told height
- decision: a character's art, its top and its health bar are lifted by half the height the battle tells (`EntityFrame.characterHeight`), tweened between ticks, through `Projection.lift`, the step a projectile's height takes; a 3D actor likewise. A flyer is told at its `FlyingHeight`, which the row's column stood in for before; a deploy ghost, which is not told, stands at its row's `FlyingHeight`. Anything not a character shows on the ground.
- source:
    - crforge: fork PR #23 (`7230f365`), `EntityFrame.characterHeight`: `GridEntity.getZTotal` after the step, the height the contact passes compare: `FlyingHeight` for a flyer (`CharacterEntity`, `EntityStateVisit.arrival`), `RouteFollower.dashVisit`'s arc to `JumpHeight` for a `DashConstantTime` dash, a river jump's samples (`WorldEntity`'s height offset); 0 for anything but a character. Its live drive told the Mega Knight 500 a tick to 2000, 250 a tick to 3000 and back, 0 on the landing's tick
    - libg: the game object graphics' base update places each sprite at the logic position and height, tweened, through the world-to-screen helper that takes half the height ([`projectile-pose.md`](../findings/projectile-pose.md), steps 3 and 4); that characters take it is step 5, **Believed**
- version: 16.402.20; data 16.635.3; fork `7230f365`
- method: `SceneTest` ("a character shows at half its told height, tweened between ticks, and its bar with it", and the flyer tests now told their height), `Actor3dTest`.
- confidence: Known for the value (the battle's); **Believed** that the client draws a character by it (step 5). Approximated as code 16.402.20.
