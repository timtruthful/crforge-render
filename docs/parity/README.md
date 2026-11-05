# Parity and known gaps

The living list of what the renderer shows against what the real game shows: one entry per subject. A gap that is known and listed here is acceptable; one that is silently approximated is not (`vision.md`, principle 4).

**Parity is not met.** The 2D roster now draws real art from the battle's ticks, but nothing has been compared with the real game, and effects, arena, HUD, audio and 3D forms are absent rather than matched. Per form and row: [`roster-2d.md`](roster-2d.md).

## States

| State | Meaning |
|---|---|
| `matched` | Agrees with its stated reference. The entry names that reference |
| `tracked-gap` | Known, documented, not yet matched |
| `approximated` | A deliberate stand-in for the real behaviour, in the right place on screen |
| `placeholder` | A visible stand-in that does not try to look like the game |
| `unknown` | Open. Must become one of the others before parity can be called met |

No entry can be `matched` against the real client yet: no real-client recording exists (W-07 and W-08 are parked). So `matched` below always means "matches the simulation" or "matches the asset file", never "matches the game on screen".

## Entries

Game version for all entries: data 16.635.3, client 16.635.7. Provenance ids are in [`../provenance/w22-first-slice.md`](../provenance/w22-first-slice.md) (`w22-`) and [`../provenance/w22-roster.md`](../provenance/w22-roster.md) (`roster-`).

### The roster's units

Each applies to every row unless it says otherwise. The Archer's 8-of-8 alignment below is the one timing measured against the sim on a named trace.

