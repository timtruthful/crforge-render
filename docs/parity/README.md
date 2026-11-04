# Parity and known gaps

The living list of what the renderer shows against what the real game shows: one entry per subject. A gap that is known and listed here is acceptable; one that is silently approximated is not (`vision.md`, principle 4).

**Parity is not met.** This list starts with the first slice (W-22, one 2D unit), so most of the game is absent from it rather than matched.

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

Game version for all entries: data 16.635.3, client 16.635.7. Provenance ids are in [`../provenance/w22-first-slice.md`](../provenance/w22-first-slice.md).

### Archer, the slice's one unit

| Subject | State | What is matched | What is not, and what is missing | Provenance |
|---|---|---|---|---|
| `archer-art` | tracked-gap | Clips, frames, shapes and matrices come from `sc/chr_archer.sc` and its atlas, unchanged | Pixel accuracy of the ASTC decode has no reference decoder. Linear filtering and straight alpha were chosen by eye; the client's were not read | `w22-bake` |
| `attack-clip-phase` | approximated | **Against the sim:** the clip shows `action_frame` on the tick each arrow appears, 8 of 8 on the committed trace ([`alignment.txt`](../renders/w22-first-slice/alignment.txt)). Rule from W-05 | The rule was read on a 16.402.20 `libg`, not this client. The timer behind it is derived, see `attack-timer` | `w22-attack-clip` |
| `attack-timer` | approximated | Holds for a unit that starts attacking afresh, and repeats at `HitSpeed` | The API does not expose the sim's attack timer, so it is derived from when `ATTACKING` began. A retarget keeps or rebases the sim's timer, and leaving `ATTACKING` and returning restarts the derived one, so the phase can be wrong there. Needs the API's deferred attack timer field | `w22-attack-clip` |
| `run-clip-phase` | approximated | 24 fps art on the tick clock, 1.2 frames a tick, rounded down | Starts at frame 0 when the state begins. W-05 left the client's counter and duration open. `action_frame1` and `action_frame2` drive nothing yet | `w22-run-clip` |
| `idle-clip` | tracked-gap | The one-frame idle clip per direction | Idle breaks, a random 6 to 12 s in the client (W-05), are not played. They need the trace-seeded stream (W-13) | `w22-clip-selection` |
| `deploy` | tracked-gap | Shows idle, as the client falls back to for a row with no deploy clip (W-05) | `DeployBaseAnimExportName`, `SpawnEffect` and any deploy progress are not drawn. The API's `deploying` flag is unused | `w22-clip-selection` |
| `facing` | approximated | W-05's bucket and mirror rule, on the API's heading | Which way the angle runs is inferred from the art facing right, and which of the client's two offsets goes with which view is inferred. W-05 left both open. The first mirror (none) and the facing before a first heading (towards the other side) are stand-ins. The 0.5 s change limit is counted in ticks, not client time. `RotateAngleSpeed` is not read | `w22-facing` |
| `team-art` | approximated | Blue art for the side at the bottom of the view, enemy art for the other | **Believed.** Which player a replay's view takes as "blue" was not read. Prestige skins are absent | `w22-facing` |
| `placement-scale` | approximated | Row `Scale` (87%) is applied | The base scale, 40 game units per clip unit, was chosen so that the Archer stands about a tile and a half tall. The clip's origin is put on the entity's position with no offset. W-05 listed placement as re-derive, and this slice did not | `w22-placement` |
| `shadow` | tracked-gap | Nothing | `ShadowScaleX`, `ShadowScaleY`, `ShadowSkew` and `ShadowY` are on the row and not drawn | `w22-placement` |
| `health-bar` | placeholder | Shows the sim's hit points | A plain bar at a fixed offset. `HealthBar` and `HealthBarOffsetY` are not used | `w22-placement` |
| `death` | tracked-gap | The unit is gone on the tick the sim removes it | `DeathEffect` (`ArcherDie`) is not played. The API has no death event yet, and an entity's last state is not told | `w22-effects` |
| `unit-effects` | tracked-gap | Nothing | `AttackStartEffect`, `ProjectileEffect`, `MoveEffect` and `SpawnEffect` are not played (W-16) | `w22-effects` |

