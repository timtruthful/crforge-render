# W-22 step 4, part 1: the 2D Ladder roster

Client 16.635.7, data 16.635.3, crforge fork `b2c663a9`. Sources are in [`../provenance/w22-roster.md`](../provenance/w22-roster.md), gaps in [`../parity/README.md`](../parity/README.md), and every form and row in [`../parity/roster-2d.md`](../parity/roster-2d.md).

## Answer

**The renderer now draws the whole 2D roster's art from a fixed trace.** All 162 2D forms are baked, reaching 302 rows in 149 `.sc` files: 162 characters, 22 buildings, 97 projectiles and 21 area effects. The bake also takes the 2 projectiles the crown towers fire, which no card form reaches ([`projectile-pose.md`](projectile-pose.md)), for 304. Every one of the 304 draws its own art alone, and 302 were on screen in a battle on the battle's own ticks. **Known.**

**That is not parity.** Nothing has been compared with the real game, since no reference recording exists. Art comes from the files unchanged, but which clip shows when rests partly on an older client's code and partly on tracked choices. Effects, the shadows of three rows with shadow art of their own ([`character-shadow.md`](character-shadow.md)), towers, arena, HUD and audio are still absent, so a battle looks sparser than the game's.

**Five forms show no art of their own:** `Mirror` draws nothing of its own, and `Lightning`, `Zap`, `DarkMagic` and `Vines` are drawn only by particle emitters, which this increment does not run. Those four show a stand-in circle or dot.

See it: [`roster-battle.gif`](../renders/w22-roster/roster-battle.gif), [`overview.png`](../renders/w22-roster/overview.png). Those two were re-rendered since, with the real arena and towers: see [`arena-towers.md`](arena-towers.md). Every row alone: [units attacking](../renders/w22-roster/roster-units-attack-red.png), [units walking](../renders/w22-roster/roster-units-run-blue.png), [buildings](../renders/w22-roster/roster-buildings.png), [projectiles](../renders/w22-roster/roster-projectiles.png), [area effects](../renders/w22-roster/roster-area-effects.png).

## What was run

All on software GL (llvmpipe), on this machine, with Gradle `--no-daemon`, one at a time.

| Check | Result | Tag |
|---|---|---|
| Roster walk from the package | 121 base and 41 evolution forms 2D; 2, 4 and 18 needing 3D: W-11's counts | Known |
| Bake, twice | Identical bytes, every file. 2 minutes, 750 MB peak | Known |
| Bake against a lock with one hash changed | Refused, with no file written | Known |
| `:plugin:test` with no bake needed | Passes | Known |
| `:harness:rosterSheet` | All 304 rows draw their own art in each pose and for both sides: a sprite in the scene, and pixels against an empty arena | Known |
| Every row's sheet, looked at by eye | Each looks like its unit, in the right team's art. No check against the game | Believed |
| `:harness:renderBattle`, 16-card decks, 10 played, ticks 0 to 1400, 3 refreshes a tick | 4,203 frames at 720×1280 | Known |
| `:harness:rosterSweep`, 25 battles, 91,299 ticks | No failure or fallback. 302 of 304 rows seen across this and the battle | Known |
| Battle with the plugin against the battle with none (W-20 gate 1) | Equal on every tick of all 27 traces | Known |
| Scene hash across fresh JVMs (gate 2) | Same for the battle, the duel and the sweep, and matches the committed values | Known |
| Pixel hash across fresh JVMs (gate 3) | Same for those three, on llvmpipe. Reported, not held to a value | Known for software GL here |
| `action_frame` on the Archer's arrows, on the duel | 8 of 8, each against a shooter on the arrow's own side ([`alignment.txt`](../renders/w22-first-slice/alignment.txt)). `make_artifacts.py` now exits with an error otherwise: moving side 1's frames in a copy of the scenes gave 5 of 8 and that error. Not measured for other rows | Known against the sim |
| Side 1's view of the battle | Runs and passes gate 1. One frame inspected: half a turn, art upright, colours follow the view | Known for that frame |
| crforge's replay viewer in a window, about 45 s | Plugin found, no failure and no fallback logged. **Pixels not captured** | Known for the log |
| Peak memory of any one process | Bake 755 MB; sweep 1.01 GB; sheet 1.25 GB | Known |

