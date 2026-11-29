# W-22 step 4: the real arena and towers

Client 16.635.7, data 16.635.3, crforge fork `e7eecc41`. Sources are in [`../provenance/w22-arena-towers.md`](../provenance/w22-arena-towers.md), gaps in [`../parity/README.md`](../parity/README.md).

**Later work (issue #43):** [`unit-art-scale.md`](unit-art-scale.md) reads the client's scale for a unit's art: a clip unit is an art unit, times the row's `Scale`, and the camera takes the client's 0.03 and 0.024 art units a game unit in place of the fitted factors below. The rows below are kept as they were measured, with that correction marked.

**Later work (issue #32):** [`tower-visuals.md`](tower-visuals.md) draws the other tower kinds, reads the King's clip controller and the ground's water shader, and corrects two claims below. The King's `ProjectileEffect` did play, by the effects' launch rule. The tower shots' impacts did not, as the effects' table held no tower projectile; it does now. The rows below are kept as they were measured.

## Answer

**On a standard arena, the placeholder ground and the default towers' squares are gone.** It now shows `PvP_goblin`'s ground and 278 decos, the default towers in each side's colours, the Princess on her tower and the King on his, all from the package's files. The Princess's attacks, the King's waking and a tower's fall to its ruin follow the ticks.

**Not every placeholder is gone.** The other tower kinds are still squares: [What remains](#what-remains) lists them and the other gaps.

**That is not parity.** Nothing has been compared with the real game, since no reference recording exists.

See it: [`arena.png`](../renders/w22-arena-towers/arena.png), [`tower-fall.gif`](../renders/w22-arena-towers/tower-fall.gif), [`tower-fall.png`](../renders/w22-arena-towers/tower-fall.png), [`king-wakes.png`](../renders/w22-arena-towers/king-wakes.png).

## What remains

Each has its entry in the parity list. All of it was read from the package or the code on this bake; none of it has been compared with the client.

| Remains | What shows now | What is known | What is missing | Goes to | Parity entry |
|---|---|---|---|---|---|
| A tower's shots | Their art, posed as any projectile, and an impact where the effects play one | `TowerPrincessProjectile` names `projectile_arrow_basic_enemy` and `KingProjectile` names `projectile_cannonball_small`, both in `sc/effects.sc`. No 2D form's walk reaches either row; the projectile bake follows what the crown towers fire ([`projectile-pose.md`](projectile-pose.md)). The effects play a projectile's `HitEffect` as it leaves (`projectile-impact` in [`effects.md`](../parity/effects.md)), so `ArrowHit` and `cannon_hit` should play (Believed: not checked on a frame) | What the effects list leaves open | The effects work | `tower-shots` |
| A tower's fall | Its ruin, under the effects' explosion | `TowerExplode`, `King_player_die` and `King_enemy_die` are played by the effects without their ruin particle (`tower-explosion` in [`effects.md`](../parity/effects.md)); the ruin is this change's. Seen on the battle's frames at tick 1236: smoke and debris over the ruin | `ShakeScreen`, which nothing applies (`screen-shake`) | The effects work | `tower-destruction` |
| The King's attack | The King holds `stop` while the tower attacks | `KingTower`'s `ProjectileEffect` is `King_attack`: a sound and four emitters on `Above`. The `KingTower_*` and `King_*` clips label only `idle`, `start` and `stop`, so they name no attack to play | The client moves none: read in [`tower-visuals.md`](tower-visuals.md) (`king-clip-controller`) | None | `king-attack` |
| The other tower kinds | Coloured squares with the HUD's bars, and no ruin | `Cannoneer`, `DaggerDuchess`, `ChefTower` and their kin have `BUILDING` rows, and their art is on the map by `support_cards` | Only the default pair is baked, and no committed trace holds them | A follow-up task | `tower-troops` |
| An arena of another size | The checked stand-in ground, the host's rectangle as the camera, and towers as squares | The location's art is laid out for 18,000 by 32,000. `RosterSheet`'s arena is the case here | A layout for any other size | Not assigned | `stand-in-arena` |

## What was measured

All on software GL (llvmpipe), against the battle itself. `tools/render/make_arena_artifacts.py` reads a run's scenes and writes these.

| Check | Result | Tag |
|---|---|---|
| A tower's arrow against its troop's clip, committed battle | 44 of 44 are told on a tick a troop on their side shows `action_frame` ([`tower-alignment.txt`](../renders/w22-arena-towers/tower-alignment.txt)) | Known |
| The same, Archer duel | 6 of 6 | Known |
| A tower's fall, committed battle | The ruin is down on tick 1212, the tick the battle's frame stops telling the tower ([`tower-moments.txt`](../renders/w22-arena-towers/tower-moments.txt)) | Known |
| The King's derived wake against the battle | The King wakes on tick 1212, and its first shot is told on tick 1292. The target told changes on tick 1283: the battle's own code gives 70 ticks from seeing the condition to the King's first visit, and it sees a lost tower a tick after the frame tells it. The turret's aim waits those 71 ticks. The damage case's offset was not measured | Known for these ticks; one battle |
| What the sweep showed | `PrincessTower`, `KingTower` and `TowerPrincess` in all their clips, and both ruins. `Cannoneer` and its kin are not in the sweep | Known |

## What was run

**These runs are of `261bbe3`** (`fm/crv-arena-3`, on main `f0aa2c6`, with the HUD's, the projectiles', the shadows' and the effects' work), on fork main `e7eecc41`, on software GL (llvmpipe), with Gradle `--no-daemon`. Every refresh of the duel (1,923) and the battle (4,203) was painted and hashed. Only the frames an artifact reads were kept, and those were deleted once the artifacts were made.

| Check | Result | Tag |
|---|---|---|
| `StageTest`, `SceneTest` and the bake's row rules | Pass | Known |
| Bake | Lock gains 12 sources; none of the roster's hashes changed. It refuses a deco on any layer but `Object`, and all 278 placed here are | Known |
| `:harness:renderSlice`, `renderBattle`, `rosterSweep` (W-20 gate 1) | Battle with the plugin equals the battle alone, every tick of all 27 traces, in all 7 runs on this head | Known |
| The same in a fresh JVM (gate 2) | On `261bbe3`, after the `-Pcrforge.updateGolden` runs, `:harness:renderSlice`, `renderBattle` and `rosterSweep` again in fresh JVMs: scene hashes `5c83d500…` (duel), `294262a8…` (battle) and `807804a3…` (sweep), equal to that branch's committed `traces/*.scenes.sha256`. The duel's and the battle's full-run pixel hashes, `ceaaa0cd…` and `b37e06df…`, matched their first runs | Known; one driver |
| `:harness:rosterSheet` | 304 rows drew alone, on the stand-in ground as before: the arena shows only at the standard size. 302 of them were shown in a battle | Known |
| The Archer's `action_frame` under the new camera | 8 of 8, unchanged | Known |
| The river on the duel's frames | 6,448 to 11,466 pixels of its band differ between ticks 0, 195, 260, 330, 355 and 640. By eye, lily pads shift and the banks ripple | Known that it moves; not compared with the client |
| Window pixels | Not run: `window-pixels` stays open | Known |

**This pull request's head is later than those runs.** It is that work rebased onto `staging`, with the audio work, the vision rule for reviews, the HUD's level badges and the Tesla's hiding (#21 to #26), and two fixes the rebase needed: the tower's bar takes its level, and `ScArt.Clip` keeps a five-argument constructor for older callers. On that head only the unit tests ran (`:plugin:test`, `:audio:test`, `:harness:test`): pass. It carries no scene hashes, which `staging` regenerates (`docs/validation.md`), and the renders and summaries under `docs/renders/w22-*` are of `261bbe3`, so they show no level badges.

## What was found

**Logic and art share a simple map (Known for this export).** The ground's checker, river and bridges lie on a grid of 0.0298 art units a game unit across and 0.024125 along, with the arena's centre line at art x = 0 and its far edge at art y = 0. So a game unit is longer across than along, and the host's 18 by 32 rectangle cannot show the art in its own proportions. The camera now shows the art's proportions, and draws everything at one art unit a clip unit.

**That camera changes the first slice's scale.** The Archer's 40 game units a clip unit was chosen by eye. At one art unit a clip unit, towers sit on the pads the ground draws for them and units are about a tile and a half tall, without anything being chosen for either. That was consistency between asset files when written; issue #43 later read the client's code, which draws a unit's clip at one art unit a clip unit times its row's `Scale` ([`unit-art-scale.md`](unit-art-scale.md)).

**The King is three parts.** `KingTower_blue` holds a child named `turret`, 36 frames sweeping a half turn from up through right to down, and a child named `king_dummy`, empty, that the client replaces with `King_blue` from `sc/chr_king.sc`. `KingTower_red` holds them in the other order, so the cannon is drawn over the red King and under the blue one. `idle`, `start` and `stop` are shared by the tower and the King: 97 frames at 30 fps, against the row's 3300 ms of activating.

**A sleeping King still tells a target.** On its first two ticks the King is visited and takes one, and the frame goes on telling it through its sleep and wake. On the committed battle its angle is that of the far princess tower (Believed: the scene holds the turret's frame, not the target). So a target told is not yet a target looked at.

**The battle keeps a dead king tower in its list,** so a tower with no hit points counts as fallen, whether it is told or not.

**The location's art is not static (Known, read from the bake).** Each export holds one frame, but `goblin_bgr` holds 10 looping children at 24 fps on the river's rows: clips 79 and 81 of 125 frames, clip 83 of 55 four times and clip 85 of 85 four times. They now run on the tick clock, which is as far as this arena's art goes for its river: `river-water` says what stays open. `goblin_waterwheel`'s child runs too, off camera. No part of a default tower and no ruin holds a moving child.

**The camera's factors reach everything in game units (Known, read in `ArenaCamera` and `SceneRenderer.paint`).** A unit's position, a lift, a bar's place and a stand-in all go through the one projection, at 0.0298 art units a game unit across and 0.024125 along, the factors of the ground's grid (since issue #43 the client's 0.03 and 0.024), so a unit stands on its tile. Only a sprite's art, a character's shadow, which is its art drawn again, and a bar's clip, at the HUD's scale, hold their shape. So what is worked out in game units and then shown as art does not line up with those positions. A part fitted to a radius `r` reached 0.839 `r` across and 1.036 `r` along (0.833 and 1.042 at the client's factors); that was past behaviour for an area's `ScaledEffect`, superseded by `area-scaled-effect` ([`area-scale.md`](area-scale.md), issue #173), which draws it at the art's scale times `RenderableScale`. An aim's angle differs from its path on screen by up to about 6 degrees and is not corrected: `camera` tracks it.

**The host is told this camera (Known, unit tested).** After each refresh the plugin reports the projection it drew with through the fork's `PresentationPlugin.arenaProjection`, so the host's hovers and clicks map to the battle position drawn under the mouse rather than across its whole rectangle. The host asks the plugin first which unit it drew under the mouse (`PresentationPlugin.entityAt`), so a flyer's lifted body or a tall sprite's head picks that unit; on no art it picks on the ground point (`host-input`, `art-pick`, issue #44).

**The towers' clips hold no child the nested-clip rule moves (Known, read from the bake).** A troop's attack and the King's frames are scheduled, so `roster-nested` applies to them, and the scene now says so. But the 18 `princess_tower_attack1_*` and `princess_tower_red_attack1_*` clips hold no child clip. `KingTower_blue` and `KingTower_red` are 98 frames, with `turret` at 36 and `king_dummy` at 41 or 46, and the painter replaces both. `King_blue` and `King_red` hold one child each, of 86 or 99 frames, on for only part of the clip. So the rule changes the scene's text, and no pixel on this art.

**The API tells no arena.** A replay's header holds `arena`, and its players' `trl`, but `BattleStart` holds a size and a tick. So the bake takes one arena by a documented default (`arena-choice` in the parity list), rather than guess from anything else.

## What the API would need

| Missing | For | Now |
|---|---|---|
| A cosmetic field on `BattleStart`: arena, and each side's tower skin and tower troop | `arena-choice`, `arena-themes`, `tower-troops` | One default |
| An activation state on the king's frame (W-04's `isInactive`) | `king-activation` | Derived from hit points and towers |
| A tower's death event, and its last state | `tower-destruction` | Derived from the frame |
