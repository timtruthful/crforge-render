# Effects follow-up: colour, hits, kamikaze and beams

Assets and tables: client 16.635.7, data 16.635.3. **Code rules: client 16.402.20**, the only readable `libg`, so every rule here is `approximated` at best. Crforge fork API as of [`effects.md`](effects.md): deaths with their cause, strikes with attacker and victim, statuses, `isClone`, an attacker's target. Sources are in [`../provenance/effects.md`](../provenance/effects.md) under "Colour channel", gaps in [`../parity/effects.md`](../parity/effects.md).

## Answer

**The renderer now has a colour channel.** `Scene.Sprite` carries a `Look`: the client's colour transform (a multiply on red, green, blue and alpha and an add on red, green and blue, 0 to 255) and a matrix in the clip's own units, applied before the sprite is placed. The painter passes the colour as the parent colour of every part of the clip, the way the art's own colour transforms already compose, and the matrix before the placement. A sprite with no look prints exactly as before, so a scene where nothing is recoloured hashes as it did.

**What drives it, by the 16.402.20 rules read:**

- **Status tints.** A buff row's `FilterFile` and `FilterExportName` (Freeze, Poison, Rage, Invisibility, Heal Spirit and 27 more reached rows) recolour the unit while the buff holds, looping.
- **The clone look.** A clone shows `filter_hologram_character`, or its row's `CustomCloneFilter`, looping.
- **Effects' `Filter` components** recolour the unit the effect is placed at, for the clip's length, or looping with a looping effect. 16 reached components.
- **Hits.** A hit plays the victim row's `DamageExportName` clip for one of four directions. **In 16.402.20 this clip moves the unit, it does not recolour it**: only its matrix is applied, a short squash and push away from the hit. There is no colour hit flash in the code read.
- **Kamikaze.** A unit whose kamikaze attack fired plays its row's `KamikazeEffect` and **no** death effect, a buff's override included.
- **Beams.** A clip component with a `FlashWidth` and a target is turned to the target and stretched along its x by the distance over that width. Tesla, Electro Wizard and Zappies beams (`TargetedHitEffect`) play on each strike told; the Inferno Tower's, Inferno Dragon's and Mighty Miner's (`TargettedDamageEffect1` to `3`) last while the attack holds, by stage.

**Not established, so still tracked gaps:** buffs' `MarkEffect` (their `HitEffect` and `RemoveEffect` are now drawn: "A buff's moments" in [`effects.md`](effects.md), and `DestroyAtLimitEffect` now plays: `limit` in [`../parity/effects.md`](../parity/effects.md)); the inferno's `FlameEffect` and `DamageLevelTransitionEffect` columns; the deploy and `LoopingFilter` filters (the `DashFilter` is drawn since #170, [`dash-leap.md`](dash-leap.md)); `TargetEffectY` and pivot offsets for beams. Each is listed below with what is known.

