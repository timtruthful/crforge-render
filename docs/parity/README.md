# Parity and known gaps

The living list of what the renderer shows against what the real game shows: one entry per subject. A gap that is known and listed here is acceptable; one that is silently approximated is not (`vision.md`, principle 4).

**Parity is not met.** Nothing has been compared with the real game. By area:

- **2D.** The 2D roster draws real art from the battle's ticks. Per form and row: [`roster-2d.md`](roster-2d.md).

- **3D.** Some of the 24 forms that need 3D draw in 3D with a stand-in shading, and the others are stand-ins or bake with no trace playing them: which, form by form, in `3d-forms` and `3d-remaining` ([below](#the-3d-actors)).

- **Effects.** Effects, including buffs', play by rules read on an older client ([`effects.md`](effects.md)).

- **Sound.** Real samples play on the tick clock for the moments established, and none is matched against the game ([`audio.md`](audio.md)).

- **HUD.** The HUD is drawn with the gaps listed below.

## States

| State | Meaning |
|---|---|
| `matched` | Agrees with its stated reference. The entry names that reference |
| `tracked-gap` | Known, documented, not yet matched |
| `approximated` | A deliberate stand-in for the real behaviour, in the right place on screen |
| `placeholder` | A visible stand-in that does not try to look like the game |
| `unknown` | Open. Must become one of the others before parity can be called met |

No entry can be `matched` against the real client yet: no real-client recording exists (W-07 and W-08 are parked). So `matched` below always means "matches the simulation" or "matches the asset file", never "matches the game on screen".

## Issues

This list is the record of every gap. A GitHub issue is filed only for a gap we mean to pick next, so most rows have none, and a small gap can wait here until the important issues are done ([`../map.md`](../map.md), "How work is tracked").

An issue for a fidelity gap, one where the renderer looks or sounds unlike the game, carries the `gaps` label and a line in its body naming the rows it addresses:

```
Parity: `king-attack`
```

Each of those rows names the issue (`#53`) in its text. Bugs, and product or engineering issues (packaging, platform, tooling, the validation flow), carry labels and a milestone but no row. `tools/status/status.py` checks the link both ways for every open `gaps` issue, and counts the rows below by state.

## Format

Each row is an entry: a heading naming its subject, then its state and each of its columns as a paragraph of its own, a blank line between each:

```
#### `king-attack`

**State:** approximated

**What is matched:** ...

**What is not, and what is missing:** ...

**Provenance:** `king-clip-controller`
```

Git merges two changes cleanly only when an unchanged line lies between them, so this layout lets two pull requests in flight together change neighbouring entries, or different paragraphs of one entry, without a conflict ([`../validation.md`](../validation.md), "Shared result files, and pull requests in flight together"). A long paragraph that lists many things, such as `3d-forms`, takes one paragraph a sentence. A new entry goes beside the entry it is most like, not at the end of its section by habit, where two new entries would meet. `tools/status/status.py` reads an entry from its heading to the next heading (a `| Subject | State |` table is still read too).

## Entries

Game version for all entries: data 17.456.261206, client 17.456.261206 (moved from data 16.635.3: [`../findings/version-move-17456.md`](../findings/version-move-17456.md), and what moved, row by row: [`../versions/16.635.3-to-17.456.261206.md`](../versions/16.635.3-to-17.456.261206.md)). A rule read from `libg` is still client 16.402.20's, approximated for client 17.456 (`move-client-code`). The gate set and what it leaves unproven: [`gates.md`](gates.md). Provenance ids are in:

- [`../provenance/w22-first-slice.md`](../provenance/w22-first-slice.md) (`w22-`)

- [`../provenance/w22-roster.md`](../provenance/w22-roster.md) (`roster-`)

- [`../provenance/projectile-pose.md`](../provenance/projectile-pose.md) (`projectile-`)

- [`../provenance/hud.md`](../provenance/hud.md) (`hud-`)

- [`../provenance/character-shadow.md`](../provenance/character-shadow.md) (`shadow-`)

- [`../provenance/hiding-buildings.md`](../provenance/hiding-buildings.md) (`hiding-`)

- [`../provenance/w22-arena-towers.md`](../provenance/w22-arena-towers.md) (arena and tower ids)

- [`../provenance/w20-gates.md`](../provenance/w20-gates.md) (`w20-`)

- [`../provenance/3d-first-actor.md`](../provenance/3d-first-actor.md) (`actor3d-`)

### The roster's units

Each applies to every row unless it says otherwise. The Archer's 8-of-8 alignment below is the one timing measured against the sim on a named trace.

#### `roster-art`

**State:** tracked-gap

**What is matched:** Clips, frames, shapes, matrices and colours come from each row's `.sc` and atlases, unchanged. All 162 2D forms' rows are baked, and each draws its own art alone, not a stand-in ([`roster-2d.md`](roster-2d.md))

**What is not, and what is missing:** Pixel accuracy of the ASTC decode has no reference decoder. Linear filtering and straight alpha were chosen by eye; the client's were not read

**Provenance:** `roster-bake`

#### `attack-clip-phase`

**State:** approximated

**What is matched:** **Against the sim:** the clip shows `action_frame` on the tick each arrow appears, against a shooter on the arrow's own side, on the committed duel ([`alignment.txt`](../renders/w22-first-slice/alignment.txt)). Rule from W-05. A clip with no `action_frame` uses `action_frame1`

**What is not, and what is missing:** Measured on the Archer only. The rule was read on a 16.402.20 `libg`. The timer behind it is the battle's, told (`attack-timer`); the 8 of 8 were measured when it was still derived, on fresh attacks where the two agree. Under a speed buff the timer steps more than 50 ms a tick, so the hit's tick can show a frame just past `action_frame` (the Archer's 15 at a 960 ms timer); how the client spaces frames then is not read. **The schedule needs a label past frame 0.** Every `attack1` clip of `ElectroSpirit`, `HealSpirit`, `IceSpirits`, `IceSpirits_EV1` and `MightyMiner` (58 clips) has its `action_frame` on frame 0, and `SkeletonBalloon` and `SkeletonBalloon_EV1` have neither label. These loop at the clip's own rate from the start of the state, not scheduled to `HitSpeed`

**Provenance:** `w22-attack-clip`

#### `attack-timer`

**State:** matched

**What is matched:** **Against the sim:** the attack timer and hit speed are the frame's own (`EntityFrame.attack()`, fork `02f70e6e`), unchanged, so a retarget that keeps or rebases the battle's timer and a buff that changes its step are followed as the battle's hits are. The 2D and tower troop clips, a 3D attack, the wind-up and its sound, and an inferno beam's stage all read it

**What is not, and what is missing:** Held by the fork's `TickFramesTest` (equal to the core's every tick of its example replay) and the plugin's and audio's unit tests through a retarget and a speed buff; not re-measured on the committed traces here (staging). A frame built without attack timing (tests, `RosterSheet`) still derives it from when `ATTACKING` began. The load and start-delay timers are told but drive nothing: the start delay already holds the timer at 0. The sequence index is told, and drives the 3D actors' attack sequences and the 2D rows' attack clips on this timer (`attack-sequences`)

**Provenance:** `w22-attack-timer`, `w22-attack-clip`

#### `attack-sequences`

**State:** approximated

**What is matched:** **Rule from client 16.402.20 code ([findings](../findings/attack-clips.md)).** An attack shows `attack1`, or, for a row with two or more of `attack1` to `attack3`: with `AttackStateCount` 2 or more, its clips in turn, each from `AttackFinishTime` past a hit (`GoblinBrawler`, `GoblinCage_EV1_GoblinBrawler`, `GoblinMachine`). With an attack sequence of two or more steps, the step held, slot 5 + its entry, taking the battle's step (`EntityFrame.attack()`) once that step's clip starts its wind-up (`Archer_EV1`, `Berserker`, `MegaKnight_EV1`, `Monk`, `Musketeer_EV1`, the three `ThreeMusketeer_Rework_Character`s). With `ResetHitTimerWhenNoTarget`, the step is also taken once the held clip plays out (`LittlePrince`). The held step is let go outside an attack. The order is the client loader's, which `Monk` (no mode named: `StaticLoop`) and the variable-damage rows (`Hittime`) show. `BabyDragon_EV1` shows `attack1`: no path of the update reaches slot 6 for its one-step row, and nothing it runs starts a forced animation (slots 24 to 28); its `attack2` is not shown by this client (a later one may)

**What is not, and what is missing:** **Not drawn:** `MightyMiner` shows `attack1`: its attack clips mark `action_frame` on frame 0 and its first step has a `VisualHitSpeed`, so the client's pick mostly comes from an out-of-bounds read, of the allocator's bytes before the order's heap array, which code cannot establish; past a first cycle a flag of its clip's slot entry, not read, may let the battle's step take. While no step is held the battle's step is drawn, where the client reads outside the step list (the rest frame, 0, shows in a first cycle). The frame rules of a mode other than `None` without a `VisualHitSpeed` (no wrap per cycle) and of `DisableAttackAnimationFrameMatching` are read but not drawn; only the `Monk` among drawn rows takes one, believed to differ at most on the tick its follow-through ends. **A first-step `VisualHitSpeed` is drawn** for both Inferno Dragons (#172, `attack-clips-009`): the period is it (1200, not `HitSpeed` 400), the base row's clip runs linearly over it with no wind-up, the evolved one's (named in code) on the schedule without the wrap past its first cycle, its wind-up in that cycle only; `AttackStartEffect` and its sound follow the wind-up. The period is read at an out-of-bounds index, taken as 1200 (**Believed**, every step has it); the evolved clip past its last frame is held (**Believed**). The Mighty Miner's period comes from the same out-of-bounds read with steps 450, 300, 220, so it stays on `attack1`'s clock. `TryToFinishAttackAnimationBeforeNextAttack` (`MegaKnight_EV1`) keeps the client's attack showing after the battle leaves it; the renderer does not. The timer is the battle's, told (`attack-timer`); the client interpolates between ticks and keeps each slot's last frame. Slot 9 is not decoded. `attacking1` is not selected. A 3D step whose clip has no release marker at all is never taken (the hero Electro Wizard's ability attacks; `3d-state`, #168): drawn by 16.402.20's rule, which the 16.635 data, with a clip authored for those steps, may not follow. No staged trace shows the 2D rows attacking yet; the 3D forms' are `traces/3d-sequences.json` and `traces/3d-heroes.json`, and the evolved Giant is in none, as crforge refused its row until the fork's upstream merge (it plays it on data 17.456.261206; #104, #114). What is left is not establishable from code (the out-of-bounds reads); #105 is closed with it recorded here

**Provenance:** `attack-clips-001` to `attack-clips-009`, `roster-clips`

#### `run-clip-phase`

**State:** approximated

**What is matched:** The clip's own rate on the tick clock, rounded down, from a per-entity phase

**What is not, and what is missing:** W-05 left the client's counter and duration open, and its phase comes from a logic id, not a stream. `action_frame1` and `action_frame2` drive footsteps (`footsteps` in [`effects.md`](effects.md))

**Provenance:** `w22-run-clip`, `roster-random`

#### `idle-clip`

**State:** tracked-gap

**What is matched:** The idle clip per direction, looping

**What is not, and what is missing:** No roster row's baked set holds `idlebreak1`, and the client's random 6 to 12 s break is not played

**Provenance:** `w22-clip-selection`

#### `state-clips`

**State:** approximated

**What is matched:** **Rule from client 16.402.20 code ([findings](../findings/state-clips.md)).** Each battle state takes the clip slot the character graphics update takes for its logic state (crforge's state less one): `MOVING` the run; `INGAME_PATHFIND` the run for a row with `IngamePathfindVisible` (`ChampionGuard`), else idle; `SPAWN_PATHFIND`, `CLONE_SETUP`, `ROUTE_FOLLOWING_ALTERNATE` and `STANDING` idle; `ATTACKING` the attack (`attack-sequences`); `MORPHING` and deploying `deploy1`; `CASTING` `ability1`; `ABILITY_FOLLOW_UP` `idle_ability1`. Deploy, morph and the ability clips fall back to idle as the client's deploy does

**What is not, and what is missing:** That crforge's numbers are the client's is Believed (the fork's claim; every branch read fits). **Dash and jump:** the client draws one of its run variants (slots 4, 13 to 15) at random, else idle for a dash and the run for a jump; in `MOVING` while a dash wind-up runs it takes slot 4 for a row with `JumpHeight`, else idle ([`dash-leap.md`](../findings/dash-leap.md)). On 16.635 the Mega Knight's and its evolution's variant is `jump1`, **Believed** from its labels, the only clip with the `charge_*`, `jump_*` and `recover_*` labels the variant's frame rule reads: it shows through the told wind-up, the flight and the landing hold, framed by that rule on the three dash timers the battle tells (fork PR #23). Other rows take `dash1` by name, else `jump1`, falling back to `run1` then `idle1`; `dash2` to `dash4` are never drawn (which 16.635 suffix is each slot is not read; 16.402.20 names them `_run%d_`). A row without `JumpHeight` (Assassin, Boss Bandit) shows idle while its told wind-up timer runs; the timer the dash's start reloads shows its charge frames on that tick, as crforge clears it on the next. `WAITING_TO_DEPLOY` shows `deploy1` where the client's state 11 takes idle (the API tells it deploying; whether the client draws a waiting body was not read). The client's attack in any state while its targeting scan holds is not followed (the scan's test not read). `charge1` shows for a `MOVING` unit whose told charge progress is 10000 or more, idle where the row lacks it (slot 3; `_charge1_` Believed; on the run's clock), since fork PR #14. `bersek1` and `run2` are baked and never selected: their slots need status bits not identified (#134). A slot with no clip is an error in the client; what it shows was not read

**Provenance:** `state-table-001` to `state-table-004`, `dash-leap-003`, `roster-clips`, `actor3d-130`, `actor3d-137`

#### `deploy`

**State:** approximated

**What is matched:** `deploy1` runs over `DeployTime` on 11 rows; others idle. **The drop:** on the tick a unit is first told deploying, its row's `DeployBaseAnimExportName` clip (`filter_deploy_unit_default` and its kin, `sc/effects.sc`) plays from its first frame in the hit's slot, its matrix alone, so the body falls in and squashes and the clip's alpha and white add are not shown, as 16.402.20 plays it: for a row without directional clips, or with them and `UseAnimator`. A card play's units drop in order: a unit made deploying at once holds its drop and `SpawnEffect` (picture and sound) until its deploy time run reaches the mark 16.402.20's card play construction hands it, `(DeployDelay × k / n) mod DeployTime`, or for a card with a second character `D × θ′ / 360` by its offset's angle, and shows at `SPELL_DRAG_OBJECT_ALPHA` × 0.01 until then. A unit made waiting (a card with a `SummonDeployDelay`: Archers' second) drops as it begins deploying. The row is the one the play put down: its evolved or hero row, or a Mirror's repeated card. **A made unit drops with the clip its maker names** (fork API 1.6, `EntityFrame.maker`; `deploy-spawn-clip`): a death spawn's unit with its own row's `SpawnDeployBaseAnim`, else the dying row's `DeathSpawnDeployBaseAnim`, else the dying row's own drop clip (Lava pups with the Lava Hound's `_legendary`, a Goblin Drill's or Goblin Cage's goblins with `_miner`, a Balloon's bomb with the Balloon's); a spawner's, a buff's death spawn's or spawner's, a rider's (the Ram Rider's, the Goblin Giant's spear goblins) or an `ActionSpawn` row's unit (by the row fork API 1.8 tells) with its own row's `SpawnDeployBaseAnim`, as only the death spawn passes 16.402.20's batch maker a clip; an area's spawner's unit with the area's (`SkeletonKingGraveyard`'s `_skeleton`), as 16.402.20's makers name it. A `UseAnimator` row with directional clips holds its `SpawnEffect` and alpha to its mark with or without a drop clip ([findings](../findings/deploy.md))

**What is not, and what is missing:** Believed: that the angle mark's team index 0 is crforge's side 0; the angle is taken from the unit's place on the play's tick, not its unclamped offset, which the API does not tell. The index mark's `n` is the API's unit count, where the client's is the row's `SummonNumber`. The picture reads directional clips by the view's side and the sound by the listener's. A card that summons from its `SummonCharactersList` alone (`IceWizard`, `ElectroWizard`, `ThreeMusketeers`, `Giant_EV1`) drops its units at once: whether the construction's mark reads the list's first row was not read. **Other makers' marks** (`deploy-maker-mark`, #205): 16.402.20's batch maker hands `(a × k / c) mod a` behind a flag its caller sets from `SpawnCharacterWithDeploy`, an `ActionSpawn` row's `UseDeploy` or a buff's `DeathSpawnDeployDelay`, followed by the row the API tells; `c` is the API's batch count (Believed the client's). In the package's action tables no reached row hands one above 0; the event modes' rows that would are not in them, and are not baked. `ActionSpawnToLocation` rows are not followed (their run not read). Whether a unit the batch maker makes without its flag drops at all rests on the Believed alpha guard (`deploy-clip-start`). The makers whose routine was not read (an ability's unit, a projectile's impact spawn, a clone, a surfacing unit, `ActionSpawnToLocation` and a guard's spawn) keep their own row's clip: the Barbarian Barrel's barbarian is not given its log's `_miner` ([#219](https://github.com/timtruthful/crforge-render/issues/219)). A made unit's deploy timer is `deploy-timer`. The 3D forms take no drop, though the client hands them the slot's matrix (#219). None on a battle's first tick told. `SpawnEffect` is `spawn-effect` in [`effects.md`](effects.md). A timeline's `deploy_start` and `deploy_end` are not used (`timeline-loop`). A Tesla deploying shows `hide_start`, as the client's does without them (`hiding`). The timer is `deploy-timer`. Follow-up: [#219](https://github.com/timtruthful/crforge-render/issues/219) (the other makers' routines, the event rows' source and the 3D forms)

**Provenance:** `roster-clips`, `deploy-clip-column`, `deploy-clip-slot`, `deploy-clip-start`, `deploy-clip-mark`, `deploy-clip-angle`, `deploy-spawn-clip`, `deploy-maker-mark`

#### `deploy-timer`

**State:** approximated

**What is matched:** Each card play the API tells shows `troopDeployTimer_player` (the side at the bottom) or `troopDeployTimer_enemy` at its placed point, for a card of any number of units: its frames to `end` over the summoned row's `DeployTime`, then the rest at the clip's rate (0.8 s), as 16.402.20's play handlers make it; none for a card whose row tunnels in (`SpawnPathfindSpeed`). A card's row is its CSV row with its TOML override over it, and a play reads the row it put down, as the client's handler takes the play through its resolver: its evolved card, the first of its `EvolvedSpells` not of the hero form (#146: `Knight_EV1`, `Giant_EV1`, `Mirror_EV1`), its hero card, the first naming `CardForm = HeroForm`, or a Mirror's repeated card, its side's last play told that was not a Mirror's, in the form told. Drawn after the HUD's panels, as the client adds it after them ([findings](../findings/deploy.md#the-deploy-timer))

**What is not, and what is missing:** A Mirror's card is Believed to hold the repeated card in the form played (its writer was not read); one with no card of its side told before it, as after a step back, shows none. That the client merges the TOML overrides over the CSV rows as crforge's decoded tables do is Believed: its TOML loader was not read. That the client's handler takes the battle's placed point is Believed. The client's container is the battle HUD, with no scale of its own, so drawing it at the HUD's scale after the whole scene follows it. Its size against a unit is the client's (#123): the stage's size is read (`hud-031`), so at 9:16 a timer's unit is 1.167 of the battle layer's art units, and its finish pop 10.6 percent larger than the chosen stage drew it. That the layer holding the HUD is at the stage's scale is Believed, and the client's screen insets are not taken. That a later child of the HUD draws over earlier ones is Believed (the draw traversal was not read). The other side's handler reads `SummonCharacter` alone (`FUN_00ce6008`), and the loader fills it from that column only, so a card that names its unit only in `SummonCharactersList` (`ElectroWizard`, `IceWizard`, `ThreeMusketeers` and their hero rows in 16.635.3) shows no timer on the other side, as reproduced for issue #171 ([findings](../findings/deploy.md#reported-no-timer-for-an-electro-wizard-on-the-other-side-issue-171)). Whether 16.635's code reads the list there is not established. Its sounds are `audio-deploy-timer`. None for a play on a battle's first tick told. **A made unit's timer** (#207, `deploy-made-timer`): 16.402.20's batch maker makes the same timer at a unit it makes of a row with no hit points at level 0, a deploy time of 1 to 9999 ms, no tunnelling and no `BoostItems` (the bombs and bottles: the Balloon's, Giant Skeleton's and Bomb Tower's bombs, the Skeleton Barrel's container, the Rage Barbarian's bottles), over the deploy time its maker hands (the dying row's `DeathSpawnDeployTime`, an `ActionSpawn`'s or a rider's carrier's `DeployTime`, else the bomb's own); drawn at the unit's place on the tick it is first told and sounded as a play's. Its clip by the unit's side against the view's bottom: the client's side flag compares the unit's team with the local player's, Believed to be crforge's side; its replay and no-local-player branches are not followed. That the level scaler keeps 0 hit points at 0 is Believed. A `DeployTimerDelay` (none in 16.635.3) is not drawn: the bake counts such a row as not drawn. Units made by a routine not read (#219) show none

**Provenance:** `deploy-timer-clip`, `deploy-timer-row`, `deploy-timer-play`, `deploy-timer-container`, `deploy-made-timer`, `hud-031`

#### `nested-clip-phase`

**State:** approximated

**What is matched:** Each child's frame is a pure function of the tick clock

**What is not, and what is missing:** The client gives every child its own clock, with a history of delta times and two step modes (W-15). So a nested effect's phase can differ from the client's. A child of another length under an attack or a deploy keeps time from the start of the state, not with the root's scheduled frame. 2,425 baked clips hold a child

**Provenance:** `roster-nested`

#### `blend-modes`

**State:** approximated

**What is matched:** **Rule from client 16.402.20 and the package's stage shaders (#179).** 2D colour is premultiplied by alpha, as the client's atlases and its `builtin_stage` shader take it: `texel × (mul.rgb × mul.a, mul.a) + (add.rgb × mul.a × texel.a, 0)`. A `.sc` blend value's low six bits pick the stage mode by the client's table, each laid by the stage's factors: 3 multiply (`DST_COLOR, ONE_MINUS_SRC_ALPHA`), 4 screen (`ONE, ONE_MINUS_SRC_COLOR`), 8 additive (`ONE, ONE`, alpha kept), 12 and 15 opaque (blending off), the rest normal (`ONE, ONE_MINUS_SRC_ALPHA`). **Since #190:** a child is drawn in its own mode ORed with its parents', as the sprite's render ORs the flags it hands each child (`FUN_01352f60`): an additive child of a screen clip draws screen (the Wizard's `wizard1_attack1_5`, the Goblin Curse's `goblin_curse_ground`), and the OR's mode 5 lays `SRC_ALPHA, ONE_MINUS_SRC_ALPHA`, its modes 6 and 7 normal. Bit `0x40` hides the child (the child setup clears its visible byte, which the sprite's render skips on), and bit `0x80` is not read. **Known (code)** since #190: the GL pipeline copies the builder's descriptor whole (`FUN_01586240`), so the GL layer takes its pairs as colour then alpha, as drawn; each vertex writer read packs a clip's add with 0 alpha (`FUN_01350ee4`, `FUN_01351c48`, `FUN_0135caec`). The bakes keep any value whose low six bits are in the table. Held by `ArtBatchTest`, `test_bake_roster`; `renderSlice`'s stills looked at for #179 ([findings](../findings/effects-colour.md#how-the-client-blends-2d-art-issue-179))

**What is not, and what is missing:** **Believed**: that the atlases are stored premultiplied rather than premultiplied as they load. The `.sctx` loader's readers of the header's flags (field 6) test bit 1 (stream and upload in parts) and bit 8 (align the payload), none bit 4, and none converts colour; what bit 4 means, and a reader outside `0x01440000` to `0x01490000`, were not read. A value whose low six bits are past the 16-entry table is still refused, as the client reads past it. Values 12 and 64, and the OR's modes 5 and 6, are in no clip the bakes reach. **Believed:** that an export's tree starts from no mode (the layer, sub-layers and part nodes above it set none; only the child setup was seen setting mode bits). The HUD bake's own glyph atlases are straight and premultiplied by the shader; the client's text shaders are not followed (`hud`). Nothing was compared with the real game, and no still was made of the two clips the OR changes

**Provenance:** `colour-2d-blend`, `roster-blend-colour`

#### `text-fields`

**State:** tracked-gap

**What is matched:** The HUD's own text is drawn, see `hud-text`

**What is not, and what is missing:** Text children in the roster's clips are still skipped: 12,642 placements in baked frames

**Provenance:** `roster-bake`

#### `masks-grids`

**State:** matched

**What is matched:** **Against the asset files:** no baked clip holds a mask or a scaling grid, so none is needed yet

**What is not, and what is missing:** The bake lists any that appear on a version bump

**Provenance:** `roster-bake`

#### `facing`

**State:** approximated

**What is matched:** W-05's bucket and mirror rule, on the API's heading, with N the side's fullest token and a clip's digit as the direction's number

**What is not, and what is missing:** Which way the angle runs is inferred from the art facing right, on the Archer, and is assumed for all rows. Which of the client's two offsets goes with which view is inferred. W-05 read N as "normally 9", so other counts are Believed. The first mirror and the facing before a first heading are stand-ins. The 0.5 s change limit is counted in ticks. `RotateAngleSpeed` is not read. The angle is the heading's in game units, as the client's is: it takes the logic object's angle with no screen mapping (`FUN_00944f78`, [`aim-angles.md`](../findings/aim-angles.md), issue #74), so the art can face up to about 6.4 degrees off the path on screen, as the client's can. The client's timed action pose, aimed on screen and shown in clip slots 24, 26 or 28, is not drawn. Its rows are read: Ronin, the hero Giant, `ChefTowerKing` and `Hunter_EV1` (#134). A view flip turns what each unit shows half a turn, clip k to N-1-k with a chosen mirror inverted, and leaves the change limit where it was, so art and projectile angles follow at once and flipping back returns the same picture. **The package holds no clip** for `DartBarrell`'s red `idle1` past digit 9 of its 18 directions, nor `GiantBuffer`'s blue `ability1` past digit 8 of 9: a token stops at its last digit, so a red Dart Barrell shows `idle1_9` for any facing past it, on deploy among them, about a quarter turn from straight down, and snaps round as it moves. 1-digit `deploy1` and `attack1` rows, `BrokenCannon`'s `run1` and `RageBarbarian`'s 2-digit `deploy1` also stop at their last

**Provenance:** `w22-facing`, `roster-direction-counts`, `aim-angles`, `aim-pose-actions`

#### `timeline-turn`

**State:** approximated

**What is matched:** `Cannon` and `Xbow`, whose art is one clip, hold its first frame, unmirrored, and their `turret` child is posed by the client's turret rule (`Turret`), as the King's is (`turret-aim`): its frame and mirror from the heading told, in whole degrees, on its 19 frames, and pushed back on a shot by `TurretMovement / (TurretMovement × t + 1)`, 15 for `Cannon` and 10 for `Xbow`, `t` the seconds since a new projectile of the row's `Projectile` was told nearest it on its side. The silhouette's turret is posed alike. `BrokenCannon` and `Cannon_EV1` also set `HasRotationOnTimeline`, but they turn by their 18 directional clips (`facing`)

**What is not, and what is missing:** **Rule read on client 16.402.20** ([`aim-angles.md`](../findings/aim-angles.md), "`timeline-turn`'s rows", issue #118): the set-up stops a `HasRotationOnTimeline` row's clip (its virtual `+0xd0`, play state 2) where other rows look up `attack`, and keeps none of its labels; the update's branch for a unit with no set of directional clips poses the `turret` child and sets no frame of the clip. The set-up makes a set of directional clips only for a row with `UseAnimator`, which `BrokenCannon`, its variants and `Cannon_EV1` set, so they are not posed. Every frame of `Cannon`'s and `Xbow`'s body is the same, so which frame is held changes nothing drawn. Approximated: the angle is the heading told, the last one kept, where the client takes the logic object's facing angle, and its rounding is the floor, so the turret can be a frame off; who fired is inferred, as the API does not tell it, and the push runs on whole ticks. **Believed:** that a test the set-up makes before the stop (its virtual `+0x1a8` against a string set at run time, not identified) does not skip it, and that no other code plays the clip; on this art either would draw the same. Not checked on a frame here, and not compared with a real client's frame

**Provenance:** `roster-timeline-turn`, `aim-angles`, `turret-rule`, `turret-clip-hold`

#### `timeline-loop`

**State:** approximated

**What is matched:** Other rows with one timeline loop at their own rate from their first tick. A row that hides is drawn by `hiding`

**What is not, and what is missing:** Their named frame ranges do not change what shows, nor does an attack: the Elixir Collector's `pump_start` and `pump_stop` (on its `turret` child), `idle_start` and `idle_end` (W-05), the `deploy_start` and `deploy_end` of `Tombstone` and the rage bottles, which the client runs over `DeployTime` ([findings](../findings/hiding-buildings.md#the-clients-rule)), `GoblinCage`'s and `PhoenixEgg`'s ranges and the bombs' `attack_start` and `attack_end`. Follow-up

**Provenance:** `roster-clips`, `hiding-rule`

#### `hiding`

**State:** approximated

**What is matched:** **Rule from client 16.402.20; art and tables from 16.635.** A row with `HidesWhenNotAttacking`, the Tesla and its evolution, shows the frame of the battle's hide counter: `hide_start` to `hide_end` as it goes down, held at `hide_end` while hidden, `appear_start` to `appear_end` as it rises, `hide_start` while up, attacking or deploying ([findings](../findings/hiding-buildings.md)). **Against the sim:** on the committed traces the counter the plugin steps from the told states is the battle's on every tick of all 22 Teslas, so a Tesla with nothing in range goes down once and stays down

**What is not, and what is missing:** The API tells `hidden` and the state, not the counter, so the plugin steps it again (`HideHandler`'s rule) and `hidden` corrects it only once the row is fully down. A speed buff that changes the step, or a stun that stops it, is not seen. Needs the counter in the API. Not compared with the game, and 16.635.x code is unreadable

**Provenance:** `hiding-rule`, `hiding-counter`, `hiding-bake`, `hiding-repro`

#### `team-art`

**State:** approximated

**What is matched:** Blue art for the side at the bottom of the view, enemy art for the other

**What is not, and what is missing:** **Believed.** Which player a replay's view takes as "blue" was not read. Prestige skins are not baked

**Provenance:** `w22-facing`

#### `placement-scale`

**State:** approximated

**What is matched:** Row `Scale` is applied, on one art unit a clip unit (see `camera`), times `Scale` / 100 of each buff told on a troop, building or tower whose row scales the body, and on each carrier up its chain for an attached character

**What is not, and what is missing:** **Rule from client 16.402.20; art and tables from 16.635** ([`unit-art-scale.md`](../findings/unit-art-scale.md), issues #43, #75 and #152). **Known (code):** the client adds the ground's export to its battle layer at scale 1 and sets a character's body node to its row's `Scale` × 0.01 in the same layer, on creation and each update, so a clip unit is an art unit times `Scale`. It replaced the first slice's 40 game units a clip unit, chosen by eye. The body also takes the character's buff list (the gfx's `+0x5e0`): the product of `Scale` / 100 over its buffs whose row has a `Scale` and does not name both `FilterFile` and `FilterExportName`. In 16.635.3 that is `ElectroGiant_EV1_Pulse_Debuff`, at 80. **In data 17.456.261206 no buff has one:** that buff's `Scale` became `ScaleExpression` `max(70, 100 - ElectroGiant_EV1_Delevel_Counter * 10)`, which no bake evaluates, so the debuff's shrink is not drawn (`move-recheck`, [#253](https://github.com/timtruthful/crforge-render/issues/253)). The effects bake writes each buff's `Scale`, and the renderer multiplies each instance told (**Believed**: that the client's list holds one entry per stacked instance). The 14 sub-layers are added with the identity matrix; every constructor was read, including sub-layers 7 and 4. A projectile's base factor at `+0x310` is 1.0, set by its constructor and reset; #43's three named writers are another class. **Believed:** that buildings and towers take the character graphics, and so the buff factor. **A filter buff's growth is drawn (#197):** a buff that names a filter grows the unit by `s = 1 + min(v × 0.0025, 1) × (Scale − 100) / 100`, with `v` the smaller of the instance's time spent and time left, set on the gfx's registered parts each frame. **Known (code, #197):** a row with `UseAnimator` (484 of the 514 character rows, the Prince's and the evolved Barbarian's among them) carries its `Scale` × chain on its directional clip's own matrix (`FUN_0094a7f8`, through the clip wrapper's slots `0x40` and `0x48`, which #75's sweep of slot `0x30` did not look for), and the clip is a child of `GO_SPRITE`, the gfx's own node, whose scale only the filter sets; so `s` multiplies the body: the evolved Barbarian (`Barbarian_EVO_Rage`, 105) grows by 5 percent and `PrinceBuff`'s rage (110) by 10, as their columns read. #75's reading, that the body is drawn at `s` without its `Scale`, holds for a row without directional clips, whose clip sits in `BASE_SPRITE`. The effects bake writes the filter rows (`filterScales`: `PrinceRageBuff2`, `PrinceRageBuff3`, `Barbarian_EVO_Rage`) and the reached rows without `UseAnimator` (`bodyNodeRows`), and the renderer multiplies a troop's, building's or tower's body not in that list by `s`, worked out from each buff's `remainingMs` and `totalMs` and eased from the previous tick's, the last filter buff told winning; the shadow, the top and the projectile shadow are not grown, as the shadow's holder is another node. **Approximated:** that `+0x8` and `+0xc` are the time left and whole time in milliseconds, and that the eased value starts at 0, are **Believed**; a buff that never runs out gives no growth; the buffs' order is the fork's; the client eases by its frame, the renderer by the previous tick. **Not drawn:** a body-node row's body at `s` alone, and a top's or `ATTACHED_TOP`'s at `s` in place of its own scale; no 16.635.3 row that can carry a filter buff has one. No reached row names `GrowthBoost`, `PrinceBuff`'s card is `NotVisible`, and of the committed traces only the roster sweep's `sweep-03` plays the evolved Barbarians raging: its scenes, held by its file `traces/sweep.scenes/sweep-03.sha256`, grow `Barbarian_EV1`'s body, and unit tests hold the rule; no still or real client's frame compares it ([#214](https://github.com/timtruthful/crforge-render/issues/214)). **The owner chain is applied (#152):** an attached character (the logic's `+0x180`, set to the spawner when the spawner's row has `SpawnAttach`, **Believed** for the column) also takes its carrier's buff factor, so a Spear Goblin on a debuffed Goblin Giant shrinks with it. The fork tells the carrier as `EntityFrame.carrierId`, and the renderer multiplies each holder's own buff factor up it. **Believed:** that the fork's attach is the client's `+0x180` (the spawn request's flags `+0x64` and `+0x67` that also gate it were not identified). **Not compared:** the client gives a copy of a rider its original's `+0x180`, while the fork gives a clone of a carrier riders of its own. **Corrected (#75 second pass):** `FUN_00951b84` does not lift an attached object; it gives each of a carried character's parts its holder's sort key, so a rider is drawn at its carrier's place in the paint order. That is drawn since: see `z-order`. An override object (`FUN_01082908`) can replace the row's `Scale`; its three lookup paths were read, but not what they hold for a troop. A sweep of the scene code (`0x00920000` to `0x00980000`) for scale set through slots `0x30`, `0x38` and `0x40` found no other write to a body node. Code outside that range was not swept. The clip's origin is put on the entity's position with no offset. Not compared with a real client's frame

**Provenance:** `w22-placement`, `arena-camera`, `unit-art-scale`

#### `flying-lift`

**State:** approximated

**What is matched:** **Rule from client 16.402.20.** Half of `FlyingHeight` lifts art and bar up the screen, in game units, while the API's `air` says the entity flies: the client's projection, the same as a projectile's height, so a shot meets its flying target where the target is drawn ([`projectile-pose.md`](../findings/projectile-pose.md#height-on-screen-and-a-shot-at-a-flyer))

**What is not, and what is missing:** That characters take the projection's path is Believed, not traced. Unconfirmed on this build, not compared with a client. A flying row with no `FlyingHeight` sits on the ground, as do things in a jump, which the API has no height for. Without a height, a held flyer drops at once: `RoyalHog_EV1`'s landing, or a flyer `Vines` holds, goes from full lift to none in one tick

**Provenance:** `roster-flying`

#### `dash-height`

**State:** approximated

**What is matched:** **The battle's value (fork PR #23); rule from client 16.402.20 code.** A character is drawn at the height the battle tells (`EntityFrame.characterHeight`), tweened between ticks, through the projection that shows half a height, as a projectile's: the Mega Knight rises over its flight to `JumpHeight` 3000 and lands on the ground, a river jump shows its samples, a height the battle pushes (a ground-to-air take-off such as the evolved Royal Hogs', a knockback's) shows as it runs, a flyer stands at its `FlyingHeight` as before. Its art, top and health bar lift together; a 3D actor likewise ([`dash-leap.md`](../findings/dash-leap.md))

**What is not, and what is missing:** That the client's character update takes the projection's path is **Believed** (`projectile-pose.md` step 5), not traced. The shadow stays on the ground; whether the client's shadow pass draws a raised character's shadow at its height was not read. A deploy ghost, not told, stands at its row's `FlyingHeight`. Code 16.402.20 against art 16.635. Not compared with the game

**Provenance:** `dash-leap-005`, `dash-leap-003`

#### `hidden`

**State:** approximated

**What is matched:** A hidden entity draws at half alpha. A hidden Tesla also shows its timeline's `hide_end`, under the ground (`hiding`)

**What is not, and what is missing:** The client's alpha for each case (Ghost, Tesla under the ground, Miner under way) was not read. The one fade found from the hide counter is `HideBeforeFirstHit`'s, which no row sets

**Provenance:** `roster-clips`, `hiding-rule`

#### `following-removed`

**State:** approximated

**What is matched:** A unit a hook pulls (`FOLLOWING_REMOVED`), or the Fisherman its hook drags to a building (the building form), shows `idle1` at its live position and heading, with its health bar

**What is not, and what is missing:** Whether the client shows a pull another way, with its own clip or effect, was not read. Idle is this renderer's choice

**Provenance:** `roster-clips`

#### `shield-art`

**State:** approximated

**What is matched:** The shield's clips replace the body's while the API's `shield` holds, on the 7 rows with the column

**What is not, and what is missing:** Named by the column only. The moment the shield breaks and its effect are not played

**Provenance:** `roster-parts`

#### `top-parts`

**State:** approximated

**What is matched:** `BombTower` and `GoblinCage_EV1_TEMPNAME` draw their top over the body

**What is not, and what is missing:** Holds its first frame. Its layer and height were not read

**Provenance:** `roster-parts`

#### `part-exports`

**State:** tracked-gap

**What is matched:** Nothing

**What is not, and what is missing:** Exports beside a body's that no column names: `overlay`, `glow`, `glowy`, `Bag`, `rocket`, `barrel`, `hat`, `layer`, `armor`, `weapon_gem`, `tower`, `ground` and the like on a dozen or so rows, such as `GoblinMachine`'s `rocket_` and `Ghost`'s `overlay_`. W-05's action-VM rows and animator layers probably drive them (**Believed**)

**Provenance:** `roster-bake`

#### `shadow`

**State:** approximated

**What is matched:** **Rule from client 16.402.20; art and tables from 16.635.** A unit's and building's body drawn again on its frame, by the five columns, over the location's ground and under `Ground` effects, through one half-size target in one colour, so overlaps do not darken ([findings](../findings/character-shadow.md)). Silhouettes are in the scene text and its hash. Since issue #91 the pass runs after the location's ground, ruins and `Background1` to `Base` parts; before, the ground covered every silhouette

**What is not, and what is missing:** That the location's ground and a ruin lie under the shadow layers is **Believed**: their client layers were not read, and an opaque ground over them would hide every shadow. The third staging validation looked at the fix's render (#101): character shadows are drawn on the arena (`docs/renders/character-shadow/shadows.png`). Not compared with the real client on screen. The lean being the matrix's `c` is Believed, as is the composite's blend, chosen by eye. The client's other quality route, a blob, is not drawn. No shadow under towers (their art is elsewhere) or on a row's top part. Projectiles' `ShadowExportName` art is `projectile-shadow`, and the bake gives a row with such art no silhouette

**Provenance:** `shadow-columns`, `shadow-matrix`, `shadow-layer`, `shadow-composite`, `shadow-route`

#### `shadow-look`

**State:** approximated

**What is matched:** `PvP_goblin`'s `ShadowR`, `G`, `B`, `A` and offsets, and `SHADOW_BLUR_DISTANCE`

**What is not, and what is missing:** One location always: `BattleStart` names none, so another arena shows the wrong tint. `locations.csv` has 211 rows, many with other values

**Provenance:** `shadow-location`

#### `shadow-custom`

**State:** tracked-gap

**What is matched:** The rows are listed in the bake's manifest

**What is not, and what is missing:** `Bat`, `Bat_EV1` (`ShadowCustomLow`) and `Cannon_EV1` (`BlueShadowExportName`) draw **no shadow**. The first takes a clip of its own, whose place and scale were only part read. The second's consumer was not read

**Provenance:** `shadow-route`

#### `shadow-shrink`

**State:** tracked-gap

**What is matched:** Nothing

**What is not, and what is missing:** The client shrinks a shadow by `1/max(1, 1 + 0.05 x h)` when two row values are positive. Which columns those are, and what `h` is, were not read, so no row shrinks

**Provenance:** `shadow-matrix`

#### `shadow-placement`

**State:** approximated

**What is matched:** The offsets, on the entity's position with no lift, so a flyer's shadow lies on the ground under it

**What is not, and what is missing:** **Believed** from the rows' values: how the holder gets its height was not read. Offsets are in clip units at the sprites' scale, so under a location's camera they take `placement-scale`'s one art unit a clip unit

**Provenance:** `shadow-matrix`

#### `shadow-alpha`

**State:** approximated

**What is matched:** The body's alpha goes into the mask, as the client's does. The composite caps the sum of 4 samples at 1, so a hidden unit's shadow (alpha 0.5) is as dark as a visible one's inside its shape and softens only at the edge, matching the client's formula

**What is not, and what is missing:** The client's alpha is a fade squared times a value that a flag sets to 0, and which battle states set them was not tied. That the body and its shadow share one display object is **Believed** from the shared pointer

**Provenance:** `shadow-matrix`, `shadow-alpha-cap`

#### `filters-shaders`

**State:** tracked-gap

**What is matched:** Nothing more than the effects' filters ([`effects.md`](effects.md): `hit-nudge`, `dash-filter`, the buffs' and clone looks)

**What is not, and what is missing:** `CustomSpawnFilter`, `LoopingFilter`, buffs' `FilterExportName` and `ShaderFXBase` are not applied, so a hit, a freeze or an evolution's outline does not change a unit's colour (W-16 G7)

**Provenance:** `roster-bake`

#### `health-bar`

**State:** approximated

**What is matched:** **Against the sim:** the hit points and share shown are the frame's. Clips by the row's `HealthBar` from `csv_client/health_bars.csv`, and the frame by the client's rule. In data 17.456.261206 the Merge Maiden's rows name no `HealthBar` (it became `OnStartingClientActions` `['Healthbar_Medium']`), so they take `High` by their hit points, where 16.635.3 drew `Medium`; the client draws such a row's `healthbars.toml` parts, which are not drawn (#245, `move-recheck`)

**What is not, and what is missing:** A unit's height above it is still a chosen 1500 game units plus the art's lift, with `HealthBarOffsetY` added on the belief that it is in stage units, also for a row that has an offset and no `HealthBar`. A tower's bar is placed by the client's rule instead (`tower-bars-under-panels`). **Every bar is drawn at the HUD's scale;** on the client a building's bar is in the building's node, so at the battle layer's, and which node holds a unit's was not read. **Hidden and deploying units take the same bar as any other, opaque:** a hidden unit's bar stays fully visible over its half-alpha art, and a deploying unit's shows through its deploy clip. The client's rule for either was not read. A king tower takes its row's own `Summoner` clip (`hud-038`): on frame 0 while the King sleeps, then from frame 0 to its last at the clip's rate from the King's wake, as the King's controller plays it (`hud-039`), without the controller's 0.3 s delay (`king-activation`). A row naming no `HealthBar` takes the client's fallback by `MinimumHitpointValue` and its `Hitpoints`, which the HUD bake resolves (`hud-039`). **The client draws two bar descriptions, by character** (`hud-039`): the `healthbars.toml` parts for a character whose `OnStartingClientActions` add them (the heroes, the champions, several evolutions and others), `health_bars.csv`'s clips for the rest; the renderer draws the csv clips for every row ([#245](https://github.com/timtruthful/crforge-render/issues/245)). See `hud-gaps` for rows not drawn

**Provenance:** `hud-009`, `hud-011`, `hud-021`, `hud-038`, `hud-039`

#### `death`

**State:** approximated

**What is matched:** The unit is gone on the tick the sim removes it, and its `DeathEffect` plays on the death the API tells

**What is not, and what is missing:** See `death-moment` in [`effects.md`](effects.md)

**Provenance:** `effects-death`

#### `unit-effects`

**State:** approximated

**What is matched:** Moments the API can show, per column, in [`effects.md`](effects.md)

**What is not, and what is missing:** Everything listed there

**Provenance:** `effects-hook`

#### `visual-random`

**State:** tracked-gap

**What is matched:** A trace-seeded stream, apart from the battle's. The same trace shows the same variety. A 3D ASM `Random` state draws from it too, with the client's odds (`3d-state`)

**What is not, and what is missing:** It does not reproduce the client's choices: W-13's ruling makes this permanent

**Provenance:** `roster-random`, `actor3d-113`

#### `projectile-pose`

**State:** approximated

**What is matched:** **Rule from client 16.402.20; art and tables from 16.635.** **Against the rule read, not against this client:** heading from aim minus position and held when still, frame by slope, or by pitch on `use360Frames` rows with the 90 or 270 degree turn, height from the API at half on screen, size growing with height. Flying bodies keep their clip. See [`projectile-pose.md`](../findings/projectile-pose.md)

**What is not, and what is missing:** 16.635.x code is unreadable, so the rule is unconfirmed on this build. Not compared with any client. The heading is in game units, as the client's `atan2f` of logic positions is (`FUN_009545e0`, [`aim-angles.md`](../findings/aim-angles.md)), so art can turn up to about 6.4 degrees off its path on screen, as the client's can. The other side's view takes its heading from the vector, and the -1 degree start is shown as it is. `MinimumLengthForVisualAngleCalculation` (3 hero rows) and a launch's speed override are not used. `AlwaysResetAnimation` is not applied. `BowlerProjectile`'s bounce measures from the first position told, as the API has no start

**Provenance:** `projectile-rule`, `aim-angles`

#### `projectile-shadow`

**State:** approximated

**What is matched:** **Rule from client 16.402.20; art and tables from 16.635.** The row's shadow export for each side, on the ground under the art, at scale 1, turned with it unless `ShadowDisableRotate`

**What is not, and what is missing:** Unconfirmed on this build. Painted with ground art: the client's container was found, and which layer it is was not read. Four rows name their own art as their shadow, and it is drawn as they say

**Provenance:** `projectile-rule`

#### `projectile-360-frames`

**State:** approximated

**What is matched:** **Rule from client 16.402.20; art and tables from 16.635.** `use360Frames` art turns in the plane by 90 or 270 degrees past the heading and takes its frame from pitch, no longer drawing upright. The four rows the roster review named point along their flight on both sides

**What is not, and what is missing:** **Not closed against the game.** The rule is unconfirmed on this build. The check is that this build's art behaves as the older rule says, which is consistent, not proof

**Provenance:** `projectile-rule`

#### `projectile-export-orientation`

**State:** approximated

**What is matched:** **Rule from client 16.402.20; art and tables from 16.635.** No per-export orientation exists in the rule. `Cannon_EV1_barrage_projectile` is along `y`, and the sim drops it straight down, so it keeps the rule's -1 degree start and stands upright

**What is not, and what is missing:** **Not closed against the game.** That the art is along `y` because of the drop is Believed. The -1 degree start is one value in the old read, and the client's other-side view adds 180 to it, which the renderer does not. Other rows' orientation was only looked at in part

**Provenance:** `projectile-rule`, `projectile-table-census`

#### `projectile-trail`

**State:** approximated

**What is matched:** `TrailEffect` runs from a projectile's first tick until it leaves, attached, particle emitters included

**What is not, and what is missing:** See `projectile-trail` in [`effects.md`](effects.md)

**Provenance:** `effects-trail`

#### `projectile-delay`

**State:** tracked-gap

**What is matched:** A projectile shows from the first tick the API tells it

**What is not, and what is missing:** `HideWhenDelayed` (2 rows) hides one during its launch delay. The API has no delay

**Provenance:** `projectile-rule`

#### `area-effects`

**State:** approximated

**What is matched:** `SWF` parts of 18 rows, by side, from each part's `Time`. Every part, a `ScaledEffect`'s too, is drawn at the art's scale times its own `RenderableScale`, as 16.402.20's area graphics give the run no radius and the data authors each card's art at its radius (issue #173: the Graveyard had been drawn at 59% and 83.5% of its size, its skeletons landing beyond its ring across the arena; [findings](../findings/area-scale.md)). The other 3 rows, `Cannon_EV1_barrage_visualizer_*`, draw an own export

**What is not, and what is missing:** The moment each column fires is read from its name (W-16 G2). That nothing scales the run by its owner's radius later is Believed (the run's update was not read): rows that reuse a card's art at another radius (`Tornado_crazy2`, `SuperFreezeIceGolemite`, `Cannon_crazy_2_fiery_aeo`) draw the art's size. The `ScaledEffect` run's `+0x98` (a duration less 200, Believed the area's life) and `+0x9c` (200), Believed a fade over the area's last 200 ms, are not applied: parts stop as the area leaves. Under `camera` a ring reaches its radius across (Graveyard 3987 for 4000) and 1.25 times as far along; `Rage`'s and `Clone`'s rings reach 3314 and 3459 across for 3000, not compared with the game. `Earthquake`'s only drawn part is a `LoopingEffect`: its `spell_poison_radius_blue` draws about 3510 game units out across and 4380 along, against the sim's radius of 3500. Emitters are the effects' (`area-particles` in [`effects.md`](effects.md)): a row drawn only by particles, such as `Zap`, has no stand-in. `Mirror` shows nothing of its own

**Provenance:** `roster-area-effects`, `area-scaled-effect`

#### `3d-forms`

**State:** placeholder

**What is matched:** `MinionGiant`, `ElectroGiant_EV1`, `IceWizardHero` with `IceWizardHeroFloatingCube`, `ValkyrieHero`, `TombstoneHeroSkeleton`, `Ronin`, `GoblinHero` (with `GoblinHero_Base` and `Goblin_dummy`), `Giant_EV1`, `BerserkerHero` (with `BerserkerHero_BearForm`), `BowlerHero`, `KnightHero`, `AngryBarbarian_EV1` with `AngryBarbarian_EV1_2`, `BarbLogBarbarianHero` with `BarbLogBarbarianHeroNaked`, and `ElectroWizardHero` draw in 3D (see [The 3D actors](#the-3d-actors)); `traces/3d-props.json` plays the Angry Barbarians and the Barbarian Barrel, for the `renderProps3d` gate, without the Barbarian Barrel's ability (#167).

`WizardHero`, the hero Wizard on the ground, bakes too, its wings drawn as effect materials (`3d-effect-materials`); `traces/3d-wings.json` plays it on the ground, for the `renderWings3d` gate.

`MegaMinionHero`, the hero Mega Minion, bakes too, drawn lifted to its `FlyingHeight` and timed by its `action_frame1` (#66).

`EliteArcherHero`, the hero Elite Archer, bakes too, its attacks hiding the arrow until it shows another state (#65, `3d-asm-events`); its decoy `EliteArcherHero_Dummy` stays a stand-in.

`traces/3d-heroes.json` plays both, with the hero Electro Wizard through its ability, for the new `renderHeroes3d` gate (#168).

The hero Dark Prince on foot (`DarkPrinceHero_Walking`) and its rhino (`DarkPrinceHero_Mount`) bake and draw since #65, the prince's `_NoShield` states hiding its shield; `traces/3d-darkprince.json` plays them through its ability, for the `renderDarkPrince3d` gate.

The mounted hero (`DarkPrinceHero`) draws on its rhino since #210: its prefab hangs the rhino on a mount point, and the plugin now draws a mount point's rider at its bone, by client 16.402.20's rule (`3d-riders`); the same trace plays it.

Since #223 the hero Berserker's bear form is drawn with its bear mask, a rider whose material is an alpha-blended `uber_pbr` (`3d-riders`).

The hero Giant (`GiantHero`), Musketeer (`MusketeerHero`), Mini P.E.K.K.A (`MiniPekkaHero`) and Ice Golemite (`IceGolemiteHero`) bake too, their material overrides laid over the embedded material (#64): no trace plays them, and the Musketeer's turret stays a stand-in.

Since #232 the hero Elite Archer's decoy, the hero Ice Wizard's snowman, the hero Tombstone's tomb, the hero Goblins' totem (the last two buildings to the battle) and the hero Wizard in flight (`WizardHero_air`) bake and draw too (`3d-facing`); `traces/3d-forms.json` shows the tomb and `traces/3d-random.json` the totem.

The hero Tombstone's building and passive monster, whose prefab holds no model, draw only their bar (#234).

Every other row of the 24 forms that need 3D draws as a square or circle, by name, among them the hero Bowler's projectiles

**What is not, and what is missing:** The 24 forms that need 3D (W-11): step 6 of W-22.

**One flying form that needs 3D is still a stand-in on the ground:** the hero `Balloon` (`BalloonHero`, `FlyingHeight` 3000).

It takes no `flying-lift`, while a shot at it ends at its real flying height, so it shows half that `FlyingHeight`, 1500 game units, above the stand-in.

Drawing it in 3D, with its lift, closes this, as it now has for `MinionGiant`, the hero `MegaMinion` (`MegaMinionHero`, 1500; #66) and the hero `Wizard` in flight (`WizardHero_air`, 3500; #232).

What they need: `3d-remaining`

**Provenance:** `roster-pool`, `projectile-flyer-hit`, `actor3d-008`, `actor3d-145`, `actor3d-146`, `actor3d-150`

#### `unreached-rows`

**State:** tracked-gap

**What is matched:** They draw alone

**What is not, and what is missing:** `GhostOverlay` and `Princess_EV1_DeathFreeze_Damage` were not reached by any battle ([`roster-2d.md`](roster-2d.md))

**Provenance:** `roster-traces`

### The 3D actors

The rows baked by `tools/bake/bake_3d.py` (`:plugin:bake3d`) and drawn by `Actors3d`, `Pose3d` and `ActorPainter`, thirty-five when this list was split into items (2026-11-29):

- `MinionGiant` ([findings](../findings/3d-first-actor.md)).

- `ElectroGiant_EV1`, `IceWizardHero`, `IceWizardHeroFloatingCube`, `ValkyrieHero` and `TombstoneHeroSkeleton`.

- `Ronin`, `GoblinHero`, `GoblinHero_Base` and `Goblin_dummy`, whose attack is a `Random` state.

- `Giant_EV1`, `BerserkerHero`, `BerserkerHero_BearForm` and `BowlerHero`, whose attacks follow their attack sequence. Since #223 `BerserkerHero_BearForm` is drawn with its bear mask, a rider whose material is an alpha-blended `uber_pbr`.

- `WizardHero`, whose wings are effect materials.

- `MegaMinionHero`, timed by its `action_frame1`.

- `EliteArcherHero`, whose attacks hold a hide.

- `KnightHero`, whose states are `Selector`s on `EquipState`, entered by its shield.

- `GiantHero`, `MusketeerHero`, `MiniPekkaHero` and `IceGolemiteHero`, whose material overrides are laid over the embedded material.

- `AngryBarbarian_EV1`, `AngryBarbarian_EV1_2`, `BarbLogBarbarianHero` and `BarbLogBarbarianHeroNaked`, whose states are `Selector`s on `PropState`.

- `ElectroWizardHero`, whose ability attacks the client never switches to.

- `DarkPrinceHero_Walking` and `DarkPrinceHero_Mount`.

- `DarkPrinceHero`, the mounted prince, drawn with the rhino its prefab hangs on a mount point.

- Since #232, `EliteArcherHero_Dummy`, `IceWizardHero_IceCube`, `TombstoneHero_visual_dummy` and `GoblinHero_Flag_Building`, held unturned by their IK point, and `WizardHero_air` ([findings](../findings/3d-more-actors.md)).

Since #232 every 3D actor turns by the client's held facing angle (`3d-facing`), and since #235 every opaque part culls back faces (`3d-shading`), so every 3D gate's scene hash moved and was written again.

**The plugin's GL path has been run only by the render gates (staging's, until 2026-11-28; now a PR's touched gates and the full validation, [validation](../validation.md)):** the `renderActor` gate on `traces/minion-giant.json`, the `renderForms3d` gate on `traces/3d-forms.json`, the `renderRandom3d` gate on `traces/3d-random.json`, the `renderSequences3d` gate on `traces/3d-sequences.json`, the `renderWings3d` gate on `traces/3d-wings.json` and the `renderShield3d` gate on `traces/3d-shield.json` are its first runs. What each trace plays:

- `traces/3d-sequences.json` plays `BerserkerHero`, `BerserkerHero_BearForm` and `BowlerHero`; no trace plays `Giant_EV1`, which crforge's battle core refused until the fork's upstream merge, and plays on data 17.456.261206 ([#114](https://github.com/timtruthful/crforge-render/issues/114) adds it to a trace) (`attack-sequences`, [#104](https://github.com/timtruthful/crforge-render/issues/104)).

- `traces/3d-wings.json` plays `WizardHero` on the ground (`3d-effect-materials`).

- `traces/3d-shield.json` plays `KnightHero` without its shield, with it from its ability, and without it once broken (`3d-state`).

- `traces/3d-props.json` plays the `PropState` rows but `BarbLogBarbarianHeroNaked` (#167).

- `traces/3d-heroes.json`, for the `renderHeroes3d` gate, plays `ElectroWizardHero` through its ability, `EliteArcherHero` and `MegaMinionHero`; its scene hash is committed.

No trace plays `GiantHero`, `MusketeerHero`, `MiniPekkaHero` or `IceGolemiteHero`.

Without the 3D bake on the classpath the plugin says so once and draws the 3D forms as stand-ins.

#### `3d-actor-data`

**State:** approximated

**What is matched:** Mesh, skeleton, skin, each clip's keys and each material's diffuse texture are read from the package through the locked converter and the bake's own glTF and SCTX readers. Keys sit on the clips' frames, so none is made up. A model's several meshes share one vertex set and skin, and each is a part drawn with its own material's texture (Known from the data). A processor splat of MinionGiant's baked mesh is upright, textured and recognisable, back and face where the heading says

**What is not, and what is missing:** **The decode is not checked against a reference:** the converter is a third party's, and the ASTC decoder has none (`roster-art`). No splat was made of the later rows. Only what one prefab with one unturned model node, meshes on one skin, `AnimClip` states, `Random` states over them and `Selector`s on `EquipState` over either, `MaterialOverride`s that pass `3d-remaining`'s rule (or are `vfx_mask2` effect materials of blend mode 5 or 6, `3d-effect-materials`) and materials of `blendMode` 4 (`opaque` in client 16.402.20) needs; anything else is refused, not drawn wrongly. Of the baked rows, `WizardHero`'s, `EliteArcherHero`'s, `GiantHero`'s, `MusketeerHero`'s, `MiniPekkaHero`'s and `IceGolemiteHero`'s prefabs have `MaterialOverride`s: the Wizard's two wings' effect materials, both first rows' eyes' `uber_pbr`, and the last four's `uber_pbr` normal-map overrides, which leave each body its own diffuse. Every part is shown on every frame but those an ASM `HideMesh` event hides it on (`3d-asm-events`); `BowlerHero`'s and `EliteArcherHero`'s attacks are the only reachable states of a baked row with one

**Provenance:** `actor3d-002`, `actor3d-004`, `actor3d-005`, `actor3d-102`, `actor3d-104`, `actor3d-105`, `actor3d-122`

#### `3d-uv`

**State:** approximated

**What is matched:** Texture coordinates read as glTF's normalized int16 lie between 380 and 32,541 of 32,767, inside [0, 1], and the texture lands on the body in the splat (Believed: that this is their meaning)

**What is not, and what is missing:** The converter's own rewrite (by 8) overflows here and is not used. A model whose coordinates need it would draw wrongly; nothing refuses that yet

**Provenance:** `actor3d-004`

#### `3d-state`

**State:** approximated

**What is matched:** **Rule from client 16.402.20 (W-05's slots, and the ASM's state types) and 16.635 data (the remapping).** Battle state to 2D token to slot to ASM state; a missing state takes the default: `Walk` moving, `Attack` attacking, `Idle` standing, `Deploy` while deploying where the ASM has one (`ElectroGiant_EV1`), else `Idle`. A `Random` state shows one of its entries, by the client's odds, drawn again where the client enters it again: once a hit in an attack (`Ronin`, `GoblinHero`). A row with an `AttackSequence` shows, while attacking, the state of the step it shows: slot 5 + the sequence's entry at the battle's index (1 to 3, `Attack2` to `Attack4`), else slot 2, changing to the battle's step once that step's clip starts its wind-up (`Giant_EV1`, `BerserkerHero`, `BowlerHero`). A later step whose clip state has no release marker is never taken: the client times its clip with no label, which gives frame 0 within the cycle, so the step held goes on, and while none is held the first step is drawn in its place (`ElectroWizardHero`'s ability attacks, #168)

**What is not, and what is missing:** The slot-to-AnimState pairing is Believed. The attack sequence's switch is timed by the derived timer (`attack-timer`, #93), and the step shown is let go outside an attack, as the client does (`attack-clips-003`); while none is held the battle's step is drawn, where the client reads outside the step list (`attack-clips-004`); a row timed by `AttackStateCount` or with `ResetHitTimerWhenNoTarget` is refused. A `Random`'s draws come from the trace-seeded stream, not the client's shared generator (`visual-random`). A `Selector` on `EquipState` enters its entry for 1 while a row with `ShieldHitpoints` has the API's `shield` above 0, else its entry for 0, as the client shows a second ASM with `EquipState` 1 then (`KnightHero`; read in client 16.402.20, #62). A change of entry enters it afresh; a shield a buff gives, which the client counts, is not told (crforge reads no buff `Shield` column; only `ShieldBoost` has one). A `Selector` on `PropState` enters its entry for the value the battle set by `ActionSetAnimationModifier`, as the API tells it (`EntityFrame.animationParameters`, fork PR #17), else for the parameter's `DefaultValue` (0), which shows for a unit's first frame (`AngryBarbarian_EV1`, `_EV1_2`, `BarbLogBarbarianHero`; #86). By the `Selector`'s update read in client 16.402.20 (`actor3d-139`): a change of value carries the frame over into the new entry, and a `Selector` with `Loop` plays an entry that does not loop again as it ends; how the frame the battle gives the actor each update meets the carried frame, and a carried frame past the new clip's end, are not read. A `Selector` may be an attack sequence's step, timed by the entry it enters (the Angry Barbarians' `Attack`). Not told by the API: a value set before the plugin followed the battle, or by a modifier the battle runs only from a callback crforge does not run; the client path that sets `PropState` 1 under conditions not read is not followed. A `Selector` on `MountState` is refused. `Sequence`s are reached by no battle state. `DASHING` and `JUMPING` take the client's run variant (`Dash` to `Dash4`, one drawn on entering by the client's odds from the trace-seeded stream), else `Idle` for a dash and `Walk` for a jump (read in client 16.402.20, #66; its redraw when a value it reads at `+0x78` changes is not followed, as that value was not identified). In `MOVING` while a dash wind-up runs the client takes slot 4, or idle without `JumpHeight` (`dash-leap-003`); no baked 3D row dashes, so the actors do not apply it. The client's logic state is taken to be `EntityState` less one (Believed). Restarts on an ASM state change, chosen. Ability states by other slots, read in client 16.402.20 (#66, #134): `Custom1` to `Custom3` (24, 26, 28) show while the battle's forced animation (fork PR #14) is on, over every other state, its clip played over `PlaybackDuration` (else its own length) and ended as the clip plays through, or after `ForcedDuration` / 50 ticks, by the client's rule; a told `CustomStateNumber` 0 is taken as the loader's 1. `Charge` (3) shows for a `MOVING` unit whose told charge progress is 10000 or more, `Idle` where the ASM lacks it. Timed on whole ticks from the frame that told the run; the turn toward the instigator is not followed; a forced slot the ASM lacks shows the default state (not read). `Warp` (27) shows for a `MOVING` unit the API tells `warping` (fork API 1.7, #209), after the charge, as the client's run branch takes it for the status bit its `ActionWarp` run raises on each step (Believed to be the `WARP` tag; `actor3d-142`, `actor3d-147`); a row whose ASM lacks it (the hero Dark Prince on foot, warping back after its dismount) asks for a slot with no clip and shows its default, as for a run variant (Believed); the hero Mega Minion has it, but crforge refuses its ability in the heroes' trace, and the Dark Prince's trace tells no warp, so no trace shows one; the client's test that the unit is moving and that the slot-10 branch does not apply is not followed. `SkillLoop` (16) stays unchosen: its status bit is not identified, nor can the masks be named from the tag names' strings, which nothing in the image points to ([#66](https://github.com/timtruthful/crforge-render/issues/66)); a casting hero without `Skill` shows its default. The pathfind, route, morph and follow-up states take the client's table (`state-clips`): `SPAWN_PATHFIND`, `CLONE_SETUP`, `ROUTE_FOLLOWING_ALTERNATE`, and `INGAME_PATHFIND` for a row without `IngamePathfindVisible` (every baked 3D row), take slot 1, `Idle`; `MORPHING` slot 5; `ABILITY_FOLLOW_UP` slot 17. A state's `StartFrame` is not read: its clip plays from frame 0. Of the baked rows, only custom states set it (Ronin's `Deflect_02` 4 and `Deflect_03` 5, under `Custom1`; the ice chunks' `Custom2` 10), which now show under a forced animation from frame 0, where the client would start them later

**Provenance:** `actor3d-003`, `actor3d-113` to `actor3d-116`, `actor3d-135`, `actor3d-136`, `actor3d-118`, `actor3d-119`, `actor3d-121`, `actor3d-130`, `actor3d-137`, `actor3d-139`, `actor3d-140`, `actor3d-141`, `actor3d-142`, `actor3d-147`, `state-table-002`

#### `3d-attack`

**State:** approximated

**What is matched:** The attack clip is scheduled to the battle's attack timer, told (`attack-timer`), so `action_frame` (13) shows on the tick the timer reaches `HitSpeed`, by the 2D rule. A state with no `action_frame` is timed by its `action_frame1`, as the client's attack routine falls back (Known from code, 16.402.20; the hero Mega Minion's `Attack`, #66); a `Kamikaze` row without `action_frame` is refused

**What is not, and what is missing:** As `attack-clip-phase` and `attack-timer`. The hero Bowler's ability steps (`HitSpeedMultiplier` 130) step the battle's timer 65 ms a tick, not 50, and the told timer follows them, so the Bowler's steps are drawn at the battle's pace (not measured on a trace here; renders are staging's). How the client times a 3D clip against `HitSpeed` and `LoadTime` is Unknown (W-17's W-13 note)

**Provenance:** `actor3d-003`, `actor3d-129`

#### `3d-first-attack`

**State:** tracked-gap

**What is matched:** Nothing new: an actor's first attack shows the slot client 16.402.20's rule picks (`Attack`, or its attack sequence's step), as every attack before 17.456 did

**What is not, and what is missing:** Data 17.456.261206's AnimState remapping (`client_globals`) gains slots 30 to 33, `AttackFirst`, `Attack2First`, `Attack3First` and `Attack4First`, a first-attack state for each attack slot; the 3D bake writes them into each actor's remap table. When client 17.456 takes them, and whether any baked ASM has such a state, is not read: client code is 16.402.20, so only a new capture can say ([findings](../findings/version-move-17456.md#not-changed-by-this-move-and-tracked)). Until then the plugin never asks for them ([#252](https://github.com/timtruthful/crforge-render/issues/252))

**Provenance:** `move-first-attack`

#### `3d-idle-loop`

**State:** tracked-gap

**What is matched:** `Idle` plays once and holds its last key, as its ASM gives no `Loop`

**What is not, and what is missing:** Whether the client loops a default state without `Loop` is not read. A standing MinionGiant freezes after 0.57 s; every later baked row's `Idle` has no `Loop` either, except `WizardHero`'s (baked since #72), which loops. `WizardHero`'s, `MiniPekkaHero`'s and `GiantHero`'s `Idle` say `Loop`, which shows the flag is set where meant, but not what the client does without it

**Provenance:** `actor3d-003`

#### `3d-blend`

**State:** tracked-gap

**What is matched:** A state change cuts to the new clip

**What is not, and what is missing:** `TransInTime` and `TransOutTime` (0.1 and 0.2 s) are not applied, nor is which of the two wins

**Provenance:** `actor3d-003`

#### `3d-facing`

**State:** approximated

**What is matched:** **Rule from client 16.402.20 code (#232; [findings](../findings/3d-more-actors.md#how-the-client-turns-a-3d-actor-known-from-client-code-approximated-for-16635)).** The client's character graphics hand the 3D visual object the facing angle `a` the 2D clips are picked by, and its update turns the prefab's root by `(0, 0, -a)`; the plugin turns every 3D actor so: `a` is the heading told's angle in whole degrees by the client's table arctangent (`CardPlays.angle`) plus 450 or 270 by the view, held by the client's 0.5 s change limit (10 ticks), the first heading taken at once, the side's forward view before it. Through the actor environment's camera this is the turn the face rule gave every rig it read. A prefab whose model carries a constrained IK point with no limits (the hero Elite Archer's decoy, the hero Ice Wizard's snowman, the hero Tombstone's tomb, the hero Goblins' totem) holds that bone at the centre: the root is not turned and the bone's rotation is the identity on every frame, so it never turns. A `model` node's turn is applied in the engine's order

**What is not, and what is missing:** Believed: the facing angle's sign against crforge's heading (`Facing.angle`'s, from the 2D art); that an unstated IK limit is 0 (the struct's default is not read). The hold is counted in ticks, from the first heading told; a view flip turns at once, where the client's held angle would wait out the countdown. Not followed: a forced animation's instigator angle (`PointToInstigator`); `RotateAngleSpeed`, which no 3D row has. Refused: an unconstrained IK point (the hero Musketeer's turret aims `AimBone` at the turn), and any limit or turned centre ([#238](https://github.com/timtruthful/crforge-render/issues/238)). The face rule's read (`L_`/`_L` joint pairs) is still written by the bake, as a record

**Provenance:** `actor3d-103`, `actor3d-138`, `actor3d-155`, `actor3d-156`

#### `3d-camera`

**State:** approximated

**What is matched:** **Against the asset files:** the actor environment's orthographic camera, 36.8 degrees off vertical, seen from the viewer's side whichever side is at the bottom

**What is not, and what is missing:** The Euler order and forward axis are inferred: the one tried under which the camera aims at the origin and the light points down, checked on each bake

**Provenance:** `actor3d-007`

#### `3d-light`

**State:** approximated

**What is matched:** The environment's `MainLight` direction, colour, intensity and ambient

**What is not, and what is missing:** The prefab's own `sun` light is not used, and which the client uses is not read. Same rotation order as `3d-camera`

**Provenance:** `actor3d-007`

#### `3d-shading`

**State:** approximated

**What is matched:** The diffuse texture, linear, lit by ambient plus a Lambert term of the main light (over π)

**What is not, and what is missing:** Not `uber_pbr`: no specular, metalness, roughness, normal map, reflection, fresnel, rim, or the shader's gamma polynomial. No material's own floats are applied: the heroes' glowing eyes (`ambientIntensity` 0, `directRadianceStrength` 0.1) are lit like skin. `blendMode` 4 is `opaque` (client 16.402.20's names, `actor3d-122`), and is drawn so. Effect materials are drawn by their own shader (`3d-effect-materials`). An `uber_pbr` override whose `.rmat` states field 6 = 5 (the hero Berserker's bear mask, #223) is drawn by this stand-in with the diffuse's alpha, blended `SRC_ALPHA, ONE_MINUS_SRC_ALPHA` after the opaque parts, back faces culled as its unstated field 7 has the client do, depth-tested but writing no depth: its depth write and the client's order for transparent meshes are not found (`actor3d-152`, searched again for `actor3d-160`, [#235](https://github.com/timtruthful/crforge-render/issues/235)). Opaque parts cull back faces (#235): a client pass starts with cull mode 2 (`FUN_01418b28`), and neither the model loader's glTF material path nor an override's unstated field 7 changes it; counter-clockwise is taken as front (Believed, no `glFrontFace` call looked for). A material override's values laid over the embedded material are not applied either; only its texture overlay changes the diffuse drawn. Normals are slightly off under a non-uniform joint scale. No reference image to score against (W-07, W-08 parked)

**Provenance:** `actor3d-008`, `actor3d-105`, `actor3d-152`, `actor3d-159`, `actor3d-160`

#### `3d-effect-materials`

**State:** approximated

**What is matched:** **Rule from client 16.402.20 and the package's shaders (#72).** An effect material override (`vfx_mask2`, the hero Wizard's wings) is drawn by the game's own fragment shader sums, ported (all 16 variants: distortion, mask, dissolve, a second dissolve mask, colour as alpha), after the opaque parts, depth-tested but not writing depth, and blended by its `.rmat`'s field 6 as the client maps it: 5 `SRC_ALPHA, ONE_MINUS_SRC_ALPHA`, 6 `SRC_ALPHA, ONE`. The offscreen image is premultiplied so an additive part shows over nothing

**What is not, and what is missing:** Believed: which material bool sets which shader keyword (matched by name; none names `DISTORTION`, set where `distortionTex` has a texture). The shader's time (`u_lightDirectionTime.w`) is not read: the battle's time in seconds is used. Each texture's two sampler numbers are not read: textures are sampled linearly, repeating, at level 0. A `.rmat`'s field 7 is its cull mode (`actor3d-152`); the wings state none, so the client culls their back faces, and since #235 so does the plugin: the bake writes each effect part's `cull` (`actor3d-159`). Field 8's use, the depth write of a blended pass and the client's order for transparent meshes are not found ([#235](https://github.com/timtruthful/crforge-render/issues/235), `actor3d-160`): model order, no depth written. `traces/3d-wings.json` plays the hero Wizard on the ground for the `renderWings3d` gate ([#127](https://github.com/timtruthful/crforge-render/issues/127); [findings](../findings/3d-more-actors.md#the-hero-wizards-trace)). A render of it, looked at by eye: the wings draw as yellow to orange flames while it deploys and not after, as its clips scale the wing joints to 0.01 in idle, walk and attack. Not established from it: that they scroll, which light is the additive and which the alpha wing, and that no 3D actor's edge is darker than before (no before-and-after compared)

**Provenance:** `actor3d-125`, `actor3d-126`, `actor3d-127`, `actor3d-159`, `actor3d-160`

#### `3d-team-colour`

**State:** tracked-gap

**What is matched:** Both sides draw the same

**What is not, and what is missing:** `teamColorTex` and `u_color` (`VANILLA_3D_ACTOR_COLORS`) are not applied

**Provenance:** `actor3d-008`

#### `3d-scale`

**State:** approximated

**What is matched:** 1 model unit is 1,000 game units across the arena: the idle MinionGiant is about 2 tiles tall. Under the location's camera, where a game unit is shorter along the arena than across it on screen, the image keeps its own proportions, as a 2D clip does

**What is not, and what is missing:** W-17's estimate from `CollisionRadius`, not read. `VANILLA_3D_PPM` is not used. Calibrate against a 2D unit or the client

**Provenance:** `actor3d-008`

#### `3d-lift`

**State:** approximated

**What is matched:** **Against the sim:** the image's origin is raised by half the row's `FlyingHeight` while `air`, as `flying-lift` does, so a shot at it ends at the actor's drawn origin, its feet, not above it. Where on a 3D body the client ends a shot is not read; its health bar takes the same lift

**What is not, and what is missing:** The rule is `flying-lift`'s. The actor's own body is drawn through the 3D camera, under which a height shows at 0.75 of the same ground distance (0.6 against 0.8), where the lift takes 0.5. Which the client uses to raise a 3D actor is not read

**Provenance:** `actor3d-008`

#### `3d-z-order`

**State:** approximated

**What is matched:** The image is one item among the bodies, sorted by depth with them, flyers over walkers

**What is not, and what is missing:** Whether heroes use the impostor atlas, and the real pass order, are Unknown (W-17). No depth is shared with the 2D art, so a 3D actor cannot be partly behind a 2D one

**Provenance:** `actor3d-008`

#### `3d-shadow`

**State:** tracked-gap

**What is matched:** Nothing

**What is not, and what is missing:** No shadow under a 3D actor. The 3D route (`planar_shadow`, `shadow_2d_composite`, `VANILLA_3D_PPM_OF_SHADOW`) and the row's 2D `Shadow*` columns are both unused

**Provenance:** `actor3d-008`

#### `3d-death`

**State:** tracked-gap

**What is matched:** The actor is gone on the tick the battle removes it

**What is not, and what is missing:** No baked row's ASM has a death clip (`MiniPekkaHero`'s has a `Death` state, which no slot of the remapping reaches; it is not baked), and `DeathEffect` does not play, see `3d-2d-parts`

**Provenance:** `actor3d-009`

#### `3d-asm-events`

**State:** tracked-gap

**What is matched:** Markers time the attack. **Rule from client 16.402.20 (#87).** A `HideMesh` event with both frames hides its part from `Frame` up to, not including, `EndFrame` (BowlerHero's boulder); one with no end frame at its clip's first frame, or before it, hides it for the whole state (`SkeletonTrooper`'s `Deploy`, the Dark Prince's `_NoShield` states, `Skill_NoShield`'s and the mounted `Dash` states' from before their clips' start: an entry at frame 0 fires those on the player's first update whatever the seek's flag, read in client 16.402.20 for #65, `actor3d-144`); one with no end frame later in its clip is held: hidden from `Frame`, and through the state's next entries, until the actor shows another state, which the plugin carries from tick to tick (`EliteArcherHero`'s arrow, #65). BowlerHero (baked since #108), EliteArcherHero (#65; `traces/3d-heroes.json` plays it) and `DarkPrinceHero_Walking` (#65; `traces/3d-darkprince.json` plays it, `Skill_NoShield` among its states) are the drawn rows with a reachable one

**What is not, and what is missing:** The ASM's `Audio` events (MinionGiant's attack and step sounds, and the later rows' own) are not cued, and would be their sound; `Effect` (`ElectroGiant_EV1`'s deploy, `ValkyrieHero`'s attack, every state of the Ice Wizard's ice chunks) and `PlayMovieClip` are not read. A `Marker` with no frame is not baked. **`HideMesh`:** the rule is 16.402.20's, so approximated for 16.635. A held hide's state is the ASM state shown before a `Random` draw; a `Random` drawing a clip state with one is refused (whether the client keeps it from draw to draw is not read; none is in the data). The seek's flag is now traced to battle values (`actor3d-144`): set, except while an attack's clip is out of its lead to the hit (between hits), and kept by the slots that do not set it (`Skill`, the dashes). Where the client enters a state partway into its clip with that flag clear, an event before the frame entered is skipped; the plugin enters every state at its clip's start, and the frame the client's first update of a cast gives (0 when none of the cast has passed) is not read, so a `Skill_NoShield` entered from an attack's hold at a later frame would show the shield in the client and not here. The bake reads `StartFrame` only to match a hide event and does not start the clip there, so a held hide in such a clip is refused (none in the data). `traces/3d-heroes.json` is the first to show a held hide: `EliteArcherHero`'s arrow, from tick 394. An event whose `HideMesh` is false shows its parts; only collection ASMs have one, and it is refused

**Provenance:** `actor3d-003`, `actor3d-106`, `actor3d-108`, `actor3d-121`, `actor3d-134`, `actor3d-144`

#### `3d-2d-parts`

**State:** placeholder

**What is matched:** Nothing of the 3D forms' 2D rows

**What is not, and what is missing:** The roster bake skips every row a 3D form reaches: MinionGiant's shot `MinionGiant_Projectile` (art in `sc/chr_miniongiant.sc`) draws as a white stand-in dot, and `vfx_miniongiant_deploy`, `_die`, `_hit` and `_projectile_trail` (2D `legacy_vfx` effects) do not play. Likewise the Ice Wizard hero's `IceWizardHeroProjectile`, the hero Tombstone's building, and every later actor's `SpawnEffect` and `DeathEffect`. Their sound does play: the sound bake reads these rows (`audio-hero-forms` in [`audio.md`](audio.md)). Next: widen the roster bake to them and re-lock it

**Provenance:** `actor3d-001`

#### `3d-pose-hash`

**State:** approximated

**What is matched:** For one bake, the pose is a function of the scene's values (state, clip, frame, yaw, place, lift), which the scene text and hash carry

**What is not, and what is missing:** The scene text does not carry the 3D bake's hash, so a changed bake changes the pose without changing the scene hash; the bake's manifest and lock hold it instead. Pixels are not hashed: the GPU's

**Provenance:** `actor3d-008`

#### `3d-migration`

**State:** tracked-gap

**What is matched:** `3d.lock.json` pins the 523 package files the 3D bake reads and the converter's archive, and the ledger (`tools/migration/ledger.py`) lists them on a version diff. The bake takes `DATA_VERSION` and `INNER_APK` from `bake_roster.py`, so it moves with the roster's

**What is not, and what is missing:** `tools/migration/rehearse.py` does not run the 3D bake, and `tools/migration/outputs/` has no baseline for it: adding it needs a rehearsal run to write one ([`../migration.md`](../migration.md))

**Provenance:** `actor3d-004`

#### `3d-remaining`

**State:** tracked-gap

**What is matched:** Seventeen forms (the hero Tombstone, the hero Goblins, the hero Bowler, the evolved Angry Barbarians, the hero Barbarian Barrel and the hero Dark Prince in part).

The hero Dark Prince on foot and its rhino draw since #65, its `_NoShield` states' hides now all baked (`3d-asm-events`); `traces/3d-darkprince.json` plays them, for the `renderDarkPrince3d` gate.

The hero Knight's `Selector`s on `EquipState` draw by its shield, and the evolved Angry Barbarians' and the hero Barbarian Barrel's on `PropState` by the value the battle sets (`3d-state`, #86); crforge did not offer the hero Barbarian Barrel's ability, so no trace shows its barrel thrown or its naked row ([#167](https://github.com/timtruthful/crforge-render/issues/167)); it plays it since the fork's upstream merge, on data 17.456.261206, and tapping it in a trace is #167's.

A clip keyed at 24 fps (the Barbarian Barrel's roll) bakes at its own rate; a state with markers or hides on such a clip is refused, as at what rate the client counts them there is not read.

`Random` states and attack sequences draw (`3d-state`); the evolved Giant bakes but no trace plays it yet: crforge's battle core refused its row until the fork's upstream merge, and plays it on data 17.456.261206 (`attack-sequences`, #104, #114).

The hero Mega Minion bakes and draws in 3D, timed by its `action_frame1` as the client falls back to it (#66); so does the hero Elite Archer, with its arrow's held hides (#65), and the hero Electro Wizard, whose ability attacks have no release marker, so the client never switches to them (#168); `traces/3d-heroes.json` plays these three, for the `renderHeroes3d` gate.

Since #64, the hero Giant, Musketeer (not its turret), Mini P.E.K.K.A and Ice Golemite, whose overrides are laid over the embedded material and of which three needed the face read from suffix-named joints (`3d-facing`); no trace plays them.

Every override of the ten rows #64 named resolves; what still stops those rows is another gate, listed here

**What is not, and what is missing:** The other 7, form by form, in [the findings](../findings/3d-more-actors.md#not-drawn-what-each-still-needs), and the rest of the hero Dark Prince: its rhino's forced animation and immediate charge on its spawn, which crforge does not run in the trace (its mounted row draws since #210, `3d-riders`); `BalloonHero` and its bomb, held by their IK points since #232 but whose ASMs hide a joint, not a mesh, which the bake refuses (its pilot's override passes; [#238](https://github.com/timtruthful/crforge-render/issues/238)), `SkeletonTrooper`, whose whole-state hide passes but which is not among the bake's rows (the hero Balloon's, #66), and, each read for #66 ([findings](../findings/3d-more-actors.md#the-remaining-rows-read)): the turned model nodes and IK points read for #232 (`3d-facing`, `actor3d-155`, `actor3d-156`): the hero Elite Archer's decoy, the hero Ice Wizard's snowman, the hero Tombstone's tomb, the hero Goblins' totem and the hero Wizard in flight (`WizardHero_air`) now bake and draw, the first four never turning; still refused, the hero Musketeer's turret (an unconstrained IK point that aims its bone) and the broken tomb (its model will not convert) ([#238](https://github.com/timtruthful/crforge-render/issues/238)), several model nodes (`BowlerHero_SiegeProjectile`'s boulder and four timeline-posed effect planes), the hero Tombstone's building and passive monster, whose prefab holds no model, draw nothing but their bar since #234 (`noModel` in the bake's manifest, `actor3d-157`), 3D projectiles (the plugin draws only troops and buildings as actors; how the client poses one is read, its turn, height and frame, but not which ASM state it plays, `actor3d-158`; [#233](https://github.com/timtruthful/crforge-render/issues/233)), the evolved Mirror (its spell's `Effect` is a 3D effect prefab that instances the mirror), the skeleton queen (made only by an ability no trace casts), and `SkillLoop`, its status bit not identified (these three and the Dark Prince mount's spawn tracked on [#234](https://github.com/timtruthful/crforge-render/issues/234)) (`Warp` is chosen since #209 by the API's `warping`; the forced custom states and `Charge` since fork PR #14, `3d-state`); run-time material effects, vkFormat 165 and the 2D parts of mixed forms as before.

Overrides are resolved through their `.rmat` chain and drawn when they give `uber_pbr`, their texture slots laid over the embedded material's (a code read of 16.402.20 for #87, so approximated; which shader the client checks for a child `.rmat` that names none is not read); field 6 of a `.rmat` is its blend mode (read in the client's `.rmat` parser for #72, so approximated; unset is opaque); an `uber_pbr` override whose own `.rmat` states 5 is drawn blended since #223 (`3d-shading`), and one stating another is refused.

Tracked gap: of the 9 `uber_pbr` `.rmat` materials that set field 6, `mat_archerqueen_invisible` (3) and `mat_bubble`, `mat_glass`, `mat_glass2` (6) would be refused as overrides; the bear mask's `_lod1` is the only one a baked row reaches ([findings](../findings/3d-more-actors.md#material-overrides))

**Provenance:** `actor3d-001`, `actor3d-101`, `actor3d-108` to `actor3d-112`, `actor3d-115`, `actor3d-120`, `actor3d-121`, `actor3d-122`, `actor3d-124`, `actor3d-129` to `actor3d-134`, `actor3d-138`, `actor3d-139`, `actor3d-141` to `actor3d-148`, `actor3d-154` to `actor3d-158`

#### `3d-riders`

**State:** approximated

**What is matched:** **Rule from client 16.402.20 code ([findings](../findings/3d-more-actors.md#mount-points)).** A prefab's mount point hangs a rider, a prefab of its own, under the carrier's root; each update the client places it at its bone's translation and rotation in the carrier's model, leaving out the bone's scale, and its controller gives the rider's ASM the carrier's state by name, its frame, its parameters and speed, and `MountState` 1. The plugin draws the rider into the carrier's image, with its depth, at `Pose3d.mount` of the bone; gives it the carrier's state name (an attack sequence's step's), which it enters when the name changes and its ASM has it, else plays on its own, as the client's lookup leaves it; its frame is the carrier's in an attack, a cast, a dash or jump and a forced animation, where the client gives the controller one, else its own clip's time since it entered. `DarkPrinceHero` draws so on its rhino, played by `traces/3d-darkprince.json` (`renderDarkPrince3d`) riding, charging and attacking; its rhino has no `Skill`, so it plays on while the prince casts. **Since #223** the bone's matrix is read to hold the carrier's `model` node: each entry is that node's world matrix times the bone's matrix in the model (`FUN_0142cc64`), set on the rider as a world place, so the plugin scales and moves the bone by the carrier's `model` node before `Pose3d.mount` (`actor3d-151`). `BerserkerHero_BearForm` (its `model` node scaled 1.1) draws so with its bear mask, an alpha-blended `uber_pbr` (`3d-shading`), played by `traces/3d-sequences.json` (`renderSequences3d`) from tick 422 to 492

**What is not, and what is missing:** Believed: that the bake's model space is the model's own space under the `model` node, the one the client's bone matrix starts from (the prince's `mountbone_s` stays at the model's origin, unturned, in every mounted frame, as the bear form's does); a rider's frame past its clip's end (wrapped when it loops, else held); a state given again after one the rider lacks, entered afresh (the client's same-state branch is not read). Not drawn: a rider with `Random`, `Selector` or held-hide states (no rider has one); a carrier whose `model` node is turned is refused as every row is (`3d-remaining`). Not followed: the rider's component the client switches off (not identified), the rider's `Effect` and `Audio` events (the rhino's `Charge` effect, the bear mask's on `Attack`, `Attack2` and `Skill`), and the other hanging, of the actor on a second prefab's mount point 0, for rows not read

**Provenance:** `actor3d-145`, `actor3d-148` to `actor3d-153`

### Everything around the unit

#### `arena-ground`

**State:** approximated

**What is shown:** `PvP_goblin`'s ground and 278 decos, in place from its location file and laid on the battle's tile map by a fitted camera. Each export holds one frame, and its looping children run on the tick clock: the river's (`river-water`) and `goblin_waterwheel`'s, which this camera does not reach

**What is missing:** Clouds, `CrowdEffects`, `BgGlow`, `Glow` and deco shadows are not drawn. For the river, see `river-water`. A blank coordinate is read as 0

**Provenance:** `arena-layout`

#### `river-water`

**State:** approximated

**What is shown:** The river as `goblin_bgr` holds it: a flat colour under 10 looping child clips at 24 fps on the river's rows, clips 79 and 81 of 125 frames, clip 83 of 55 four times and clip 85 of 85 four times, each on the tick clock

**What is missing:** **This closes the item as far as this arena's art goes.** What stays open: the children's phase is this renderer's (`nested-clip-phase`), while how the client draws this river is now read (`ground-water-shader`, code 16.402.20): its water shader goes only on a child named `water_shader` in the ground's clip, and `goblin_bgr` has none, so the client too draws the river as these clips. The two flags that gate the shader were not traced, and other arenas' grounds were not surveyed for such a child. `Arena1` leaves `Water` blank and sets `WaterParamMapFilename` to `NULL`, and of 165 arena rows only `Arena_Boat`, `Arena_Shipwreck` and `Arena_Shipwreck_2` set `Water`, so that this arena has no other water is **Believed**

**Provenance:** `arena-layout`

#### `arena-choice`

**State:** tracked-gap

**What is shown:** The same arena for every battle, by a documented default

**What is missing:** `BattleStart` tells no arena: a replay's `arena` header and its players' `trl` do not reach the plugin. Needs a cosmetic field on the API. Then the bake needs every arena

**Provenance:** `arena-default`

#### `arena-themes`

**State:** tracked-gap

**What is shown:** `PvP_goblin` only

**What is missing:** The other 32 Ladder arenas (W-11 M4), seasonal choices, tower skins (158 `.sc`) and prestige

**Provenance:** `arena-default`

#### `towers`

**State:** approximated

**What is shown:** Each side's towers from `sc/building_tower.sc`, or in a replay from the tower skin set its player selected (`tower-skins`), in that side's colour, on the battle's positions and hit points: every tower an in-use tower selection places (`tower-troops`)

**What is missing:** No comparison with the client. Shadows, `DamageEffect` and `DamageExportName` are not drawn. Bars are the HUD's (`health-bar`), at a fixed lift

**Provenance:** `tower-art`

#### `tower-skins`

**State:** approximated

**What is shown:** **A replay's tower skin sets, by the client's rule** (`hud-028`, `hud-029`, code 16.402.20, data and art 16.635.3, fork `f3e0ae79`): each side takes its player's `hbd[i].sk` as the fork passes it, `ats` rerolled to the `ss` entry (or `Default` for an empty `ss`) when `os` holds it. A side whose set is not `Default` draws its princess towers and tower troops' towers (`SkinType` `PrincessTower`) on the set's base and top, in the set's file, with the bar anchored on that base (`tower-bars-under-panels`), and its King's body (`SkinType` `KingTower`) in the set's art, with its ruler and its bar where they were. Every set but `Default` is baked: the four plain ones' toml names and the 157 chronos sets' built names, each in its own file, 161 in all

**What is missing:** **Not established, so not followed:** which entry of an `ss` of more than one the client's random takes; when the picks it could make differ, that side keeps the default art and anchor. **Believed:** a plain set's keys fill the slots in their names' order (only `ExportName` was read); the replay names avatar `i` for player `i`, so the player's set is asked (the API does not tell the avatars); no fixed arena set applies (`arena-choice`; only `Arena_Flood` and `Arena_AllRandom_Princess` name one). **Not baked:** exports with a mask or a scaling grid: `TowerSkin1064`'s four bodies (both sides keep the default art), `TowerSkin47`'s `princesstower_red_top` and `TowerSkin1058`'s `princesstower_blue_top` (no top drawn on that side); the manifest's gaps list them. **Not drawn:** a set's `KingDeathFx` and `PrincessDeathFx` and its `particle_base` and `particle_debris` names: the ruins and death effects stay the rows' own, and where the client uses them was not read. Every set's King body has `king_dummy` at its top level and `idle`, `start` and `stop` labels (checked on the bake); 128 of 161 have no `turret` child and are not turned, **Believed** to match the client, whose turret code finds no child. The bake grew the committed roster art by about 120 MB. **No committed trace selects a set other than `Default`, so none of this has been seen in a battle**, and no render was made in this change (staging's)

**Provenance:** `hud-028`, `hud-029`, `tower-bars-under-panels`, `arena-choice`

#### `tower-troop-attach`

**State:** approximated

**What is shown:** The tower's troop on the deck, base under it and top over it. A troop whose own row names a top part, `TowerCannoneer`'s `Cannoneer_Bottom`, draws it over the troop and under the tower's top, by the roster's rule for a unit's top (`tower-troop-top`)

**What is missing:** Its lift is half `AttachedCharacterHeight`, chosen by eye; that a height shows half as far up the screen is the client's rule for a sprite's height (`Projection`, read on 16.402.20), so the half agrees with it, but that `AttachedCharacterHeight` is the height it applies is Believed. The troop's own bar, `TowerPrincess`'s `HealthBar` `Small` at `HealthBarOffsetY` -10, is not drawn: the troop is not an entity the API tells, and whether the client shows it over the tower's bar was not read. Its order among the parts is CRRL's hypothesis, and the troop's own top part's place among them is the roster's rule carried over (**Believed**). The client's own code was not read

**Provenance:** `tower-troop`, `tower-troop-top`

#### `tower-attacks`

**State:** approximated

**What is shown:** **Against the sim:** the troop's `attack1` by the tower's `ATTACKING`, on the tower's `HitSpeed`, facing the target told. 44 of 44 arrows on the committed battle are told on a tick their troop shows `action_frame` ([`tower-alignment.txt`](../renders/w22-arena-towers/tower-alignment.txt)), and 6 of 6 on the duel

**What is missing:** The timer is the tower's own, told (`attack-timer`); the 44 of 44 were measured when it was still derived and are not re-measured here (staging). The troop faces by `facing`'s angle, in game units: **Believed** that the client's troop on a tower faces by its unit facing angle, which is in game units ([`aim-angles.md`](../findings/aim-angles.md), "The tower troop"). **Known (code):** the tower's graphics take part of the `AttachedCharacter`'s art. Not read: which graphics draw a princess tower's troop, and so whose angle it takes. The Royal Chef's pancake throw poses a friendly object toward the troop it feeds, on screen (**Believed** to be its tower: the code takes the friendly object nearest the target from a list it does not name); that pose is not drawn (#134). The troop's `AttackStartEffect` and `ProjectileEffect` are not played, as the troop is not an entity the API tells. The tower's own `ProjectileEffect` plays by the effects' `projectile-launch` rule, and only the King's, `King_attack`, draws anything: `ArcherTowerAttack` and `royal_chef_attack` are sound only (`king-attack-effect`). The Duchess's `attack2` to `attack4` and the Chef's `attack2` and `idle2` are not played (`tower-troop-variants`). For what is fired, see `tower-shots`, and for the King, `king-attack`

**Provenance:** `tower-troop`, `aim-angles`, `aim-pose-actions`

#### `tower-shots`

**State:** approximated

**What is shown:** Every projectile row a walk from a tower's row reaches is baked, for the roster and the effects: `TowerPrincessProjectile` and `KingProjectile` (`projectile_arrow_basic_enemy` and `projectile_cannonball_small`, from `sc/effects.sc`), `CannoneerProjectile`, `TowerKnifeThrowerProjectile`, `ChefTower_spatula_projectile` and the Chef's cooking's `ChefTower_pancake_projectile`, each posed as any projectile (`projectile-pose`). Their impacts and trails play by the effects' rules where they draw: `cannon_hit` for the King's shot and the pancake, `Cannoneer_explosion`, `royal_chef_spatula_die`, and the trails `CannoneerEmitter`, `KnivesThrower_Emitter`, `royal_chef_spatula_emitter` and `royal_chef_pancake_trail`

**What is missing:** Until this change the effects' table held no tower projectile, so `cannon_hit` did not play although this row said it should. `ArrowHit` is sound only. None of it was checked on a frame here: renders are staging's

**Provenance:** `projectile-crown-towers`, `tower-selection-rows`, `king-attack-effect`

#### `king-attack`

**State:** approximated

**What is shown:** **Rule from client 16.402.20 code** ([`tower-visuals.md`](../findings/tower-visuals.md), `king-clip-controller`): the King holds `stop` while the tower attacks, and its `ProjectileEffect`, `King_attack`, four emitters on `Above`, plays at each new cannonball by the effects' `projectile-launch` rule ([`effects.md`](effects.md)). No King attack clip is drawn, as the client moves none: the King's clip is handed to the tower's activation controller (read past the `king_dummy` swap, #53), whose class has four virtual slots, two destructors, the activation set and the per-frame update, and no shot or hit slot; the four empty slots read before are its base class's own vtable. The per-frame sprite update keys on labels the King's clips lack

**What is missing:** **Believed**: that no code outside the routines read moves the King's clips on a shot (a whole-binary exclusion). Not checked on a frame or against a client recording. The activation's 0.3 s delay and its return to `idle` are `king-activation`'s. The King's clip is scaled by 1.5 under a row and entity test read in part (`FUN_00ee08e0`, the tower rows; `FUN_01093d3c` 2 or more), not followed

**Provenance:** `king-tower`, `king-clip-controller`, `king-attack-effect`

#### `king-activation`

**State:** approximated

**What is shown:** **Against the sim:** on the committed battle it wakes on the tick a princess tower falls, and the turret first turns to a target 71 ticks later, against the battle's 70-tick wait. Sleeps on `idle`, runs `start` to `stop` from the first tick the row's condition holds, then holds `stop`, the King with it

**What is missing:** Derived from each tick's hit points and towers, as the API tells no activation. Its effects, `King_player_activate` and `King_enemy_activate`, are sound only and absent. The client's controller (`king-clip-controller`, 16.402.20) waits a delay before `start`, 0.3 s under a condition not resolved and otherwise 0, and goes back to `idle` if the King becomes inactive again. Neither is applied: the condition is unknown, and the battle never puts the King back to sleep. The same controller plays the king tower's `Summoner` bar intro from the same wake (`hud-039`), so the bar shares both

**Provenance:** `king-tower`, `king-clip-controller`, `hud-039`

#### `turret-aim`

**State:** approximated

**What is shown:** By the client's turret rule (`Turret`): the frame and mirror of the target told's angle, in whole degrees, on the turret's 36 frames: `k = (4n − 4) × angle / 360`, frame `(k + 1) / 2`, mirrored by its x scale for `k` past half of `4n − 4` and before `4n − 5`. A shot pushes it back, away from its aim, by `TurretMovement / (TurretMovement × t + 1)` clip units, 5 for the King, `t` the seconds since a projectile of its row (`KingProjectile`) was first told on its side. Held when there is no target. Through the King's wake, 71 ticks from the frame that shows the condition, it holds forward: the battle goes on telling the target it took on its first ticks, and that is not looked at

**What is missing:** **Rule read on client 16.402.20** ([`aim-angles.md`](../findings/aim-angles.md), "The turret's rule", issue #111): the unit update poses the `turret` child of a `HasRotationOnTimeline` row, the King's included, by `FUN_009455cc`; `TurretMovement` is the push, not a turn rate. Approximated: the angle is the target told's, where the client takes the logic object's facing angle (`facing`), and its rounding is the floor, not the client's table atan's, so the turret can be a frame off. Who fired is inferred, as the API does not tell it, and the push runs on whole ticks from the tick the projectile is first told. The turret's kept place is taken from the clip's first frame (**Believed** the set-up reads that frame; the turret has one place on every frame of this art). The shadow's turret, which the client poses alike, is not drawn, as tower shadows are not (`towers`). Not checked on a frame here

**Provenance:** `king-tower`, `aim-angles`, `turret-rule`

#### `tower-destruction`

**State:** approximated

**What is shown:** **Against the sim:** the tower is gone and its ruin down on the tick the battle says. A king told with no hit points shows only the ruin

**What is missing:** The rest of the moment, `TowerExplode`, `King_player_die` and `King_enemy_die` without their ruin particle, is the effects' (`tower-explosion` in [`effects.md`](effects.md)); their `ShakeScreen` is not applied (`screen-shake`). The crown's flight is the HUD's

**Provenance:** `tower-ruin`

#### `tower-troops`

**State:** approximated

**What is shown:** Every tower an in-use tower selection places (`support_cards.toml` by `SpawnGroup`): `Cannoneer`, `DaggerDuchess` and `ChefTower` besides the default pair (data 17.456.261206 dropped `ChefTowerKing`: the Royal Chef's selection now stands the plain `KingTower`), each drawn by the default pair's rules (`towers`, `tower-troop-attach`, `tower-attacks`, `king-activation`, `tower-destruction`), with their ruins

**What is missing:** **No committed trace stands these selections, so none has been seen in a battle**, and nothing was rendered for this change. On 16.635.3, which name the battle told for `ChefTowerKing` was not read; the row is gone in 17.456.261206. What else they show is tracked: `chef-top`, `chef-cooking`, `tower-troop-variants`. A tower no in-use selection places, such as a game mode's, stays a coloured square

**Provenance:** `tower-selection-rows`

#### `chef-top`

**State:** tracked-gap

**What is shown:** The Chef's `Royal_Chef_bot` alone

**What is missing:** `ChefTower`'s `OnStartingClientActions` names `ChefVisualTop`, a `ClientActionAnimatorLayer` of `Royal_Chef_top` and `Royal_Chef_top_red` in `sc/chr_royal_chef.sc`, `MustBeOnTopOf` `TOP_SPRITE` and `PositionToSprite` `GO_SPRITE`, with `attack1`, `attack2`, `idle1` and `idle2` clips. How the client plays an animator layer was not read, and no row's is drawn (`part-exports`)

**Provenance:** `tower-selection-rows`

#### `chef-cooking`

**State:** tracked-gap

**What is shown:** The pancakes the battle fires, as projectiles with their trail and impact (`tower-shots`). In data 17.456.261206 the cooking is the selection's: `King_ChefTowers`' `SummonerAction` `ChefTower_CookingAction` throws `ChefTower_pancake_projectile` (on 16.635.3 it was `ChefTowerKing`'s action), and the bakes reach the pancake through it, for `ChefTower` (`move-chef-cooking`)

**What is missing:** `ChefTower_CookingAction`'s charge counter (`chef_pancake_charge_counter` in `sc/ui.sc`, `IndicatorOffsetYBlue` -65, `IndicatorOffsetYRed` 39 in 17.456.261206, 33 before) is not drawn. Whether the Chef plays other clips while cooking (its `idle2` and `attack2` are candidates, by name only) and whether `ChefTower_levelup_effect` shows on a buffed troop were not checked. How the client shows the cooking was not read

**Provenance:** `tower-selection-rows`

#### `tower-troop-variants`

**State:** tracked-gap

**What is shown:** `attack1` while attacking, `idle1` otherwise, for every tower troop

**What is missing:** `TowerKnifeThrower` has `attack1` to `attack4`, and `Chef` has `attack2` and `idle2`. Which one the client plays, and when, was not read

**Provenance:** `tower-selection-rows`

#### `stand-in-entities`

**State:** placeholder

**What is shown:** White dots for a projectile with no export, none of them what a crown tower fires now. Each carries its sim height, tweened, through the same projection as projectile art, so a stand-in shot at a flyer with art ends where the flyer is drawn (a flyer that is itself a stand-in stays on the ground, see `3d-forms`). Translucent circles for an area effect with no `SWF` part, and a stand-in for any row with nothing for the entity's side or kind: `HealSpirit`'s area effect shares a name with its character, and has no art

**What is missing:** Listed by name in [`roster-2d.md`](roster-2d.md). Most are spells whose art is emitters

**Provenance:** `w22-placeholders`, `projectile-flyer-hit`

#### `camera`

**State:** approximated

**What is shown:** The client's battle layer, 0.03 art units a game unit across and 0.024 along, one art unit a clip unit, framed as the client frames a replay (`hud-layout`). A unit's position, a lift, a bar's place and a stand-in go through the same factors as the ground, by the projection, so a unit stands on its tile. Only a sprite's art, a character's shadow (its art drawn again, so it takes the same factors), and a bar's clip, at the HUD's scale, hold their shape

**What is missing:** **Rule from client 16.402.20; art and tables from 16.635** ([`unit-art-scale.md`](../findings/unit-art-scale.md), issue #43). **Known (code):** the client maps a position to its battle layer by 15 units across and 12 along for every 500 game units, from an origin that centres the arena across (`hud-020`). The factors are the binary's floats, 15.0 and 12.0. It adds the ground's export to that layer at scale 1 and a character's body at its row's `Scale` (`placement-scale`), so an art unit is a layer unit and a clip unit is an art unit. The renderer takes these factors, 0.03 and 0.024 a game unit. They replaced 0.0298 and 0.024125, fitted by eye on `goblin_bgr`'s 18 by 32 grid, which were within 1 percent of them. The grid was not drawn again at the client's factors: its outer lines move by up to 1.8 art units across and 2 along, under a tenth of a tile, and the arena is now 768 art units along, as the replay framing's margins assume. Before the fit, the first slice drew 40 game units a clip unit, chosen by eye: at 720 by 1280 a clip unit is now 1.07 pixels, against its 1.6. **Not compared with a real client's frame**, and the code is not this build's. The amount the client shows in a replay is read (`hud-layout`), and so is its height term: half of a height lifts art up the screen (`flying-lift`, `projectile-pose`). How it treats a ground footprint was not read, so a ground footprint's own correction was not established. **Fitted parts (past behaviour, superseded by `area-scaled-effect`):** a part fitted to a radius `r` was round on screen and the same radius of positions is not, so it reached 0.833 `r` across and 1.042 `r` along, in the game units positions are in. An area's `ScaledEffect` parts are no longer fitted: they are drawn at the art's scale times `RenderableScale` ([`area-scale.md`](../findings/area-scale.md), issue #173). A stand-in's circle stays on the sim's radius. **Aim angles** ([`aim-angles.md`](../findings/aim-angles.md), issue #74): `Facing.angle` and `ProjectilePose.screenDegrees` take the arena's dx and dy in game units, and a turned sprite keeps its shape, so art can point up to about 6.4 degrees off its path on screen: dx = dy aims at 45 degrees and runs at 39. **Known (code, 16.402.20):** so does the client for a unit's facing (`FUN_00944f78`, the logic object's angle), a `turret` child (`FUN_009455cc`, the same angle) and a projectile's turn (`FUN_009545e0`, `atan2f` of logic positions), so this is matched, not corrected. Its one helper that takes an angle on screen, after the mapping (`FUN_0094f314`), has three callers, each a battle action that sets a timed pose shown in clip slots 24, 26 or 28: `ActionRunForcedAnimationOnce` with `PointToInstigator` (Ronin's deflect, the hero Giant's slaps), `ActionChefTower` (`ChefTowerKing`'s pancake throw) and `ActionHunterNetAttack` (`Hunter_EV1`'s net). The renderer draws none of them: the slots' clip names are not decoded and the API does not tell these actions (#134). The helper's pose function has a fourth caller (`0x009e67e8`, issue #74's third pass), which poses with a fixed angle of 0, no aim. `timeline-turn`'s turret takes the facing angle too (`FUN_009455cc`, issues #111 and #118). **Believed:** `tower-attacks` does; the tower's graphics take part of its troop's art, but which graphics draw a princess tower's troop was not read. **Known (code):** other code works out angles on screen. A beam's turn and stretch (`FUN_0092a994`) are, and the renderer takes them on its camera's screen too, under a location (`beams`). So are two clip turns whose classes are not named (`FUN_0092fcc4`, `FUN_0095d2e8`), not drawn. The callers of `atan2f` and the table atan from `0x00920000` to `0x00980000` were read; two pieces of code Ghidra holds in no function, and code outside that range, were not. Flying and projectile lifts stay in game units along the arena. The HUD's panels overlay the view, see `hud-layout`. **Host input:** see `host-input`

**Provenance:** `arena-camera`, `unit-art-scale`, `projectile-rule`, `hud-020`, `aim-angles`, `aim-pose-actions`

#### `host-input`

**State:** approximated

**What is shown:** **Against the painter:** the plugin reports the camera each refresh draws with (`PresentationPlugin.arenaProjection`), so the host maps a hover or click back to the battle position drawn under it, for both sides' views, with or without a location. Unit tests hold that the reported projection puts each position on the pixel the painter's orthographic matrix does, and that a pixel maps back to within one game unit

**What is missing:** It inherits `camera`'s factors, the client's (16.402.20), so it is only as right as they are. **The pick lands on the drawn art (issue #44):** the host asks the plugin first (`PresentationPlugin.entityAt`, crforge fork `7239fbc2`), so a hover or click on a flyer's body, lifted by half its height, or on the upper part of a tall sprite picks it. Each paint records the box of every point a character's own art draws (its body, the top its row draws over it, a tower's sprites, a 3D actor's image, a stand-in), lift included, and the last painted box holding the pixel wins (`CrForgeRenderPlugin.entityAt`, `DrawnArt`). Not its shadow, its effects or its bar. On no art the plugin answers none, and the host picks the character whose collision radius holds the ground point under the pixel, as before. The pick rule is the host's debug tool, not the client's, so there is no game rule to follow; a host lift by flying height was not taken, since it fixes flyers and not a tall sprite. Unit tests hold which items count as own art, that the last painted box wins, and that a pixel on a lifted box maps back through the reported projection to it; that the painter feeds each box the points it draws needs a GL context and is not unit tested, nor was a live hover tried. The answer is from the last painted refresh, so like the projection it is one refresh behind a change. A box is the art's bounds, not its pixels, so a clear corner of a shape counts as drawn. A character is a troop, a building or a tower, as the host's own pick takes them. The projection follows a turn of the view one refresh late, as the API says. Before the first tick the plugin reports none, and the host takes its whole rectangle

**Provenance:** `arena-camera-report`, `art-pick`

#### `hand-input`

**State:** approximated

**What is shown:** **Against the host:** the hand the HUD draws plays cards (issue #95). Each paint records the cell of every hand card it draws, both panels', in the host's pixels, and the plugin answers the host's `PresentationPlugin.cardCommandAt` with a `CardCommand`: a press on a card selects that side's slot, the selected one too; a release away from the hand after a drag whose ghost has shown plays the card at the battle position drawn under the release, through the camera reported to the host (`host-input`); a release back on the hand, or before the ghost has shown, keeps the selection; a press away from the hand with a card selected plays it there (a tap). With nothing selected, a press away from the hand is the host's, as before. The host carries out every command under its own rules: the card's availability, the elixir, where a side may deploy, the tile's centre; the plugin only asks. The selection the host holds is told back in each `PresentContext`. **The client's rules, read** (`hud-026`, `hud-027`, `hud-030`, `hud-032`, 16.402.20): its card item selects on every press and lets a card go only on a play, another card's selection or a new card, so a second tap keeps it selected, as here; a drag released back on the hand, or before its ghost shows, puts the card back, still selected, as here. **The selected card's raise is the client's:** 17 of its parent's units towards the arena (up the stage for the bottom hand, down it for the top, `hud-033`), run over 0.24 s by the client's move with reach 0.2, overshoot 5 and swing 0.8, and back the same way when let go, timed by the wall clock as the client times it by its frames. **The selected card's frame is the client's** (`hud-035`, `hud-036`, `hud-037`): each hand card is drawn as the client's card display of its next play's form. A base play: its icon centred in `card_item_image`'s `image` box at its width, and over it its base form's frame clip by its rarity (`card_item_frame`, `_legendary` for `Legendary`, `_champion` for `Champion`, from `card_forms.toml`'s `BasicForm`). An evolved play (`CardFrame.evolved`) or a hero play (`CardFrame.hero`): its `EvoForm` or `HeroForm` frame by its rarity (`card_item_frame_evolution`, `_evolution_legendary`, `card_item_frame_hero`, `_hero_legendary`), with the evolved or hero row's icon swapped in for the frame's `card_image_evo` child, at its placement and colour, cut by the frame's `.sc` mask, which the HUD bake keeps and the painter draws through a stencil of its own target. Each frame stopped on label `"1"` while the host holds it selected (the dragged card too), which adds the light border, and on `"0"` else; its display is scaled so `card_item_frame`'s height is the cell's, as the client makes each item with no card and scales it by its measured height. **The cost badge is the client's** (`hud-037`): `card_item_elixir_ingame` at the display's origin in its units, with the card's cost, or `TID_MANA_UNKNOWN` ("?") for a `Mirror` row. **The next card is the client's card display too** (`hud-036`, `hud-037`): the same frame, icon and badge, on `"0"`, at the `nextCard1` box's middle, scaled to the box's height over 1.34 times `card_item_frame`'s, and an arriving card starts from where its display stands there; its progress piece shows nothing in a battle, as the client's (the descriptor's `+4` is 0). **The drag is the client's** (issue #117, from the fork's `pointerMoved`, fork `31173539`): once the held pointer is 15 units from the press the card follows it, keeping its offset times its fade, and its alpha and scale are its fade, `1 - (d / range)^4` from its place towards the deploy line, the arena's near edge (the client's line global is 0 in this build, `hud-032`), hidden at 0, drawn above the other cards in place of its slot's. **The deploy ghost, in part:** once the card has faded out, each unit of the host's `PlacementPreview` stands in its row's 2D art at its creation point, at the client's drag alpha, `SPELL_DRAG_OBJECT_ALPHA` × 0.01 (0.5, `hud-034`), turned towards the other side's King tower as the client's update turns it each frame (`hud-039`), with no bar, until the drag ends, while the host places the play. **The deploy-area overlay is the client's:** for the selected card's side, from its `SideFrame.deployArea` (the tiles the other side's standing towers keep free), each tile it may not deploy on draws `deployArea_base` and the border pieces its eight neighbours on screen call for, by the client's rule; a selected card with `FullLaneDeploy` (Royal Recruits, Goblin Rocket Silo) closes each row it marks across the arena; six tiles at each end of the other side's back row are left out, the client's path outside the Touchdown modes, and the battle core runs only `Ladder`; a tile that opens, as a tower falls, shrinks away over 0.24 s plus 0.04 s for each row from the middle; the whole fades in and out at 6 a second, timed by the wall clock, by the client's show flag, held set for 3 s when a crown tower of the other side falls (a death of a row with both no-deploy sizes not on the viewer's side, or of a `CaptureTower`), card or none, the viewer's side's overlay with no card selected (`hud-034`), and else set for the selected card's row in its next play's form (its evolved row for an evolved play, its hero row for a hero play): set for a card that summons and may not deploy on the other side, cleared for one that may (kept as it was with a `Radius` too, Rage), set for a `SpellAsDeploy` card with a `Projectile`, cleared for `OnlyOwnTroops`, set for a `SpellAsDeploy` card that may not deploy on the other side, cleared else and with no card selected; the HUD bake carries each card's `deploy` columns. **The select sound is the client's** (`hud-033`, `audio-hand`): as the host's selection turns to a new card, its rarity row's `SpellSelectedSound` where it names one (Legendary, Experimental), then `ui_battle_general_select_spell`; the same card again sounds nothing. **A tap on the arena with no card selected shows the client's text** (`hud-033`): a press away from the hand with none selected, released away from it, plays `floater_text` with `TID_NO_SPELL_SELECTED_TAP` ("No card selected") in `0xffff3366` across the stage's middle at the release's y, moved along x to keep within the stage by the client's rule, once at 60 frames a second by the wall clock. The panel's `elixirRequirementBar` stays hidden, as the client hides it in a replay (`hud-elixir`). Unit tests hold the no-card tap, the floater's shift and frame, and the select sounds and their order, as well as the press and release mapping, the drag's start, offset, fade and ghost flag, a drag's play landing on the drawn position for both sides' views, the dragged card's placement, the cell's pixels from the marker's placement, the raise's move, the ghost's sprite and its facing towards the other King tower, and the overlay's marking, back-row ends, full-lane rows, opening timers, fade, pieces and show flag, its hold and the next play's form, with the bake's deploy columns, holds and drag alpha, and the selected frame's label, the icon's place in the card display and the bake's frame by rarity, each form's frame and file, the evolved and hero frames' mask order around `card_image_evo`, the badge's text, a card's form and a hero play's row, the top diamond's form, its cycles' frames and a slot's time since its card arrived; `test_bake_hud.py` holds the bake's mask checks and the diamond's column by rarity

**What is missing:** **Approximated:** the raise's units are Believed to be the panel's, which the renderer draws at the stage's scale (`hud-layout`); the drag's 15 units are the touch's in the client, not identified, and the HUD stage's here; the drag's offset is kept in pixels, the client's in the stage's units applied in the item's (equal if the panel is at the stage's scale, Believed); that no code but the logic globals' loader writes the deploy line's global is Believed (the search covered the functions reaching the globals through `FUN_00f16208`); the ghost units' state, clip and tint are not read, so they stand in their idle art, Believed to hold no buff (a buffed one takes 0.925), and their facing's target, the battle's leader of the other team, is Believed its King tower (`hud-039`); a row's attached units (`SpawnAttach`: Ram Rider's rider, Goblin Giant's Spear Goblins, `hud-039`) are made by the client's ghost and not drawn, as the fork's preview does not list them; the ghost's placement marker (`spell_placement_1x1` to `_4x4`, chosen by a building's tile size, `hud-034`, at the ghost's point for a card that summons, `hud-035`), shown only for a card with no area radius (the card's `+0x180`, read, `hud-039`), the area indicator for one with a radius (its `Indicator*` clips and an area object not read), and the name and level text (`SPELL_DRAG_NAME_Y_POS` from the ghost's point, its `mana` count) are not drawn ([#244](https://github.com/timtruthful/crforge-render/issues/244)); a refused play's ghost (its marker hidden, its units' showing not read), the six special ghost classes (read as the general ghost plus a named row each, their overrides not read, `hud-039`) and a ghost for a unit only the 3D bake draws are not drawn; the hold's run takes the client's other gates on it to hold, and is Believed reached by every death (`FUN_01083990`); the fork's deploy mask is Believed to match the client's marking by the other side's towers' no-deploy sizes, not compared tile by tile; the opening's stagger is counted on the battle's rows, which may run the other way from the client's (one row, 0.04 s); the overlay is drawn over the battle and under the HUD, its place among the arena's layers not read, and its base with its export's placement; a tap on the arena with a card selected plays at its press here, where the client hands the touch to the selected card, which drags from the tap and asks the placement at the release (`hud-033`; `FUN_009d6ffc` is not the tap's play, as it was Believed); what a tap's release on a card sends the battle (a command of kind 1, with no position) is not established. The select sound follows the host's selection, not the item's flag, so it plays one refresh after the press, and only for a card the host takes. The no-card text is drawn without its `shadow` (a scaling grid the HUD bake does not draw), placed by the glyphs drawn where the client measures its text field, over the HUD (its layer not read), gone after its last frame (Believed), with the battle test `FUN_00e360a8` and the HUD's `+0x258` child taken as not holding, and shown as in a live battle: in a replay, whose layout the renderer draws, the client shows none. The ghost's units are read as battle objects made from the card's rows and drawn by the object graphics, and its `spell_placement_text` as the card's name and level (`hud-038`, `hud-039`). **The card display, approximated** (`hud-035`, `hud-036`, `hud-037`): that no child of the item but its frame reaches past it as the hand is set up, and so that the display's size is `card_item_frame`'s height to the cell's, is Believed; that the image box is measured through its child's matrix is Believed; that the client's arrival, from the next display's measured size over the item's, starts at the ratio of the two displays' scales is Believed; that the hand display's flags leave bit 13 clear (so an evolved or hero play takes its form's frame), and that a row's table gives its default card form (`EvoForm` for an evolved row, `HeroForm` for a hero row), are Believed; the hero frames are taken from `sc/ui_card_items.sc`, the only 16.635.3 file holding them, where 16.402.20 makes every frame from one file; the frames' `charge_anim` plays its own timeline, Believed, as no code names it; the badge's number is the fork's `CardFrame.cost`, Believed the row's `ManaCost` the client shows, and the byte global that gates both badges (`DAT_01b47e50`, no write found) is Believed 0; that the hand item's badge sprite stands at the item's origin is Believed; a masked group is drawn into its own target and laid over the HUD normally, so an additive child under a mask would not add over what is beneath (the frames' masked children are normal); **the gold layer of a base play with a star level** (`GoldFrameExportName`, when the display's `+0x18`, Believed the star level, is 1 or more; never for an evolved or hero play) is not drawn, as no source tells a star level: neither the battle core nor a replay's deck entries hold one ([#215](https://github.com/timtruthful/crforge-render/issues/215)); **the battle top diamond** (`hud-038`) is drawn by its slot's form as the client's displays add it (both set flag bit 9), with the evolution cycles by the fork's `CardFrame.evolutionCount` and `evolutionNeed`, but a card in both an evolution slot and the hero slot draws none, as the fork tells its need as 0 there ([#239](https://github.com/timtruthful/crforge-render/issues/239)); the fork's count is Believed the client's counter; a card in its slot since before the run's first frame stands its cycles filled, where the client plays its newest as the card arrives; `evo_glow` is drawn on the battle's clock, Believed to play its own timeline; the frame and badge of a card that cannot be played are drawn undimmed. **Limits:** only the hand's four cells take a press; a press elsewhere on a panel, such as on its elixir bar, is the host's, which with a card selected plays it on the tile under the pixel when that tile is on the arena (on a plain tile map, where the panels cover the arena's ends). The cells are from the last painted refresh, so like the camera they are one refresh behind a change, and during the raise a press hits the card's place, not where it is drawn; the ghost's flag is from the last refresh too, so a release in the refresh the card fades out does not yet play. The ghost follows the host's placement preview, worked out from the tile under the pointer, which the host computes against the battle as it stands, a few ticks before the play runs. That the painter records each cell from the `cardArea` marker it draws with, draws the raise, the dragged card, the ghost, the overlay and the masked frames, needs a GL context and is not unit tested; the masked frames are shown in stills. No live click or drag was tried: the mapping is unit tested only, and no validation drives the viewer's input

**Provenance:** `hud-025`, `hud-026`, `hud-027`, `hud-030`, `hud-032`, `hud-033`, `hud-034`, `hud-035`, `hud-036`, `hud-037`, `hud-038`, `hud-039`, `host-input`

#### `stand-in-arena`

**State:** placeholder

**What is shown:** An arena of any size but 18,000 by 32,000, such as `RosterSheet`'s, shows the checked stand-in ground with the host's rectangle as the camera, and its towers as squares

**What is missing:** The location's art is laid out for the standard arena only, so there is no layout for another size

**Provenance:** `arena-camera`

#### `z-order`

**State:** approximated

**What is shown:** Ground, ruins, ground effects, then decos with what walks by depth, then what flies, then `Above` parts, then health bars. A character the battle tells as carried (`EntityFrame.carrierId`) is sorted at the end of its chain of carriers, its depth and whether it flies, as 16.402.20 gives each part of a carried character its holder's sort key (`FUN_00951b84`; [findings](../findings/unit-art-scale.md#a-carried-character-sorts-with-its-holder-known-code-drawn-issue-75))

**What is missing:** W-05 found 14 fixed layers and left the base sort key as a tracked gap. **Known (code, #75):** a sub-layer sorts its children by a key each gfx part sets in its place function: the screen height of its ground point plus the part's own offset, a free flyer's raised by 4 × a client float; the renderer's depth by the arena's `y` orders the same way for the ground point, but its every-flyer-over-every-walker stand-in, its tie rule (lower id first, so a rider over its carrier) and the parts' offsets are not the client's, and the float, the parts' offsets and the client's tie order were not read. Within a group, parts keep their entity's order. `SortValue` is not read. All 278 of this location's decos are on the `Object` layer, and the bake refuses any on another, as nothing paints those

**Provenance:** `w22-placeholders`, `roster-area-effects`, `arena-layers`

#### `emotes`

**State:** tracked-gap

**What is shown:** Nothing

**What is missing:** Out of this slice, and on the map

**Provenance:** none yet

#### `audio`

**State:** tracked-gap

**What is shown:** Real samples on the tick clock, for the moments established

**What is missing:** Its own list: [`audio.md`](audio.md). Shots, impacts, hits, deaths, area, held and buff effects, and looping sounds sound by the effects read's rules; a kamikaze's end, a jump's landing and a spawner's leave at its limit by the client's. A spell's cast, a dash's start and landing, and a charge are silent, and no FMOD mix runs

**Provenance:** `audio-001`

### The HUD

Provenance ids are in [`../provenance/hud.md`](../provenance/hud.md), and the reads behind them in [`../findings/hud.md`](../findings/hud.md). Client rules are from 16.402.20 code, applied to 16.635 data.

#### `hud-values`

**State:** matched

**What is matched:** **Against the sim:** clock, overtime, elixir rate, elixir, crowns, hand, each card's `available`, next card and each entity's level are the frame's own values, unchanged. The battle with the plugin equals the battle alone on every tick

**What is not, and what is missing:** Only the traces run. The API's other values, such as abilities, evolution state and the next-card cooldown, drive nothing yet

**Provenance:** `hud-001`, `hud-008`, `hud-015`

#### `hud-art`

**State:** tracked-gap

**What is matched:** Clips, frames, shapes and matrices come from `sc/ui.sc` and its atlases, unchanged

**What is not, and what is missing:** Pixel accuracy of the ASTC decode has no reference, as for the roster

**Provenance:** `hud-001`

#### `hud-layout`

**State:** approximated

**What is matched:** The replay layout and the clips' anchors, by the client's rule. `sc/ui.sc`'s own placements inside each clip

**What is not, and what is missing:** **The arena's framing is the client's replay framing** (`hud-020`, code 16.402.20): on the standard arena the view's height shows `REPLAY_BACKGROUND_Y_SIZE` (1200) art units, from `REPLAY_BACKGROUND_Y_OFFSET` (250) above the arena's far edge, with the arena centred across; the panels lie over the margins this leaves. That the battle layer's parent sits at the stage's centre, which the arithmetic needs, is Believed. **The stage's size is the client's** (`hud-031`, code 16.402.20): the view's pixels over `min(h / w, 1.77) × w / 1024`, so 1024 units high, or 1024 / 1.77 (578.5) wide on a view taller than 1.77, in whole units: at 9:16, 578 by 1028. At 9:16 the top panel reaches 14.7 percent of the height and the arena's far edge is 20.8 percent down. **Approximated:** the client takes the screen less its insets, none of them identified, and the host's rectangle has none. Which screen global is the width, and that the layer holding the battle HUD is at the stage's scale, are Believed. With no location the arena keeps the host's whole rectangle, and on a plain tile map, at 9:16, the panels cover about 4.70 tiles at the top and 4.91 at the bottom. On the standard arena the panels lie over the framing's margins first: at 720 by 1280 the arena is drawn at about pixels x 72 to 648 and, counting rows from the top, y 267 to 1086. The plugin reports that camera, so the host's clicks and hovers map to what is drawn (`host-input`). The client's other framings, outside a replay and behind an unidentified settings flag, are not used

**Provenance:** `hud-006`, `hud-007`, `hud-020`, `hud-031`

#### `tower-bars-under-panels`

**State:** approximated

**What is matched:** **A tower's bar is placed by the client's rule** (`hud-021`, code 16.402.20, data and art 16.635.3): at its anchor plus `HealthBarOffsetY` and `HealthBarOffsetYBlue` for the view's bottom side or `HealthBarOffsetYRed` for the other, in clip units down the screen. The anchor is the top of the bounds of the clip its side shows, rounded up, for a tower whose row names an `AttachedCharacter` (the princess towers, `TowerPrincess`), and its place for one that names none (`KingTower`): the client fills that clip only when the row's attached character is set. On this data: own King 170 down from its place (below the arena's near edge), far King 30 up (on its own art), own princess tower 3 up, far princess tower 77 up. With the replay framing (`hud-layout`), at 9:16 and the client's stage size (`hud-031`), the far King's bar is about 24 percent of the height below the top and the top panel reaches 14.7 percent, so the bar is clear of it; the own King's bar is about 93 percent down

**What is not, and what is missing:** **Believed:** that the character table's lookup gives no row for an empty `AttachedCharacter` (not read; every reader read tests the pointer for null). **Two other branches of the same code, identified (#67):** a tower with no player (index 100) reads the row's `BlueTopExportName`. **Known** for the three paths that place the starting towers and the constant-100 callers read: the client places each starting tower with its player's index (0 or 1) and gives 100 only to a tilemap object whose row sets `NeutralObject`, which no tower row does on 16.635.3. **Believed** overall that it does not apply to a replay's towers: the setter's other callers with a computed index were not each read, and one could move a tower to 100 (open). A tower skin set's names replace the clip of the princess towers and tower troops (`IsSummonerTower`) but never move the King's bar (`IsSummoner`). The `Default` and `Flood` sets give the same clip (a set answers by the row's `SkinType`, **Known**, `hud-028`); no game mode crforge plays names a `SkinSet`, and `Arena1` names no fixed set. **The client takes a replay's player's set** (`hud-028`): `hbd[i].sk.ats`, rerolled as the player is set from the player's `ss` list, or to `Default` when `ss` is empty, when `os` holds the pick. A player whose set is then not `Default` has princess bars on that set's clip and that set's art; a chronos set's names are built in code (`princesstower_blue`, `princesstower_red` and the rest, in the set's own file). **Followed since `hud-029`:** the fork passes each player's set data, and the renderer anchors a princess tower's bar on its side's set's base clip and draws the set's art (`tower-skins`, issue #81). **Not established:** which entry of an `ss` list of more than one the client takes (the draw's random is seeded from `rndSeed`; whether anything draws from it first was not read); a side whose set depends on it keeps the default clip. **Not followed:** the client puts the bar in the building's node, so at the battle layer's scale; the renderer draws it at the HUD's. A 3D model's projected point, which replaces the sprite's on the client, does not arise: towers are drawn in 2D. Only the 1v1 offsets are used. **Not compared:** whether the bars clear the panels was worked out for a view with no insets (`hud-layout`); the own side's bars against the bottom panel were not checked, and the own King's falls where the bottom panel lies. No render was made in this change; the staging validations that followed rendered it in every scene gate. Nothing is compared with a real replay

**Provenance:** `arena-camera`, `hud-006`, `tower-bar-offsets`, `hud-020`, `hud-021`, `hud-028`, `hud-029`, `tower-skins`

#### `hud-side`

**State:** approximated

**What is matched:** The view's bottom side takes the bottom panel, crowns and colours

**What is not, and what is missing:** **Believed** for a turned view: the client's rule was read for side 0 at the bottom

**Provenance:** `hud-006`

#### `hud-clock`

**State:** approximated

**What is matched:** `M:SS` from the frame's `sectionLeftMs`, rounded up, with the client's format. Moving into overtime, the normal clip plays `out_start` to `out_end` while the overtime clip plays `in_start` to `in_end`, and the overtime clip's multiplier plays from its first frame, by the client's rule

**What is not, and what is missing:** The move's clock counts from the first frame this run saw in overtime, so it is wrong after a step back (`step-back-history`). The screen banners are under `hud-banners`

**Provenance:** `hud-008`, `hud-016`, `hud-017`

#### `hud-banners`

**State:** approximated

**What is matched:** `print_60secondsLeft_overtime` and `print_30secondsLeft` as the clock crosses 60 and 30 seconds left within a section, and `print_elixir_speed` ("X2 Elixir", "X3 Elixir") on a new rate once the banner before it has played out, one at a time, by the client's rule

**What is not, and what is missing:** **Placement is partly chosen:** all three sit at the stage's middle, centred along x on what they draw, at scale 1. The client puts the first two at the arena's middle with a scale not read, and the rate banner's placement was not found. The 60 seconds' banner assumes the timeline flag that stops it is unset, as `SectionFlags` is on `Default`. The banners' clock counts from frames this run saw (`step-back-history`). **Alpha:** the client draws its banners at `BATTLE_HUD_TRANSPERANCY_PERCENT` (50) percent when the battle shown is not the local player's own (`hud-022`); the renderer draws them opaque, since whose battle a replay is, against a local player, has no meaning here. **Not drawn:** `print_extra_time`, whose segment and placement were not found, `print_endTimer` (the final count), whose threshold was not resolved, and `print_tiebreaker`

**Provenance:** `hud-018`, `hud-019`, `hud-022`

#### `hud-multiplier`

**State:** approximated

**What is matched:** `x2` and `x3` on `elixirRegen`, hidden at 1x, by the client's rule, running once from the change

**What is not, and what is missing:** The clip's clock restarts from the frames this run saw, so it is wrong after a step back until the rate next changes (`step-back-history`). The rate value is taken as the API's multiple times 10, which holds for this data's rows

**Provenance:** `hud-008`

#### `hud-elixir`

**State:** approximated

**What is matched:** The bar's geometry, its motion and the whole number by the client's rule (#97). The body steps to each whole number over 0.255 s, running past it by a fifth of a step and swinging back to rest, while the `ghost` under it follows the elixir in hundredths. The number stretches while the body moves. `bar_tip` plays once at each change of the whole elixir, at that number's place. `bar_flow` plays while the bar is full. `elixirRequirementBar` is hidden, as in the client's replay

**What is not, and what is missing:** **Code 16.402.20, art 16.635.3.** `d1` to `d9` at tenths of the bar is **Believed**. **Believed:** that the API's `wholeElixir` is the client's whole elixir, which subtracts a value not read; that `bar_flow` loops once played; that the number's two scale calls are its x and y scales. **Timing is the battle's:** the move runs on the tick's age plus the refresh's share of a tick, where the client runs it on its frame time, and it starts at the change's tick, a frame before the client's. **The ages count from frames this run saw,** so they are wrong after a step back (`step-back-history`), and a run's first frame is settled, as where the client's stored whole elixir starts was not read. **Not followed:** the client shows the body and `ghost` only while a player field at `0x2fc` is above 0, not identified; they are always drawn. A gain of more than 1 elixir at once plays `bar_refund` and another clip in the client's own-player panel, neither in the replay's export. `elixir_warning`, which the client plays as the bar fills, is not drawn. Nothing is compared with a real replay's frames

**Provenance:** `hud-010`, `hud-013`, `hud-023`

#### `hud-hand`

**State:** approximated

**What is matched:** The four slots' and next card's icons, from each row's `IconFile` (an evolved or hero play's from that row's), and each slot's and the next card's cost badge. The cards' centres at 1/8, 3/8, 5/8 and 7/8 of the `cardArea` box, as the client places them

**What is not, and what is missing:** **Size is chosen for a card with no frame** (one the bake has no frame or image box for): its icon fits its box, and its badge takes a chosen size and spot; a hand card's display and the next card's take the client's scale to their box's height, and the badge the display's place (`hand-input`, `hud-036`, `hud-037`). The scene text records a card's name, not its form, badge or top diamond, so the hash gates hold none of them; each card's battle top diamond is drawn over its display (`hand-input`, `hud-038`). **An unplayable card's look is chosen:** from `CardFrame.available`, a hand card's icon draws at half brightness, its badge undimmed. The scene text does not record it, so the hash gate does not hold the dim. **The selected card's raise and frame are the client's** (`hand-input`): a hand card is drawn as its card display, its icon in the display's image box under its rarity's frame clip, sized so `card_item_frame` fills the cell's height (`hud-035`, `hud-036`), where before the icon was fitted to the cell; the next card is drawn as its card display too, 1.34 times smaller against its box. **A card's arrival in its slot is the client's** (`hud-033`): from the tick a slot's card changes to another, over 0.375 s, it moves from the next card's place and size, its centre's x by the client's move with reach 1/3, overshoot 20 and swing 2/3, its centre's y and its size over the first quarter, drawn above the next card; the scene text records it while it runs, and `card_fly_in` sounds on that tick (`audio-hand`). Approximated: the start and end sizes are the card displays' as the renderer draws them, Believed the client's ratio of the next display's measured size over the item's; the overshoot's units are the panel's, Believed the stage's; the card is drawn above the next card only, not above the panel's later children. The hand's staggered appearance at the start (delays of `0.6 + 0.18 i` s, read, but whether they apply was not established) is not shown. `CardFrame.level` is unused. 2 rows name an icon their file does not hold, see `hud-manifest.json`

**Provenance:** `hud-012`, `hud-014`, `hud-019`, `hud-025`, `hud-027`, `hud-033`, `hud-035`, `hud-036`, `hud-037`, `hud-038`

#### `hud-crowns`

**State:** approximated

**What is matched:** The count from the frame's crowns, in `HUD_rightMiddle`

**What is not, and what is missing:** The star's flight and the count's change on arrival (`event-emission.md`) are not played, so the count changes on the sim's tick. `starPlayer` and `starEnemy` hold frame 0. Cheer buttons are left out

**Provenance:** `hud-001`

#### `hud-text`

**State:** approximated

**What is matched:** Each field in the font it names: `Supercell-Magic` and `SC CCBackBeat`, the shipped fonts of those names. Size, colours, outline colour and box are the field's. Labels from `texts.csv`, English

**What is not, and what is missing:** Glyphs are baked with Pillow's FreeType at one size and scaled. **The outline's width is chosen,** and vertical centring and the style bytes' meanings are **Believed**. The client's rasterizer was not read. No field drawn today names `SC CCBackBeat`, since `clan` stands empty (`hud-names`). Other languages and fonts are not baked: a reached field naming another font stays empty, and is listed in `hud-manifest.json`'s `gaps`

**Provenance:** `hud-003`, `hud-004`, `hud-005`

#### `hud-names`

**State:** tracked-gap

**What is matched:** **The level badge is drawn:** a unit's or tower's bar shows `EntityFrame.level` in its `level` field, by the client's rule, and stays empty for a frame with no level. Player and clan names and `clan_icon` stand empty

**What is not, and what is missing:** A replay's file names each side (`avatar0.name`, `avatar1.name`; the committed traces hold `Side 0` and `Side 1`) and no clan, but the presentation API passes neither to a plugin (`BattleStart` holds the arena's size and the tick), so none is drawn and the gap is the API's. The client restyles the badge in gold when a field of the entity is above 0; that field was not identified, nor is it in the API, so the badge is never gold

**Provenance:** `hud-001`, `hud-015`

#### `hud-gaps`

**State:** approximated

**What is matched:** Stand-ins of the same size, in real clips

**What is not, and what is missing:** A king tower takes its own row, `Summoner` (`hud-038`), whose mask the HUD bake keeps; its 62-frame intro, which slides the bar in under its mask, is drawn from the King's wake, frame 0 before it (`hud-039`). Against `Tower`'s stand-in it is a different clip: no `crown`, the bar under a mask, `level` and `hpNumber` placed apart. Evolved, shield, segmented and `ClanBoatDefense` rows fall back to Small, Medium or High. A CHARACTER or BUILDING row with no `HealthBar` takes the client's row by `MinimumHitpointValue` (`hud-039`; `High` above 150 hit points, `Medium` from 76, else `Small`), resolved in the HUD bake; a name not in the table (`_EV1`, three rows) takes Medium, as the client's search for it (`FUN_01532580`) was not read. A character whose starting client actions add `healthbars.toml` parts shows them on the client, and its csv row here ([#245](https://github.com/timtruthful/crforge-render/issues/245)). Shields are not shown. Which of a row's clips shows undamaged is inferred from its column names. **Hidden and deploying units follow the same rule:** damaged, or a tower, shows its bar; undamaged shows the number clip for the enemy and nothing for the bottom side. All are opaque, and the client's rule for these states was not read

**Provenance:** `hud-002`, `hud-011`, `hud-038`, `hud-039`

### The presentation path

#### `sim-parity` (W-20 gate 1)

**State:** matched

**What holds:** **Against the sim:** on tick 0 and every step of every committed trace, the battle with presentation attached and the same battle alone give byte-identical lines of crforge's conformance observation (schema `native-battle-smoke.v2`: tick, RNG state, match end, entities, sides, stop) and stop on the same step. With the plugin itself, painting, in the scene and cue gates a PR touches and in the full validation; with the host's tick path and no plugin on every PR ([gates](gates.md))

**What is missing:** Only the schema's fields and only the committed traces, not crforge's conformance suite. The unit tests do not attach the plugin; a PR does only in the gates it touches ([gates](gates.md#what-remains-unproven)). Before `w20-gates` the render gates compared ids, names, positions, hit points and states after each step; the plugin-attached gate in the conformance-observation form held in every render gate of the staging validation of 2026-11-14

**Provenance:** `w20-gates`, `w22-gates`, `roster-gates`

#### `sim-determinism` (W-20 gate 2, simulation)

**State:** matched

**What holds:** Every committed trace's simulation trace hashes the same on two plays in one JVM (every PR) and in two fresh JVMs (`validate.sh sim`: a PR that touches a trace or the battle gate, and the full validation)

**What is missing:** One machine and one JDK. No hash is committed, so a change across machines would not be seen

**Provenance:** `w20-gates`

#### `scene-determinism` (W-20 gate 2, presentation)

**State:** matched

**What holds:** The per-refresh scene text hashes to the committed values across fresh JVMs, one file beside the traces per run ([`traces/`](../../traces/)), held by each PR for the gates it touches and by the full validation for all. Between full validations a hash a PR moved without touching can be outdated on `main`, named on [#175](https://github.com/timtruthful/crforge-render/issues/175). Audio has its own gate, [`audio-cue-determinism`](audio.md)

**What is missing:** Only these traces, the bottom side 0 and the harness's fixed refresh schedule. The scene text is what the plugin decides to draw, not the GL calls. The sweep's hashes are one file per battle in `traces/sweep.scenes/` (`sweep-pixels`)

**Provenance:** `w22-gates`, `roster-gates`, `w20-gates`, `sweep-pixels`, `sweep-files`

#### `pixel-determinism` (W-20 gate 3)

**State:** tracked-gap

**What holds:** Runs on one machine gave identical pixels on software GL (llvmpipe). The deploy-area overlay's fades and hold, a hand card's raise and the no-card floater are timed by the offline run's fixed clock, 50 ms a tick, not the wall clock; until `sweep-pixels` they read the wall clock, and two `rosterSweep` runs on the same commit gave different pixel hashes with the same scenes

**What is missing:** Reported, not held to a value: it depends on the driver. No GPU was tried

**Provenance:** `w22-gates`, `roster-gates`, `sweep-pixels`

#### `interpolation`

**State:** approximated

**What holds:** Both ends are true tick states, and position alone tweens; clip frames hold (W-13). So the screen runs up to one tick behind the latest tick

**What is missing:** Applies to every position, so a teleport or a jump slides over one tick. The roster's traces hold some

**Provenance:** `w22-interpolation`

#### `sub-tick-time`

**State:** tracked-gap

**What holds:** An offline run sets the share of the tick itself, and the time of its timed fades from the ticks and that share, so it is deterministic (`sweep-pixels`)

**What is missing:** `present` carries no time, so a window measures wall time against 50 ms, and times the overlay's fades and a card's raise by the wall clock. That is not a pure function of the trace, and it is wrong at any speed but 1x. The API needs a share-of-tick value on `PresentContext` or an equivalent

**Provenance:** `w22-interpolation`

#### `step-back-history`

**State:** tracked-gap

**What holds:** Clips and facing start again at a new `battleStarted`

**What is missing:** The host does not tell the ticks it ran to get there, so after a step back the attack phase, the run phase and the facing history are wrong until the unit's state next changes. Ruins of towers lost before the step are gone, and a King already awake runs its activation again

**Provenance:** `w22-interpolation`

#### `window-pixels`

**State:** unknown

**What holds:** In crforge's replay viewer the plugin is found, draws and never falls back ([log check only](../findings/roster-2d.md#what-was-run))

**What is missing:** The window's pixels were not captured. Every image here comes from the offscreen harness

**Provenance:** `w22-gates`, `roster-gates`

#### `version-lock`

**State:** tracked-gap

**What holds:** The bake refuses a package whose source hashes are not the lock's

**What is missing:** The plugin cannot check at run time: `BattleStart` names no data version

**Provenance:** `roster-bake`

#### `committed-assets`

**State:** tracked-gap

**What holds:** The baked art, effects, HUD, 3D actors and sound are committed under `plugin/baked/` and `audio/baked/` via git-lfs, and crforge's tables under `tables/`; the plugin, the viewer and the harness load those by default, so a clone needs no raw package, Python or decoder (README, "Assets"). `committed.py check` holds the roster, HUD, effects and sound folders to their entries in `tools/migration/outputs/` file by file, and the rehearsal (`rehearse.py`, in the full validation and for a bake a PR moves) holds the bakes to reproduce it

**What is missing:** The 3D bake's committed folder is held to no baseline (`3d-migration`): nothing checks that it is what the 3D bake reproduces today, beyond the bake run that wrote it. Each clone downloads every LFS object of the checked-out version (1.39 GiB, 1,864 files, for 16.635.3, with the 214 sound files, 92 MB, that issue #116 added), counted against the GitHub account's LFS bandwidth

**Provenance:** `roster-bake`

#### `plugin-file`

**State:** tracked-gap

**What holds:** **The downloadable plugin file** (issue #68, [`release.md`](../release.md)): `:plugin:pluginJar` builds one jar, `crforge-render-plugin-<version>.jar`, of the plugin's and the sound module's classes and every committed baked file (1,319 for 16.635.3, 1.27 GB stored, when measured for issue #68; the committed files are now 1,864, 1.49 GB, and the jar was not rebuilt to count them), declaring in its manifest the presentation API version of the fork it is compiled against (`Crforge-Presentation-Api`, 1.0) and the data version of its art and sound. Under crforge's `--plugin <jar>` the jar is a class loader below crforge's, so the sound reads through the plugin's own loader (`OwnResource`), not libGDX's classpath handle, which does not see the jar. **Run on this machine** (Linux, WSL2, 2026-11-13, fork `f3e0ae79`, software GL on an Xvfb display): `:desktop:run -Pcrforge.assetSource=cdn --args="--plugin <jar> --replay examples/replays/ladder.json"` took the jar (`Presentation plugin: crforge-render`) and the replay viewer drew the battle to its end with the plugin's art, one screen captured and looked at; the same jar with its manifest set to API 2.0 was refused, naming the jar and the versions, with exit code 4. With no window, the jar under a child class loader read a committed WAV byte for byte and the sound manifest through `OwnResource`, where libGDX's own classpath handle found nothing

**What is missing:** **Not run on Windows** from a fresh clone of crforge and the downloaded file (issue #68). **No sound heard:** this machine opened no audio device, so the viewer played silent; only the read path was checked. **Released** as [v0.1.0](https://github.com/timtruthful/crforge-render/releases/tag/v0.1.0) (2026-11-14, built from `79369d8` against fork `f26a1ed0`, API 1.1, 1,495,707,809 bytes), which the fork at `f26a1ed0` loaded on this machine with `--plugin` and whose API set to 2.0 it refused; the relative replay path above is read from `desktop/` and fails, so the run used an absolute one. Nothing checks the jar's data version against the tables crforge opens (`version-lock`). **The API version's minor is raised by hand** in the fork: fork `f3e0ae79` added `BattleStart.towerSkins` and kept the API at 1.0, so a plugin that used it would declare 1.0, a crforge at `686bc1d2` (the first with `--plugin`) would take it, and the call would fail at run time; this plugin does not use it yet. The debug screen with the plugin and the run's memory were not tried

**Provenance:** [`release.md`](../release.md)

### Version moves

The runbook is [`../migration.md`](../migration.md), and the rehearsal's results are [`../findings/version-rehearsal.md`](../findings/version-rehearsal.md).

#### `version-move`

**State:** tracked-gap

**What holds:** **The first real move, 16.635.3 → 17.456.261206, was made by the runbook** (2026-12-03, [`../findings/version-move-17456.md`](../findings/version-move-17456.md)): the package assembled from the CDN, the tables built by the fork, new locks from one run of each bake, the lock and output diffs reviewed, the ledger's 157 reached entries re-checked (`move-recheck`), the traces and gates written again, and the old version tagged `v16.635.3`. What it changed is recorded row by row in [`../versions/16.635.3-to-17.456.261206.md`](../versions/16.635.3-to-17.456.261206.md). Before it, 16.635.3 was rehearsed onto itself

**What is missing:** Client 17.456's code is not read: every rule read from `libg` is 16.402.20's, approximated for the new client (`move-client-code`). What the move left as tracked gaps: the first-attack slots (`3d-first-attack`), the new cards (`new-cards-17456`), the Merge Maiden's bar parts (`health-bar`) and the evolved Electro Giant's pulse shrink (`placement-scale`)

**Provenance:** `rehearsal-run`, `move-recheck`, `move-cdn-package`

#### `new-cards-17456`

**State:** tracked-gap

**What is matched:** Nothing is claimed for them. The forms new in data 17.456.261206, the Barbarian King (a champion card, `BarbarianKing`) and the Archer Queen's evolution (`ArcherQueen_EV1`), are left out of the roster sweep's choice of decks (`WriteRosterTraces.NEW_FORMS`), so no committed trace plays them, and the Archer Queen plays in a plain slot as before

**What is not, and what is missing:** The captain chose to ignore new cards for now ([#251](https://github.com/timtruthful/crforge-render/issues/251)). The bakes take whatever their form pools reach, so their 2D, HUD and sound art may be baked, but none of it is looked at or held by a trace: their art, their 3D forms (both have 3D rows: `sc/chr_barbarian_king.sc` and `ac_ruler_barbarian_king*.sc`, `sc/chr_archerqueen_evolution.sc`, `vfx_archerqueen_evo_*`), their abilities and their sound are unreviewed. Also new in 17.456 and not reviewed: the new arena, tower-skin and lobby art ([findings](../findings/version-move-17456.md#not-changed-by-this-move-and-tracked))

**Provenance:** `move-new-cards`

#### `output-baseline`

**State:** tracked-gap

**What holds:** The full validation (`tools/validate/validate.sh full`) holds the roster, HUD, effects and sound bakes to their entries in `tools/migration/outputs/` file by file (`rehearse.py --refresh`): a bake whose scripts, lock and pinned modules are unchanged must reproduce it, and one whose scripts or lock changed has its entry rewritten there, for review, as the scene hashes are. Unit-tested on its rules

**What is missing:** Run in the staging validation of 2026-11-14: all four bakes identical to the baseline. All four entries were rewritten on 2026-11-12 from the bakes whose output is now committed (`committed-assets`), after two full rehearsal runs gave the same trees (roster `9633cb93`, HUD `61d1e81e`, effects `ece3dca1`, sound `827ad087`), so a validation with unchanged bakes must reproduce them. The 3D bake is not held (`3d-migration`). A refresh is not confirmed by a second run, as a scene hash is; the next validation holds it

**Provenance:** `rehearsal-baseline`, `rehearsal-baseline-hold`, `baseline-files`

#### `version-constants`

**State:** matched

**What holds:** **Against the repository:** `version.properties` names the data version, its content sha, the package and the split once. The build, the plugin and the sound module (a generated `GameVersion`), the harness, the bakes, `run.sh` and `tools/validate/validate.sh` read it, and every lock, `hud.lock.json` and `audio.lock.json` among them, names `dataVersion`. The readers are unit-tested, and `git grep -E '16\.635|160635007|split_3'` outside the docs, traces, locks and tests found none in code at this change

**What is missing:** The docs, the traces, the locks and test fixtures name the version on purpose. `runWindow` still passes crforge the tables' folder name as its data version, now held to `build.properties` by `tables-pin`

**Provenance:** `rehearsal-version-file`

#### `tables-pin`

**State:** matched

**What holds:** **Against `build.properties`:** `:harness:checkPins` runs before `:harness:test` and every harness task, and refuses tables whose `data_version` or `content_sha` is not `version.properties`', and a fork whose `crforge-data.lock` does not list the data version among `compatible`. The full validation checks both too

**What is missing:** `client_version` (17.456.261206; on 16.635.3 it was 16.635.1, crforge's label for the content set) is not compared. With no tables at the folder, the check says nothing of them, and the tests skip

**Provenance:** `rehearsal-pins`

#### `package-identity`

**State:** matched

**What holds:** **Against VM-08:** `pins.py check --xapk` reproduces `dacb419a…` from `clash-royale-cdn-17.456.261206.xapk`, after holding all 12,631 files its listing names to their SHA-1. The package is assembled from the CDN (`cdn_package.py`, `move-cdn-package`), each file checked by its listed SHA-1 as it is fetched. The full validation runs it first. On 16.635.3 it reproduced `dae6c6cc…` from the client's own package, 11,466 files

**What is missing:** How `.assetdbhash` is computed is Unknown, so the database's place in the CDN-form sha is taken on trust; the database is pinned by its own SHA-256 instead (`client-files-pin`). The CDN serves the database as an `scdb` container, which the assembly unpacks; that the client's own package holds the same SQLite is Believed (VM-08's equality on 16.635.3)

**Provenance:** `rehearsal-package-identity`

#### `client-files-pin`

**State:** tracked-gap

**What holds:** **Against the package:** `tools/migration/package.lock.json` holds the files under `assets/` that no listing vouches for and `assets.scdb`, and `pins.py check --xapk` holds a package to it in the full validation. On 17.456.261206 that is two files, `.assetdbhash` and `fingerprint.json`, and the database: a package assembled from the CDN has no client-bound files. On 16.635.3, from the client's package, it was 145 (VM-12's 139 `.shader`, `settings.csv`, `level/starting_home.json`, `version.number`, and the listing's own three)

**What is missing:** No bake reads a client-bound file yet. A bake that does needs the client's own package, or a lock of its own sources, as the others have. The client's shaders, `settings.csv`, `level/starting_home.json`, `version.number` and `build.tag` of 17.456.261206 were not read, as no client package of it is held. So what the plugin ports from the 16.635 shaders (`blend-modes`, `shadow`, `river-water`, `3d-shading`, `3d-effect-materials`) is not re-checked on 17.456.261206, and a changed shader would not show in any diff

**Provenance:** `rehearsal-client-files`

#### `scdb-row-diff`

**State:** matched

**What holds:** **Against VM-10:** `ledger.py scdb` on the CDN's 16.635.3 and 16.635.8 databases gives VM-10's 1 changed asset, 2 added rows and 1 `meta.data` change, each joined to the entries whose source lines name its row. On the package's database and the CDN's 16.635.3 container it finds the 16,847 rows equal (VM-07)

**What is missing:** The container's XXH3 hash is not checked (crforge's tables check it). An entry reaches a row only by its path in backticks on a line that names the database; one naming rows by type alone (`AssetASMData`) is listed with the entries that cite the database as a whole. Not run on 16.402.22 → 16.635.3

**Provenance:** `rehearsal-scdb-rows`

#### `ledger-reach`

**State:** approximated

**What holds:** Every one of the 861 files the locks hold is cited by at least one entry (2026-11-11). Matching is by path text, loose on purpose, so it over-reports

**What is missing:** 106 of 230 entries cite no game file, only code, prose or database rows, and no file diff reaches them; the row diff reaches 2 of those by their `assets.scdb` rows, leaving 104 that `ledger.py index` lists. Entry `version:` lines are prose, so the tool prints them and cannot update them

**Provenance:** `rehearsal-ledger`, `rehearsal-scdb-rows`