### Everything around the unit

| Subject | State | What is shown | What is missing | Provenance |
|---|---|---|---|---|
| `arena-ground` | placeholder | A checkered field, river and bridges, placed from crforge's tile map | The arena's real art (W-11 milestone M1 names its files) | `w22-placeholders` |
| `towers` | placeholder | Coloured squares with a hit point bar | Tower art, `sc/chr_princess.sc` among it | `w22-placeholders` |
| `projectiles` | placeholder | A white dot at the sim's position | `projectile_arrow_basic_enemy` in `sc/effects.sc`, its height and heading. The API defers height | `w22-placeholders` |
| `other-entities` | placeholder | Squares for other troops and buildings, circles for area effects. The committed trace has only Archers and towers, so only those two were seen | Their art | `w22-placeholders` |
| `camera` | approximated | Straight down, in the host's arena rectangle | The client's projection and height lift. Not derived | `w22-placement` |
| `z-order` | approximated | Further from the viewer first, health bars on top | W-05 found 14 fixed layers and left the base sort key as a tracked gap | `w22-placeholders` |
| `audio`, `hud`, `crowns`, `fonts`, `emotes` | tracked-gap | Nothing | Out of this slice, and on the map | none yet |

### The presentation path

| Subject | State | What holds | What is missing | Provenance |
|---|---|---|---|---|
| `sim-parity` (W-20 gate 1) | matched | **Against the sim:** the battle with the plugin attached equals the same battle with none, on every tick of the trace, for ids, names, positions, hit points and states | Only this trace, and only those fields. It is not a conformance run | `w22-gates` |
| `scene-determinism` (W-20 gate 2) | matched | The per-refresh scene text hashes to the committed value across fresh JVMs ([`archer-duel.scenes.sha256`](../../traces/archer-duel.scenes.sha256)). Audio is absent | Only this trace | `w22-gates` |
| `pixel-determinism` (W-20 gate 3) | tracked-gap | Two runs on one machine gave identical pixels on software GL (llvmpipe) | Reported, not held to a value: it depends on the driver. No GPU was tried | `w22-gates` |
| `interpolation` | approximated | Both ends are true tick states, and position alone tweens; clip frames hold (W-13). So the screen runs up to one tick behind the latest tick | Applies to every position, so a teleport or a jump would slide. None occurs on this trace | `w22-interpolation` |
| `sub-tick-time` | tracked-gap | An offline run sets the share of the tick itself, so it is deterministic | `present` carries no time, so a window measures wall time against 50 ms. That is not a pure function of the trace, and it is wrong at any speed but 1x. The API needs a share-of-tick value on `PresentContext` or an equivalent | `w22-interpolation` |
| `step-back-history` | tracked-gap | Clips and facing start again at a new `battleStarted` | The host does not tell the ticks it ran to get there, so after a step back the attack phase, the run phase and the facing history are wrong until the unit's state next changes | `w22-interpolation` |
| `window-pixels` | unknown | In crforge's replay viewer the plugin is found, draws and never falls back ([log check only](../findings/first-slice-render.md#what-was-run)) | The window's pixels were not captured. Every image here comes from the offscreen harness | `w22-gates` |
| `version-lock` | tracked-gap | The bake refuses a package whose source hashes are not the lock's | The plugin cannot check at run time: `BattleStart` names no data version | `w22-bake` |
| `committed-assets` | tracked-gap | The bake is committed and regenerates identical bytes | Principle 10 wants the baked assets committed so that a clone is usable. For this slice they are generated at build time, so a clone needs the raw package | `w22-bake` |
