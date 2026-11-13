# Provenance: which clip each battle state shows

Findings: [`../findings/state-clips.md`](../findings/state-clips.md) (issue #135). Code source: the 16.402.20 capture's analysed Ghidra project (`~/tools/cr-ghidra-proj`, Ghidra 12.1.4), read-only. The character graphics update was read from its headless decompile of `0x00940d44` (the same project's output, taken for #66 and re-read here in full for the state branch), and the row loader from its string-to-store listing (taken for #96). No new Ghidra run. Same version caveat as [`event-emission.md`](event-emission.md): every code rule is 16.402.20, approximated for 16.635. Addresses are Ghidra's.

### state-table-001: crforge's state is the client's logic state plus one
- decision: take the client's logic state as `EntityState.ordinal() - 1`.
- source:
    - crforge: fork `presentation-api` `EntityState` (`NONE`, then `STANDING` to `ABILITY_FOLLOW_UP` in the core's order); `desktop` `TickFrames.state`, which maps -1 to `NONE` and each `GridEntityState` number to the state of its name; `core` `GridEntityState`, numbers 0 to 16, documented "The seventeen state numbers are settled" (`@Fidelity` `PARTIAL`: the meaning of the rarer states is inferred)
    - libg: the branches of `FUN_00940d44` read in `state-table-002`, which fit the names at 2, 3, 4, 5, 7, 10 and 16
- version: crforge fork `f26a1ed0`; client 16.402.20
- method: reading the three fork files; matching each branch of `state-table-002` against the name crforge gives its number.
- confidence: Known that `EntityState` is the core's number plus one. Believed that the core's numbers are the client's: the fork's claim, consistent with every branch read.

### state-table-002: the slot the update takes for each logic state
- decision: `Scene.Units.action` gives `SPAWN_PATHFIND`, `CLONE_SETUP`, `ROUTE_FOLLOWING_ALTERNATE` and every state the branch does not name idle (slot 1); `INGAME_PATHFIND` the run for a row with `IngamePathfindVisible`, else idle; `MORPHING` `deploy1` (slot 5); `ABILITY_FOLLOW_UP` `idle_ability1` (slot 17). The 3D actors take the token's slot through the remapping. The audio cues step in `MOVING`, and in `INGAME_PATHFIND` for such a row.
- source:
    - libg: `FUN_00940d44`, the logic state at `local_128` (logic `+0x11c`, held as attacking for a row with `+0x842` just out of an attack). Before the state: slot 16 for logic `+0x1e0` or a status bit (`0x01b660f8`) with a clip at the per-slot table's `+0x80`; slot 2 when `FUN_010940fc` gives a targeting component and `FUN_010c21d8` holds; state 4 slot 5, or 1 with no clip at `+0x28`; status bits `0x01b66038` and `0x01b66008` to slots 21 to 23
    - libg: the default `uVar17`: 1 for states 3 and 5 (which keep the drawn variant at graphics `+0xa40`), 5 for state 9, else 1 (and the variant set to -1)
    - libg: with the movement component `FUN_010942c8` present: state 0 slot 1 with its idle breaks (18 to 20, 25); state 1 slot 0, or 3 at a speed value (`+0x1e0`) of 10000 or more, 27 and 29 by status bits, 10 by a row and component test not read; states 3 and 5 the variant (`state-table-004`); state 7 `row +0x5d8 ^ 1`; states 6 and 8 (`(s & ~1) == 6`, `s == 8`) slot 1; 16 slot 17; 10 slot 12; any other the default. Without it: 0, 6, 7, 8, 10, 16 as above, any other the default
    - table: `characters` 16.635.3, `IngamePathfindVisible` set on `ChampionGuard` alone; `IngamePathfindSpeed` on `MightyMiner`, `SpawnPathfindSpeed` on the Miner and Goblin Drill rows
- version: 16.402.20; data 16.635.3
- method: reading the decompile's control flow from the state's load to `LAB_00941dac`; `python3` over the committed tables. `SceneTest`, `Actor3dTest`, `CueRulesTest` and the bakes' tests hold the renderer to it.
- confidence: Known (code), approximated for 16.635. What `FUN_010c21d8` tests, and what shows for a slot with no clip, were not read.

### state-table-003: IngamePathfindVisible is the row's byte at +0x5d8
- decision: the bakes carry the row's `IngamePathfindVisible` as the byte the update tests.
- source:
    - libg: the character row loader at `0x00ee3240` (the name `IngamePathfindVisible`), `0x00ee3258` (`AppearPushback`), `0x00ee3264` (`strb w8, [x20, #0x5d8]`): the boolean is stored after the next name is read, the one-name shift `deploy.md` and `aim-angles.md` found for `UseAnimator` and `HasRotationOnTimeline`
- version: 16.402.20
- method: the loader's name-to-store listing.
- confidence: Known (code), approximated.

### state-table-004: the run variants of a dash and a jump
- decision: not applied to the 2D roster: which 16.635 tokens fill slots 4 and 13 to 15 is not established. The roster keeps `dash1` and `jump1` by name (`state-clips`). The 3D actors' variant rule is #66's.
- source:
    - libg: `FUN_00940d44`, states 3 and 5: `FUN_00945040` counts the variant clips; with one or more, the stored index (graphics `+0xa40`) is drawn by `FUN_01533f58(0, count - 1)` when it is -1, and set to -1 when logic component `+0x78` (`FUN_0109433c`) differs from graphics `+0xa44`; index 3 slot 15, 2 slot 14, 1 slot 13, else 4. With none, state 5 slot 0, state 3 the default, 1
    - libg: the suffix switch's string `_run%d_` (`0x00404ced`, referenced at `0x00936230`): slots 4 and 13 to 15 per [`event-emission.md`](event-emission.md), "Clip selection"; its digits per slot were not decoded
    - asset: the roster bake's tokens: `dash1` to `dash4` on `GoldenKnight`; `dash1` on `Assassin`, `BossBandit`, `ChampionGuard`; `jump1` on `MegaKnight`, `MegaKnight_EV1`, `RoyalHog`, `RoyalHog_EV1_Grounded`, `VoodooHog`; `run2` on `Monk` alone
- version: 16.402.20; data 16.635.3
- method: as `state-table-002`; the variant count's own rule as #66 read it ([`3d-more-actors.md`](3d-more-actors.md)).
- confidence: Known (code) for the 16.402.20 rule. Unknown which 16.635 clips are the variants.
