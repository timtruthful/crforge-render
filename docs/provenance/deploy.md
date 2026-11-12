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
- confidence: Known for both branches; Believed that state 4 is the API's `DEPLOYING` (the update scales the deploy frames by `DeployTime` in it), that a play's single or first unit has mark 0, and that nothing but the `UseAnimator` branch lowers the alpha. The global, the mark of a play's other units and the unit-making routine's gate were not read (`deploy`).

### deploy-timer-clip: the timer and its frames
- decision: a timer shows `troopDeployTimer_player` for a play of the side at the bottom of the view and `troopDeployTimer_enemy` for the other's, at frame `round(t × E / T)` until `T`, then `E + round(t' × (N − 1 − E) / T₂)` over `T₂ = (N − 1 − E) / fps`, then goes; `E` the `end` label.
- source:
    - libg: the timer's constructor picks the export by a flag, finds the `end` label and stores the length [`FUN_009d9748`]; its update [`FUN_009d9ad0`], called each frame by the container's list update, which removes it once done [`FUN_009d47a8`]; its two makers, the own side's and the other's play handlers [`FUN_00ce5b4c`, `FUN_00ce6008`, both from `FUN_0095b058`] through [`FUN_009d5d24`], which places it at the play's coordinates projected to the screen at scale 1 in a container of the battle screen
    - asset: `sc/ui.sc`: both exports 324 frames at 30 a second, `end` on frame 299, seven shapes
- version: 16.402.20; data 16.635.3
- method: decompile read; `DeployTimersTest`.
- confidence: Known for the rule; Believed that the client's "player" is the side at the bottom of a replay's view; the container, so the scale and order, is not identified (`deploy-timer`).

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
- decision: a card that leaves its side's hand was played on that tick; for a card of one unit, the timer starts at that tick at its unit's first told position; a card of several units shows none.
- source:
    - crforge: presentation-api `SideFrame.hand`; the API tells no play and no point (W-02, [`../findings/events-the-sim-does-not-expose.md`](../findings/events-the-sim-does-not-expose.md))
    - crforge: `core/.../battle/deploy/CardPlacement.java`, `Formation.offset` (0 for one unit) @ the fork the build names: a unit is created on the placed point, moved by the column clamp and the creation inset only
    - run: a scratch harness test on `archer-duel` and `roster-battle` (not committed): every play's card left the hand on the tick its units first appeared, all `DEPLOYING` or `WAITING_TO_DEPLOY`
- version: data 16.635.3
- method: as above; `DeployTimersTest`.
- confidence: Known for the hand and the tick on the committed traces; Believed that the client's point is the placed one (the handler's coordinates were not traced to the command); the several-unit case is not drawn (`deploy-timer`).
