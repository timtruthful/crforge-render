# Pickup notes: fm/crv-hudmarker (issues #239, #244, #245, #247)

Paused by firstmate on 2026-12-02 (captain paused renderer work). Delete this file before the PR.

## Done
- #247: every open `gaps` issue got its `Parity:` line on GitHub; `tools/status/status.py --check` passed on main (nothing in the repo).
- #239: fork API 1.11 tells `evolutionNeed` for a card in both slots, so `HudData.Icon.top` takes the evolution diamond; test case in `HudTest.aCardsTopDiamondIsItsSlotsForm`; `hand-input` row and `docs/findings/hud.md` updated. No committed trace plays such a deck.

## In progress: #244 (deploy ghost's placement marker)
- `tools/bake/bake_hud.py`: bakes `spell_placement_1x1`..`_4x4` (labels appear 0, appear_end 17, release 18-28, remove 29-33, 30 fps), each card's `area` flag (`area_radius`, the card row's +0x180 sign from FUN_00f7ee04) and `placementTiles` per building row (`placement_tiles`, FUN_00ee07ec). Committed baked outputs are NOT regenerated yet; a scratch bake left `hud.lock.json` unchanged.
- `HudData.area`, `HudData.placementTiles`, and `PlacementMarker` (rule + frame timing) exist; nothing draws the marker yet.
- Next: in `CrForgeRenderPlugin.playing`, when the ghost shows and `placement.placed()`, take `PlacementMarker.of(hudData.area(card), units, hudData.placementTiles(firstUnit))`, time it by the wall clock from when the ghost first shows; add it to `SceneRenderer.Playing` and draw it in the arena layer like `SceneRenderer.overlay` (matrix across*scale, down*scale at placement x,y; syncChildren true), before the ghost units, alpha `1 - fade`. Unit tests for `PlacementMarker`. Then rebake into `plugin/baked/hud/...`, LFS push.
- Not drawn, record as tracked gaps in `hand-input` and a follow-up `fm:` issue:
  - Area indicator: `FUN_00df0464` builds a ring mesh over `image/range.png` from MinimumRange and the radius x 0.002 (globals PTR_DAT_01a7ef78/80); IndicatorFileName/IndicatorEffect clips per unit.
  - Name/level text (`spell_placement_text`: `txt` the card's TID name, `level` with `TID_SPELL_ITEM_LEVEL_SHORT` "lvl.<NUMBER>" = level+1, `mana` "%d/%d" with a sin pulse): when it shows is not established; the update's elixir path (after 0x009e5ccc) writes 0 to the text clip's visible byte (+8), and the decompile is cut there.
  - A projectile-spawned ghost (Goblin Barrel) has no preview units, so no marker; its offsets +0xf0/+0xf4 not applied.
  - Believed: the unit row's virtual +0x80 is true for every character/building row; the projectile's +0x118 is its SpawnAreaEffectObject; the marker layer is the arena's (FUN_00958364/90 x tiles x DAT_0043cdc0/c4).

## Not started: #245 (healthbars.toml bar parts)
- Read: FUN_009405c4 (sets condition bits via FUN_009530a4, level = (char)v + (v>>8 & 0xff) + 1, hp% and shield%) and FUN_00953574 (picks the badge and bar whose exclude mask misses the conditions, exact match first else best by FUN_00953f58; badge `level` text; `snappoint_for_hp_bar`, `snappoint_for_level_bg`; bar child frame = last - hp*99/100; `bar_shield`, `bar_temp`; segmenters FUN_00953d90). Condition bit names to Shield/LevelUp/LevelDown/ActiveChampion/Underground not mapped. Rows using the groups: scratch list in firstmate data `crv-hudmarker/healthbar-rows.txt`.

Scratch (outside the repo): /home/user/firstmate/data/crv-hudmarker (Ghidra query copy `gq/`, outputs `q1.out`, `q2.out`, scripts).
