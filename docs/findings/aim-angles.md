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
| The `turret` child's frame (`turret-aim`) | The same facing angle, `FUN_00944f78`. It also sets the frame and mirror by a rule of its own and moves the turret by the angle (below) | `FUN_009455cc`, called from the unit update | `Facing.angle` and `Facing.bucket` on the target told |
| A projectile's turn (`projectile-pose`) | `atan2f` of the aimed point minus the projectile's logic position, both in game units, × 57.297466, + 180 in the other view | `FUN_009545e0`, the per-frame projectile update | `ProjectilePose.screenDegrees`, on the heading in game units |

So `facing`, `turret-aim` and `projectile-pose` take the angle the client takes. Their drawn art can run up to about 6.4 degrees off the path on screen, as the client's does: a heading of equal dx and dy points at 45 degrees and runs at 38.7.

### What the read leaves open (**Believed** or **Unknown**)

- **Which units take the action pose.** The three callers' classes were not named: their vtables carry no name read here. From what they do, they are logic components that act on a target on a timer: `FUN_010b70bc` finds a target (`FUN_010b732c`), poses toward it, and later starts something at its position (`FUN_0095fe50`). Clip slots 24, 26 and 28 are W-05's undecoded slots ([`event-emission.md`](event-emission.md), clip selection). **Unknown** which rows these are. The renderer draws no such pose, so whatever it is, it is missing, not misaimed. A unit in it shows its facing angle in the renderer, which is the logic angle in game units.
- **`timeline-turn`.** How the client turns a `HasRotationOnTimeline` row (`Cannon`, `Xbow`) was not read (W-05 question 2b). **Believed** that it takes the unit's facing angle, as the update keeps one angle (`+0x4d0`) for the unit. It does not call the screen helper, which has only the callers above.
- **`tower-attacks`.** The troop standing on a tower is a character. **Believed** that it faces by the facing angle like any other. Its gfx class was not traced.
- **The King tower's turret.** `FUN_009455cc` poses a `turret` child of a character's clip. **Believed** that this is how the King's turret is drawn: the King tower's art has a child named `turret`, and towers are characters to the client. The call path from a tower was not traced.
- **The turret's frame rule.** `FUN_009455cc` takes `n` from the turret clip's `+0xbe` (**Believed** its frame count), `k = (4n − 4) × angle / 360`, unmirrored when `k ≤ (4n − 4) / 2` or `k ≥ 4n − 5`, else mirrored with `k` replaced by `4n − 5 − k`, and frame `(k + 1) / 2`, 0 if that reaches `n`. It also offsets the turret by `(−sin, cos)` of the angle times `r / (r × t + 1)`, from a value `r` of the battle and a timer `t` at `+0x330`. That is not the renderer's rule, which buckets the angle over a half turn. **Not applied here**: it is `turret-aim`'s, issue #111.
- **Other screen angles.** The table atan `FUN_013946d4` has four other callers (`FUN_00fe60a4`, `FUN_01253b34`, `FUN_012c0fc8`, `FUN_01394e04`). None maps through the layer, and `FUN_00fe60a4` reads logic positions. No other caller of the layer's mapping was searched for an angle: an aim worked out on screen by other code than `FUN_0094f314` is not ruled out.

## What the renderer does

- Nothing changes in how it aims. `Facing.angle` and `ProjectilePose.screenDegrees` keep taking the heading in game units, now from the client's rule rather than for want of one. `FacingTest.angleInGameUnits` and `SceneTest.projectileTurnInGameUnits` hold that they do. A heading of 1000 across and 1280 along lands in facing bucket 1, where its angle on screen would land in bucket 2.
- The action pose of slots 24, 26 and 28 is not drawn, and was not before.
