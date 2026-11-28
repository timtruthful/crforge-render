# Which clip each battle state shows

Issue #135. The character graphics update of client 16.402.20 (`FUN_00940d44`, W-05's) picks a clip slot from the unit's logic state. This reads that branch in full, state by state, and holds the renderer's state table to it, for the 2D roster's tokens and the 3D actors' states. Code 16.402.20, so every rule here is approximated for 16.635; data 16.635.3. Provenance: [`../provenance/state-clips.md`](../provenance/state-clips.md).

## The numbering

| Claim | Tag | Source |
|---|---|---|
| crforge's presentation `EntityState` is the core's `GridEntityState` number plus one: `TickFrames.state` maps each core number to the state of the same name, and `EntityState` lists `NONE` first, then the core's 17 in its order | Known (code) | `state-table-001` |
| The core's numbers are the client's logic state numbers: `STANDING` 0, `MOVING` 1, `ATTACKING` 2, `DASHING` 3, `DEPLOYING` 4, `JUMPING` 5, `SPAWN_PATHFIND` 6, `INGAME_PATHFIND` 7, `CLONE_SETUP` 8, `MORPHING` 9, `CASTING` 10, `WAITING_TO_DEPLOY` 11, `FOLLOWING_REMOVED` 12, `FOLLOWING_REMOVED_BUILDING` 13, `COMPONENTS_DISABLED` 14, `ROUTE_FOLLOWING_ALTERNATE` 15, `ABILITY_FOLLOW_UP` 16 | Believed | The fork documents the 17 numbers as settled, from its own read of the client, and every branch read here fits the names: 2 attacks, 4 deploys, 3 and 5 take the run variants, 7 tests the row's `IngamePathfindVisible`, 10 takes `_ability1_` (slot 12) and 16 `_idle_ability1_` (slot 17). What the rarer states mean is the fork's inference (`state-table-001`) |

So the client's logic state is crforge's `EntityState` ordinal less one.

## The client's branch (Known, code)

Before the state is looked at, these take the slot in this order (`state-table-002`):