| Subject | State | What is matched | What is not, and what is missing | Provenance |
|---|---|---|---|---|
| `roster-art` | tracked-gap | Clips, frames, shapes, matrices and colours come from each row's `.sc` and atlases, unchanged. All 162 2D forms' rows are baked, and each draws its own art alone, not a stand-in ([`roster-2d.md`](roster-2d.md)) | Pixel accuracy of the ASTC decode has no reference decoder. Linear filtering and straight alpha were chosen by eye; the client's were not read | `roster-bake` |
| `attack-clip-phase` | approximated | **Against the sim:** the clip shows `action_frame` on the tick each arrow appears, against a shooter on the arrow's own side, on the committed duel ([`alignment.txt`](../renders/w22-first-slice/alignment.txt)). Rule from W-05. Rows with another label use `action_frame1`; rows with neither loop | Measured on the Archer only. The rule was read on a 16.402.20 `libg`. The timer behind it is derived, see `attack-timer` | `w22-attack-clip` |
| `attack-timer` | approximated | Holds for a unit that starts attacking afresh, and repeats at `HitSpeed` | The API does not expose the sim's attack timer, so it is derived from when `ATTACKING` began. A retarget keeps or rebases the sim's timer, leaving `ATTACKING` and returning restarts the derived one, and a buff that changes attack speed is not seen. Needs the API's deferred attack timer field | `w22-attack-clip` |
| `attack-sequences` | tracked-gap | `attack1` always | 14 rows have `attack2`, 4 have `attack3`. `AttackStateCount`, `VisualHitSpeed` and the sequence index need the API's deferred field. `attacking1` is not selected | `roster-clips` |
| `run-clip-phase` | approximated | The clip's own rate on the tick clock, rounded down, from a per-entity phase | W-05 left the client's counter and duration open, and its phase comes from a logic id, not a stream. `action_frame1` and `action_frame2` drive nothing yet | `w22-run-clip`, `roster-random` |
| `idle-clip` | tracked-gap | The idle clip per direction, looping | No roster row's baked set holds `idlebreak1`, and the client's random 6 to 12 s break is not played | `w22-clip-selection` |
| `state-clips` | approximated | Moving, attacking and idle by W-05. Deploy falls back to idle as the client's does | `dash1`, `jump1`, `ability1` are chosen by name. Their fallbacks to `run1` and `idle1` are this renderer's choice. `charge1` (6 rows), `bersek1`, `idle_ability1`, `run2` and `dash2` to `dash4` are baked and never selected | `roster-clips` |
| `deploy` | tracked-gap | `deploy1` runs over `DeployTime` on 11 rows; others idle | `DeployBaseAnimExportName`, `SpawnEffect` and any deploy filter are not drawn. Named frame ranges on buildings are not used | `roster-clips` |
| `nested-clip-phase` | approximated | Each child's frame is a pure function of the tick clock | The client gives every child its own clock, with a history of delta times and two step modes (W-15). So a nested effect's phase can differ from the client's. A child of another length under an attack or a deploy keeps time from the start of the state, not with the root's scheduled frame. 2,425 baked clips hold a child | `roster-nested` |
| `blend-modes` | approximated | Normal and add seen right by eye. 3 multiply and 4 screen drawn by their names | None was checked against the client (W-15). Values 12 and 64 were not reached | `roster-blend-colour` |
| `text-fields` | tracked-gap | Nothing | Text children in clips are skipped: 12,642 placements in baked frames. Fonts are not decoded | `roster-bake` |
| `masks-grids` | matched | **Against the asset files:** no baked clip holds a mask or a scaling grid, so none is needed yet | The bake lists any that appear on a version bump | `roster-bake` |
| `facing` | approximated | W-05's bucket and mirror rule, on the API's heading, with N the side's fullest token and a clip's digit as the direction's number | Which way the angle runs is inferred from the art facing right, on the Archer, and is assumed for all rows. Which of the client's two offsets goes with which view is inferred. W-05 read N as "normally 9", so other counts are Believed. The first mirror and the facing before a first heading are stand-ins. The 0.5 s change limit is counted in ticks. `RotateAngleSpeed` is not read. A view flip tells the latest tick again for the new view, so art and projectile angles follow at once, but a unit whose direction changed in the last 10 ticks keeps its old view's clip until its limit passes, which a pause holds, and one with no heading yet keeps its old view's start clip until its first heading. **The package holds no clip** for `DartBarrell`'s red `idle1` past digit 9 of its 18 directions, nor `GiantBuffer`'s blue `ability1` past digit 8 of 9: a token stops at its last digit, so a red Dart Barrell shows `idle1_9` for any facing past it, on deploy among them, about a quarter turn from straight down, and snaps round as it moves. 1-digit `deploy1` and `attack1` rows, `BrokenCannon`'s `run1` and `RageBarbarian`'s 2-digit `deploy1` also stop at their last | `w22-facing`, `roster-direction-counts` |
| `timeline-turn` | approximated | `Cannon` and `Xbow`, whose art is one timeline, show the frame of their heading. `BrokenCannon` and `Cannon_EV1` also set `HasRotationOnTimeline`, but their art has 18 directional clips for idle and attack, read from the bake, so they turn by `facing` | The client's choice for `HasRotationOnTimeline` was not read (W-05 question 2b), including what the column does on a row with directional clips | `roster-timeline-turn` |
| `timeline-loop` | approximated | Other rows with one timeline loop at their own rate from their first tick | `pump_start`, `pump_stop`, `idle_start` and `idle_end` frame ranges (W-05), an attack or a hide on such a row do not change what shows. Tesla's rising and hiding among them | `roster-clips` |
| `team-art` | approximated | Blue art for the side at the bottom of the view, enemy art for the other | **Believed.** Which player a replay's view takes as "blue" was not read. Prestige skins are not baked | `w22-facing` |
| `placement-scale` | approximated | Row `Scale` is applied | The base scale, 40 game units per clip unit, was chosen so that the Archer stands about a tile and a half tall, and is assumed for all rows. The clip's origin is put on the entity's position with no offset. W-05 listed placement as re-derive | `w22-placement` |
| `flying-lift` | approximated | `FlyingHeight` lifts art and bar up the screen, in game units, while the API's `air` says the entity flies | The projection to the client's screen is not derived. A flying row with no `FlyingHeight` sits on the ground, as do things in a jump, which the API has no height for. Without a height, a held flyer drops at once: `RoyalHog_EV1`'s landing, or a flyer `Vines` holds, goes from full lift to none in one tick | `roster-flying` |
| `hidden` | approximated | A hidden entity draws at half alpha | The client's look for each case (Ghost, Tesla under the ground, Miner under way) was not read | `roster-clips` |
| `following-removed` | approximated | A unit a hook pulls (`FOLLOWING_REMOVED`), or the Fisherman its hook drags to a building (the building form), shows `idle1` at its live position and heading, with its health bar | Whether the client shows a pull another way, with its own clip or effect, was not read. Idle is this renderer's choice | `roster-clips` |
| `shield-art` | approximated | The shield's clips replace the body's while the API's `shield` holds, on the 7 rows with the column | Named by the column only. The moment the shield breaks and its effect are not played | `roster-parts` |
| `top-parts` | approximated | `BombTower` and `GoblinCage_EV1_TEMPNAME` draw their top over the body | Holds its first frame. Its layer and height were not read | `roster-parts` |
| `part-exports` | tracked-gap | Nothing | Exports beside a body's that no column names: `overlay`, `glow`, `glowy`, `Bag`, `rocket`, `barrel`, `hat`, `layer`, `armor`, `weapon_gem`, `tower`, `ground` and the like on a dozen or so rows, such as `GoblinMachine`'s `rocket_` and `Ghost`'s `overlay_`. W-05's action-VM rows and animator layers probably drive them (**Believed**) | `roster-bake` |
| `shadow` | tracked-gap | Nothing | `ShadowScaleX`, `ShadowScaleY`, `ShadowSkew`, `ShadowY`, `BlueShadowExportName` and projectiles' `ShadowExportName` are on the rows and not drawn | `w22-placement` |
| `filters-shaders` | tracked-gap | Nothing | `DamageExportName`, `CustomSpawnFilter`, `DashFilter`, `LoopingFilter`, buffs' `FilterExportName` and `ShaderFXBase` are not applied, so a hit, a freeze or an evolution's outline does not change a unit's colour (W-16 G7) | `roster-bake` |
| `health-bar` | placeholder | Shows the sim's hit points | A plain bar at a fixed offset. `HealthBar` and `HealthBarOffsetY` are not used | `w22-placement` |
| `death` | tracked-gap | The unit is gone on the tick the sim removes it | `DeathEffect` is not played. The API has no death event yet, and an entity's last state is not told | `w22-effects` |
| `unit-effects` | tracked-gap | Nothing | `AttackStartEffect`, `ProjectileEffect`, `MoveEffect`, `SpawnEffect` and the like are not played, and no particle emitter runs (W-16). This is W-22 step 4's next part | `w22-effects` |
| `visual-random` | tracked-gap | A trace-seeded stream, apart from the battle's. The same trace shows the same variety | It does not reproduce the client's choices: W-13's ruling makes this permanent | `roster-random` |
| `projectile-pose` | approximated | The export turned from where it is towards the aim, a point in the arena, or a frame by that angle on `use360Frames` rows | The client's rule was not read. A flip for leftward flight may be missing. **`use360Frames` clips have no in-plane turn:** their frames stay upright and change height only, so `SpearGoblinProjectile`, `SpearGoblinGiantProjectile`, `RocketSpell` and `GoblinMachineRocketProjectile` draw upright or foreshortened off the vertical, whichever way they fly. `Cannon_EV1_barrage_projectile`'s export has its length along y; in a battle it falls straight down onto one point, so it draws upright with no height, and it leans only on the sheet's made-up aim. **No height:** the fork's API now exposes a projectile's `height`, and this renderer does not read it yet, so an arc stays on the ground. Shadows are not drawn | `roster-projectile-pose` |
| `area-effects` | approximated | `SWF` parts of 18 rows, by side, from each part's `Time`. A scaled part is fitted to the radius by its reach. The other 3 rows, `Cannon_EV1_barrage_visualizer_*`, draw an own export | The moment each column fires is read from its name (W-16 G2). The fit is chosen, and is visibly off on `Earthquake`. Emitters are absent, so spells such as `Zap` are a stand-in circle, and `Mirror` shows nothing of its own | `roster-area-effects` |
| `3d-forms` | placeholder | A square or circle for any entity outside the roster, by name | The 24 forms that need 3D (W-11): step 6 of W-22 | `roster-pool` |
| `unreached-rows` | tracked-gap | They draw alone | `GhostOverlay` and `Princess_EV1_DeathFreeze_Damage` were not reached by any battle ([`roster-2d.md`](roster-2d.md)) | `roster-traces` |

