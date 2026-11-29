# The Mega Knight's leap: what a dash shows and sounds

Issue #170 (reported: "the Mega Knight's jump shows no jump and makes no sound"), with the dash's part of #135, and #181, which drew the leap's height and timers once the fork told them (fork PR #23). This reads, in client 16.402.20's character graphics update, everything a dash draws and sounds beyond the moments already followed (`dash-charge`, `audio-dash-charge`): the wind-up filter, the effect held through the dash, and which clip and frame the dash shows. Code 16.402.20, so every rule here is approximated for 16.635; data and art 16.635.3. Provenance: [`../provenance/dash-leap.md`](../provenance/dash-leap.md).

## The report, checked first

A scratch replay (Mega Knight against a Knight, one lane; not committed) was played on the current `main` (batch 5) with its cue log and stills:

| Tick | Battle | Before this change |
|---|---|---|
| 226 | `WINDUP_STARTED`; the unit stays `MOVING` and stands still to 242 | `DashStartEffect` sounds (`card_legendary_mega_knight_charge`) and draws. The body keeps walking on `run1`, and its footsteps sound |
| 243 | `STARTED`, `DASHING`; it flies 16 ticks | Nothing sounds; the body walks on `run1` |
| 259 | `LANDED`; held `DASHING` to 262 | `LandingEffect` sounds (`card_legendary_mega_knight_dash_end`) and draws |

So on `main` the wind-up and landing sound and draw: the report's "no sound" is the released build's (v0.1.0, before batch 5), plus the dash's own sound, which no build played. "No jump" holds: the leap's clip, filter and effect were not drawn. The renderer now follows the client's rules below; the same replay then sounds `card_legendary_mega_knight_dashing` at 243 and 501, shows `jump1` through the wind-up (frames 0 to 12), the flight (14 to 50) and the landing (64 to 79), and sounds no footsteps while it stands in its wind-up.

The headless cue path the harness uses (`HostTicks`) passed no dash moments at all, unlike the host the viewer and the renders use (`PresentationHost.tellTick`), so no committed cue log could show a dash's sounds. It now builds the frame as the host does: dash moments, forced animations, animation parameters and deploy areas.

## What the client draws (Known, code 16.402.20)

**The wind-up filter.** The character graphics update makes the row's `DashFilter` (read by name, `FUN_00ee0684`) as a filter object, looping and with its transform flag (its matrix is composed into the body's, as [`effects-colour.md`](effects-colour.md) describes the filter object), while the targeting component's `+0x48` is above 0, and deletes it when it is not. `+0x48` is the dash wind-up timer: the targeting update loads it with `DashCooldown` (row `+0x448`) where it spawns `DashStartEffect`, steps it by 50 (scaled) each visit, starts the dash as it runs out, and then sets it to 0 for a row with `DashLandingTime`, or reloads it with `DashCooldown` for a row without. So for the Mega Knight the filter plays from the wind-up's start to the dash's start. `filter_mega_knight_jump` (90 frames at 60 fps) is a tremble: small shifts of up to one clip unit, its alpha dipping to 151. Its file is the client's own filter file (Believed `sc/effects.sc`, as for the clone look). `filter_mega_knight_jump_evolution` is in no file of 16.635.3, so the evolution's filter draws nothing (the effects bake lists it as a gap).

**The dash's effect.** While the logic state is 3 (`DASHING`) and it holds none, the update spawns the row's `DashEffect` (row `+0xf8`) at the unit, with the unit as owner, and stops it as the state is not 3; a row with `IsBuilding` (row `+0x573`) takes neither. Earlier notes found only the preload reading `DashEffect`: this read is in a stretch of the update Ghidra had not made a function of. `mega_knight_dashing` is a sound alone (`card_legendary_mega_knight_dashing`, `FollowParent`); the Assassin's and Boss Bandit's add emitters, and the Champion Guard's is a sound.

**The clip.** In the `MOVING` branch, while `+0x48` is above 0, the update takes slot 4, the first run variant, for a row with `JumpHeight` (row `+0x44c`), else slot 1, idle, over the charge's slot. In `DASHING` it takes a run variant (slot 4, 13, 14 or 15, drawn at random among those the row has; [`state-clips.md`](state-clips.md)). The frame of a variant slot is set by labels:

| When | Frame |
|---|---|
| `+0x48` above 0 (a wind-up) | `charge_start + (charge_end - charge_start) * (DashCooldown - timer) / DashCooldown` |
| `DASHING`, not held after landing, flight time left (movement `+0x218`) | `jump_start + (DashConstantTime - left) * (jump_end - jump_start) / DashConstantTime`, at most `jump_end` |
| `DASHING`, held after landing (entity `+0x1f0`, counting up) | `recover_start + (recover_end - recover_start) * held / DashLandingTime`, at most `recover_end` |
| A pair of labels missing, or none of these | The clip's own clock (and a fallback by `+0x458` and `+0x46c` for a flight without labels, not drawn) |

