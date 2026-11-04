# 2D, 3D and audio coverage of the playable pool (W-11)

**Question:** for crforge's playable pool, how many cards are 2D, 3D or mixed, and how many assets does each build milestone need?

**Answer:** the pool is overwhelmingly 2D, and 3D is a separate, bounded stage.

- **186 card forms:** 123 base cards, 45 evolutions and 18 heroes.
- **162 forms are 2D, 23 are mixed, and 1 is 3D.** Every form except `Mirror_EV1` needs at least one `.sc` file, so 3D work never stands alone.
- **The first slice needs 6 `.sc`, 7 `.sctx` and 9 banks.** It is Archer, the default towers and one arena. No 3D and no presentation-action event are needed.
- **The whole pool needs 1,566 files:** 262 `.sc`, 281 `.sctx`, 827 3D assets and 196 banks. Cosmetics and the 139 shaders are outside that total.
- **Every form names sounds:** the median form names 9 to 10 events across 4 to 5 banks.

Provenance: [`../provenance/coverage-inventory.md`](../provenance/coverage-inventory.md).

## Corrections to the map

| Map said | This build shows | Tag |
|---|---|---|
| 3D means heroes and evolutions | **All 18 heroes** have 3D, but **only 4 of 45 evolutions** do: `Giant_EV1`, `AngryBarbarians_EV1`, `ElectroGiant_EV1`, `Mirror_EV1` | Known |
| Ordinary Ladder cards are 2D | **`Ronin` and `MinionGiant` are base cards with a 3D body** | Known |
| `PrefabAsset` marks 3D units | It does, but 16 of the 42 pool units with a prefab also inherit or set `FileName`. **Believed** that the prefab wins: `Giant_EV1`, for one, sets its own prefab and only inherits `FileName` from `Giant` | Known / Believed |

W-22's proposed order therefore needs one change: step 6 is "3D heroes, the 3D evolutions and two base cards", not "heroes and evolutions". The other 41 evolutions move into the 2D stage. This is evidence for W-22, which owns the decision.

## Version and method

| Input | Version |
|---|---|
| Assets | `split_3.apk` of `Clash Royale_160635007.xapk`: client 16.635.7, `assets/fingerprint.json` version 16.635.1, sha `e48cc6ab70426e9836e01bb0e0fee0c3f039e7f8` |
| crforge | commit `4256de7987cf977216c656db7725dd7e6b40425f`, data version 16.635.3 (`crforge-data.lock`) |

