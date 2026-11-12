# A placed unit's drop in and its deploy timer (issue #96)

**Question:** when a unit is placed, the real game drops it in and shows a timer while it deploys (issue #96). What do the client's code and the game's data say each is, and when do they play?

**Answer:** both are the client's own, and both are read here.

- **The drop is a clip, not motion.** A character or building row names one in `DeployBaseAnimExportName`: 156 of the 2D rows the effects bake reaches do, 93 with `filter_deploy_unit_default` and 58 with `_legendary`. The character graphics plays it in the same one-clip slot as the hit nudge, composing its first child's **matrix** into the body's and resetting the colour, so it moves and squashes the body and nothing else. `filter_deploy_unit_default` starts the body 65 clip units above its place, lands it in 15 frames (0.25 s at 60 a second) and settles a squash over the rest of its 35 frames.
- **The timer is a HUD clip at the play's point.** The play handlers make `troopDeployTimer_player` or `troopDeployTimer_enemy` (`sc/ui.sc`, 324 frames at 30 a second, an `end` label on frame 299) where the card was played, for a card whose first summoned row does not tunnel in. It runs frames 0 to 299 over that row's `DeployTime`, then the rest at its own rate (0.8 s), and goes.

The renderer now draws both, by those rules, with the gaps listed [below](#tracked-gaps). **All code-derived rules are client 16.402.20, not this build** ([`event-emission.md`](event-emission.md#the-supplied-libg-is-not-readable)): they are approximated. Nothing here was rendered on this branch or compared with the real game.

Provenance: [`../provenance/deploy.md`](../provenance/deploy.md). Tags as in the [findings rules](README.md).

## The drop

### What starts it (Known, code 16.402.20)

- The character row loader keeps `DeployBaseAnimExportName` as a string. When the graphics are told the unit is deploying (logic state 4), they make the row's clip from the client's filter file, and a spawner can name another clip in its place: a spawned unit takes the spawner's `SpawnDeployBaseAnim`, else `filter_deploy_unit_default`.
- The graphics hold one clip slot that the hit nudge also uses ([`effects-colour.md`](effects-colour.md#hits-a-nudge-not-a-flash)). Each update the slot's clock advances by the update's time, the frame is the clock over the clip's frame time, and past the last frame the slot is emptied. While it holds a clip, that clip's first child's matrix is composed into the body's; the body's colour is then set to identity. **So the clip's own alpha ramp and white add are not shown**, as a hit's faint add is not. A hit later replaces the deploy clip, and the deploy clip a hit's.
- **When it starts depends on the art.** The graphics update takes one of two branches by whether the unit has a directional clip set:
  - A row **without one** (a timeline, as most buildings): the clip starts on the first update the logic state is 4 and the last one's was not.
  - A row **with one** starts it only when its row has `UseAnimator` (read through the row's `AttachedCharacter` chain, at its last row). Then, as the unit's graphics are told it deploys, its alpha is set to a global percentage and a mark is stored; once the deploy time that has run passes the mark, `SpawnEffect` spawns, the clip starts and the alpha returns. A row with directional clips and no `UseAnimator` shows no drop: the start is guarded by the alpha differing from its target (Known), and only the `UseAnimator` branch was seen to change it (**Believed** that nothing else does).
  - The mark: the routine that makes a card's units passes `(a × b / c) mod a` for each unit, from values of the play and the unit that were not identified (**Believed**: `b` is the unit's index and `c` the count, so the first unit's mark is 0); the state routine passes 0 when a unit enters deploying from state 11. The routine's gate, a flag of the play and `a > 0`, was not read. So a single unit, and a play's first, are **Believed** to start at once.
- **`UseAnimator` in this build's data (Known, data 16.635.3):** set on most troop rows (Knight, Giant, Archer, Musketeer among them), so in 16.635 data it is not a 3D flag. W-05 had found no reader of it; the reader is above, and its column was the next one along in the loader, which stores each boolean a step late.

### What the renderer does (approximated)

- The effects bake writes each 2D row's `deployFilter` (its `DeployBaseAnimExportName`, from `sc/effects.sc`) and `useAnimator`: of the 156 rows, 152 have directional clips and `UseAnimator`, and 4 a timeline (3 characters, one building), so all 156 drop in. No value is missing from the file.
- On the tick a unit is first told `DEPLOYING` and was not before, its row's clip goes into the hit's slot from its first frame: for a row without directional clips, or one with them and `useAnimator`. The slot's matrix is applied as the hit's is, colour untouched.
- Not on a battle's first tick told: a unit already deploying there has started before it (as `SpawnEffect`).

## The deploy timer

### What the client does (Known, code 16.402.20)

| Step | Rule |
|---|---|
| Made | By the play handlers, one for the viewer's own side and one for the other, as a play is handled: at the play's two coordinates, projected to the screen and into a container of the battle screen, at scale 1 |
| Which clip | `troopDeployTimer_player` for the own side's handler, `troopDeployTimer_enemy` for the other's |
| Only if | The card summons something, and the row read has `SpawnPathfindSpeed` 0 (the Miner and the Goblin Drill tunnel in and show none) |
| Row read | Own side: the card's first summoned row, `SummonCharacter`, else `SummonCharacterSecond`, else the first of `SummonCharactersList`. Other side: `SummonCharacter` alone |
| Length `T` | That row's `DeployTime`, in seconds |
| Until `T` | Frame `round(t × E / T)`, `E` the `end` label's frame (299), `t` the time since it was made |
| After `T` | The time restarts at 0 and runs over `(N − 1 − E)` frames at the clip's rate: frame `E + round(t × (N − 1 − E) / T₂)`, `T₂` that length (0.8 s here) |
| Gone | Hidden and removed once `T₂` has run |
| Sounds | A tick on its first update and each quarter of `T` after, a ding as `T` is reached, each in a player and an enemy version (`audio-deploy-timer`) |

A card's count is `max(1, SummonNumber)` for `SummonCharacter`, plus `SummonCharacterSecondCount` for `SummonCharacterSecond`, plus the list's length; the loader stores `SummonNumber` held to at least 1 (Known, code), so a card with a blank number makes one unit. This build's card tables have no `SummonCharactersList` column (Known, data).

### What the renderer does (approximated)

- The HUD bake adds the two clips, and to each card its timer: the row and `DeployTime` for each side's rule, and its unit count.
- **A play is taken from the hand.** The API tells no play (W-02). A card that leaves its side's hand was played on that tick: on the committed traces the battle creates a play's units, already deploying, on the same tick the card leaves (Known, run: `archer-duel` and `roster-battle`, every play). An evolved play reads its card's evolved row.
- **The point is taken from the unit.** The play's point is not told either. For a card of one unit, crforge creates the unit on the placed point, moved only by the column clamp and the creation inset (crforge `CardPlacement`, `Formation.offset` is 0 for one unit), so the timer stands at the unit's first told position. **A card of several units shows no timer** (`deploy-timer`).
- The clip is chosen as it paints, by the side at the bottom of the view, and the frame by the rule above on the tick clock. It is drawn at the HUD's scale, as a bar is, with the bars.

## Tracked gaps

Each is a row in the parity list; none is guessed in the renderer.

| Gap | Known | Missing | Row |
|---|---|---|---|
| Timer for a card of several units | The rule and the clip | The play's point: the API tells neither the play nor where it was placed | `deploy-timer` |
| Timer's container and scale | Made at scale 1 in a container of the battle screen | Which container, so its scale and order against bars | `deploy-timer` |
| Timer's sounds | When tick and ding fire | Not cued | `audio-deploy-timer` |
| Drop of a play's later units | They start at a mark `(a × b / c) mod a` | What `a`, `b` and `c` are, and the routine's gate; here every unit starts at once | `deploy` |
| Alpha before the mark | Set to a global percentage until the mark | The global; with the mark at 0 it is never seen, so only later units of a play would show it | `deploy` |
| A spawner's own drop clip | `SpawnDeployBaseAnim` and the default replace the row's for a spawned unit | Which spawns take that path | `deploy` |
| 3D forms | The update hands the slot's matrix to a 3D actor too | Not applied to the 3D actors | `deploy` |
| Every rule | 16.402.20 code | 16.635.x code | all |

## Verification

| Check | Result |
|---|---|
| Unit tests | `:plugin:test` green: `ColourTest` holds the drop's start, its matrix-only look, its end and the hit replacing it; `DeployTimersTest` holds the timer's frames on the real clip's numbers, play detection, the other side's rule and the evolved row. `tools/bake` tests hold the two bakes' new fields |
| Bakes | Effects and HUD baked from the package and committed |
| Rendered | Not on this branch: renders and scene hashes are staging's ([`../staging.md`](../staging.md)) |