### Everything around the unit

| Subject | State | What is shown | What is missing | Provenance |
|---|---|---|---|---|
| `arena-ground` | placeholder | A checkered field, river and bridges, placed from crforge's tile map | The arena's real art (W-11 milestone M1 names its files) | `w22-placeholders` |
| `towers` | placeholder | Coloured squares with a hit point bar | Tower art, `sc/chr_princess.sc` among it. Out of this increment | `w22-placeholders` |
| `stand-in-entities` | placeholder | White dots for a projectile with no export, translucent circles for an area effect with no `SWF` part, and a stand-in for any row with nothing for the entity's side or kind: `HealSpirit`'s area effect shares a name with its character, and has no art | Listed by name in [`roster-2d.md`](roster-2d.md). Most are spells whose art is emitters | `w22-placeholders` |
| `camera` | approximated | Straight down, in the host's arena rectangle | The client's projection and height lift. Not derived | `w22-placement` |
| `z-order` | approximated | Ground effects, then what walks by depth, then what flies by depth, then `Above` parts, then health bars | W-05 found 14 fixed layers and left the base sort key as a tracked gap. Within a group, parts keep their entity's order | `w22-placeholders`, `roster-area-effects` |
| `audio`, `hud`, `crowns`, `fonts`, `emotes` | tracked-gap | Nothing | Out of this slice, and on the map | none yet |

