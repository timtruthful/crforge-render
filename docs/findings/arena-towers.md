# W-22 step 4: the real arena and towers

Client 16.635.7, data 16.635.3, crforge fork `b2c663a9`. Sources are in [`../provenance/w22-arena-towers.md`](../provenance/w22-arena-towers.md), gaps in [`../parity/README.md`](../parity/README.md).

## Answer

**On a standard arena, the placeholder ground and the default towers' squares are gone.** It now shows `PvP_goblin`'s ground and 278 decos, the default towers in each side's colours, the Princess on her tower and the King on his, all from the package's files. The Princess's attacks, the King's waking and a tower's fall to its ruin follow the ticks.

**Not every placeholder is gone.** The other tower kinds are still squares: [What remains](#what-remains) lists them and the other gaps.

**That is not parity.** Nothing has been compared with the real game, since no reference recording exists.

See it: [`arena.png`](../renders/w22-arena-towers/arena.png), [`tower-fall.gif`](../renders/w22-arena-towers/tower-fall.gif), [`tower-fall.png`](../renders/w22-arena-towers/tower-fall.png), [`king-wakes.png`](../renders/w22-arena-towers/king-wakes.png).

## What remains

Each has its entry in the parity list. All of it was read from the package or the code on this bake; none of it has been compared with the client.

| Remains | What shows now | What is known | What is missing | Goes to | Parity entry |
|---|---|---|---|---|---|
| A tower's shots | Their art, posed as any projectile | `TowerPrincessProjectile` names `projectile_arrow_basic_enemy` and `KingProjectile` names `projectile_cannonball_small`, both in `sc/effects.sc`. No 2D form's walk reaches either row; the projectile bake follows what the crown towers fire ([`projectile-pose.md`](projectile-pose.md)) | Their `HitEffect`s, `ArrowHit` and `cannon_hit` | The effects work | `tower-shots` |
| A tower's fall | Only its ruin | `TowerExplode`, `King_player_die` and `King_enemy_die` are particle emitters and sounds, and `TowerExplode` sets `ShakeScreen`. No part of this renderer runs emitters yet | Rocks, planks, fire, smoke and the shake | The effects work | `tower-destruction` |
| The King's attack | The King holds `stop` while the tower attacks | `KingTower`'s `ProjectileEffect` is `King_attack`: a sound and four emitters on `Above`. The `KingTower_*` and `King_*` clips label only `idle`, `start` and `stop`, so they name no attack to play | What the client does to these clips on a shot was not read | A follow-up task | `king-attack` |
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

Fork main `e7eecc41`, with the HUD's work merged from main `3231861`, on software GL (llvmpipe), with Gradle `--no-daemon`. Every refresh of the duel (1,923) and the battle (4,203) was painted and hashed. Only the frames an artifact reads were kept, and those were deleted once the artifacts were made.

| Check | Result | Tag |
|---|---|---|
| `StageTest`, `SceneTest` and the bake's row rules | Pass | Known |
| Bake | Lock gains 12 sources; none of the roster's hashes changed. It refuses a deco on any layer but `Object`, and all 278 placed here are | Known |
| `:harness:renderSlice`, `renderBattle`, `rosterSweep` (W-20 gate 1) | Battle with the plugin equals the battle alone, every tick of all 27 traces | Known |
| The same in a fresh JVM (gate 2) | On head `633cc2b` (main `3231861` with the HUD, fork `e7eecc41`), after the `-Pcrforge.updateGolden` runs, `:harness:renderSlice`, `renderBattle` and `rosterSweep` were run again in fresh JVMs without it. Their scene hashes, `62bbea287695a2f450790e9bfa7876cdc3cbb4a21fc405b667dcba027fd71af8` (duel), `31b751a846873f75e9aab1ff4a0b75f6a5f1db5423504a4715f55b75a247a725` (battle) and `e39229fcef178ae8bdc89cab756f1cf636aa09ec4c06acf7b733537471981b65` (sweep), equal the committed `archer-duel`, `roster-battle` and `sweep` `.scenes.sha256` in `traces/`. The full-run pixel hashes matched the committed summaries too: `c9f0958d1f9519b07b093fe42a867674b2b340405bb91adf9895b8f68fe5c25e` (duel) and `a9f482857d8225f92a8456735a99d96eea1305effcbcf8de1cfeecd09338f8dd` (battle). Commits after `633cc2b` change documentation only | Known; one driver |
| `:harness:rosterSheet` | 302 rows drew alone, on the stand-in ground as before: the arena shows only at the standard size | Known |
| The Archer's `action_frame` under the new camera | 8 of 8, unchanged | Known |
| The river on the duel's frames | 6,448 to 11,466 pixels of its band differ between ticks 0, 195, 260, 330, 355 and 640. By eye, lily pads shift and the banks ripple | Known that it moves; not compared with the client |
| Window pixels | Not run: `window-pixels` stays open | Known |

## What was found

**Logic and art share a simple map (Known for this export).** The ground's checker, river and bridges lie on a grid of 0.0298 art units a game unit across and 0.024125 along, with the arena's centre line at art x = 0 and its far edge at art y = 0. So a game unit is longer across than along, and the host's 18 by 32 rectangle cannot show the art in its own proportions. The camera now shows the art's proportions, and draws everything at one art unit a clip unit.

**That camera changes the first slice's scale.** The Archer's 40 game units a clip unit was chosen by eye. At one art unit a clip unit, towers sit on the pads the ground draws for them and units are about a tile and a half tall, without anything being chosen for either (Believed: no client code was read for it).

**The King is three parts.** `KingTower_blue` holds a child named `turret`, 36 frames sweeping a half turn from up through right to down, and a child named `king_dummy`, empty, that the client replaces with `King_blue` from `sc/chr_king.sc`. `KingTower_red` holds them in the other order, so the cannon is drawn over the red King and under the blue one. `idle`, `start` and `stop` are shared by the tower and the King: 97 frames at 30 fps, against the row's 3300 ms of activating.

**A sleeping King still tells a target.** On its first two ticks the King is visited and takes one, and the frame goes on telling it through its sleep and wake. On the committed battle its angle is that of the far princess tower (Believed: the scene holds the turret's frame, not the target). So a target told is not yet a target looked at.

**The battle keeps a dead king tower in its list,** so a tower with no hit points counts as fallen, whether it is told or not.

**The location's art is not static (Known, read from the bake).** Each export holds one frame, but `goblin_bgr` holds 10 looping children at 24 fps on the river's rows: clips 79 and 81 of 125 frames, clip 83 of 55 four times and clip 85 of 85 four times. They now run on the tick clock, which is as far as this arena's art goes for its river: `river-water` says what stays open. `goblin_waterwheel`'s child runs too, off camera. No part of a default tower and no ruin holds a moving child.

**The camera's factors reach everything in game units (Known, read in `SceneRenderer.paint`).** A unit's position, a lift, a bar's place and a stand-in all go through the one projection, at 0.0298 art units a game unit across and 0.024125 along, the factors of the ground's grid, so a unit stands on its tile. Only a sprite's art and a bar's clip, at the HUD's scale, hold their shape. So what is worked out in game units and then shown as art does not line up with those positions. A part fitted to a radius `r` reaches 0.839 `r` across and 1.036 `r` along, and an aim's angle differs from its path on screen by up to about 6 degrees. Neither is corrected, as the client's camera was not read: `camera` tracks both.

**The towers' clips hold no child the nested-clip rule moves (Known, read from the bake).** A troop's attack and the King's frames are scheduled, so `roster-nested` applies to them, and the scene now says so. But the 18 `princess_tower_attack1_*` and `princess_tower_red_attack1_*` clips hold no child clip. `KingTower_blue` and `KingTower_red` are 98 frames, with `turret` at 36 and `king_dummy` at 41 or 46, and the painter replaces both. `King_blue` and `King_red` hold one child each, of 86 or 99 frames, on for only part of the clip. So the rule changes the scene's text, and no pixel on this art.

**The API tells no arena.** A replay's header holds `arena`, and its players' `trl`, but `BattleStart` holds a size and a tick. So the bake takes one arena by a documented default (`arena-choice` in the parity list), rather than guess from anything else.

## What the API would need

| Missing | For | Now |
|---|---|---|
| A cosmetic field on `BattleStart`: arena, and each side's tower skin and tower troop | `arena-choice`, `arena-themes`, `tower-troops` | One default |
| An activation state on the king's frame (W-04's `isInactive`) | `king-activation` | Derived from hit points and towers |
| A tower's death event, and its last state | `tower-destruction` | Derived from the frame |
