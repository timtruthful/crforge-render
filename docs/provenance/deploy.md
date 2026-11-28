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
- decision: a unit a play made deploying at once, of a row with directional clips and `useAnimator`, holds its drop and its `SpawnEffect` (picture and sound) until its deploy time run reaches its mark, shown at `SPELL_DRAG_OBJECT_ALPHA` × 0.01 until then. With no second character the k-th of n takes `(DeployDelay × k / n) mod DeployTime`, both of the first row; with one, `D × θ′ / 360` (`deploy-clip-angle`). A unit that waited its turn drops as it begins deploying. Other makers' units drop at once. The row is the one the play put down (`deploy-timer-play`).
- source:
    - libg: the card play construction [`FUN_00e423bc`] reads the spell's summoned rows [`FUN_00f7e7d8`], `SummonCharacterSecond` [`FUN_00f7e830`], the counts [`FUN_00f7e8a8`, `FUN_00f7e8d4`], makes each unit [`FUN_00e35ab4`] at its formation offset [`FUN_00e42ce0`], sets it waiting (state 11) or deploying (4) [`FUN_0107f2c8`], then, for a row that does not tunnel [`FUN_00ee06b0`]: with no second character and the first row's `DeployTime` [`FUN_00ee0bd8`] above 0, calls the graphics' virtual `+0x138` with `(row+0x5ac × k / n) mod DeployTime`, `+0x5ac` being `DeployDelay` (the loader's store, `deploy-clip-column`) and `n` the count passed in; with a second character, with `D × θ / 360`, `θ` the offset's angle [`FUN_01394e04`] or `360 − θ` by a flag of the battle (`+0x348`'s virtual `+0x40`), `D` [`FUN_00f7e93c`] of a spell row passed in when above 0, else `DeployDelay`
    - libg: the virtual [`FUN_00946b2c`] returns unless the logic state is 4 [`FUN_010817a8`]; it stores the mark at graphics `+0xa28` and, for a `UseAnimator` row, sets the body's alpha [`FUN_0133cbc0`: a byte of alpha, clamped, times 255] to an integer at `+0x1ac` of the object at `+0xa0` of the singleton [`_DAT_01b46a80`]'s `+0x20` [`FUN_0092667c`, `FUN_00f16210`], over 100. The state routine calls it with 0 as a unit leaves state 11 [`FUN_0107f2c8`]
    - libg: other makers go through a batch routine [`FUN_0108aac8`] with its own mark, `(a × k / c) mod a`, behind a batch flag at `+0x68` [`FUN_01087158`]; its eleven callers are spawners, actions and abilities, not the card play
    - crforge: presentation-api `CardPlayFrame` (fork PR #9): a play's side, card, form, placed point and unit ids in formation order
    - table: `DeployDelay` on 60 `CHARACTER` and `BUILDING` rows (Archer 400, Musketeer 300, among them); the HUD bake writes the mark on 80 cards
- version: 16.402.20; data 16.635.3
- method: decompile read; the HUD bake on the package; `ColourTest`, `DeployTimersTest`, `tools/bake/test_bake_hud.py`.
    - libg (third pass): the same construction, before the mark, makes a unit other than the first waiting (state 11, its wait at `+0x128`) when the played card's own row (`param_10`, the hand card's `FUN_00f80654`, passed by the play routine [`FUN_0109f47c`]) has `SummonDeployDelay` [`+0x140`, `FUN_00f7e93c`; spell loader `0x00f7c738`] above 0, its wait `SummonDeployDelay × k`; by `SummonDeployDelaySecond` [`+0x144`, `FUN_00f7e944`] for the second group; by the delay list [`+0x318`] for a listed unit. `n` is the play routine's count: the played row's `SummonNumber` [`FUN_00f7e838`] unless its byte `+0x17b` [`FUN_00f7e704`] is set
    - libg: the alpha: the getter [`FUN_00f16210`] is the client globals' (`hud-034`), whose loader stores `SPELL_DRAG_OBJECT_ALPHA` at `+0x1ac` (`hud-032`, the store at `0x00ef2758`, [`hud.md`](hud.md))
    - table: Skeletons (`DeployDelay` 400, 3 units, no `SummonDeployDelay`) mark 0, 133 and 266 ms; Archers' card has a `SummonDeployDelay` of 100, so its second unit waits and takes none
