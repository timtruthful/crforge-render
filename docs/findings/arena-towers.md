# W-22 step 4: the real arena and towers

Client 16.635.7, data 16.635.3, crforge fork `a6bf6f4f`. Sources are in [`../provenance/w22-arena-towers.md`](../provenance/w22-arena-towers.md), gaps in [`../parity/README.md`](../parity/README.md).

## Answer

**The placeholder ground and squares are gone.** A standard arena now shows `PvP_goblin`'s ground and 278 decos, the default towers in each side's colours, the Princess on her tower and the King on his, all from the package's files. A tower's attacks, its King's waking and its fall follow the ticks.

**That is not parity.** Nothing has been compared with the real game, since no reference recording exists. A tower's fall is only its ruin so far: the explosion is particle emitters, which no part of this renderer runs yet.

See it: [`arena.png`](../renders/w22-arena-towers/arena.png), [`tower-fall.gif`](../renders/w22-arena-towers/tower-fall.gif), [`tower-fall.png`](../renders/w22-arena-towers/tower-fall.png), [`king-wakes.png`](../renders/w22-arena-towers/king-wakes.png).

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

Fork main `b2c663a9`, on software GL (llvmpipe), with Gradle `--no-daemon`. Frames were written for chosen ticks only.

| Check | Result | Tag |
|---|---|---|
| `:plugin:test`, and the bake's row rules | Pass | Known |
| Bake | Lock gains 12 sources; none of the roster's hashes changed | Known |
| `:harness:renderSlice`, `renderBattle`, `rosterSweep` (W-20 gate 1) | Battle with the plugin equals the battle alone, every tick of all 27 traces | Known |
| The same in a fresh JVM (gate 2) | Scene hashes match the committed values | Known |
| The duel's pixels, two full runs (gate 3, not held to a value) | Same hash, before the last turret change, which the duel does not reach | Known; one driver |
| Side 1's view of the duel and the battle, by eye | Location upright, its bottom side in blue art | Believed |
| `:harness:rosterSheet` | 302 rows drew alone, on the stand-in ground as before: the arena shows only at the standard size | Known |
| The Archer's `action_frame` under the new camera | 8 of 8, unchanged | Known |
| Window pixels | Not run: `window-pixels` stays open | Known |

## What was found

**Logic and art share a simple map (Known for this export).** The ground's checker, river and bridges lie on a grid of 0.0298 art units a game unit across and 0.024125 along, with the arena's centre line at art x = 0 and its far edge at art y = 0. So a game unit is not as long across as along, and the host's 18 by 32 rectangle cannot show the art in its own proportions. The camera now shows the art's proportions, and draws everything at one art unit a clip unit.

**That camera changes the first slice's scale.** The Archer's 40 game units a clip unit was chosen by eye. At one art unit a clip unit, towers sit on the pads the ground draws for them and units are about a tile and a half tall, without anything being chosen for either (Believed: no client code was read for it).

**The King is three parts.** `KingTower_blue` holds a child named `turret`, 36 frames sweeping a half turn from up through right to down, and a child named `king_dummy`, empty, that the client replaces with `King_blue` from `sc/chr_king.sc`. `KingTower_red` holds them in the other order, so the cannon is drawn over the red King and under the blue one. `idle`, `start` and `stop` are shared by the tower and the King: 97 frames at 30 fps, against the row's 3300 ms of activating.

**A sleeping King still tells a target.** On its first two ticks the King is visited and takes one, and the frame goes on telling it through its sleep and wake. On the committed battle its angle is that of the far princess tower (Believed: the scene holds the turret's frame, not the target). So a target told is not yet a target looked at.

**The battle keeps a dead king tower in its list,** so a tower with no hit points counts as fallen, whether it is told or not.

**The API tells no arena.** A replay's header holds `arena`, and its players' `trl`, but `BattleStart` holds a size and a tick. So the bake takes one arena by a documented default (`arena-choice` in the parity list), rather than guess from anything else.

## What the API would need

| Missing | For | Now |
|---|---|---|
| A cosmetic field on `BattleStart`: arena, and each side's tower skin and tower troop | `arena-choice`, `arena-themes`, `tower-troops` | One default |
| An activation state on the king's frame (W-04's `isInactive`) | `king-activation` | Derived from hit points and towers |
| A tower's death event, and its last state | `tower-destruction` | Derived from the frame |
