# How a building that hides is drawn: the Tesla

**Question:** a Tesla in a replay of main rose out of the ground and went back down on its own, with no enemy near it. Does the battle do that, or the renderer? When does the client play the Tesla's rise and hide frames?

**Answer:** the renderer did it. The battle hides the Tesla once after it deploys and keeps it hidden until something comes into range. The renderer drew the Tesla's one timeline as a loop at its own rate from its first tick, so it showed the rise and the hide every 2.3 seconds whatever the battle did (`timeline-loop` in the parity list). The client does not loop that timeline. Every tick it takes the frame from the battle's **hide counter**: the counter's share of the hide time runs `hide_start` to `hide_end`, and past the hide time its share of the up time runs `appear_start` to `appear_end`. The renderer now does the same.

**Code-derived results describe client 16.402.20, not this build** (W-05's version caveat). The art, tables and battle are 16.635.3, crforge fork commit `e7eecc41ca3a1419a5c776d0fefa1aa5e43165ca` (its `core` is unchanged through `d12a73e1`). Nothing here has been compared with a real client. Provenance: [`../provenance/hiding-buildings.md`](../provenance/hiding-buildings.md).

## The battle does not move the Tesla with nothing near

**Known (ran).** The committed `roster-battle` was played on the battle core alone, with no plugin, and every Tesla's view and hide counter written after each tick. The counter is the battle's own (`GridUnitState` timers, stepped by crforge's `HideHandler`). The red Tesla, the one the captain watched, while a Giant and a P.E.K.K.A crossed the far bridge:

| Ticks | State | `deploying` | `hidden` | Hide counter |
|---|---|---|---|---|
| 302 to 320 | `DEPLOYING` | yes | no | 0 |
| 321 to 335 | `STANDING` | no | no | 50 to 750, by 50 a tick |
| 336 to 821 (its end) | `STANDING` | no | yes | 800 |

It never attacks, and the `hidden` flag goes on once and stays on. So the battle hides it once and never raises it again. **Nothing to report against the simulation.** It has a target the whole time, a crown tower out of its range, which does not change its state.

The renderer showed the 56-frame timeline at 24 fps from tick 302, a 2.33 s loop through `deploy`, `idle`, `appear_start` to `appear_end` and `hide_start` to `hide_end`: a rise and a hide every 47 ticks while the battle had it under the ground. A building whose art is known to be right shows no such thing: `Cannon` and `Xbow` took their frame from their heading (`timeline-turn`; since issue #118 they hold their clip and turn its `turret` child), and the Tesla's loop was its own.

`sweep-14` and `sweep-19` hold every other case: a hidden Tesla rising to attack, going back down when its target dies, rising on through the up time after its target is gone, and `Tesla_EV1`. In all of them the counter does what `HideHandler` says (**Known**, the same run).

## The client's rule

**Known (code, 16.402.20).** The character's graphics, as it is made, fill a table of six frame ranges from the timeline's labels. Each name is built from a stem, `_start` and `_end`: `deploy`, `hide`, `appear`, and either `generate` or `idle` by a flag of the row. A missing label is -1. Each frame update then chooses, in this order:

1. While the logic state is deploying, and the `deploy` range has both labels: `deploy_start` plus the range times the deploy's progress over `DeployTime`.
2. A row with one other flag (not named here, false on the Tesla's art path) takes another branch, not read.
3. A row with `HidesWhenNotAttacking`, with `c` the size of the logic's hide counter:
    - `c` up to `HideTimeMs`: `hide_start + (hide_end − hide_start) × c / HideTimeMs`
    - `c` past `HideTimeMs`: `appear_start + (appear_end − appear_start) × (c − HideTimeMs) / UpTimeMs`

   in single precision, rounded down, and the frame is set, not played.
4. Otherwise the `action_frame` and `idle_start`/`idle_end` paths of other rows.

So a Tesla that is up, attacking, or deploying with no `deploy_start` label shows `hide_start`. Going down it runs to `hide_end` over `HideTimeMs`, and hidden it stays there. Rising it runs `appear_start` to `appear_end` over `UpTimeMs`, and on reaching the period the counter wraps to 0, `hide_start`, up. A turn back from part-way down, a negative counter, runs the way down backwards. The frame changes only when the counter does, once a logic tick.

The counter's own steps, the turn back and the wrap are the battle's, from the same reading of the client, which crforge has ported (`HideHandler`). The graphics read the logic object's counter directly.

**Known (asset, 16.635.3).** `tesla1_blue`, `tesla1_red`, `tesla_evolution` and `tesla_enemy_evolution` each have 56 frames at 24 fps and the labels `deploy` 0, `idle` 1, `appear_start` 2, `appear_end` 21, `hide_start` 22 and `hide_end` 38. None has `deploy_start`, so step 1 never applies. `Tesla`, `Tesla_EV1` and the `Tesla_crazy` rows have `HidesWhenNotAttacking`, `HideTimeMs` 800 and `UpTimeMs` 800 (`buildings.json`). No other 2D row hides.

What the Tesla shows, per counter, from that rule and those labels:

| Battle | Counter | Frame |
|---|---|---|
| Deploying, up or attacking | 0 | 22 (`hide_start`) |
| Going down | 50 to 750 | 23 to 37 |
| Hidden | 800 | 38 (`hide_end`) |
| Rising | 850 to 1550 | 3 to 19 |

**Believed:**

- The label stems and suffixes were read as the strings the init joins. Which slot the frame setter's index means (the frame shown, held) was read from its use beside the deploy range's, as elsewhere in the update.
- Frames 39 to 55 of the Tesla's timeline carry no label. The rule never reaches them, which matches no attack frames being set: the Tesla's beam is its effect.

**Found beside it:** a row with `HideBeforeFirstHit` takes a fade from the same counter, 100% to 40% while it goes down and back while it rises. No shipped row sets the column and crforge does not model it.

## What the renderer does

- The bake carries `HideTimeMs` and `UpTimeMs` for a row with `HidesWhenNotAttacking` (`hiding` in `roster.json`).
- The API tells `hidden` and the state, not the counter. The plugin steps the counter itself from the told states, by `HideHandler`'s rule: held in waiting to deploy, a removed unit's following and clone set-up, whose state visits end before the battle's hide handler. A tick that says hidden, and not deploying, sets it to the hide time. On the three committed traces with Teslas, all 22 Teslas, it equals the battle's counter on every tick (**Known**, `HidingTest`).
- The frame is the client's rule, and children as long as the timeline follow its frame.

## What stays open

- **The counter is derived.** A speed buff that changes the counter's step, or a stun that stops it, is not seen: the API has no counter or step. `hidden` corrects the counter only once the row is fully down. Needs the counter in the API.
- **Hidden still draws at half alpha** (`hidden`). The client's alpha for a hidden Tesla was not read. Its frames already show it under the ground.
- **Other rows' frame ranges** stay as they were (`timeline-loop`): the `deploy` range of `Tombstone` and the rage bottles, `idle_start`/`idle_end`, the Elixir Collector's pump (`pump_start`/`pump_stop`, on its `turret` child), `GoblinCage`'s and `PhoenixEgg`'s ranges, and the bombs' `attack_start`/`attack_end`.
- **Not compared with the game.** The rule is 16.402.20's. 16.635.x code is unreadable.