### The presentation path

| Subject | State | What holds | What is missing | Provenance |
|---|---|---|---|---|
| `sim-parity` (W-20 gate 1) | matched | **Against the sim:** the battle with the plugin attached equals the same battle with none, on every tick of the duel, the multi-unit battle and every sweep trace, for ids, names, positions, hit points and states | Only these traces, and only those fields. It is not a conformance run | `w22-gates` |
| `scene-determinism` (W-20 gate 2) | matched | The per-refresh scene text hashes to the committed values across fresh JVMs, one file beside the traces per run ([`traces/`](../../traces/)). Audio is absent | Only these traces | `w22-gates` |
| `pixel-determinism` (W-20 gate 3) | tracked-gap | Runs on one machine gave identical pixels on software GL (llvmpipe) | Reported, not held to a value: it depends on the driver. No GPU was tried | `w22-gates` |
| `interpolation` | approximated | Both ends are true tick states, and position alone tweens; clip frames hold (W-13). So the screen runs up to one tick behind the latest tick | Applies to every position, so a teleport or a jump slides over one tick. The roster's traces hold some | `w22-interpolation` |
| `sub-tick-time` | tracked-gap | An offline run sets the share of the tick itself, so it is deterministic | `present` carries no time, so a window measures wall time against 50 ms. That is not a pure function of the trace, and it is wrong at any speed but 1x. The API needs a share-of-tick value on `PresentContext` or an equivalent | `w22-interpolation` |
| `step-back-history` | tracked-gap | Clips and facing start again at a new `battleStarted` | The host does not tell the ticks it ran to get there, so after a step back the attack phase, the run phase and the facing history are wrong until the unit's state next changes | `w22-interpolation` |
| `window-pixels` | unknown | In crforge's replay viewer the plugin is found, draws and never falls back ([log check only](../findings/first-slice-render.md#what-was-run)) | The window's pixels were not captured. Every image here comes from the offscreen harness | `w22-gates` |
| `version-lock` | tracked-gap | The bake refuses a package whose source hashes are not the lock's | The plugin cannot check at run time: `BattleStart` names no data version | `w22-bake` |
| `committed-assets` | tracked-gap | The bake is committed and regenerates identical bytes | Principle 10 wants the baked assets committed so that a clone is usable. They are about 700 MB and generated at build time, so a clone needs the raw package | `w22-bake` |