1. Slot 16 (`_bersek1_`, `SkillLoop`) when a logic byte or a status bit is set and the slot has a clip (#134).
2. Slot 2 (attack), in any state, when the unit has a targeting component and its scan (`FUN_010c21d8`) holds. What the scan tests was not read; the renderer does not follow it (below).
3. Deploying (4): slot 5, or 1 where the slot has no clip.
4. Two status bits lead to slots 21 to 23 (activation, summon); not read further.

Then by state, for a unit with a movement component (`FUN_010942c8`; every troop has one):

| Logic state | Slot | Notes |
|---|---|---|
| 0 `STANDING` | 1 | With its idle breaks (18, 20) and the other idles (19, 25), not drawn (`idle-clip`) |
| 1 `MOVING` | 0 | Or 3 when the charge progress is 10000 or more and the slot has a clip, else 1 ([below](#the-charge)); 27 and 29 by status bits (#134) |
| 2 `ATTACKING` | 2, 6 to 8 | [`attack-clips.md`](attack-clips.md) |
| 3 `DASHING`, 5 `JUMPING` | 4, 13, 14, 15 | One of the run variants, drawn at random ([below](#dash-and-jump)). With none, a dash takes slot 1 and a jump slot 0 |
| 6 `SPAWN_PATHFIND`, 8 `CLONE_SETUP` | 1 | |
| 7 `INGAME_PATHFIND` | 0 or 1 | 0 for a row with `IngamePathfindVisible` (row `+0x5d8`), else 1 |
| 9 `MORPHING` | 5 | The deploy slot, with no fallback to 1 written on this path |
| 10 `CASTING` | 12 | `_ability1_` |
| 16 `ABILITY_FOLLOW_UP` | 17 | `_idle_ability1_` |
| 11 to 15, among them `ROUTE_FOLLOWING_ALTERNATE` | 1 | The branch names none of them: they take the default, 1 |

Without a movement component, 0, 6 to 8, 10 and 16 are the same, and 1, 3 and 5 take slot 1. A unit just out of an attack whose row has `TryToFinishAttackAnimationBeforeNextAttack` stays on the attack branch ([`attack-clips.md`](attack-clips.md), `attack-clips-003`). A slot with no clip is reported as an error ("Do not have animator for animation state %d"); what then shows was not read.

`IngamePathfindVisible` is the byte at row `+0x5d8`: the character row loader reads the name at `0x00ee3240` and stores the boolean at `+0x5d8` one name later, after `AppearPushback` is read, as it stores every boolean (`state-table-003`; [`deploy.md`](deploy.md) and [`aim-angles.md`](aim-angles.md) found the same shift). In the 16.635.3 tables only `ChampionGuard` sets it.

## What the renderer does

`Scene.Units.action` gives each state's token, and the 3D actors take the token's slot through the remapping (`3d-state`). Changed by this issue:

| Battle state | Was | Now |
|---|---|---|
| `SPAWN_PATHFIND`, `CLONE_SETUP`, `ROUTE_FOLLOWING_ALTERNATE` | the run | idle (slot 1) |
| `INGAME_PATHFIND` | the run | the run for a row with `IngamePathfindVisible` (`ChampionGuard`), else idle |
| `MORPHING` | idle | `deploy1` (slot 5), falling back to idle where the row lacks it, as for a deploy |
| `ABILITY_FOLLOW_UP` | `ability1` (slot 12) | `idle_ability1` (slot 17), falling back to idle |

The rest stand as before: `MOVING` runs, `ATTACKING` attacks, `CASTING` shows `ability1`, every other state idles. The bakes carry `IngamePathfindVisible` where a row sets it: the roster's `ingamePathfindVisible`, the 3D actor's row (no baked 3D row sets it), and the audio manifest's `pathfindvisible` line.

The footsteps follow the run: the 2D effects fire `MoveEffect` from the run clip drawn, so they now follow on their own, and the audio cues now step only in `MOVING`, and in `INGAME_PATHFIND` for a row with `IngamePathfindVisible` (`audio-footsteps` in [`../parity/audio.md`](../parity/audio.md)). The Mighty Miner's tunnel (`INGAME_PATHFIND`, no `IngamePathfindVisible`) and the Miner's and Goblin Drill's (`SPAWN_PATHFIND`) now show idle and sound no footsteps. Whether the client shows such a unit's body while it tunnels at all was not read.

### What it leaves out

- **The targeting scan's slot 2.** The client shows the attack in any state while its scan holds; what the scan tests (`FUN_010c21d8`) was not read, so the renderer shows the attack only in `ATTACKING`.
- **`WAITING_TO_DEPLOY`.** The client's state 11 takes slot 1, idle. The API tells such a unit as deploying, and the renderer shows `deploy1` for it, as it did. The deploy drop's own rule ([`deploy.md`](deploy.md)) holds a waiting unit's drop; whether the client draws its body while it waits was not read, so the token is not changed here.
- **The status bits** (slots 16, 21 to 23, 27 and 29), which the API does not tell (#134). The forced custom states (24, 26, 28) are told since fork PR #14 and drawn by the 3D actors ([`3d-more-actors.md`](3d-more-actors.md), "Forced animations and the charge"); their 2D suffixes are not decoded, so the 2D roster takes none.

## The charge

Since fork PR #14 the API tells a unit's charge progress, the value the client's slot 3 is chosen by (its bookkeeping, `FUN_010cf8d4`, is the fork's `ChargeBookkeeping`; `actor3d-137`). A `MOVING` unit whose progress is 10000 or more now takes `charge1` (slot 3, W-05's `_charge1_`, Believed), on the run's clock (the client times slots 0 and 3 in one branch), and idle where the row has no `charge1`, as the client keeps slot 1 then. The 3D actors take `Charge` likewise. In the 16.635 roster `charge1` is in the art of the six rows with a `ChargeEffect` (Prince, Dark Prince, Battle Ram and its evolution, Ram, the evolved Royal Recruits). The footstep cues still follow `MOVING` on the run clip's labels while the charge shows (`audio-footsteps`): whether the charge clip has step labels and the client steps on them was not read.

## Dash and jump

**The client's rule (Known, code).** In `DASHING` and `JUMPING` the update counts the run variants the unit has a clip for (`FUN_00945040`): slot 13 counts with slot 4 for two, alone for one, and slot 4 alone one, and slots 14 and 15 one each. With one or more it draws an index, 0 up to the count less one (`FUN_01533f58`), on entering, and again when a value at `+0x78` of a component of the unit changes; the index is slot 4, 13, 14 or 15. With none, a dash takes slot 1 (idle) and a jump slot 0 (the run). The drawn index is let go in any other state.

**Which 2D clips those slots are on 16.635: the Mega Knight's is read from its labels (#170).** The 16.402.20 suffix switch names slot 4 and slots 13 to 15 `_run%d_`; its digits for each slot were not decoded. The 16.635 art has `dash1` to `dash4` (`GoldenKnight`), `dash1` (`Assassin`, `BossBandit`, `ChampionGuard`) and `jump1` (`MegaKnight`, `MegaKnight_EV1`, `RoyalHog`, `RoyalHog_EV1_Grounded`, `VoodooHog`), and no row has `run3` or `run4`; 16.402.20 has no `_dash` or `_jump` suffix string ([`event-emission.md`](event-emission.md), "Clip selection"). But the variant slots' frame rule reads labels by name, `charge_*`, `jump_*` and `recover_*`, and the Mega Knight's and its evolution's `jump1` carry exactly those, as no other clip does ([`dash-leap.md`](dash-leap.md)). So `jump1` is taken as their variant (**Believed**, strongly), and they show it while dashing, and in `MOVING` while the wind-up runs, framed by that rule.

So the 2D roster now takes, while dashing, `dash1` by name, else `jump1`, else `run1`, else idle; while jumping `jump1`, else `run1`, else idle; one variant, never drawn among several. What stays a tracked gap (`state-clips`): which 16.635 suffix each of the Golden Knight's `dash1` to `dash4` is, so the random pick among them is not drawn; their clips carry no labels, so their frames are the clip's clock. #135 is closed with this recorded. The 3D actors, whose variant states the remapping names by slot (`Dash` to `Dash4`), draw the client's rule since #66 (#142; [`3d-more-actors.md`](3d-more-actors.md), "Which battle value selects each slot"): no baked 3D row has a variant, so a dashing actor shows `Idle` and a jumping one `Walk`.