Nothing here was rendered on this branch or compared with the real game: the light run of the staging flow carried unit tests only, and staging rendered ([`../validation.md`](../validation.md#the-staging-branch-retired)).

## The filter object (Known, code 16.402.20)

Every recolouring in the client goes through one small object, made with an owner, a clip, a loop flag, a transform flag and a length (`-1` for the clip's own: its frame time times its frames, in milliseconds). Each update, on the owner's graphics:

1. If it does not loop and its clock has reached its length, it is finished and does nothing. If it loops, the clock wraps.
2. The clip's frame is the clock's share of the length over the frames, held to the last frame.
3. It reads that frame's **first child's** colour transform, and combines it into each render part of the owner: the multiplies multiply (`a × b / 255`), the adds add, held to 255. With the transform flag, the child's matrix is composed into the part's too.
4. Its clock advances by the update's time.

The parts' colours are reset each frame before the filters run (the hit routine below writes identity colour into the part). So several filters on one unit compose in the order they were made, which is what the plugin does. The alpha multiply is skipped when the owner's virtual at `+0x170` says so; what that is was not read, and the plugin always multiplies it (**Believed**).

The bake reads each filter clip's first child (the one in the clip's child slot 0) on every frame. A frame that does not place it keeps the last one placed (**Believed**: the client reads the child as it stands, and an unplaced child keeps its transform). Filters are written to `effects.json` under `filters`, as seven colour values and six matrix values a frame.

## Who makes filters (Known, code 16.402.20)

| Maker | What | Loop | Applied here |
|---|---|---|---|
| The buff graphics object | The buff row's `FilterFile`, `FilterExportName` | Yes, unless a flag at buff row `+0x139` is set; then the buff's own time is its length. No 16.635 row sets a column the plugin can name for it (**Believed** unset) | While the buff is told, from its first tick |
| The character graphics update | `filter_hologram_character`, or the row's `CustomCloneFilter` (row `+0x758`), when the object's clone test holds | Yes | From the first tick the API tells `isClone` |
| The projectile graphics update | `filter_hologram_character` for a cloned projectile | Yes | Any entity told as a clone |
| An effect's `Filter` component | Its own clip, on the effect's owner | As its effect | On the entity the effect is placed at |
| The character graphics update | The row's `LoopingFilter` | Yes, with the transform flag | **Not drawn**: not asked for here; tracked |
| The character graphics update | The row's `DashFilter` while the dash wind-up timer runs | Yes, with the transform flag | From the told wind-up's start to the dash's start ([`dash-leap.md`](dash-leap.md), `dash-filter`) |
| The character graphics update | `filter_new_card` for a new card | Yes | Not a battle look; not drawn |

The clone filter's file is named through a run-time global (**Believed** `sc/effects.sc`, the only file with these exports).

## Hits: a nudge, not a flash (Known, code 16.402.20)

The character graphics constructor builds four clips from the row's `DamageExportName` (`filter_damage` or `filter_damage_wobble` on 255 rows) with the suffixes `_down`, `_left`, `_up` and `_right`, in that order. On a hit, a routine reached through the graphics object's virtual table takes a vector, turns it into an integer angle, adds 315 degrees (135 on a flipped view), and picks the clip by quarter: `((angle + offset) mod 360) / 90`. It resets the clip's clock.

Each update the clock advances; while the clip's frame (clock over frame time) is inside it, the clip's first child's **matrix** is composed into the body's matrix, and once past its end it is dropped. **Its colour is not applied**: the same routine then writes identity colour into the part. The clips' first child carries a faint add of (17, 8, 0) that this path never reads.

The data agrees: `filter_damage_up` moves the body 3.2 clip units up and stretches it, easing back over 5 of its 25 frames at 60 frames a second; `_down`, `_left` and `_right` push the other ways, and the wobble set only squashes.

What the plugin does: on each strike the API tells, the victim's clip plays from its first frame, pushed on screen in the direction from the attacker to the victim, chosen by the same quarters. **Believed**: the routine's caller was not found (it is called through the virtual table), so which vector the client passes, and which way round, are inferred from the clips' names: the push is away from the hitter. The API tells attack hits only, so a spell's damage nudges nothing (`hit-nudge`).

## Kamikaze (Known, code 16.402.20)

The attack's fire routine, for a row with `Kamikaze`, sets a flag on the object and hands the row's `KamikazeEffect` (character `+0x518`) to its graphics. The death effect getter returns nothing once that flag is set, before it looks at a buff's `DeathEffectOverride` or the row's `DeathEffect`.

So a kamikaze's end shows its `KamikazeEffect` (Skeleton Balloon, its evolution, Suspicious Bush) or nothing at all (the other 10 kamikaze rows: Fire, Ice, Electro and Heal Spirits, Battle Ram, Wall Breakers, the Goblin Demolisher's kamikaze form): their row's death effect was a wrong guess before. The plugin plays it on the death the API tells with cause `KAMIKAZE`, at where it died. The client plays it as the attack fires; for the Skeleton Balloon, whose `KamikazeTime` is 500 ms, the API's death may come later than the fire (`kamikaze`).

## Beams (Known, code 16.402.20, for the drawing)

A clip component keeps its `FlashWidth`. While it plays with a source and a target, each update:

- it takes the target's screen position (its height raised) and the source's, the source moved to its clip's pivot if it has one;
- its matrix is **replaced** by a turn to the target, and, for a positive width, a stretch along x of the screen distance over the width; for `-1` (muzzles) it only turns. The effect's own scales are not kept.

The plugin does the same on its camera's screen (`camera`; with no location, its straight-down one): the way to the target in game units, taken in clip units by the camera's factors across and along, so the turn is the one on screen, as the client's (issue #74, [`aim-angles.md`](aim-angles.md)). The target is kept to the entity as it is told.

**When a beam is given a target is not read (Believed):**

| Column | Moment here | Why |
|---|---|---|
| `TargetedHitEffect` (Tesla and its evolution, Electro Wizard, Zappies, Battle Ram), `TargetedHitEffectSpecial` | Each strike the API tells, from the attacker to the victim, placed at the attacker | Its name, and the beam's source and target. For the Battle Ram, whose effect is not a beam, the place is a guess |
| `AttackStartEffect` (the Tesla's is `Tesla_beam`) | As it fires, turned to the unit the attacker targets: the entity of the other side told at the attacker's target, or the place | The client's wind-up spawn was not read for a target |
| `TargettedDamageEffect1` to `3` (Inferno Tower, Inferno Dragon and its evolution, Mighty Miner) | From the first strike on a victim until the attacker stops attacking, either leaves, or it strikes another. The stage is the battle's window walk on the battle's attack timer, told on the frame: stage 2 once the timer passes `VariableDamageTime1`, 3 once it passes that plus `VariableDamageTime2` | crforge's `AttackSequence.windowAt`; the timer is the one the frame tells (`attack-timer`) |

## What was run

| Check | Result |
|---|---|
| Unit tests | `:plugin:test`, `:audio:test`, `:harness:test` green; `ColourTest` holds each rule above to worked numbers; `tools/bake/test_bake_effects.py` holds the bake's filter frames, rows and beam widths |
| The bake on the package | Ran outside the repo: 354 rows, 653 effects, 891 emitters, 46 files, 32 filters, 16 effect filter components, 10 beam clips, 13 kamikaze rows, no reference unresolved. The lock gained three sources the new columns reach |
| Renders, scene hashes | Not run here: staging's |
