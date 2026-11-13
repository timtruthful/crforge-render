# Provenance: a placed unit's drop in and its deploy timer

Findings: [`../findings/deploy.md`](../findings/deploy.md) (issue #96). Code source: the 16.402.20 capture's analysed Ghidra project (`~/tools/cr-ghidra-proj`), read-only through a private working copy with `clash-royale-rl/tools/ghidra/q.sh`, no re-analysis; loaders and routines the decompiler cut short (a string destructor it takes as not returning) were read by `python3 -I` capstone disassembly of the same `captured/libg.decrypted.so`. Same version caveat as [`event-emission.md`](event-emission.md): every code rule is 16.402.20.

### deploy-clip-column: the row's drop clip
- decision: a character or building row's `DeployBaseAnimExportName` is its drop clip, from `sc/effects.sc`; the effects bake writes it as `deployFilter`, with `useAnimator` when the last row of its `AttachedCharacter` chain has `UseAnimator`.
- source:
    - libg: the character row loader stores `DeployDelay` at `+0x5ac`, `DeployBaseAnimExportName` at `+0x5b0` and `DeployAnimationOverride` at `+0x5c0` [loader at `0x00ee1d98`, accessor `FUN_00ee1298`]; it stores each boolean one name late, so `UseAnimator` is at `+0x576` (and `IsSummoner` at `+0x572`, as [`hud.md`](hud.md) has it); the reader of `+0x576` walks `+0x2f8` to its last row [`FUN_00ee0468`]
    - libg: the graphics make the clip from the client's filter file, else a fallback file, by the row's name [the graphics virtual at `+0x138`, `FUN_00946b2c`]
    - asset: `sc/effects.sc`: `filter_deploy_unit_default` (35 frames at 60 a second: y −65 to 0 clip units over frames 0 to 14, then a squash settling to identity), `_legendary` (31 frames, from −248), `_miner`, `_skeleton`, `_bush_goblins`, `_ghost`, `_mighty_miner`, `_goblin_drill`, `_lava_golem`
    - table: `DeployBaseAnimExportName` on 156 reached 2D rows (93 `filter_deploy_unit_default`, 58 `_legendary`, 3 `_miner`, 1 `_skeleton`, 1 `_bush_goblins`); `UseAnimator` on 152 of them, e.g. `Knight`, `Giant`, `Archer`, `Musketeer`
- version: 16.402.20; data 16.635.3
- method: capstone walk of the loader's name and store sequence; decompile; the bake on the package; `tools/bake/test_bake_effects.py`.
- confidence: Known for the column, the store and the clips; Believed that the file is `sc/effects.sc` (a run-time global names it; every value of the column on a reached row is an export there).

### deploy-clip-slot: the drop plays in the hit's slot, matrix only
- decision: the drop clip plays from its first frame in the one slot the hit nudge uses, its first child's matrix composed into the body's, colour untouched; a hit replaces it and it a hit.
- source:
    - libg: the graphics store the made clip at `+0xb08`; the update copies it into the slot at `+0x4c0` with its clock `+0x4c8` at 0, where the hit routine also stores its clip [`FUN_00940d44`, hit routine at `0x0093e3d8`]; the slot's clock and drop past the last frame [function at `0x00939dec`]; matrix composed and identity colour written [`FUN_0093d2e0`]
- version: 16.402.20
- method: decompile and capstone reads; `ColourTest`.
- confidence: Known.

### deploy-clip-start: when the drop starts
- decision: on the tick a unit is first told `DEPLOYING` and was not before, not on a battle's first tick told: for a row without directional clips, or with them and `useAnimator`.
- source:
    - libg: the update's branch for a unit without a directional clip set starts the clip as the logic state becomes 4 [`FUN_00940d44`, the state at logic `+0x11c`, the last one at graphics `+0xa84`]; the branch with one, in the idle and deploy slots while state 4, starts it with `SpawnEffect` once the deploy time run passes the mark at `+0xa28` and the body's alpha is below its target, then restores it [`FUN_00940d44`; deploy time run `FUN_0108519c`, `DeployTime` less the remaining at logic `+0x15c`]; the virtual at `+0x138` stores the mark and sets the alpha to a global's percentage only for a `UseAnimator` row [`FUN_00946b2c`]; it is called with 0 by the state routine on a change from state 11 [`FUN_0107f2c8`] and with a value per unit by the unit-making routine [`FUN_0108aac8`]
    - table: `DeployTime` at row `+0x490` (named by the stat lookup [`FUN_00ee5388`])
- version: 16.402.20; data 16.635.3
- method: decompile and capstone reads; `ColourTest`.
- confidence: Known for both branches; Believed that state 4 is the API's `DEPLOYING` (the update scales the deploy frames by `DeployTime` in it), and that nothing but the `UseAnimator` branch lowers the alpha. The mark's terms and gate are `deploy-clip-mark`.

### deploy-clip-mark: a card play's units drop by the mark the play hands them
- decision: the k-th of a play's n units, made deploying at once, waits `(DeployDelay × k / n) mod DeployTime` of its deploy time run, both of the card's one character, before its drop and its `SpawnEffect` start, for a row with directional clips and `useAnimator`. A unit that waited its turn drops as it begins deploying. A card with a second character, and other makers' units, drop at once. Before the mark the unit shows at full alpha.
- source:
    - libg: the card play construction [`FUN_00e423bc`] reads the spell's summoned rows [`FUN_00f7e7d8`], `SummonCharacterSecond` [`FUN_00f7e830`], the counts [`FUN_00f7e8a8`, `FUN_00f7e8d4`], makes each unit [`FUN_00e35ab4`] at its formation offset [`FUN_00e42ce0`], sets it waiting (state 11) or deploying (4) [`FUN_0107f2c8`], then, for a row that does not tunnel [`FUN_00ee06b0`]: with no second character and the first row's `DeployTime` [`FUN_00ee0bd8`] above 0, calls the graphics' virtual `+0x138` with `(row+0x5ac × k / n) mod DeployTime`, `+0x5ac` being `DeployDelay` (the loader's store, `deploy-clip-column`) and `n` the count passed in; with a second character, with `D × θ / 360`, `θ` the offset's angle [`FUN_01394e04`] or `360 − θ` by a flag of the battle (`+0x348`'s virtual `+0x40`), `D` [`FUN_00f7e93c`] of a spell row passed in when above 0, else `DeployDelay`
    - libg: the virtual [`FUN_00946b2c`] returns unless the logic state is 4 [`FUN_010817a8`]; it stores the mark at graphics `+0xa28` and, for a `UseAnimator` row, sets the body's alpha [`FUN_0133cbc0`: a byte of alpha, clamped, times 255] to an integer at `+0x1ac` of the object at `+0xa0` of the singleton [`_DAT_01b46a80`]'s `+0x20` [`FUN_0092667c`, `FUN_00f16210`], over 100. The state routine calls it with 0 as a unit leaves state 11 [`FUN_0107f2c8`]
    - libg: other makers go through a batch routine [`FUN_0108aac8`] with its own mark, `(a × k / c) mod a`, behind a batch flag at `+0x68` [`FUN_01087158`]; its eleven callers are spawners, actions and abilities, not the card play
    - crforge: presentation-api `CardPlayFrame` (fork PR #9): a play's side, card, form, placed point and unit ids in formation order
    - table: `DeployDelay` on 60 `CHARACTER` and `BUILDING` rows (Archer 400, Musketeer 300, among them); the HUD bake writes the mark on 80 cards
- version: 16.402.20; data 16.635.3
- method: decompile read; the HUD bake on the package; `ColourTest`, `DeployTimersTest`, `tools/bake/test_bake_hud.py`.
- confidence: Known for the card play's mark, its gate and the state 4 guard; Believed that the API's formation order is the client's index `k` and its unit count the client's `n` (crforge's construction follows the client's order). Not established: the angle's convention for a card with a second character, the alpha global, and the other makers' marks (`deploy`). The deploy time run is counted on the tick clock from a unit's first tick deploying.

### deploy-timer-clip: the timer and its frames
- decision: a timer shows `troopDeployTimer_player` for a play of the side at the bottom of the view and `troopDeployTimer_enemy` for the other's, at frame `round(t × E / T)` until `T`, then `E + round(t' × (N − 1 − E) / T₂)` over `T₂ = (N − 1 − E) / fps`, then goes; `E` the `end` label. It is drawn at the HUD's scale after every other item of the scene.
- source:
    - libg: the timer's constructor picks the export by a flag, finds the `end` label and stores the length [`FUN_009d9748`]; its update [`FUN_009d9ad0`], called each frame by the container's list update, which removes it once done [`FUN_009d47a8`]; its two makers, the own side's and the other's play handlers [`FUN_00ce5b4c`, `FUN_00ce6008`, both from `FUN_0095b058`] through [`FUN_009d5d24`], which places it at the play's coordinates projected to the screen at scale 1 in a container of the battle screen
    - asset: `sc/ui.sc`: both exports 324 frames at 30 a second, `end` on frame 299, seven shapes
- version: 16.402.20; data 16.635.3
- method: decompile read; `DeployTimersTest`.
- confidence: Known for the rule; Believed that the client's "player" is the side at the bottom of a replay's view. The container is `deploy-timer-container`.

### deploy-timer-container: the timer is the battle HUD's child
- decision: the timer is drawn at the HUD's scale, after every item of the battle scene, bars included, and before the HUD's own panels.
- source:
    - libg: the maker [`FUN_009d5d24`] takes the play's coordinates through the battle scene (the handler's `+0x2f0`) to the screen [`FUN_009583bc`, then the scene's local-to-global `FUN_0133c724`], and into the container's own space [`FUN_0133c788`]. It places the timer there [`FUN_0133c550`], adds it as a child at the container's child count [`FUN_01352994`], and appends it to the container's list at `+0x1c0`. The container is the handler's `+0x300`, the handler a singleton [`_DAT_01b57038`, `FUN_00ce57cc`]
    - libg: the constructor [`FUN_009d9748`] calls [`FUN_0133cbc0`] with 1.0 on the clip: that writes a byte of alpha (the value clamped to 0..1, times 255), not a scale, and no scale is set on the clip. The first pass read it as scale 1
    - libg: the container's class, constructor [`FUN_009cd390`] (vtable `0x01998d10`), made by [`FUN_009d8154`], set up by [`FUN_009cd4ec`], which loads `HUD_taunt` and `HUD_rightMiddle` with `crowns_red`, `crowns_blue`, `starEnemy`, `starPlayer` and the score fields: the battle HUD. Its flag at `+0x29c` hides each timer in the list update [`FUN_009d47a8`], and the two play handlers make no timer while it is set [`FUN_00ce5b4c`, `FUN_00ce6008`]
- version: 16.402.20
- method: decompile read.
- confidence: Known that the container is the battle HUD and that the timer has no scale of its own. The stage's size, and so the timer's size against a unit, is `hud-031` (#123). Believed that the HUD draws over the battle scene and that a later child draws over earlier ones (the draw traversal was not read, W-05 G9). Believed that the layer the HUD is added to, the game's main object's `+0x160` [`FUN_00cde59c`], is at the stage's scale: its maker was not found. The renderer draws the HUD's panels after the timer.

### deploy-timer-sounds: the timer's tick and ding
- decision: every play that makes a timer, a card of several units too, cues `deploy_timer_tick:player` or `:enemy` on its tick and on each tick a quarter of the deploy time or more after the last one, while under the deploy time, then `deploy_timer_ding:player` or `:enemy` on the first tick at it. The player's for a play of side 0, the audio's listener. The audio bake writes the four globals from `sounds.csv`'s `deploy timer tick`, `enemy deploy timer tick`, `deploy timer ding` and `enemy deploy timer ding`.
- source:
    - libg: the constructor [`FUN_009d9748`], with its last argument set (the maker always sets it), loads two sounds: `+0xa0` from the slot at `0x01a7f398` for the own side's handler, else `0x01a7f390`; `+0xb0` from `0x01a7f3a8`, else `0x01a7f3a0` [`FUN_013816c0`]
    - libg: the update [`FUN_009d9ad0`] while `t < T`: on each update it counts `+0x90` (0 at first) down by the update's time and, at or under 0, plays `+0xa0` [`FUN_00dba864`] and sets `+0x90` to `T × 0.25`. As `t` reaches `T`: it plays `+0xb0` and moves to the rest of the clip, which plays nothing
    - libg: the four paths are string constants, `soundbanks/ui_battle_general/ui_battle_general_deploy_timer_tick`, `_deploy_timer_ding`, `_enemy_deploy_timer_tick` and `_enemy_deploy_timer_ding`, reached through the slots
    - table: `sounds.csv`: the four rows, in `soundbanks/ui_battle_general.bank`
- version: 16.402.20; data 16.635.3
- method: decompile read; `DeployTimersTest`, `CueRulesTest`, `test_bake_audio.py`.
- confidence: Known for when each sounds and which is which by role (the first slot on each tick, the second at the end). Believed which path each slot holds: the slots' strings are filled at start-up and were not traced to their writer, so the pairing is by role and by the flag that picks the `_player` clip. The client counts on its frames; here on the 50 ms tick (`audio-deploy-timer`).

### deploy-timer-row: which card shows one, and for how long
- decision: the HUD bake writes for each card the row and `DeployTime` each side's rule reads, and its unit count; a row with `SpawnPathfindSpeed` shows none.
- source:
    - libg: the own side's handler reads the spell's first summoned row and its count [`FUN_00f7e840`, `FUN_00f7e8a8`], the other's `SummonCharacter` and `SummonNumber` [`FUN_00f7e828`, `FUN_00f7e838`]; each makes the timer only if the row's `+0x580` is 0, `SpawnPathfindSpeed` [stored by the loader at `0x00ede8a8`], over `DeployTime` [`FUN_00ee0bd8`, `+0x490`]
    - libg: the spell loader stores `SummonCharacter` at `+0xa8`, `SummonNumber` held to at least 1 at `+0x150`, `SummonCharacterSecond` at `+0xb0`, its count at `+0x164`, and `SummonCharactersList` at `+0x2e8` with its count at `+0x2f4` [spell loader from `0x00f7c738`]
    - table: `spells_characters.csv`, `spells_buildings.csv`, `spells_evolved.csv`, `spells_other.csv`, `spells_hero_form.csv`: their `Summon*` and `EvolvedSpells` columns; no `SummonCharactersList` column
- version: 16.402.20; data 16.635.3
- method: decompile and capstone reads; the bake on the package; `tools/bake/test_bake_hud.py`.
- confidence: Known.

### deploy-timer-play: when and where a timer is made
- decision: each card play the API tells starts a timer on its tick at its placed point, for a card of any number of units. An evolved play reads its evolved card; a hero play reads the card's own; a Mirror's shows none.
- source:
    - crforge: presentation-api `TickFrame.plays`, `CardPlayFrame` (fork PR #9): each play that put its card down, on its tick, with its side, the card from the hand, its form and the placed point the battle put it down at
- version: data 16.635.3
- method: `DeployTimersTest`.
- confidence: Known that the API's point is the battle's placed point; Believed that the client's handler takes that point (its coordinates were not traced to the command). How the client's handler resolves a hero form or a Mirror's repeated card was not read (`deploy-timer`).
