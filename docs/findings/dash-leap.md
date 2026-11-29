# The Mega Knight's leap: what a dash shows and sounds

Issue #170 (reported: "the Mega Knight's jump shows no jump and makes no sound"), with the dash's part of #135. This reads, in client 16.402.20's character graphics update, everything a dash draws and sounds beyond the moments already followed (`dash-charge`, `audio-dash-charge`): the wind-up filter, the effect held through the dash, and which clip and frame the dash shows. Code 16.402.20, so every rule here is approximated for 16.635; data and art 16.635.3. Provenance: [`../provenance/dash-leap.md`](../provenance/dash-leap.md).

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

- **2D clip** (`DashClips`, `Scene`): a `MOVING` unit in a told wind-up shows `dash1`, else `jump1`, for a row with `JumpHeight`, else idle. A `DASHING` unit shows `dash1`, else `jump1`, else `run1`, else idle. A variant clip with the labels is framed by the table above; the timers are counted from the told moments at an unscaled 50 a tick: the wind-up's from `WINDUP_STARTED` (loaded and stepped on that tick), the flight's from `STARTED` (whole on that tick), the hold's from `LANDED` (100 on that tick: the fork seeds 50 and its state visit adds 50 the same tick, which the 4-tick hold of the replay above bears out).
- **Wind-up filter** (`Effects`, `Looks`): the row's `DashFilter`, looping with its matrix, from the told wind-up's start to the told dash start, or to where an unscaled timer would run out, or to the unit's leaving.
- **Dash effect** (`Effects`): the row's `DashEffect`, kept to the unit, from the first tick it is told `DASHING` until it is told otherwise; its sound (`audio-dash-charge`) as it first shows dashing.
- **Footsteps** (audio): none while a told wind-up runs, as the run does not show.
- The bakes carry the columns: the roster's `dash` (`DashCooldown`, `DashConstantTime`, `DashLandingTime`, `JumpHeight`), the effects' `dashFilter` and `dashCooldownMs` and the `DashEffect` column, the audio's `DashEffect` moment and `dash` line.

## What stays open, each tracked

- **The leap's height.** The battle runs the dash through the air: `RouteFollower.dashVisit` raises the unit over `DashConstantTime` to `JumpHeight` (3000 for the Mega Knight) and back. The client draws a character at its logic height through the same projection as a projectile's (**Believed**, [`projectile-pose.md`](projectile-pose.md), step 5). The API tells a height only for a projectile, so the renderer draws the leap on the ground: its clip shows the leap, not its rise. A fork ask: [#181](https://github.com/timtruthful/crforge-render/issues/181) (`dash-height` in [`../parity/README.md`](../parity/README.md)).
- **The wind-up timer.** The API tells the wind-up's start and the dash's start, not the timer. A wind-up the battle clears before its dash (the target lost or out of range, a status), a timer a buff steps faster or slower, and a row without `DashLandingTime` whose timer the start reloads (Assassin, Boss Bandit: the client keeps their filter, their idle in `MOVING` and their `charge_*` frames through the dash and the cooldown after it) are not followed. The same fork ask.
- **Whether stopping `DashEffect` cuts its sound** was not read; the sound plays out.
- **3D forms.** No baked 3D row dashes; the wind-up's slot 4 or 1 is not applied to the 3D actors.
- **What the evolution's filter shows**, given its export is missing, was not read (Believed nothing: the filter object is made from an empty clip).
