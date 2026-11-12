# W-22 first slice: one 2D unit, end to end

Client 16.635.7, data 16.635.3, crforge fork `a6bf6f4f`. Sources are in [`../provenance/w22-first-slice.md`](../provenance/w22-first-slice.md), and gaps in [`../parity/README.md`](../parity/README.md).

This records the first slice as it stood. The roster has since replaced its bake and its art limits: see [`roster-2d.md`](roster-2d.md). The real arena and towers then replaced its ground, its towers and its scale: see [`arena-towers.md`](arena-towers.md). All of its render files, the two single frames included, were re-rendered with that renderer, so the arrows there show art and the arena and towers are the real ones. Only the results below are the slice's own.

## Answer

**The whole path works: sim, plugin API, libGDX, pixels.** A replay plays on the battle core, crforge's real `PresentationHost` finds the plugin with ServiceLoader and tells it every tick, and the plugin draws the real Archer art through libGDX into a framebuffer, read back to PNG. **Known.**

It is not parity. Only the Archer has art. Everything else is a visible stand-in, and nothing has been compared with the real game, which no reference recording allows yet.

See it: [`overview.png`](../renders/w22-first-slice/overview.png), [`archer-duel.gif`](../renders/w22-first-slice/archer-duel.gif), [`attack-cycle.png`](../renders/w22-first-slice/attack-cycle.png), [`tween.png`](../renders/w22-first-slice/tween.png).

## What was run

| Check | Result | Tag |
|---|---|---|
| Bake from the XAPK, repeated | Same bytes from the two runs of the final script | Known |
| `:plugin:test`, clean with no bake | 21 tests pass | Known |
| `:harness:renderSlice`, ticks 0 to 640, 3 refreshes a tick | 1,923 frames at 720×1280 | Known |
| Battle with the plugin against the battle with none | Equal on every tick, for ids, names, positions, hit points and states | Known |
| Scene hash across fresh JVMs | Same, and it matches the committed value | Known |
| Pixel hash across fresh JVMs, on llvmpipe | Same. Every frame's PNG was also byte-identical across two runs of one build | Known, for software GL on this machine |
| `action_frame` on the tick each arrow appears | 8 of 8 ([`alignment.txt`](../renders/w22-first-slice/alignment.txt)) | Known against the sim |
| Side 1's view | Half a turn, art upright, colours follow the view. One frame inspected | Known for that frame |
| crforge's own replay viewer in a window (`:harness:runWindow`), about 30 s | Plugin found, no failure and no fallback logged | Known for the log. **The window's pixels were not captured** |

Not run: a GPU driver, any speed but 1x in a window, step back, restart, any other unit.

## What the slice taught

**The attack timer the plugin first derived was right for a fresh attack, and the sim's own code says why (Known).** The timer has to count the tick the state flips: `AttackTimerAdvance` credits `LoadTime` and adds a step in that same advance. Without it the clip ran 2 frames late on every arrow.

**The art decides which way the facing rule runs (Believed).** W-05's table does not say which half is unmirrored on screen. The Archer's art faces right, so the angle runs clockwise. A first version with the opposite sense showed units aiming away from their target, and only looking at a frame caught it. Automated checks would have passed it.

**A plugin can be drawn from the API alone, with three holes.** See below.

## What the API needs next

Evidence for the fork's presentation API, from building against it. The fork was not changed.

| Need | Why | Today's workaround |
|---|---|---|
| A share of the current tick at `present` | W-13 rules interpolation in, but `present` carries no time, so a window must measure wall time. That is not a pure function of the trace, and it is wrong at any speed but 1x | `SubTickClock`: wall time in a window, set by hand offline |
| The attack timer and sequence index (already a deferred TODO) | W-05 calls it a hard requirement, and this slice agrees: a retarget cannot be seen | Derived from `ATTACKING`'s first tick |
| The ticks run before a late `battleStarted`, or the per-unit state they would give | After a step back, clip phase and facing history are lost | They start again, and look wrong until the state next changes |
| A data version in `BattleStart` | So that the plugin can refuse art of another version at run time (W-21) | Checked at bake time only |
| The tile map, or a static arena description | To place ground without constants | Constants read from crforge's tile map |

## Limits

- **Art is generated, not committed, for this slice.** The dispatch brief said git-lfs was not installed and asked to keep committed assets minimal. git-lfs 3.7.1 is on this machine now, so principle 10 can be met by a later change. Whether LFS objects survive the no-mistakes gate's push was not tested.
- **The rendered images are committed as plain files** under `docs/renders/`, about 1 MB in all. They show game art, in this private repo. They are records of a run, not assets the plugin loads.
- **W-05's and W-15's `libg` reads are from an older build.** Everything resting on them inherits that.
- **One trace.** It reaches `MOVING`, `ATTACKING`, deploying and idle. Its two sides fight in one lane, so a few directional clips were seen, not all nine.
