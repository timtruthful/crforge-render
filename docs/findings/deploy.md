# A placed unit's drop in and its deploy timer (issue #96)

**Question:** when a unit is placed, the real game drops it in and shows a timer while it deploys (issue #96). What do the client's code and the game's data say each is, and when do they play?

**Answer:** both are the client's own, and both are read here.

- **The drop is a clip, not motion.** A character or building row names one in `DeployBaseAnimExportName`: 156 of the 2D rows the effects bake reaches do, 93 with `filter_deploy_unit_default` and 58 with `_legendary`. The character graphics plays it in the same one-clip slot as the hit nudge, composing its first child's **matrix** into the body's and resetting the colour, so it moves and squashes the body and nothing else. `filter_deploy_unit_default` starts the body 65 clip units above its place, lands it in 15 frames (0.25 s at 60 a second) and settles a squash over the rest of its 35 frames.
- **The timer is a HUD clip at the play's point.** The play handlers make `troopDeployTimer_player` or `troopDeployTimer_enemy` (`sc/ui.sc`, 324 frames at 30 a second, an `end` label on frame 299) where the card was played, for a card whose first summoned row does not tunnel in. It is a child of the battle HUD itself, at the HUD's own scale. It runs frames 0 to 299 over that row's `DeployTime`, then the rest at its own rate (0.8 s), and goes. It ticks as it starts and each quarter of the deploy time after, and dings as the deploy time is reached.

The renderer now draws both, by those rules, with the gaps listed [below](#tracked-gaps). **All code-derived rules are client 16.402.20, not this build** ([`event-emission.md`](event-emission.md#the-supplied-libg-is-not-readable)): they are approximated. Nothing here was rendered on this branch or compared with the real game.

Provenance: [`../provenance/deploy.md`](../provenance/deploy.md). Tags as in the [findings rules](README.md).

## The drop

### What starts it (Known, code 16.402.20)

- The character row loader keeps `DeployBaseAnimExportName` as a string. When the graphics are told the unit is deploying (logic state 4), they make the row's clip from the client's filter file, and a spawner can name another clip in its place: a spawned unit takes the spawner's `SpawnDeployBaseAnim`, else `filter_deploy_unit_default`.
- The graphics hold one clip slot that the hit nudge also uses ([`effects-colour.md`](effects-colour.md#hits-a-nudge-not-a-flash)). Each update the slot's clock advances by the update's time, the frame is the clock over the clip's frame time, and past the last frame the slot is emptied. While it holds a clip, that clip's first child's matrix is composed into the body's; the body's colour is then set to identity. **So the clip's own alpha ramp and white add are not shown**, as a hit's faint add is not. A hit later replaces the deploy clip, and the deploy clip a hit's.
- **When it starts depends on the art.** The graphics update takes one of two branches by whether the unit has a directional clip set:
  - A row **without one** (a timeline, as most buildings): the clip starts on the first update the logic state is 4 and the last one's was not.
  - A row **with one** starts it only when its row has `UseAnimator` (read through the row's `AttachedCharacter` chain, at its last row). Then, as the unit's graphics are told it deploys, its alpha is set to a global percentage and a mark is stored; once the deploy time that has run passes the mark, `SpawnEffect` spawns, the clip starts and the alpha returns. A row with directional clips and no `UseAnimator` shows no drop: the start is guarded by the alpha differing from its target (Known), and only the `UseAnimator` branch was seen to change it (**Believed** that nothing else does).
  - **A card play's mark** (Known, code 16.402.20): the card play's own construction makes the play's units and hands each unit's graphics a mark, in milliseconds of deploy time run. For a card with a `SummonCharacter` and no `SummonCharacterSecond`, the unit of index `k` (from 0, in formation order) of a play of `n` takes `(DeployDelay × k / n) mod DeployTime`, both of the card's first row, in integer arithmetic. So a card's units show one after another, `DeployDelay / n` apart, the first at once: Archers (`DeployDelay` 400, 2 units) at 0 and 200 ms. The mark is handed only when the row does not tunnel in and its `DeployTime` is above 0.
  - A card with a `SummonCharacterSecond` takes another mark: `D × θ / 360`, `θ` the angle of the unit's formation offset in degrees (or `360 − θ`, by a flag of the battle), `D` a delay from a spell row the caller may pass, when above 0, else the first row's `DeployDelay`.
  - The graphics take the mark only for a unit in state 4. A unit made waiting its turn (state 11) takes it as 0 from the state routine as it leaves waiting, so it drops as it begins deploying.
  - Other makers of units (a character's spawns, actions, abilities) hand a mark by a routine of their own: `(a × k / c) mod a`, `a` the batch's deploy time, behind a flag each maker sets. They are not followed here (`deploy`).
  - The alpha before the mark (Known, code): the graphics set the body's alpha to an integer global over 100 (field `+0x1ac` of a globals object reached from a client singleton). Which global that is was not identified.
- **`UseAnimator` in this build's data (Known, data 16.635.3):** set on most troop rows (Knight, Giant, Archer, Musketeer among them), so in 16.635 data it is not a 3D flag. W-05 had found no reader of it; the reader is above, and its column was the next one along in the loader, which stores each boolean a step late.

### What the renderer does (approximated)

- The effects bake writes each 2D row's `deployFilter` (its `DeployBaseAnimExportName`, from `sc/effects.sc`) and `useAnimator`: of the 156 rows, 152 have directional clips and `UseAnimator`, and 4 a timeline (3 characters, one building), so all 156 drop in. No value is missing from the file.
- On the tick a unit is first told `DEPLOYING` and was not before, its row's clip goes into the hit's slot from its first frame: for a row without directional clips, or one with them and `useAnimator`. The slot's matrix is applied as the hit's is, colour untouched.
- Not on a battle's first tick told: a unit already deploying there has started before it (as `SpawnEffect`).
- **A play's units drop in their order.** The API tells each card play with its units in formation order (crforge's `CardPlayFrame`). The HUD bake writes, for each card of one character, that row's `DeployDelay` and `DeployTime` (80 cards have a `DeployDelay`). A unit the play made deploying at once takes the mark `(DeployDelay × k / n) mod DeployTime`. For a row with directional clips and `useAnimator`, its drop and its `SpawnEffect` wait until its deploy time run reaches the mark, counted on the tick clock from its first tick deploying. A unit that waited its turn drops as it begins deploying.
- Before its mark the unit is drawn at full alpha: the client's alpha global was not identified (`deploy`).
- A card with a second character takes no mark here, so its units drop at once: the angle convention of the client's mark was not read (`deploy`).
- A marked unit's `SpawnEffect` sound plays as it appears, not at its mark: the audio follows no marks (`deploy`).

## The deploy timer

### What the client does (Known, code 16.402.20)

| Step | Rule |
|---|---|
| Made | By the play handlers, one for the viewer's own side and one for the other, as a play is handled. The play's two coordinates go through the battle scene to the screen, then into the battle HUD's own space. The clip is made at alpha 1 with no scale of its own, added after the HUD's other children (at its child count), and held in the HUD's list of timers |
| Container | The battle HUD: the screen object that also loads `HUD_rightMiddle` with `crowns_red`/`crowns_blue` and the stars, and `HUD_taunt`. A flag of the HUD hides its timers and stops new ones being made. So the timer is drawn at the HUD's scale, over the battle scene and its bars (**Believed** that the HUD draws over the scene: the draw traversal was not read, W-05 G9) |
| Which clip | `troopDeployTimer_player` for the own side's handler, `troopDeployTimer_enemy` for the other's |
| Only if | The card summons something, and the row read has `SpawnPathfindSpeed` 0 (the Miner and the Goblin Drill tunnel in and show none) |
| Row read | Own side: the card's first summoned row, `SummonCharacter`, else `SummonCharacterSecond`, else the first of `SummonCharactersList`. Other side: `SummonCharacter` alone |
| Length `T` | That row's `DeployTime`, in seconds |
| Until `T` | Frame `round(t × E / T)`, `E` the `end` label's frame (299), `t` the time since it was made |
| After `T` | The time restarts at 0 and runs over `(N − 1 − E)` frames at the clip's rate: frame `E + round(t × (N − 1 − E) / T₂)`, `T₂` that length (0.8 s here) |
| Gone | Hidden and removed once `T₂` has run |
| Sounds | While `t < T`: a tick on its first update, then a countdown of `T / 4` restarted at each tick, so a tick on the first update a quarter of `T` or more after the last one. As `t` reaches `T`: a ding, and no sound after. The player's or the enemy's by the same flag that picks the clip. The four are `deploy timer tick`, `deploy timer ding` and their `enemy` forms in `sounds.csv`, whose paths are in the code's string table (**Believed** which slot is which: the update plays its first slot on each tick and its second at the end, and the slot strings were not traced to the registry's start-up) |

A card's count is `max(1, SummonNumber)` for `SummonCharacter`, plus `SummonCharacterSecondCount` for `SummonCharacterSecond`, plus the list's length; the loader stores `SummonNumber` held to at least 1 (Known, code), so a card with a blank number makes one unit. This build's card tables have no `SummonCharactersList` column (Known, data).

### What the renderer does (approximated)

- The HUD bake adds the two clips, and to each card its timer: the row and `DeployTime` for each side's rule, and its unit count.
- **A play and its point are told.** The API tells each card play on its tick with its side, card and form and its placed point (crforge's `CardPlayFrame`, fork PR #9), so a timer stands at the placed point for a card of any number of units. An evolved play reads its card's evolved row. A hero play reads the card's own row: the client's handler resolves the played card by a routine that was not read (`deploy-timer`). A Mirror's play shows none, as the Mirror summons nothing: whether the client's handler reads the repeated card was not read (`deploy-timer`).
- The clip is chosen as it paints, by the side at the bottom of the view, and the frame by the rule above on the tick clock. It is drawn at the HUD's scale, after every other item of the scene, bars included. The HUD's own panels are painted after it, while the client's timer is added after the HUD's other children (**Believed** drawn over them) (`deploy-timer`).
- **Its sounds are cued** (`audio-deploy-timer`), for every play that makes a timer, a card of several units too, since a sound needs no point. They run on the tick clock: a tick on the play's tick, then on each tick a quarter of the deploy time or more after the last one, and a ding on the first tick at the deploy time. The player's or the enemy's sound is picked by the audio's fixed listener, side 0, as the other sounds are (`audio-listener-side`), so a view flip changes the clip and not the sound. The audio bake writes the four as globals of the manifest.

## Tracked gaps

Each is a row in the parity list; none is guessed in the renderer.

| Gap | Known | Missing | Row |
|---|---|---|---|
| Timer of a hero or a Mirror play | An evolved play reads its evolved row | How the client's handler resolves a hero form or a Mirror's repeated card; here a hero reads the card's own row and a Mirror shows none | `deploy-timer` |
| Timer's size against the arena | It is drawn at the HUD's scale, as the client's is, on the client's stage size (`hud-030`): at 9:16 a timer's unit is 1200 / 1028.5 = 1.167 art units of the battle layer, so its finish pop is drawn 10.6 percent larger than on the chosen stage before (#123) | Believed that the layer holding the HUD is at the stage's scale; the screen's insets, which the client takes off the stage, are not | `deploy-timer` |
| Timer under the HUD's panels | The client adds it after the HUD's other children | The renderer paints the HUD's panels after the scene, so after it | `deploy-timer` |
| Timer's sounds | Cued by the client's rule | Which registry slot holds which of the four paths (Believed by role); the client's frame clock, restated on ticks | `audio-deploy-timer` |
| Drop of a card with a second character | Its mark is by its units' angle | The angle's convention, and which way the battle's flag turns it; here its units drop at once | `deploy` |
| Drop of other makers' units | Their maker's own mark | A character's spawns, actions and abilities are not followed; theirs drop at once | `deploy` |
| Alpha before the mark | An integer global over 100, until the mark | Which global; here the unit shows at full alpha | `deploy` |
| `SpawnEffect`'s sound of a marked unit | The client plays it with the drop, at the mark | The audio sounds it as the unit appears | `deploy` |
| A spawner's own drop clip | `SpawnDeployBaseAnim` and the default replace the row's for a spawned unit | Which spawns take that path | `deploy` |
| 3D forms | The update hands the slot's matrix to a 3D actor too | Not applied to the 3D actors | `deploy` |
| Every rule | 16.402.20 code | 16.635.x code | all |

## Verification

| Check | Result |
|---|---|
| Unit tests | `:plugin:test` green: `ColourTest` holds the drop's start, its matrix-only look, its end and the hit replacing it; `DeployTimersTest` holds the timer's frames on the real clip's numbers, play detection, the other side's rule, the evolved row, and the timer's ticks and ding, for a card of several units too, on the listener's side. `:audio:test` (`CueRulesTest`) holds an interface sound cued as its global. `tools/bake` and `tools/audio` tests hold the bakes' new fields |
| Code read (issue #96, second pass) | The timer's maker, constructor and update, its container's class, the unit-making routine's mark and gate, and the alpha setter, all 16.402.20. The first pass had read the setter that writes the timer's alpha as setting its scale: it writes a byte of alpha, clamped and times 255 |
| Bakes | Effects and HUD baked from the package and committed. Issue #96's second pass re-baked the HUD (each card's mark) and the sound (the timer's four globals and their samples) |
| Cue logs | Regenerated with `:harness:audioReplay -Pcrforge.updateGolden`: only the timer's sounds were added, 108 ticks and 27 dings over the committed traces' 27 plays, and no other cue moved. The harness's tick path now tells plays, as the host's does |
| Rendered | Not on this branch: renders and scene hashes are staging's ([`../staging.md`](../staging.md)) |