Not run: a GPU driver, any speed but 1x in a window, step back, restart.

## What the broadening taught

**Art needs far less than W-15 feared, for the roster (Known).** W-15 counted masks in 194 files and scaling grids on 1,377 clips across all `.sc`. No clip the roster reaches holds either, or a blend value of 12 or 64. Nested clips and colour transforms are what it does need: 2,425 baked clips hold a child.

**The client's nested clip model can't be replayed from ticks, and a closed form looks right (Believed).** A child on the list for a whole clip runs with it, and any other starts when it joins. So an attack's muzzle flash starts with its frame and a fire on a held idle pose keeps moving. A child as long as an attack or a deploy, and on for all of it, shows that clip's frame, which those clips schedule to the battle's clocks: `Recruit`'s arms land with its hit. It is a tracked approximation, not the client's rule.

**Directions are not always 9 (Known).** 148 rows have 9, 5 have 18, 2 have 5, 1 has 2 and 4 have 1. W-05's rule is written for any N, but only 9 was read.

**Evolution rows write overrides as operators (Known).** An inherited row can set a column to a pair such as `["=", 40]`, resolved against its base's value. Read as plain numbers they looked absent: `Skeleton_EV1` drew 2.5 times too large and `Mortar_EV1`'s attack lost its 4700 ms clock. The bake now resolves them as crforge's table build does, and refuses a numeric column it cannot read. Only those two rows changed.

**The columns are not the whole story (Believed).** `BlueShieldExportName` and `BlueTopExportName` are data-driven and now drawn. Other parts beside a body, such as `GoblinMachine`'s `rocket_` and `Ghost`'s `overlay_`, are named by no column read here. They are probably driven by action rows and animator layers, so they are tracked, not guessed at.

**A script that plays what it can afford never shows its dearest cards (Known).** The first sweep missed Golem and Three Musketeers, and one that always saves missed the cheapest. Sweep battles now take turns.

## What the API needs next

Adding to [the first slice's list](first-slice-render.md#what-the-api-needs-next). This increment did not change the fork.

| Need | Why | Today's workaround |
|---|---|---|
| Nothing more for a projectile's height: the fork exposes it (`EntityFrame.height`), and the renderer now reads it ([`projectile-pose.md`](projectile-pose.md)) | An arc rises off the ground: Fireball, Rocket, Goblin Barrel | None needed |
| The attack sequence index and period | 14 rows have a second attack clip | `attack1` always, then. The index is since exposed (`EntityFrame.attack()`), and 13 of the 14 rows now show their clip by the client's rule, 12 of them picking a second clip and the evolved Baby Dragon keeping `attack1` (the Mighty Miner is the gap; [`attack-clips.md`](attack-clips.md), `attack-sequences`, #105) |
| Effect moments: death, hit, projectile | Effects can't be fired without them (W-16 G2, W-05 G6) | Not played |
| A character's height in a jump | `JUMPING` shows no rise | None |
| A running speed value, or a charge flag | W-05 selects `charge1` by speed | Told since fork PR #14 (`EntityFrame.chargeProgress`): a `MOVING` unit at 10000 or more shows `charge1` ([`state-clips.md`](state-clips.md), "The charge") |

## Limits

- **Art is generated, not committed.** About 700 MB, baked at build time, as the brief asked while git-lfs is unconfirmed. `git-lfs` is on this machine; whether LFS objects survive the gate's push is still untested.
- **Committed images show game art,** in this private repo, as before. They are about 5 MB, plus 450 KB of traces.
- **The sweep paints one tick in 8.** A draw failure on another tick would be missed, though every tick's scene is made and hashed.
- **The sheet's poses are made up,** not from a battle. It shows that the art draws, not that a battle reaches it.
- **Rows named by a walk can run high,** as W-11 notes. A row baked here may be one no battle shows: `GhostOverlay` and `Princess_EV1_DeathFreeze_Damage` were not reached.
- **W-05's and W-15's `libg` reads are from an older build.** Everything resting on them inherits that.
