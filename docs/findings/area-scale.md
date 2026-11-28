# An area's `ScaledEffect` size, and the Graveyard (issue #173)

**Question:** the captain reported that the Graveyard looks significantly different from the real game's (#173, "verify first"). What differs, and what do the client's code and the game's data say the area should look like?

**Answer:** the area was drawn far too small, and each of its parts at a different size. The renderer fitted each `SWF` part of an area's `ScaledEffect` to the area's radius by that part's own reach. The client gives the effect no radius at all: the art is authored at its card's radius, at the plain scale every other effect uses, and all parts of one effect share that scale. The Graveyard's ground swirl was drawn at 59% of its size and its ring at 83.5%. The skeletons the simulation puts about 3,500 game units from the centre therefore appeared beyond the drawn ring across the arena. The renderer now draws every part of a `ScaledEffect` at the art's scale times the part's own `RenderableScale`, as it already did for `LoopingEffect` and `OneShotEffect`. The particles were never fitted, so they are unchanged.

Code rules are client 16.402.20 ([`event-emission.md`](event-emission.md#the-supplied-libg-is-not-readable)) and the data is 16.635.3, so the rule is approximated. Provenance: [`../provenance/area-scale.md`](../provenance/area-scale.md). Tags as in the [findings rules](README.md).

## The report, reproduced

A scratch replay played on the battle core (not committed): side 0 plays an Electro Wizard and then a Graveyard on side 1's right princess tower; side 1 plays a hero Electro Wizard and then a Graveyard on side 0's left tower. The Graveyards land on tick 321 and last 9 s. It was rendered with `:harness:renderStills` on this branch's base (`c66817b`) and again with the change.

| Part | Before (base) | After |
|---|---|---|
| `Graveyard_ground_area_blue`, the swirl and its glow ring | scale 23.6 (radius ÷ its own reach of 169.6 clip units): the swirl reached about 2,400 game units across | scale 40: the swirl reaches about 4,100 across, the radius |
| `spell_graveyard_radius_blue` / `_red`, the edge ring | scale 33.4 (radius ÷ 119.7): about 3,330 across | scale 40: 3,987 across, against the radius of 4,000 |
| Skeletons (`Graveyard_rework_Skeleton`, from the area's action at offsets of 3,500 along one axis or 2,500 along both, 3,500 to 3,536 out) | beyond the drawn ring across the arena | inside it, as the simulation places them |
| Emitters (`graveyard_embers`, `_smoke_mist`, `_dark_partivles` and the rest) | at the plain scale | unchanged |

The two sides' parts are the game data's, not a choice: `Spell_graveyard_ground_red` keeps `Graveyard_ground_area_blue` and changes only the ring to `spell_graveyard_radius_red` (Known, data).

## What the client does (Known, code 16.402.20)

- **The area graphics give the run no radius.** The area object's graphics constructor (`FUN_00933b84`) reads the row's `LoopingEffect` (`+0xc0`), `OneShotEffect` (`+0xd0`) and `ScaledEffect` (`+0xc8`), stored by the area loader `FUN_00ec2e74`. It spawns each as an effect run at the object's position. The `ScaledEffect` run gets the object as its owner, `+0x98` set to a duration less 200 and `+0x9c` set to 200, and no scale. The duration is the object's `+0x114`, else its row's `+0x148` (`FUN_01079d50`), **Believed** the area's life. The class's other virtuals that were read (`FUN_009342c8`, `FUN_00933ea8`, `FUN_00934038`, `FUN_00934104`) hand the runs a parent, call their virtuals `+0x38` and `+0x60`, remove them, or spawn `NoFollowObjectEffect` (`+0xe0`) and a direction effect. None sets a scale.
- **A run starts at scale 1.** The run constructor (`FUN_0092b7ac`, through `FUN_0092dcb0`) sets the run's scale at `+0xb0` to 1.0 and takes the effect row's own `Scale`. It reads nothing of the owner's radius. The only writer of `+0xb0` found, `FUN_0092ccf0`, is called from the object graphics' hook slots `+0xb8` (`FUN_0094f200`) and `+0xc0` (at `0x0094f1e0`, with 1.0), not from the area's graphics.

**Believed:** that nothing later scales the run by the owner's radius. The run's own update was not read; the search covered the area graphics' class (vtable `0x0198c8f8`) and the run's constructor.

## What the data says (Known, data 16.635.3)

At the plain scale (40 game units a clip unit, times the part's `RenderableScale`), and across the arena under `camera` (0.833 of a game unit a clip unit's share), five of these seven cards' radius rings reach their own radius to within 1.5%, and `Rage`'s and `Clone`'s reach 10% and 15% past it:

| Area | Radius | Ring part | Its reach across |
|---|---|---|---|
| `Graveyard_rework`, `Graveyard` | 4000 | `spell_graveyard_radius_blue` | 3987 |
| `SkeletonKingGraveyard` | 3500 | `spell_graveyard_radius_blue` at `RenderableScale` 87 | 3469 |
| `Poison` | 3500 | `spell_poison_radius_blue` | 3504 |
| `Freeze` | 3000 | `spell_freeze_radius_blue` | 3022 |
| `Tornado` | 5500 | `spell_tornado_radius_blue` | 5448 |
| `Rage` | 3000 | `spell_rage_blue_small` | 3314 |
| `Clone` | 3000 | `spell_clone_radius_blue` | 3459 |

`SkeletonKingGraveyard` reuses the Graveyard's ring for a radius of 3500 and sets `RenderableScale` 87 (3500 ÷ 4000) on both its `SWF` parts. That is a hand-set scale for another radius, on every part alike. It would be undone if the client fitted parts to the radius, so the data fits the code read (an inference, not a code read). Within one effect the parts are authored together: the Graveyard's swirl (`Graveyard_ground_area_blue`, reach 123 at its rest) is the size of its ring (119.7).

## Tracked gaps

| Gap | Known | Missing | Row |
|---|---|---|---|
| Areas whose radius differs from their art's | They draw the art's size | Event and chaos rows reuse a card's art at another radius (`Tornado_crazy2` 11000, `SuperFreezeIceGolemite` 40000, `Cannon_crazy_2_fiery_aeo` 1000): whether the client scales those was not read (the run's update) | `area-effects` |
| The run's last 200 ms | The area graphics set the `ScaledEffect` run's `+0x98` to a duration less 200 (Believed the area's life) and `+0x9c` to 200 | What the two fields do (Believed a fade-out over the area's last 200 ms); here the parts stop as the area leaves | `area-effects` |
| `Rage` and `Clone` rings | Drawn at the art's scale | They reach 3314 and 3459 across for a radius of 3000 (a glow past the edge, or another scale); not compared with the game | `area-effects` |
| The Graveyard's colour | The parts' blends (3, multiply; 8, additive) and colour transforms are drawn as `blend-modes` has them, read from the client since #179: premultiplied colour, 3 `DST_COLOR, ONE_MINUS_SRC_ALPHA`, 8 `ONE, ONE` | The swirl's look was not compared with the game; what `blend-modes` still believes holds here | `blend-modes` |
| The card's play effect | The spell row's `Effect`, `Spell_graveyard_cast`, is spawned at the placed point by the play routine | Nothing to draw: it is sound only (`card-play-effect`, #178), so it is not part of the Graveyard's remaining difference | `card-play-effect` |
| A skeleton's spawn action | `Graveyard_rework_Spawn_Skeleton_*` set `IgnoreEffects` and `UseDeploy`, with `DeployTime` 500 | What `IgnoreEffects` stops was not read; the skeleton shows its row's `SpawnEffect` (`Graveyard_appear`) and drop (`filter_deploy_unit_skeleton`) | `spawn-effect` |

## Verification

| Check | Result |
|---|---|
| Unit tests | `SceneTest.scaledEffectKeepsItsScale`: a `ScaledEffect` part's scale is 40 times its `RenderableScale`, at a radius of 1000 and of 4000. `ScArt`'s reach (`halfWidth`), used only by the fit, is removed with its tests |
| Stills | The scratch replay before and after, ticks 321 to 640 (above) |
| Scene gates | The roster sweep is the one committed scene gate this moves: its Freeze, Poison, Tornado, Graveyard and Clone plays (`sweep-12`, `-13`, `-14`, `-17`, `-18`). `tools/validate/validate.sh --update rosterSweep` rewrote `traces/sweep.scenes.sha256` and held it in a fresh JVM, the battle gate green on every tick. No other committed trace plays a `ScaledEffect` area with an `SWF` part: the character-made ones (the hero Skeleton King's, the evolved Valkyrie's, Firecracker's, Zap's and Princess's, the boost bottles') are in no committed trace's plays. Renders under `docs/renders/` are not regenerated (#175) |