- confidence: Known for the card play's mark, its gate, the wait and the state 4 guard, and for the alpha's global. Believed that the API's formation order is the client's index `k`; the client's `n` is `SummonNumber` (unless the `+0x17b` flag), here the API's unit count, equal for a card of one group. Not established: the other makers' marks (`deploy`). The deploy time run is counted on the tick clock from a unit's first tick deploying.

### deploy-clip-angle: a card with a second character marks its units by their angle
- decision: a unit of a card with a `SummonCharacterSecond` takes `D × θ′ / 360` (integers), `θ` the client's angle of its offset from the placed point, `θ′ = θ` for side 1 and `360 − θ` for side 0, `D` the played (hand) card's own `SummonDeployDelay` when above 0, else the first row's `DeployDelay`. The offset is the unit's place on the play's tick less the placed point.
- source:
    - libg: the construction [`FUN_00e423bc`], when `SummonCharacterSecond` [`FUN_00f7e830`] is set: `θ` = [`FUN_01394e04`] on the unit's offset (`local_78`, from the formation [`FUN_00e42ce0`] or the list's offsets [`FUN_00f7e8f8`], before the length clamp); `360 − θ` unless the team index (the battle's `+0x348` virtual `+0x40` on the player's index, 2 for the leader at `+0x28`) is not 0; `D` = `param_10`'s `+0x140` when `param_10` is set and it is above 0, else the first row's `+0x5ac`; the virtual `+0x138` with `D × θ′ / 360`. No `DeployTime` gate
    - libg: the angle [`FUN_013946d4`]: 0 for (0, 0); by quadrant, an arctangent table at `DAT_004432d8` indexed by `(smaller << 7) / larger` and added to or taken from 90, 180, 270 or 360; the table's 129 entries read from `captured/libg.decrypted.so` (ELF vaddr `0x3432d8`) equal `round(atan(i / 128))` in degrees
    - crforge: `Formation` and `CardPlacement` turn side 0's formation offsets by the flag the client derives from the same team index (`sideFlag` 1 for side 0), from which side 0 is taken as team 0
    - table: `GoblinGang` (`SummonDeployDelay` 100), `Rascals` and `Goblinstein` (no `SummonDeployDelay`, first rows' `DeployDelay` 0) and their hero rows; the HUD bake writes `{"angle": true, "delayMs"}` on 5 cards
- version: 16.402.20; data 16.635.3
- method: decompile; `python3 -I` read of the table; `CardPlaysTest`.
- confidence: Known for the rule and the table. Believed: that the team index 0 is crforge's side 0; that the unit's place on the play's tick less the placed point is its offset (the client takes the offset before the length clamp and the creation inset, which the API does not tell).

### deploy-spawn-clip: who names a spawned unit's drop clip (issue #177)
- decision: nothing drawn changes. A spawned unit keeps its own row's drop clip and drops at once: the client's maker names the clip and hands a mark, and the presentation API tells neither a unit's maker nor its batch (fork `67e2dd5b`), asked of the fork in #195.
- source:
    - libg: `FUN_010ca5ec` makes a unit (`FUN_00e35ab4`) at its maker's place, moved 1500 along the length under tests not identified (`+0x389` of the maker's data, `FUN_00ee0580` of the made row), sets its state 4 (`FUN_0107f2c8`), and hands its graphics (`+0x58`, slot `+0x140`) the maker's row's (`FUN_0107e050`) `+0x288` string when its length (`+0x28c`) is not 0, else `"filter_deploy_unit_default"`
    - libg: `FUN_010a06ec`, with entries from the battle's mode (`FUN_00f2d738`), makes each entry's row 9000 in from a side's end and, when the entry's `+0x50` is empty, hands `"filter_deploy_unit_default"` through the same slot
    - libg: `SpawnDeployBaseAnim` is read by `FUN_00ec3f50` (a by-name getter returning `+0x128`), `FUN_00f5b14c` (the projectile loader, to `+0x158`), `FUN_00fad2e0` (to `+0x100`, beside `CardDataForStats`) and `FUN_00fad46c`; `ReSpawnDeployBaseAnim` by `FUN_00fa420c` and `FUN_00fa4508`; `DeathSpawnDeployBaseAnim` by none found
    - table (16.635.3): `SpawnDeployBaseAnim` on `buildings.toml`, `area_effect_objects.toml` (`Graveyard`: `filter_deploy_unit_skeleton`) and character rows (`clone`, `skeleton_king`, `megamonk`, `goblindrilldig`, `globalclone`, `ram_rider`, `battleram` among them); `DeathSpawnDeployBaseAnim` `filter_deploy_unit_miner` on several rows
    - fork: `EntityFrame` (fork `67e2dd5b`) carries a rider's `carrierId`, no maker for any other unit; `CardPlayFrame.unitIds` lists a card play's units only
