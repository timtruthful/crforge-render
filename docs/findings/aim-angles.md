# Which aims the client works out on screen

**Question (issue #74):** a game unit is longer across the arena than along it on screen (15 against 12 layer units a 500 game units, [`unit-art-scale.md`](unit-art-scale.md)). The client has a helper, `FUN_0094f314`, that works out an angle between two positions **on screen**, after that mapping. The renderer works every aim out in game units. Which of the client's aims take the screen's angle: a unit's facing, a turret's frame, a projectile's turn?

**Answer:** none of the aims the renderer draws. A unit's facing, the `turret` child's frame and a projectile's turn all take an angle in game units, with no screen mapping. The screen helper has three callers, and each sets a timed **action pose** on a character: an angle and one of the clip slots 24, 26 or 28. Those slots are not decoded, and the renderer draws none of them. So the renderer's aims stay in game units, as the client's do, and a turned sprite running a few degrees off its path on screen is the client's own behaviour, not an error.

**All code results are of client 16.402.20, not this build** (W-05's version caveat): 16.635.x code is encrypted, while art and tables are 16.635. So the rules are `approximated`, and nothing here was compared with a real client's frame. Provenance: `aim-angles` in [`../provenance/w22-arena-towers.md`](../provenance/w22-arena-towers.md). Addresses are Ghidra addresses (ELF vaddr + 0x100000) on `clash-royale-rl/captured/libg.decrypted.so`, sha256 `0319b8ec399eabd0...`.

## The screen helper and its callers (**Known**, code)

| Step | What the client does | Where |
|---|---|---|
| The helper | Maps the target point, at height 0, and the character's own logic position, at the height its gfx holds (`+0x88` of the node at `+0x10`, passed as the mapping's height), through the layer's mapping, view mirror included. Truncates the difference of the two screen points to whole layer units, takes an integer atan of it in degrees, from a 128-entry table, and returns that + 90, modulo 360: 0 straight up the screen, 90 right, clockwise | `FUN_0094f314`; mapping `FUN_00957ffc`; atan `FUN_013946d4` |
| Its callers | Exactly three, each a call, each the virtual slot 32 (`+0x100`) of a class whose only reference is its vtable (`0x01a2b5e0`, `0x01a37ba0`, `0x01a391c8`) | `FUN_00fc74a0`, `FUN_010ae238`, `FUN_010b70bc` |
| What they do with it | Each hands the angle to `FUN_00947694` with the character's gfx, in a branch that has just found or holds a target: `FUN_010b70bc` and `FUN_010ae238` aim at a target's logic position, `FUN_00fc74a0` at a point it holds. `FUN_00fc74a0` passes -1, no angle, when a flag of its own is clear | as above |
| The action pose | `FUN_00947694` stores the angle at the gfx's `+0xc70`, a mode at `+0xc6c` (1 from two callers, a field of its own from the third), a play time in milliseconds at `+0xc74` and a limit at `+0xc80`. It has a fourth call, from code at `0x009e67e8` that Ghidra holds in no function | `FUN_00947694` |
| Its use | While the mode is 1 or more, the unit update shows the stored angle in place of the facing angle, and the clip slot is 24 for mode 1, 26 for mode 2 and 28 otherwise. The clip plays over the play time, or its own length when that is 0 or less, and the pose ends when it has played through or the limit passes | `FUN_00940d44` (around `0x00940fa4` and `0x00941fc4`) |

## The aims the renderer draws (**Known**, code)

| Aim | What the client takes | Where | Renderer |
|---|---|---|---|
| A unit's facing (`facing`) | The logic object's angle: an integer atan (`FUN_01394e04`, which calls the same table atan) of the logic object's vector at `+0xf8`, plus 270 or 450 by the view test `FUN_0094f424`, modulo 360. Within a turn of 90 degrees in one logic state, a held angle at `+0x4e0` can stand in for it. No screen mapping enters | `FUN_00944f78`, getter `FUN_01081d0c` | `Facing.angle`, on the API's heading in game units |
| The `turret` child's frame (`turret-aim`) | The same facing angle, `FUN_00944f78`. It also sets the frame and mirror by a rule of its own and pushes the turret back along the angle as it fires ("The turret's rule", below) | `FUN_009455cc`, called from the unit update | `Turret`, on `Facing.angle` of the target told |
| A projectile's turn (`projectile-pose`) | `atan2f` of the aimed point minus the projectile's logic position, both in game units, × 57.297466, + 180 in the other view | `FUN_009545e0`, the per-frame projectile update | `ProjectilePose.screenDegrees`, on the heading in game units |

So `facing`, `turret-aim` and `projectile-pose` take the angle the client takes. Their drawn art can run up to about 6.4 degrees off the path on screen, as the client's does: a heading of equal dx and dy points at 45 degrees and runs at 38.7.

### What the read leaves open (**Believed** or **Unknown**)

- **Which units take the action pose.** The three callers' classes were not named: their vtables carry no name read here. From what they do, they are logic components that act on a target on a timer: `FUN_010b70bc` finds a target (`FUN_010b732c`), poses toward it, and later starts something at its position (`FUN_0095fe50`). Clip slots 24, 26 and 28 are W-05's undecoded slots ([`event-emission.md`](event-emission.md), clip selection). **Unknown** which rows these are. The renderer draws no such pose, so whatever it is, it is missing, not misaimed. A unit in it shows its facing angle in the renderer, which is the logic angle in game units.
- **`timeline-turn`.** Since issue #111, **Known** (code) that the unit update poses the `turret` child of every `HasRotationOnTimeline` row by the facing angle ("The turret's rule", below), and `Cannon`'s and `Xbow`'s art has one. The renderer does not draw those rows that way yet: [`timeline-turn`](../parity/README.md) says how.
- **`tower-attacks`.** The troop standing on a tower is a character. **Believed** that it faces by the facing angle like any other. Its gfx class was not traced.
- **The King tower's turret.** Read since, in issue #111: it is posed by `FUN_009455cc` ("The turret's rule", below).
- **Other screen angles.** The table atan `FUN_013946d4` has four other callers (`FUN_00fe60a4`, `FUN_01253b34`, `FUN_012c0fc8`, `FUN_01394e04`). None maps through the layer, and `FUN_00fe60a4` reads logic positions. No other caller of the layer's mapping was searched for an angle: an aim worked out on screen by other code than `FUN_0094f314` is not ruled out.

## The turret's rule (issue #111, **Known**, code)

Read on client 16.402.20, so `approximated` on this build. Provenance: `turret-rule` in [`../provenance/w22-arena-towers.md`](../provenance/w22-arena-towers.md). Where the decompiler stops at a string's destructor, the code after it was read from a Capstone disassembly of the same binary.

| Step | What the client does | Where |
|---|---|---|
| Which rows | The unit update, for a unit with no set of directional clips (the gfx's `+0x308` empty) outside its deploy range, calls `FUN_009455cc` when the row's byte `+0x588` is set. The row loader stores `HasRotationOnTimeline` there: it stores each boolean one name late, so the byte stored after `AttacksAir` is read is `HasRotationOnTimeline`'s. In this build's data `KingTower`, `ChefTowerKing`, the King's game-mode rows, `Cannon`, `Xbow` and their variants set it. That the King's graphics have no set of directional clips, and so take this branch, is **Believed**: its art is one clip, and where the gfx's `+0x308` is filled was not read | `FUN_00940d44` at `0x00940f28`; loader at `0x00ee302c` to `0x00ee3050` |
| Which child | The `turret` child of the unit's clip, found by name as the graphics are set up. The set-up then sets it to frame 0 and keeps its place in the clip (`x` and `y` of its matrix) at the gfx's `+0xa18` and `+0xa1c`. A tower skin's swap (`default_blue_turret_placeholder`) keeps the swapped turret's place the same way | set-up `FUN_00936e58` at `0x009379b8` to `0x00937a54`; swap `FUN_00940470` |
| The frame | `n` is the turret clip's `+0xbe`, the clip's frame count: the frame setter `FUN_01342234` takes a frame as valid only below it. `k = (4n − 4) × angle / 360` in whole numbers. Unmirrored when `k ≤ (4n − 4) / 2` or `k ≥ 4n − 5`; otherwise mirrored, with `k` replaced by `4n − 5 − k`. The frame is `(k + 1) / 2`, or 0 where that reaches `n`. So frame 0 is straight up, `n − 1` straight down, and a frame covers `180 / (n − 1)` degrees centred on its own angle | `FUN_009455cc` |
| The mirror | The turret's matrix `a` (its x scale) is set to 1, or −1 when mirrored. Only the turret's | `FUN_0133c570`, which writes `+0x10` of the display object |
| The push | The turret's place is set to its kept place plus `(−sin a, cos a) × r / (r × t + 1)`, with `a` the facing angle, `r` the row's `TurretMovement` (int, row `+0x59c`, read by `FUN_00f0c420` right after the `TurretMovement` string at `0x00ee3158`) and `t` a timer at the gfx's `+0x330`. On screen that is away from where the turret aims: `TurretMovement` is how far a shot pushes the turret back, 5 clip units for the King, not a turn rate | `FUN_009455cc`; loader `0x00ee3154` to `0x00ee3168` |
| The timer | Grows by the update's time step, in seconds (the same step adds `× 1000.0` to a millisecond clock elsewhere in the update), after the push is worked out. The set-up starts it at 100 s. It is set to 0 by the gfx's virtual `+0x38` (`FUN_00946ab4`; the vtable's address point is `0x0198cd30`), which the attack's fire routine calls with the new projectile, straight after adding it to the world | `FUN_00940d44`, `FUN_00936c0c`, `FUN_00946ab4`, `FUN_010c619c` at `0x010c6ca0` |
| A second turret | The same frame, mirror and push go to a `turret` child under the gfx's `+0x338`, the shadow holder, which shows the body's own display object ([`character-shadow.md`](character-shadow.md)) | `FUN_009455cc` |

What the renderer takes from this (`Turret`, `Stage.pose`, `SceneRenderer.turretMatrix`): the frame and mirror by this rule from the angle of the target told, in whole degrees; the matrix's `a` as 1 or −1; the place the turret has on its clip's first frame plus the push, with `TurretMovement` baked into `arena.json`; and the timer from 0 on the tick a projectile of the tower's row (`KingProjectile`) is first told on its side, from 100 s plus the ticks since the tower was first told before any. What stays approximated or open:

- **The angle.** The renderer takes the target told, as before, where the client takes the logic object's facing angle (`facing`). The client's integer atan rounds by its table; the renderer takes the floor of the exact angle. Either can put the turret one frame off.
- **Who fired.** The API does not tell a projectile's source. A projectile of the tower's own row, first told on its side, is taken as its shot (`projectile-launch` infers its owner the same way). The push restarts on the tick it is first told, and runs on whole ticks, where the client's timer runs on its frames.
- **The kept place.** The set-up reads the turret's place as the clip stands when it is made. **Believed** that is its first frame; on `KingTower_blue` and `KingTower_red` the turret has the same place on every frame (0, −57 and 0, −33), so this changes nothing here.
- **The shadow's turret.** Tower shadows are not drawn (`towers`), so neither is it.
- **`timeline-turn`.** `Cannon` and `Xbow` are still drawn by their heading's frame of the whole timeline; whether the client also holds that timeline still was not read (the set-up, for a `HasRotationOnTimeline` row, calls the clip's virtual `+0xd0` where other rows look up `attack`).

## What the renderer does

- Nothing changes in how it aims. `Facing.angle` and `ProjectilePose.screenDegrees` keep taking the heading in game units, now from the client's rule rather than for want of one. `FacingTest.angleInGameUnits` and `SceneTest.projectileTurnInGameUnits` hold that they do. A heading of 1000 across and 1280 along lands in facing bucket 1, where its angle on screen would land in bucket 2.
- The action pose of slots 24, 26 and 28 is not drawn, and was not before.