`+0x6a4` is `DashConstantTime` and `+0x6a8` `DashLandingTime` (each read where the fork's port reads that column). `+0x44c` is `JumpHeight`: the movement visit's dash arc takes its two-thirds and its peak from it, as the fork's `RouteFollower.dashVisit` does from `JumpHeight`.

## Which 16.635 clip is the variant (#135)

16.402.20 names the variant slots `_run%d_`, and 16.635's art has no `run3` or `run4`. The Mega Knight's and its evolution's `jump1` (85 frames at 60 fps) carry exactly the labels above: `charge_start` 0, `charge_end` 13, `jump_start` 14, `jump_end` 53, `recover_start` 54, `recover_end` 84. No other clip of the roster carries them; no code but the variant slots' reads them. So the Mega Knight's `jump1` is taken as its variant (**Believed**, strongly: the labels fit the rule and nothing else). The other dashers' `dash1` to `dash4` (Assassin, Boss Bandit, Champion Guard, Golden Knight) carry no such labels and stay as they were, `dash1` by name on the clip's clock.

## What the renderer does

- **The height** (`Scene.Units.lift`, `Actors3d`): a character is drawn at the height the battle tells (`EntityFrame.characterHeight`, fork PR #23: its own height and its height offset, `GridEntity.getZTotal`), tweened between ticks as its place is, through the same world-to-screen step as a projectile's, which shows half the height ([`projectile-pose.md`](projectile-pose.md), "Height on screen", step 5, **Believed** for characters). The Mega Knight rises over its flight to `JumpHeight` 3000 (a lift of 1500 game units) and is on the ground on its landing's tick; a river jump's samples show as told. A flyer is told at its row's `FlyingHeight`, so it shows where it did before, when the row's column stood in for the battle's height; its health bar keeps its lift. A deploy ghost, which the battle does not tell, stands at its row's `FlyingHeight`. Its shadow stays on the ground, as before.
- **2D clip** (`DashClips`, `Scene`): a `MOVING` unit whose told wind-up timer is above 0 shows `dash1`, else `jump1`, for a row with `JumpHeight`, else idle. A `DASHING` unit shows `dash1`, else `jump1`, else `run1`, else idle. A variant clip with the labels is framed by the table above from the three timers the battle tells after each tick (`EntityFrame.dashTimers`, fork PR #23): the wind-up timer, the flight time left and the landing hold. So a wind-up the battle clears early, a step a buff scales and a timer the dash's start reloads show as the battle holds them.
- **Wind-up filter** (`Effects`, `Looks`): the row's `DashFilter`, looping with its matrix, on each tick the told wind-up timer is above 0, made as it first is and deleted as it is not, or as the unit leaves.
- **Dash effect** (`Effects`): the row's `DashEffect`, kept to the unit, from the first tick it is told `DASHING` until it is told otherwise; its sound (`audio-dash-charge`) as it first shows dashing.
- **Footsteps** (audio): none while the told wind-up timer is above 0 in `MOVING`, as the run does not show.
- The bakes carry the columns: the roster's `dash` (`DashCooldown`, `DashConstantTime`, `DashLandingTime`, `JumpHeight`), the effects' `dashFilter` and the `DashEffect` column, the audio's `DashEffect` moment. The effects bake's `dashCooldownMs` is no longer read, and the audio bake no longer writes a `dash` line: the timer is told.

### What the told height moves in the sweep

The roster sweep's update moved four battles' scenes, each by a value the battle tells: sweep-09, where the Mega Knight's leap now rises to a lift of 1500 (its 3000 halved) at the flight's middle and lands on the ground, the evolved Mega Knight's likewise, and the Mighty Miner's lane-switch jump lifts its body (to 1589 on its way); sweep-21, where the evolved Royal Hogs, which the battle raises from the ground through a ground-to-air run, now rise from a lift of 400 to their 2000 over their take-off where the row's `FlyingHeight` showed them at 2000 from the start, and the inferno hits aimed at them follow; sweep-10 and sweep-11, where the Bandit's and Boss Bandit's `DashFilter` shows on the dash's start tick, as the battle reloads their timer there. A flyer that keeps its `FlyingHeight` (sweep-08's Inferno Dragons) shows where it did. Stills of the Mega Knight's leap (sweep-09, ticks 314 to 333) were looked at: the body rises toward the tower, its bar with it, and lands.

### What the told timers show (fork PR #23's live drive)

The fork's live drive told a Mega Knight's wind-up from 850 down to 50, its flight time from 750 to 0 as its height rose to 3000 and back to 0, -50 from the landing on, and its landing hold 100 on the landing's tick rising to 250 before it left `DASHING`: the same ticks the renderer counted before (the hold's 100 on the landing's tick, which was inferred, is now told). The flight's first frame moves by one step: on the dash's start the battle tells 750 left, where the count took 800. A Bandit (`Assassin`, no `DashLandingTime`) reloads its timer to 800 on the dash's start tick, and crforge's next targeting visit while `DASHING` clears it (`TargetingVisit`): so its filter and charge frames show on that one tick only. 16.402.20's targeting update also clears the timer in logic states 3 (`DASHING`) and 5 ([`../provenance/dash-leap.md`](../provenance/dash-leap.md), `dash-leap-001`), which agrees with crforge's clear: #181's reading that those rows keep the filter and idle through the dash and its cooldown is borne out by neither. Whether the client's clear falls on the same visit as crforge's was not read; the renderer shows the battle's value as told.

## What stays open, each tracked

- **Stopping `DashEffect` cuts no sound** (closed). Read for #182 ([`audio-bake.md`](audio-bake.md), "The inferno beams"): 16.402.20's effect run stop releases its components' sounds (an FMOD key-off, for an event with a sustain point) only for an effect with `KillLoopingSoundsOnEnd`, which `mega_knight_dashing` does not set; the sound plays out.
- **3D forms.** No baked 3D row dashes; the wind-up's slot 4 or 1 is not applied to the 3D actors. A 3D actor is drawn at its told height, as a 2D body is.
- **What the evolution's filter shows**, given its export is missing, was not read (Believed nothing: the filter object is made from an empty clip).
- **Whether characters take the projection's path** (step 5 of [`projectile-pose.md`](projectile-pose.md)) is Believed, not traced; a client recording would settle it.