- version: code 16.402.20; data 16.635.3; fork `67e2dd5b`
- method: Ghidra queries (FIND, DECOMPILE, FUNC) over a private copy of the analysed project; the decoded 16.635.3 tables.
- confidence: Known: the two makers' routines read and the clip each names; the loaders of the column. Believed: that `+0x288` of a character's data is its `SpawnDeployBaseAnim` (its loader's offset was not tied to it). Not established: which routine each of the battle core's spawns takes, and which makers set the mark's flag.

### deploy-timer-clip: the timer and its frames
- decision: a timer shows `troopDeployTimer_player` for a play of the side at the bottom of the view and `troopDeployTimer_enemy` for the other's, at frame `round(t × E / T)` until `T`, then `E + round(t' × (N − 1 − E) / T₂)` over `T₂ = (N − 1 − E) / fps`, then goes; `E` the `end` label. It is drawn at the HUD's scale after every other item of the scene.
- source:
    - libg: the timer's constructor picks the export by a flag, finds the `end` label and stores the length [`FUN_009d9748`]; its update [`FUN_009d9ad0`], called each frame by the container's list update, which removes it once done [`FUN_009d47a8`]; its two makers, the own side's and the other's play handlers [`FUN_00ce5b4c`, `FUN_00ce6008`, both from `FUN_0095b058`] through [`FUN_009d5d24`], which places it at the play's coordinates projected to the screen at scale 1 in a container of the battle screen
    - asset: `sc/ui.sc`: both exports 324 frames at 30 a second, `end` on frame 299, seven shapes
- version: 16.402.20; data 16.635.3
- method: decompile read; `DeployTimersTest`.
- confidence: Known for the rule; Believed that the client's "player" is the side at the bottom of a replay's view. The container is `deploy-timer-container`.

### deploy-timer-container: the timer is the battle HUD's child
- decision: the timer is drawn at the HUD's scale, after every item of the battle scene, bars included, and after the HUD's own panels.
- source:
    - libg: the maker [`FUN_009d5d24`] takes the play's coordinates through the battle scene (the handler's `+0x2f0`) to the screen [`FUN_009583bc`, then the scene's local-to-global `FUN_0133c724`], and into the container's own space [`FUN_0133c788`]. It places the timer there [`FUN_0133c550`], adds it as a child at the container's child count [`FUN_01352994`], and appends it to the container's list at `+0x1c0`. The container is the handler's `+0x300`, the handler a singleton [`_DAT_01b57038`, `FUN_00ce57cc`]
    - libg: the constructor [`FUN_009d9748`] calls [`FUN_0133cbc0`] with 1.0 on the clip: that writes a byte of alpha (the value clamped to 0..1, times 255), not a scale, and no scale is set on the clip. The first pass read it as scale 1
    - libg: the container's class, constructor [`FUN_009cd390`] (vtable `0x01998d10`), made by [`FUN_009d8154`], set up by [`FUN_009cd4ec`], which loads `HUD_taunt` and `HUD_rightMiddle` with `crowns_red`, `crowns_blue`, `starEnemy`, `starPlayer` and the score fields: the battle HUD. Its flag at `+0x29c` hides each timer in the list update [`FUN_009d47a8`], and the two play handlers make no timer while it is set [`FUN_00ce5b4c`, `FUN_00ce6008`]
- version: 16.402.20
- method: decompile read.
- confidence: Known that the container is the battle HUD and that the timer has no scale of its own. The stage's size, and so the timer's size against a unit, is `hud-031` (#123). Believed that the HUD draws over the battle scene and that a later child draws over earlier ones (the draw traversal was not read, W-05 G9). Believed that the layer the HUD is added to, the game's main object's `+0x160` [`FUN_00cde59c`], is at the stage's scale: its maker was not found. The renderer draws the timer after the HUD's panels, as the client adds it after the HUD's children made at set-up.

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
    - table: `spells_characters.csv`, `spells_buildings.csv`, `spells_evolved.csv`, `spells_other.csv`, `spells_hero_form.csv`: their `Summon*` and `EvolvedSpells` columns; no `SummonCharactersList` column. Their TOML overrides (`csv_logic/**/*.toml`, a `SPELL_*` row or a bare row in the table's own `spells_*.toml`) set the columns they name over the CSV row, `SummonCharactersList` on 9 rows (`IceWizard`, `ElectroWizard`, `ThreeMusketeers`, `Giant_EV1`, `AngryBarbarians_EV1`, `SkeletonArmy_EV1`, `IceWizard_hero`, `ElectroWizard_hero`, `Tombstone_hero`) and `EvolvedSpells` on 19 cards; the HUD bake reads the merged row (`Rows.spells`, which matches the audio bake's `read_spells` on `EvolvedSpells` and `CardForm` for all 375 rows) (#146)
- version: 16.402.20; data 16.635.3
- method: decompile and capstone reads; the bake on the package; `tools/bake/test_bake_hud.py`.
    - libg (issue #171): the other side's handler [`FUN_00ce6008`] gates the timer on `SummonNumber` above 0 [`FUN_00f7e838`, `+0x150`] and a set `SummonCharacter` [`FUN_00f7e828`, `+0xa8`]; the loader [`FUN_00f7c738`] writes `+0xa8` only from the `SummonCharacter` column, and the list's rows only to `+0x2e8`, with no fallback between them. Reproduced on a scratch replay: a side-1 Electro Wizard, plain or hero, makes no `troopDeployTimer_enemy`; a side-0 one makes `troopDeployTimer_player`
- confidence: Known for the client's rule and the rows. Believed that the client's tables merge the TOML over the CSV as crforge's decoded tables do: the client's TOML loader was not read.

### deploy-timer-play: when and where a timer is made
- decision: each card play the API tells starts a timer on its tick at its placed point, for a card of any number of units. The timer and the marks read the row the play put down: an evolved play its evolved card, a hero play its hero card (the first of its `EvolvedSpells` naming `CardForm = HeroForm`), else the card's own; a Mirror's play the side's last card told that was not a Mirror, in the form the API tells; none for a Mirror with no such card.
- source:
    - libg: the HUD bake takes a card's evolved card by the play's form resolver's rule [`FUN_00f7dbd8`, the spell row's virtual `+0x1f0`] (`audio-030`): the first of the card's `EvolvedSpells` (its merged row, `deploy-timer-row`) that is not `CardForm = HeroForm`, else none. It writes this as the card's `evolved`. Since #146, `Knight_EV1`, `Giant_EV1` and `Mirror_EV1` come from the TOML lists alone
    - crforge: presentation-api `TickFrame.plays`, `CardPlayFrame` (fork PR #9): each play that put its card down, on its tick, with its side, the card from the hand, its form and the placed point the battle put it down at
- version: rule 16.402.20; data 16.635.3
- method: `DeployTimersTest`.
    - libg (third pass): the battle graphics' play handler [`FUN_0095b058`] hands the played card (the logic's card struct, its row, a second word and its form bits) to the own side's and the other's handlers [`FUN_00ce5b4c`, `FUN_00ce6008`], and each takes the row through [`FUN_00f80680`], the card's row's virtual `+0x1f0`, the resolver [`FUN_00f7dbd8`]: the card's second word [`FUN_00f8065c`] when set, else the first of `EvolvedSpells` whose form id is the card's form (its low 4 bits [`FUN_00f805d0`]), else the row. The play routine [`FUN_0109f47c`] makes the units from the same resolver's row
    - libg: the play's caller [`FUN_0109ea68`] keeps the card played at the player's `+0x258` unless its row is a Mirror (`+0x179` [`FUN_00f7edfc`]); the player's last card at `+0x270` is what the Mirror's elixir and its queued play read [`FUN_010a3e98`, `FUN_010a4304`, `FUN_010a35c4`]
    - table: 18 cards name a hero row in 16.635.3; `Mirror`, `Mirror_EV1` and `Mirror_hero` have `Mirror`
- confidence: Known that the API's point is the battle's placed point, and that the handler reads the resolver's row, the same the units come from. Believed that the client's handler takes that point (its coordinates were not traced to the command); that a hero play's form matches its hero row (`CardForm = HeroForm`, as `audio-030`); and that a Mirror's card holds the repeated card in the form played in its second word (its writer was not read; the logic keeps the last card that was not a Mirror, and the API tells the Mirror's form as the repeated card's).