- **No game code was read.** `libg` was searched only for `.sc` names (see [Unknown](#unknown-and-limits)), and nothing here rests on it.
- **crforge was read, not built.** `ActionRowsTest.everyRowIsBuiltOrRefused`, the live refusal census, was not run.
- **`CRRL/tools/asset_inventory.py` did not run (Known).** It imports `zstandard`, which is not installed here, and a venv had no `pip` to install it. The same walk was rewritten without `--libg`. So `CRRL`'s 1,697 files and 30 `.glb` on 16.402.20 were not reproduced, and they are not compared here.

**How a form's assets are found.** The walk starts at the card's spell row, with its TOML patch applied, and follows values that name a row, effect or asset:

```
spell row -> object rows (Base chains merged) -> effects -> clips, emitters, sounds, prefabs
prefab -> ASM, models, timelines, materials -> textures and sounds
```

- Columns that only compare against a name are not followed, such as `IgnoreBuff`, `MatchName` and `DamageMultiplierPerUnitNames`. Nor is `ClonedVersion`.
- Prestige and skin columns are counted separately as cosmetics.

**What the classes mean.** These are strict, and describe the files a form needs:

| Class | Meaning |
|---|---|
| **2D** | The walk reaches `.sc` files and no prefab |
| **3D** | It reaches a prefab and no `.sc` file |
| **mixed** | It reaches both |

The **body** column says what draws the unit the card summons, which is usually what a reader wants to know. A `spell` body means the card summons nothing directly.

## The pool

| Step | Rows | Rule | Tag |
|---|---|---|---|
| Base cards | 153 → **123** | `spells_characters`, `spells_buildings`, `spells_other`, less `NotVisible` or `NotInUse` (30 rows) | Known for the filter; **Believed** that it equals the Ladder pool |
| Forms | **45 evo, 18 hero** | The card's `EvolvedSpells`, after TOML patches | Known |
| Placeholder rows | 109 evo, 113 hero rows in the CSVs; most unused | Not counted unless a card lists them. Counting the rows would give 222 forms instead of 63 | Known |
| Modes | Only Ladder-shaped modes | Other game modes are refused (`ReplayScenario.java:1015`) | Known |

**Refusals.**

| Check | Result | Tag |
|---|---|---|
| Recorded outcomes | 1,089 cases, all `diagnostic_match`, 0 `unsupported` | Known |
| Action classes reached by the pool, against the names in `ActionRows.java` | One class of battle action is unknown: `ActionGiantBufferBuffVisual` on `GiantBuffer`. `card_GiantBuffer` still matches, and it is reached through `VisualActionForEnemyTarget`, a column crforge lists (`ActionRows.java:913`). `ClientAction*` rows are also absent there, which fits their being presentation | Known; **Believed** that the visual row is never built |
| Column-level refusals | Not checked; these need the census to run | Unknown |
| Forms with no case named for them | `DarkMagic`, `Giant_EV1`, `Mirror_EV1`, `GoblinCage_EV1`. Case names were read, not scenario contents, so other cases may play them. `DarkMagic` rows appear in `BattleLaserBallTest` | Known for names |

**So no pool form is known to be refused,** and these four have the weakest evidence that they play correctly.

## Classification

| Forms | 2D | mixed | 3D | Body 2D | Body 3D | Body `spell` |
|---|--:|--:|--:|--:|--:|--:|
| Base (123) | 121 | 2 | 0 | 100 | 2 | 21 |
| Evolution (45) | 41 | 3 | 1 | 38 | 3 | 4 |
| Hero (18) | 0 | 18 | 0 | 0 | 17 | 1 |
| **All (186)** | **162** | **23** | **1** | **138** | **22** | **26** |

**The 24 forms that need 3D (Known):**

- **Base (2):** `Ronin`, `MinionGiant`.
- **Evolution (4):** `Giant_EV1`, `AngryBarbarians_EV1`, `ElectroGiant_EV1`, `Mirror_EV1`. `Mirror_EV1` is the one strict 3D form, and its only art is a prefab.
- **Hero (18):** `Knight`, `Goblins`, `Giant`, `Balloon`, `Valkyrie`, `Musketeer`, `Wizard`, `MiniPekka`, `IceWizard`, `DarkPrince`, `Bowler`, `IceGolemite`, `MegaMinion`, `ElectroWizard`, `EliteArcher`, `Berserker`, `Tombstone`, `BarbLog`. `BarbLog_hero` has a `spell` body, and its 3D comes through what it spawns.

Tower troops are all 2D (Known): `KingTower`, `PrincessTower`, `Cannoneer`, `DaggerDuchess`, `ChefTower` and `ChefTowerKing` reach no prefab.

`UseAnimator` plays no part in these counts, as W-06 established. It is set on 202 of the 227 pool units, while 42 have a prefab.

## Assets per milestone

Milestones follow W-22's proposed order. **Each row counts only what is new at that stage**, so the rows add up to the total. Shared files count once, at the first stage that needs them.

| Milestone | `.sc` | `.sctx` | Effects | Emitters | Sound events | Banks | 3D assets | MB (2D / 3D / audio) |
|---|--:|--:|--:|--:|--:|--:|--:|--:|
| **M1** First slice: Archer, default towers, one arena | 6 | 7 | 19 | 22 | 20 | 9 | 0 | 4.5 / 0 / 7.2 |
| **M2** Other 2D base forms (120) | 114 | 120 | 865 | 725 | 663 | 117 | 0 | 93.8 / 0 / 9.5 |
| **M3** 2D evolutions (41) | 39 | 39 | 302 | 375 | 152 | 44 | 0 | 64.4 / 0 / 5.7 |
| **M4** Tower troops, all 33 Ladder arenas, data-named HUD | 80 | 94 | 12 | 18 | 31 | 3 | 0 | 24.2 / 0 / 0.4 |
| **M5** The 24 forms that need 3D | 23 | 21 | 264 | 439 | 136 | 23 | 827 | 3.9 / 25.9 / 12.3 |
| **Total** | **262** | **281** | **1,462** | **1,579** | **1,002** | **196** | **827** | **190.9 / 25.9 / 35.0** |

M1 to M4 are 2D and need no 3D decoder.

**What the 827 3D assets are:**

| Type | Count | Note |
|---|--:|---|
| `.glb` (`SCW`) | 271 of 1,437 shipped | 62 are `Model` references; the rest are **Believed** to be animation clips |
| `.ktx` | 205 | |
| Prefab scenes | 120 | 62 named directly by rows and effects, the rest by those |
| `.rmat` | 107 | |
| Timelines | 49 | |
| ASMs | 46 | W-06's 43 counts ASMs named by a direct prefab; this walk follows nested prefabs too |
| 3D emitters | 29 | |

**Audio as its own stage.** If W-22 adds full audio after M4, that stage needs **173 banks and 866 events**, and M5 adds 23 banks and 136 events. Two more banks are needed for music, and no card reaches them: `music_arena_202610` (`BattleMusic`) and `music_arena_general_battle` (60 s, 30 s, sudden death). `REPLAY_MUSIC_ENABLED` is `FALSE`, so whether music is wanted at all is for W-13 and W-14. All 22 named match sounds in W-06's list, such as crowns and deploy timers, sit in `ui_battle_general` and `music_jingle_general`, which M1 already includes.

14 of the 205 banks in `sounds.csv` are reached by no pool form. Whether a battle uses them is **Unknown**. 314 banks ship in all.

### Which cards gate what

| Gate | Cards | Tag |
|---|---|---|
| **First slice** | Archer, as W-15 names it. It reaches 2 `.sc` and no action rows. `PrincessTower` also needs `sc/chr_princess.sc` | Known |
| **Smallest 2D alternatives** | `Elixir Collector`, `Mortar`, `Cannon`, `Xbow`, `Bats` (buildings have no walk cycle, so they prove less) | Known for size; Believed for the remark |
| **W-04's presentation-action event** | 55 forms have `ActionPlayEffect`, forced-animation, modifier or animator-layer rows: 13 base, 26 evolution, 16 hero. Base: `BossBandit`, `FirespiritHut`, `GiantBuffer`, `GoblinCurse`, `GoblinHut`, `GoblinMachine`, `Goblinstein`, `LittlePrince`, `MovingCannon`, `SkeletonKing`, `ThreeMusketeers`, `Ronin`, `MinionGiant` | Known |
| **W-17's 3D answer** | The 24 forms above. A trace holding one of them cannot be fully shown until M5, and needs a tracked placeholder until then (W-14) | Known for the list; Believed for the consequence |
| **W-16's composition answer** | Every form with an emitter. 1,579 emitter entries are in the pool | Known |
| **W-18's playback answer** | Every form | Known |

## Outside the pool's counts

| Item | Count | Status |
|---|--:|---|
| Prestige skins | 32 `.sc` | Cosmetic; counted apart. Scope open on the map |
| Tower skins | 158 `.sc`, 161 `.sctx` (`tower_skin_sets.csv`, 162 rows) | Same. Only `Default`'s `sc/building_tower.sc` is in M1 |
| Shaders | 139 `.shader` | **Unknown** which a form needs. None of the 107 `.rmat` files read names one by path, so they are not attributed. W-17 owns this |

## Unknown and limits

- **HUD `.sc` set: Unknown.** The data names only `sc/ui.sc` and 45 `IconSWF` card files, and 141 forms name no icon file. `libg.strings.txt` holds no `sc/*.sc` string in plain form, so it did not help. M4's HUD is a lower bound. W-05 owns this.
- **Effects only client code reaches are not attributed.** W-06's 549 unreachable effects, including `Deploy_*_Evolution`, are in no count, so effect totals and perhaps some `.sc` counts are low.
- **Name-following can run high.** A value matching a row of another section follows both rows. The reverse-reference columns are excluded, but an unknown one could remain.
- **`.sctx` counts come from file names:** `<name>_<n>.sctx` beside each `.sc`. They were not read out of the `.sc` file.
- **Event existence inside a bank: Unknown.** Bank files were checked, and all 196 exist. Events inside them were not (W-18).
- **The arena set is every in-use row with a `PvpLocation`.** Which of the 33 a given replay uses is by arena, and the seasonal choice remains open on the map.
- **Nothing was decoded.** Decode success is W-15's and W-17's question.

## Notes for other tickets

- **W-15:** Archer is confirmed as a fair start. Use one of the 34 2D forms with presentation actions as the "unit with effects".
- **W-17:** a good smallest test is `MinionGiant`, with 1 prefab root and 11 3D assets. `IceGolemite_hero` is next, with 18.
- **W-22:** see the corrected step 6 and the milestone table.
- **W-14:** track the 24 forms as placeholders until M5, and the four forms with no named case.

## Per-form table

Counts are the form's full walk, with shared files counted in every form that needs them, so columns do not sum to the milestone table. "Presentation actions" is the number of `ActionPlayEffect`, `ActionRunForcedAnimationOnce`, `ActionSetAnimationModifier` and `ClientActionAnimatorLayer` rows reached.

| Card | Form | Class | Body | `.sc` | `.sctx` | Effects | Sound events | Banks | Prefab roots | 3D assets | Presentation actions |
|---|---|---|---|--:|--:|--:|--:|--:|--:|--:|--:|
| Knight | base | 2D | 2D | 2 | 2 | 8 | 8 | 3 | 0 | 0 | 0 |
| Knight | evo | 2D | 2D | 3 | 3 | 9 | 7 | 4 | 0 | 0 | 1 |
| Knight | hero | mixed | 3D | 5 | 11 | 14 | 8 | 4 | 1 | 41 | 1 |
| Archer | base | 2D | 2D | 2 | 2 | 9 | 8 | 3 | 0 | 0 | 0 |
| Archer | evo | 2D | 2D | 3 | 3 | 10 | 8 | 4 | 0 | 0 | 0 |
| Goblins | base | 2D | 2D | 2 | 2 | 7 | 7 | 3 | 0 | 0 | 0 |
| Goblins | hero | mixed | 3D | 8 | 14 | 19 | 8 | 4 | 3 | 29 | 4 |
| Giant | base | 2D | 2D | 2 | 2 | 11 | 9 | 4 | 0 | 0 | 0 |
| Giant | hero | mixed | 3D | 5 | 11 | 14 | 8 | 3 | 1 | 41 | 5 |
| Giant | evo | mixed | 3D | 7 | 11 | 24 | 13 | 7 | 10 | 71 | 7 |
| Pekka | base | 2D | 2D | 2 | 2 | 11 | 10 | 5 | 0 | 0 | 0 |
| Pekka | evo | 2D | 2D | 4 | 4 | 11 | 9 | 3 | 0 | 0 | 3 |
| Minions | base | 2D | 2D | 2 | 2 | 8 | 8 | 4 | 0 | 0 | 0 |
| Balloon | base | 2D | 2D | 4 | 4 | 8 | 8 | 3 | 0 | 0 | 0 |
| Balloon | hero | mixed | 3D | 7 | 13 | 20 | 18 | 9 | 4 | 37 | 3 |
| Witch | base | 2D | 2D | 6 | 6 | 16 | 14 | 5 | 0 | 0 | 0 |
| Witch | evo | 2D | 2D | 5 | 5 | 20 | 14 | 5 | 0 | 0 | 3 |
| Barbarians | base | 2D | 2D | 2 | 2 | 8 | 7 | 3 | 0 | 0 | 0 |
| Barbarians | evo | 2D | 2D | 3 | 3 | 11 | 7 | 5 | 0 | 0 | 0 |
| Golem | base | 2D | 2D | 3 | 3 | 14 | 12 | 3 | 0 | 0 | 0 |
| Skeletons | base | 2D | 2D | 2 | 2 | 7 | 7 | 3 | 0 | 0 | 0 |
| Skeletons | evo | 2D | 2D | 3 | 3 | 10 | 7 | 5 | 0 | 0 | 0 |
| Valkyrie | base | 2D | 2D | 2 | 2 | 8 | 8 | 3 | 0 | 0 | 0 |
| Valkyrie | evo | 2D | 2D | 4 | 4 | 10 | 7 | 5 | 0 | 0 | 0 |
| Valkyrie | hero | mixed | 3D | 6 | 11 | 12 | 10 | 4 | 1 | 34 | 1 |
| SkeletonArmy | base | 2D | 2D | 2 | 2 | 7 | 7 | 3 | 0 | 0 | 0 |
| SkeletonArmy | evo | 2D | 2D | 5 | 10 | 16 | 15 | 6 | 0 | 0 | 2 |
| Bomber | base | 2D | 2D | 3 | 3 | 9 | 9 | 4 | 0 | 0 | 0 |
| Bomber | evo | 2D | 2D | 4 | 4 | 11 | 8 | 4 | 0 | 0 | 0 |
| Musketeer | base | 2D | 2D | 2 | 2 | 10 | 9 | 3 | 0 | 0 | 0 |
| Musketeer | evo | 2D | 2D | 3 | 3 | 20 | 11 | 6 | 0 | 0 | 1 |
| Musketeer | hero | mixed | 3D | 7 | 13 | 14 | 8 | 4 | 2 | 29 | 0 |
| BabyDragon | base | 2D | 2D | 4 | 4 | 9 | 9 | 4 | 0 | 0 | 0 |
| BabyDragon | evo | 2D | 2D | 3 | 3 | 14 | 8 | 4 | 0 | 0 | 2 |
| Prince | base | 2D | 2D | 2 | 2 | 11 | 10 | 4 | 0 | 0 | 0 |
| Wizard | base | 2D | 2D | 4 | 4 | 10 | 10 | 3 | 0 | 0 | 0 |
| Wizard | evo | 2D | 2D | 6 | 11 | 12 | 10 | 4 | 0 | 0 | 0 |
| Wizard | hero | mixed | 3D | 9 | 15 | 15 | 13 | 5 | 2 | 41 | 1 |
| MiniPekka | base | 2D | 2D | 2 | 2 | 11 | 11 | 6 | 0 | 0 | 0 |
| MiniPekka | hero | mixed | 3D | 5 | 11 | 16 | 7 | 4 | 1 | 33 | 7 |
| SpearGoblins | base | 2D | 2D | 2 | 2 | 8 | 8 | 3 | 0 | 0 | 0 |
| GiantSkeleton | base | 2D | 2D | 4 | 4 | 9 | 8 | 3 | 0 | 0 | 0 |
| HogRider | base | 2D | 2D | 2 | 2 | 9 | 9 | 3 | 0 | 0 | 0 |
| MinionHorde | base | 2D | 2D | 2 | 2 | 8 | 8 | 4 | 0 | 0 | 0 |
| MinionHorde | evo | 2D | 2D | 6 | 11 | 11 | 7 | 5 | 0 | 0 | 4 |
| IceWizard | base | 2D | 2D | 3 | 3 | 17 | 10 | 4 | 0 | 0 | 0 |
| IceWizard | hero | mixed | 3D | 9 | 15 | 26 | 9 | 5 | 3 | 84 | 7 |
| RoyalGiant | base | 2D | 2D | 2 | 2 | 12 | 11 | 5 | 0 | 0 | 0 |
| RoyalGiant | evo | 2D | 2D | 3 | 3 | 12 | 7 | 5 | 0 | 0 | 0 |
| SkeletonWarriors | base | 2D | 2D | 3 | 8 | 8 | 8 | 3 | 0 | 0 | 0 |
| Princess | base | 2D | 2D | 3 | 3 | 10 | 11 | 3 | 0 | 0 | 0 |
| Princess | evo | 2D | 2D | 5 | 10 | 19 | 9 | 4 | 0 | 0 | 1 |
| DarkPrince | base | 2D | 2D | 3 | 8 | 12 | 16 | 4 | 0 | 0 | 0 |
| DarkPrince | hero | mixed | 3D | 4 | 9 | 23 | 21 | 6 | 3 | 73 | 2 |
| ThreeMusketeers | base | 2D | 2D | 4 | 9 | 12 | 8 | 4 | 0 | 0 | 1 |
| LavaHound | base | 2D | 2D | 3 | 3 | 14 | 14 | 3 | 0 | 0 | 0 |
| IceSpirits | base | 2D | 2D | 2 | 2 | 12 | 8 | 3 | 0 | 0 | 0 |
| IceSpirits | evo | 2D | 2D | 3 | 3 | 16 | 8 | 4 | 0 | 0 | 0 |
| FireSpirits | base | 2D | 2D | 2 | 2 | 9 | 8 | 3 | 0 | 0 | 0 |
| Miner | base | 2D | 2D | 2 | 2 | 9 | 11 | 3 | 0 | 0 | 0 |
| ZapMachine | base | 2D | 2D | 2 | 2 | 20 | 17 | 5 | 0 | 0 | 0 |
| Bowler | base | 2D | 2D | 2 | 2 | 10 | 10 | 5 | 0 | 0 | 0 |
| Bowler | hero | mixed | 3D | 8 | 14 | 16 | 14 | 4 | 5 | 48 | 4 |
| RageBarbarian | base | 2D | 2D | 4 | 4 | 17 | 12 | 7 | 0 | 0 | 0 |
| RageBarbarian | evo | 2D | 2D | 3 | 3 | 22 | 14 | 6 | 0 | 0 | 2 |
| BattleRam | base | 2D | 2D | 3 | 3 | 15 | 12 | 5 | 0 | 0 | 0 |
| BattleRam | evo | 2D | 2D | 5 | 5 | 19 | 12 | 8 | 0 | 0 | 0 |
| InfernoDragon | base | 2D | 2D | 2 | 2 | 14 | 10 | 3 | 0 | 0 | 0 |
| InfernoDragon | evo | 2D | 2D | 3 | 3 | 31 | 15 | 5 | 0 | 0 | 8 |
| IceGolemite | base | 2D | 2D | 2 | 2 | 13 | 9 | 4 | 0 | 0 | 0 |
| IceGolemite | hero | mixed | 3D | 5 | 11 | 19 | 8 | 5 | 1 | 18 | 1 |
| MegaMinion | base | 2D | 2D | 2 | 2 | 9 | 8 | 4 | 0 | 0 | 0 |
| MegaMinion | hero | mixed | 3D | 7 | 13 | 31 | 8 | 4 | 1 | 20 | 0 |
| BlowdartGoblin | base | 2D | 2D | 2 | 2 | 9 | 8 | 4 | 0 | 0 | 0 |
| BlowdartGoblin | evo | 2D | 2D | 3 | 3 | 14 | 7 | 4 | 0 | 0 | 0 |
| GoblinGang | base | 2D | 2D | 3 | 3 | 13 | 13 | 4 | 0 | 0 | 0 |
| ElectroWizard | base | 2D | 2D | 3 | 3 | 9 | 11 | 4 | 0 | 0 | 0 |
| ElectroWizard | hero | mixed | 3D | 7 | 13 | 15 | 8 | 4 | 2 | 36 | 4 |
| AngryBarbarians | base | 2D | 2D | 2 | 2 | 8 | 8 | 4 | 0 | 0 | 0 |
| AngryBarbarians | evo | mixed | 3D | 4 | 4 | 19 | 12 | 7 | 3 | 48 | 4 |
| Hunter | base | 2D | 2D | 2 | 2 | 9 | 9 | 3 | 0 | 0 | 0 |
| Hunter | evo | 2D | 2D | 5 | 5 | 15 | 11 | 4 | 0 | 0 | 2 |
| AxeMan | base | 2D | 2D | 3 | 3 | 11 | 7 | 5 | 0 | 0 | 0 |
| AxeMan | evo | 2D | 2D | 3 | 3 | 14 | 8 | 4 | 0 | 0 | 4 |
| Assassin | base | 2D | 2D | 3 | 3 | 12 | 11 | 3 | 0 | 0 | 0 |
| RoyalRecruits | base | 2D | 2D | 3 | 8 | 8 | 8 | 3 | 0 | 0 | 0 |
| RoyalRecruits | evo | 2D | 2D | 4 | 9 | 11 | 9 | 6 | 0 | 0 | 0 |
| DarkWitch | base | 2D | 2D | 4 | 4 | 14 | 13 | 4 | 0 | 0 | 0 |
| Bats | base | 2D | 2D | 2 | 2 | 6 | 6 | 2 | 0 | 0 | 0 |
| Bats | evo | 2D | 2D | 3 | 3 | 9 | 7 | 4 | 0 | 0 | 1 |
| Ghost | base | 2D | 2D | 2 | 2 | 12 | 11 | 5 | 0 | 0 | 0 |
| Ghost | evo | 2D | 2D | 6 | 11 | 17 | 8 | 5 | 0 | 0 | 5 |
| RamRider | base | 2D | 2D | 3 | 3 | 15 | 14 | 4 | 0 | 0 | 0 |
| MiniSparkys | base | 2D | 2D | 3 | 3 | 11 | 10 | 4 | 0 | 0 | 0 |
| Rascals | base | 2D | 2D | 2 | 2 | 16 | 15 | 7 | 0 | 0 | 0 |
| MovingCannon | base | 2D | 2D | 3 | 3 | 12 | 9 | 4 | 0 | 0 | 2 |
| MegaKnight | base | 2D | 2D | 2 | 2 | 12 | 10 | 3 | 0 | 0 | 0 |
| MegaKnight | evo | 2D | 2D | 5 | 5 | 14 | 13 | 3 | 0 | 0 | 3 |
| SkeletonBalloon | base | 2D | 2D | 5 | 5 | 18 | 15 | 4 | 0 | 0 | 0 |
| SkeletonBalloon | evo | 2D | 2D | 6 | 11 | 19 | 15 | 6 | 0 | 0 | 2 |
| DartBarrell | base | 2D | 2D | 2 | 2 | 11 | 9 | 4 | 0 | 0 | 0 |
| Wallbreakers | base | 2D | 2D | 3 | 3 | 9 | 8 | 4 | 0 | 0 | 0 |
| Wallbreakers | evo | 2D | 2D | 5 | 5 | 17 | 11 | 7 | 0 | 0 | 0 |
| RoyalHogs | base | 2D | 2D | 2 | 2 | 8 | 9 | 3 | 0 | 0 | 0 |
| RoyalHogs | evo | 2D | 2D | 4 | 9 | 12 | 12 | 5 | 0 | 0 | 2 |
| GoblinGiant | base | 2D | 2D | 3 | 3 | 16 | 15 | 6 | 0 | 0 | 0 |
| GoblinGiant | evo | 2D | 2D | 7 | 7 | 26 | 21 | 10 | 0 | 0 | 4 |
| Fisherman | base | 2D | 2D | 2 | 2 | 10 | 10 | 4 | 0 | 0 | 0 |
| EliteArcher | base | 2D | 2D | 2 | 2 | 13 | 9 | 5 | 0 | 0 | 0 |
| EliteArcher | hero | mixed | 3D | 7 | 13 | 18 | 11 | 6 | 3 | 29 | 4 |
| ElectroDragon | base | 2D | 2D | 3 | 3 | 12 | 12 | 6 | 0 | 0 | 0 |
| ElectroDragon | evo | 2D | 2D | 5 | 5 | 18 | 12 | 6 | 0 | 0 | 1 |
| Firecracker | base | 2D | 2D | 2 | 2 | 12 | 10 | 3 | 0 | 0 | 0 |
| Firecracker | evo | 2D | 2D | 4 | 4 | 21 | 11 | 5 | 0 | 0 | 0 |
| MightyMiner | base | 2D | 2D | 5 | 10 | 23 | 20 | 5 | 0 | 0 | 0 |
| ElixirGolem | base | 2D | 2D | 2 | 2 | 21 | 17 | 3 | 0 | 0 | 0 |
| BattleHealer | base | 2D | 2D | 2 | 2 | 10 | 9 | 3 | 0 | 0 | 0 |
| SkeletonKing | base | 2D | 2D | 6 | 11 | 26 | 18 | 9 | 0 | 0 | 1 |
| ArcherQueen | base | 2D | 2D | 4 | 9 | 20 | 12 | 7 | 0 | 0 | 0 |
| GoldenKnight | base | 2D | 2D | 4 | 9 | 18 | 13 | 9 | 0 | 0 | 0 |
| Monk | base | 2D | 2D | 4 | 9 | 13 | 12 | 6 | 0 | 0 | 0 |
| SkeletonDragons | base | 2D | 2D | 4 | 4 | 10 | 9 | 3 | 0 | 0 | 0 |
| WitchMother | base | 2D | 2D | 3 | 3 | 17 | 16 | 3 | 0 | 0 | 0 |
| ElectroSpirit | base | 2D | 2D | 3 | 3 | 11 | 8 | 3 | 0 | 0 | 0 |
| ElectroGiant | base | 2D | 2D | 3 | 3 | 13 | 12 | 6 | 0 | 0 | 0 |
| ElectroGiant | evo | mixed | 3D | 8 | 7 | 15 | 11 | 5 | 2 | 65 | 4 |
| Phoenix | base | 2D | 2D | 3 | 3 | 27 | 12 | 7 | 0 | 0 | 0 |
| LittlePrince | base | 2D | 2D | 6 | 12 | 22 | 19 | 9 | 0 | 0 | 1 |
| GoblinDemolisher | base | 2D | 2D | 3 | 3 | 13 | 10 | 4 | 0 | 0 | 0 |
| GoblinMachine | base | 2D | 2D | 4 | 4 | 17 | 15 | 7 | 0 | 0 | 5 |
| SuspiciousBush | base | 2D | 2D | 2 | 2 | 13 | 8 | 4 | 0 | 0 | 0 |
| Goblinstein | base | 2D | 2D | 6 | 12 | 26 | 16 | 6 | 0 | 0 | 4 |
| GiantBuffer | base | 2D | 2D | 3 | 8 | 13 | 8 | 5 | 0 | 0 | 6 |
| Berserker | base | 2D | 2D | 3 | 3 | 7 | 8 | 3 | 0 | 0 | 0 |
| Berserker | hero | mixed | 3D | 6 | 12 | 10 | 11 | 5 | 2 | 80 | 1 |
| BossBandit | base | 2D | 2D | 5 | 11 | 29 | 27 | 6 | 0 | 0 | 10 |
| Ronin | base | mixed | 3D | 3 | 8 | 13 | 9 | 3 | 1 | 39 | 3 |
| MinionGiant | base | mixed | 3D | 2 | 2 | 7 | 8 | 3 | 1 | 11 | 1 |
| Cannon | base | 2D | 2D | 2 | 2 | 5 | 5 | 3 | 0 | 0 | 0 |
| Cannon | evo | 2D | 2D | 4 | 4 | 7 | 4 | 3 | 0 | 0 | 0 |
| GoblinHut | base | 2D | 2D | 3 | 3 | 13 | 12 | 4 | 0 | 0 | 4 |
| Mortar | base | 2D | 2D | 2 | 2 | 4 | 5 | 2 | 0 | 0 | 0 |
| Mortar | evo | 2D | 2D | 4 | 4 | 16 | 14 | 9 | 0 | 0 | 0 |
| InfernoTower | base | 2D | 2D | 2 | 2 | 15 | 6 | 4 | 0 | 0 | 0 |
| BombTower | base | 2D | 2D | 5 | 5 | 16 | 13 | 6 | 0 | 0 | 0 |
| BarbarianHut | base | 2D | 2D | 3 | 3 | 9 | 9 | 4 | 0 | 0 | 0 |
| Tesla | base | 2D | 2D | 3 | 3 | 7 | 8 | 3 | 0 | 0 | 0 |
| Tesla | evo | 2D | 2D | 4 | 4 | 20 | 13 | 8 | 0 | 0 | 1 |
| Elixir Collector | base | 2D | 2D | 2 | 2 | 3 | 5 | 3 | 0 | 0 | 0 |
| Xbow | base | 2D | 2D | 2 | 2 | 5 | 6 | 4 | 0 | 0 | 0 |
| Tombstone | base | 2D | 2D | 3 | 3 | 8 | 9 | 4 | 0 | 0 | 0 |
| Tombstone | hero | mixed | 3D | 5 | 11 | 17 | 15 | 6 | 5 | 72 | 7 |
| FirespiritHut | base | 2D | 2D | 4 | 9 | 16 | 13 | 4 | 0 | 0 | 1 |
| FirespiritHut | evo | 2D | 2D | 6 | 11 | 23 | 14 | 6 | 0 | 0 | 4 |
| GoblinCage | base | 2D | 2D | 2 | 2 | 8 | 9 | 3 | 0 | 0 | 0 |
| GoblinCage | evo | 2D | 2D | 4 | 4 | 17 | 12 | 7 | 0 | 0 | 1 |
| GoblinDrill | base | 2D | 2D | 3 | 3 | 14 | 15 | 6 | 0 | 0 | 0 |
| GoblinDrill | evo | 2D | 2D | 4 | 4 | 22 | 19 | 8 | 0 | 0 | 1 |
| Fireball | base | 2D | spell | 3 | 3 | 2 | 2 | 1 | 0 | 0 | 0 |
| Arrows | base | 2D | spell | 1 | 1 | 3 | 3 | 2 | 0 | 0 | 0 |
| Rage | base | 2D | 2D | 2 | 2 | 9 | 4 | 4 | 0 | 0 | 0 |
| Rocket | base | 2D | spell | 3 | 3 | 2 | 2 | 1 | 0 | 0 | 0 |
| GoblinBarrel | base | 2D | spell | 3 | 3 | 9 | 8 | 3 | 0 | 0 | 0 |
| GoblinBarrel | evo | 2D | spell | 4 | 4 | 9 | 9 | 4 | 0 | 0 | 0 |
| Freeze | base | 2D | spell | 1 | 1 | 4 | 2 | 2 | 0 | 0 | 0 |
| Mirror | base | 2D | spell | 1 | 1 | 1 | 2 | 2 | 0 | 0 | 0 |
| Mirror | evo | 3D | spell | 0 | 0 | 1 | 2 | 2 | 1 | 56 | 0 |
| Lightning | base | 2D | spell | 1 | 1 | 2 | 2 | 2 | 0 | 0 | 0 |
| Zap | base | 2D | spell | 2 | 2 | 2 | 2 | 2 | 0 | 0 | 0 |
| Zap | evo | 2D | spell | 1 | 1 | 2 | 2 | 2 | 0 | 0 | 0 |
| Poison | base | 2D | spell | 1 | 1 | 5 | 2 | 2 | 0 | 0 | 0 |
| Graveyard | base | 2D | spell | 2 | 2 | 9 | 7 | 3 | 0 | 0 | 0 |
| Log | base | 2D | spell | 1 | 1 | 4 | 5 | 2 | 0 | 0 | 0 |
| Tornado | base | 2D | spell | 2 | 2 | 4 | 3 | 3 | 0 | 0 | 0 |
| Clone | base | 2D | spell | 1 | 1 | 2 | 2 | 2 | 0 | 0 | 0 |
| Earthquake | base | 2D | spell | 1 | 1 | 5 | 3 | 2 | 0 | 0 | 0 |
| BarbLog | base | 2D | spell | 3 | 3 | 12 | 9 | 4 | 0 | 0 | 0 |
| BarbLog | hero | mixed | spell | 7 | 13 | 17 | 11 | 5 | 4 | 43 | 4 |
| Heal | base | 2D | 2D | 2 | 2 | 9 | 7 | 4 | 0 | 0 | 0 |
| Snowball | base | 2D | spell | 2 | 2 | 4 | 4 | 2 | 0 | 0 | 0 |
| Snowball | evo | 2D | spell | 2 | 2 | 6 | 6 | 3 | 0 | 0 | 0 |
| RoyalDelivery | base | 2D | spell | 4 | 9 | 10 | 10 | 4 | 0 | 0 | 0 |
| DarkMagic | base | 2D | spell | 1 | 1 | 11 | 4 | 4 | 0 | 0 | 0 |
| GoblinCurse | base | 2D | spell | 2 | 2 | 11 | 8 | 3 | 0 | 0 | 2 |
| MergeMaiden | base | 2D | spell | 3 | 3 | 13 | 12 | 3 | 0 | 0 | 0 |
| Vines | base | 2D | spell | 2 | 2 | 19 | 3 | 2 | 0 | 0 | 0 |
