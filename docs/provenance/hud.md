# HUD provenance

Decisions from [`../findings/hud.md`](../findings/hud.md).

**Data source.** Paths inside `split_3.apk` of `Clash Royale_160635007.xapk` under `assets/`: client 16.635.7, data 16.635.3.

**Code source for `libg` entries.** `clash-royale-rl/captured/libg.decrypted.so`, client 16.402.20, through the analysed Ghidra project, read-only and with no re-analysis (`event-emission.md` gives the hash). Locations are given by anchor strings, as the [rules](README.md) ask. To find one again, look up the string and follow its references.

**Method for asset entries.** `tools/bake/bake_hud.py` and its lock, `tools/bake/hud.lock.json`, which reuse the SC reader of `tools/bake/bake_roster.py`.

### hud-001: The battle HUD's clips come from `sc/ui.sc`
- decision: draw the timer, hand, elixir bar and crowns from the exports listed in the finding.
- source:
    - asset: sc/ui.sc, exports `HUD_player`, `HUD_topRight`, `HUD_topRight_replay`, `HUD_topRight_overtime`, `HUD_topRight_replay_overtime`, `HUD_topRight_double_elixir`, `HUD_rightMiddle`, `HUD_topLeft`, `Replay_HUD_player_bottomMiddle`, `Replay_HUD_enermy_topMiddle`
- version: 16.635.3
- method: as above.
- confidence: Known for what the clips hold; Believed for what each is for, from its name.
- notes: whether the client loads further files for the HUD is open.

### hud-002: Health bars are chosen by the client table's rows
- decision: take a bar's exports from its row. An entity's row is its own `HealthBar` column (`hud-011`), and one with no `HealthBar` takes `Medium`, tracked as approximated in `hud-gaps` in the parity list. `MinimumHitpointValue` is not used.
- source:
    - table: csv_client/health_bars.csv, rows `Small`, `Medium`, `High`, `Tower`, `Summoner`
    - table: csv_logic rows, column `HealthBar`
    - asset: sc/ui.sc, exports `hp_player_*` and `hp_enemy_*`, each with a 100-frame `bar`
- version: 16.635.3
- method: as above.
- confidence: Known for the rows and clips, with the frame by share of hit points in `hud-009`; Believed for `HealthBar` naming the row, as `hud-011`.
- notes: `csv_client/healthbars.toml` describes bars too. Which applies on this build is open.

### hud-003: Text fields are read from the `.sc` text chunk
- decision: read a field's font, box and colours from the 40-byte struct described in the finding.
- source:
    - asset: sc/ui.sc, the second chunk after the data storage: 2,706 fields
- version: 16.635.3
- method: the stride came from the chunk's length over its count. Font indices resolved to font names on every field, and the box and colours were read on the HUD's fields.
- confidence: Known for font, box and colour offsets; Believed for colour order and the size byte.

### hud-004: `Supercell-Magic` and `SC CCBackBeat` are the shipped fonts of the same names
- decision: draw those fields with `font/supercell-magic_0.ttf` and `font/sc_ccbackbeatregular.ttf`, each field in the font it names, with no substitution. A reached field naming any other font is not drawn, and the bake lists it in `hud-manifest.json`'s `gaps`.
- source:
    - asset: font/supercell-magic_0.ttf and font/sc_ccbackbeatregular.ttf, `name` table ids 1 and 4
    - asset: sc/ui.sc, text field font names
- version: 16.635.3
- method: read each font's `name` table and compared it with the field's font name.
- confidence: Known for the equal names; Believed that the client resolves fonts by this name, as its code was not read.
- notes: the other six names have no file of that name, and remain open in the finding. No field drawn today names `SC CCBackBeat`: of those reached, only `clan` does, and it stands empty.

### hud-005: Labels come from the client's text table
- decision: `TID_TIME_LEFT`, `TID_OVERTIME` and `TID_NEXT_CARD` show their `EN` column.
- source:
    - table: csv_client/texts.csv, rows of those names
- version: 16.635.3
- method: as above.
- confidence: Known for the rows; Believed for a field's name selecting its row, and for English.

### hud-006: A replay takes the replay layout, with side 0's panel at the bottom
- decision: draw `Replay_HUD_player_bottomMiddle` for the view's bottom side and `Replay_HUD_enermy_topMiddle` for the other.
- source:
    - libg: the function holding the strings `Replay_HUD_player_bottomMiddle`, `Replay_HUD_enermy_topMiddle` and `HUD_player`. Answered which layout a replay uses.
- version: 16.402.20; clips 16.635.3
- method: decompile read.
- confidence: Known for the client's choice by side; Believed that the view's bottom side stands for side 0's slot when the view is turned.

### hud-007: The HUD's anchors
- decision: anchor the panels, timer and crowns at the points in the finding.
- source:
    - libg: the setup functions holding `HUD_topRight_replay`, `HUD_topRight_replay_overtime` and `HUD_rightMiddle`, and the error string `cannot find timeLeft from HUD_topRight`. Answered where each clip is placed.
- version: 16.402.20
- method: decompile read.
- confidence: Known for the anchors as shares of the stage; the stage's own size is not read, see `hud-layout` in the parity list.

### hud-008: The clock and the multiplier
- decision: print the clock as `M:SS`; hide `elixirRegen` at 1x and write `x2` or `x3` otherwise, running the clip once from the change.
- source:
    - libg: the HUD update holding `print_extra_time`, `TID_TIME_M_S` and `elixirRegen`; the function holding `x%d.%d`. Answered the text's format and the threshold.
    - table: csv_logic/battle_timelines.csv, row `Default`: `SectionLength`, `SectionType`, `ElixirRateVisible`
    - crforge: `core/.../battle/match/Timeline.java`, `sectionLeftMs` and `overtime`
- version: 16.402.20; rows 16.635.3
- method: decompile read, table read.
- confidence: Known for the format, threshold and rows, and for rounding up from `hud-017`.

### hud-009: The health bar's frame
- decision: `(1 - hp / max) * (frames - 1)`, clamped; `hpNumber` shows the hit points.
- source:
    - libg: the function holding `hpNumber`. Answered the frame rule and the number.
- version: 16.402.20
- method: decompile read.
- confidence: Known.

### hud-010: The elixir bar's fill
- decision: the body scales to `(bar - end) * share` from its origin, and the end sits at its right edge.
- source:
    - libg: the panel setup holding `bar_body`, `bar_end`, `bar_bg`, and the bar helper it constructs. Answered how a share becomes a width.
- version: 16.402.20
- method: decompile read.
- confidence: Known for the geometry. The share is set by `hud-023`.

### hud-011: Which bar a unit takes
- decision: a row's `HealthBar` names the bar and `HealthBarOffsetY` moves it, and rows not baked fall back by size. A row with an offset and no `HealthBar`, such as `BombTower` and `Tesla`, keeps its offset and takes `Medium`.
- source:
    - table: csv_logic rows, columns `HealthBar`, `HealthBarOffsetY`
    - table: csv_client/health_bars.csv
- version: 16.635.3
- method: `bake_hud.py`.
- confidence: Known for the columns; Believed for the offset's unit being stage units; the fallback is a tracked approximation.

### hud-012: Card icons
- decision: a card's icon is its row's `IconFile`, in its `IconSWF` or else `sc/ui_spells.sc`.
- source:
    - table: csv_logic/spells_characters.csv, spells_buildings.csv, spells_other.csv and the evolved and hero tables, columns `IconSWF`, `IconFile`
    - asset: sc/ui_spells.sc exports
- version: 16.635.3
- method: `bake_hud.py`; `hud-manifest.json` lists the cards with no such export.
- confidence: Known for the columns and exports; Believed for the default file, since the rows that leave it empty resolve there.

### hud-013: The elixir bar's tip, flow and requirement clips (rules replaced by `hud-023`)
- decision: superseded by `hud-023`, which read the client's rules. Until then, `bar_tip` sat with its right edge on the fill's end, narrowed to stay on the bar, `bar_flow` was scaled to the share the fill covers, both looped on their own clocks, and `elixirRequirementBar` showed the cost of the hand's cheapest card. The frames below still stand.
- source:
    - asset: sc/ui.sc, the clip `elixir_bar` of `Replay_HUD_player_bottomMiddle`, children `bar_tip`, `bar_flow` and `elixirRequirementBar`, read frame by frame
    - crforge: presentation-api/src/main/java/org/crforge/presentation/CardFrame.java:13 (`cost`)
- version: 16.635.3
- method: the SC reader of `bake_hud.py`, printing each frame's placement.
- confidence: Known for the frames; Believed for what each clip is for, from its name and frames. How the client drives them was not read, so the rules are chosen and listed as approximated in `hud-elixir`.

### hud-014: An unplayable hand card is dimmed
- decision: a hand card whose `available` is false draws its icon at half brightness. Its cost badge is not dimmed, nor is the next card, which is never `available`.
- source:
    - crforge: presentation-api/src/main/java/org/crforge/presentation/CardFrame.java:19 (`available`)
    - crforge: desktop/src/main/java/org/crforge/desktop/presentation/TickFrames.java:90
- version: 16.635.3
- method: code read of the fork at `b2c663a9`.
- confidence: Known for the field; the amount is chosen by eye, as the client's look was not read, and listed as approximated in `hud-hand`.

### hud-015: The level badge
- decision: a unit's or tower's bar shows `EntityFrame.level` in its `level` text field, and nothing for `NO_LEVEL`. The gold restyle is not drawn.
- source:
    - libg: the bar maker holding `level`, `chef_upgrade_shield` and `downgrade_shield` (`FUN_0093f7a8`). Answered the text: the level index plus the rarity's offset plus 1, restyled and recoloured `0xffffdb16` when a second field is above 0.
    - libg: the function holding `level` and `snappoint_for_level_bg` (`FUN_00953574`), which sets a `level` text to the level it is given.
    - asset: sc/ui.sc, the `level` text field of every `hp_*` bar clip
    - crforge: presentation-api/src/main/java/org/crforge/presentation/EntityFrame.java (`level`, `NO_LEVEL`), fork `d12a73e1`
- version: 16.402.20; clips 16.635.3
- method: decompile read; the fork's Javadoc says its level counts from 1 across rarities as the match counts a card's level.
- confidence: Known for the text's rule; Believed that the fork's level equals the client's sum; the restyle's field is Unknown.

### hud-016: The clock moves between its clips
- decision: in the 15 frames after overtime begins, the normal clip plays from `out_start` and the overtime clip from `in_start`; then the overtime clip holds `in_end`. The normal clip's multiplier is hidden at once, and the overtime clip's plays from frame 0.
- source:
    - libg: the HUD update holding `out_start`, `in_start`, `print_extra_time` and `TID_TIME_M_S` (`FUN_009d38c4`)
    - libg: the multiplier's setter holding `x%d.%d` (`FUN_009d5158`)
    - asset: sc/ui.sc, `HUD_topRight_replay` labels `out_start` 0 and `out_end` 14, `HUD_topRight_replay_overtime` labels `in_start` 0 and `in_end` 14, both at 30 frames a second
- version: 16.402.20; clips 16.635.3
- method: decompile read; frames read with the SC reader of `bake_hud.py`.
- confidence: Known.

### hud-017: The clock's seconds round up
- decision: the clock shows the section's milliseconds left divided by 1000, rounded up.
- source:
    - libg: the seconds accessor the HUD update calls first (`FUN_00e566d8`): `(end - now + 999) / 1000`, clamped at 0
- version: 16.402.20
- method: decompile read.
- confidence: Known; replaces the belief in `hud-008`.

### hud-018: The 60 and 30 seconds' banners and the rate's banner
- decision: crossing to 60 or 30 seconds left within a section starts `print_60secondsLeft_overtime` or `print_30secondsLeft`. A new elixir rate starts `print_elixir_speed`, reading `TID_ELIXIR_MULTIPLIER` with the rate, once the banner before it has played out. One banner plays at a time. All are drawn at the stage's middle, centred along x on what they draw, at scale 1.
- source:
    - libg: the HUD update (`FUN_009d38c4`) holding `print_60secondsLeft_overtime`, `print_30secondsLeft`: the crossings, the timeline flag that stops the 60 seconds' banner, and the due flag of a new rate
    - libg: the banner maker of those two (`FUN_009d4f44`), which places them at a point `FUN_00cdf674` computes from the arena's size through the camera
    - libg: the function holding `print_elixir_speed` and `TID_ELIXIR_MULTIPLIER` (`FUN_009d4fe0`)
    - table: csv_client/texts.csv, rows `TID_60`, `TID_30`, `TID_SECONDS`, `TID_LEFT`, `TID_ELIXIR_MULTIPLIER`
    - table: csv_logic/battle_timelines.csv, row `Default`: `SectionFlags` empty, `ElixirNotifyChange` true
    - asset: sc/ui.sc, the three exports and their text fields
- version: 16.402.20; rows and clips 16.635.3
- method: decompile read, with the string destructor `FUN_0152fcc4` taken as returning (Ghidra marks it as not returning, which cuts its callers short; the flag was cleared in memory, never saved).
- confidence: Known for the triggers, order and text; Believed that the flag stopping the 60 seconds' banner is `SectionFlags` and is unset on `Default`, and that the point is the arena's middle; the rate banner's placement and every banner's scale are chosen.

### hud-019: What was read and not drawn
- decision: `print_extra_time`, `print_endTimer`, `print_tiebreaker` and card-play motion are not drawn, and stay tracked gaps.
- source:
    - libg: `FUN_009d38c4` makes `print_extra_time` through the generic banner maker (`FUN_0098f3d8`) with no segment or placement in the code read; `print_endTimer`'s frame follows the time left past a threshold read from a field (`FUN_00f3df34`) not resolved
    - libg: the hand's panel setup holding `cardArea1`, `cardArea2`, `cardArea` (`FUN_009d8898`), and the card item class (vtable `0x019996c0`): creation, delays, drag and release read; the update that moves a played card not found
    - asset: sc/ui.sc, `print_extra_time` labels `suddendeath_start` 0 and `suddendeath_end` 58
- version: 16.402.20; clips 16.635.3
- method: decompile read.
- confidence: Known for what was read; the rules not found are Unknown.

### hud-020: A replay's framing
- decision: with a location, the view is framed as the client frames a replay: its height shows `REPLAY_BACKGROUND_Y_SIZE` art units, starting `REPLAY_BACKGROUND_Y_OFFSET` of them above the arena's far edge, with the arena centred across and the width showing as many art units a pixel as the height. It replaces the chosen "at least 20 by 36 tiles shown".
- source:
    - libg: the camera setup `FUN_00cdefac`, called only from the resize handler `FUN_00ce0314`, which reads the client globals' floats at `0x1cc`, `0x1d0`, `0x1d4` and `0x1d8`: scale = stage height / `0x1d4` and y offset `0x1d8` when the battle type is 3 or 4 and the mode is not of types 10 and 11 (`FUN_00e19578`), else `0x1cc` and `0x1d0`, or 880 and 115 behind a settings flag at `0x24a`; then the battle layer's `setScale` (vtable slot `0x30`, `FUN_0133c564`) and `setXY(0, scale * offset - height / 2 + shift)` (slot `0x28`, `FUN_0133c548`)
    - libg: the client globals loader (the function holding the names, from `0x00ef1d3c`): `BACKGROUND_Y_SIZE` to `0x1cc`, `BACKGROUND_Y_OFFSET` to `0x1d0`, `REPLAY_BACKGROUND_Y_SIZE` to `0x1d4`, `REPLAY_BACKGROUND_Y_OFFSET` to `0x1d8`, each converted to a float, and `DEFAULT_MAP_HEIGHT_TILES` to `0x770`. The names have no reference Ghidra resolved; they were found by scanning for the `adrp`/`add` pair that builds each string's address
    - libg: the shift `DAT_01b5700c`, set to 0 by the battle screen's constructor `FUN_00cdd808` and changed only when `DEFAULT_MAP_HEIGHT_TILES` exceeds the arena's rows (the code at `0x00cde4a8`)
    - libg: the layer's mapping `FUN_009583bc`: a position times 0.002, mirrored for the other side, times the floats at `0x0043cdc0` and `0x0043cdc4` (15 and 12), plus an origin whose x `FUN_009578e4` sets to -15 times half the arena's columns and whose y the constructor `FUN_00955d04` leaves at 0
    - libg: the replay test the layout uses, `FUN_00cdfa24` (battle type 3), and the one for type 4, `FUN_00cdfa58`
    - table: csv_client/client_globals.csv: `REPLAY_BACKGROUND_Y_SIZE` 1200, `REPLAY_BACKGROUND_Y_OFFSET` 250, `BACKGROUND_Y_SIZE` 1120, `BACKGROUND_Y_OFFSET` 90, `DEFAULT_MAP_HEIGHT_TILES` 64, baked by `bake_hud.py` into `hud.json` as `replayFraming`
- version: code 16.402.20; data 16.635.3
- method: Ghidra queries over a private copy of the analysed project (FIND, IMM on the field offsets, DECOMPILE, PTRS on the layer's vtable `0x0198dfd8`), and a Capstone disassembly of the same file for the string scans.
- confidence: Known for the scale, offset, origin and units. Believed that the layer's parent is at the stage's centre (not read), and that crforge's replays are battle type 3.

### hud-021: Where a tower's bar goes
- decision: a tower's bar is put at its art's anchor plus `HealthBarOffsetY` and `HealthBarOffsetYBlue` for the view's bottom side or `HealthBarOffsetYRed` for the other, in clip units down the screen at the art's scale. The anchor is the top of the bounds of the clip its side shows on the first frame, rounded up, for a tower whose row names an `AttachedCharacter` (the princess towers), and the tower's place, 0, for one whose row names none (the King's tower). It replaced the chosen lift of 2,200 game units plus 1,500.
- source:
    - libg: the building view's setup `FUN_00936e58`: the clip made from the row's `FileName` and the export `FUN_00ee0510` or `FUN_00ee0528` returns (row fields `0x2c8` and `0x2d0`, or the shared empty string at `0x01b5cbc8` when null) by the own-side test `FUN_0094ddcc`; a clip is made only when that name is not empty; its bounds through its wrapper's vtable slot `0x1b8` (`0x00e16930`, which calls `FUN_0133c5ac` with no target space); `frintp` of the bounds' second float (code at `0x00938a3c`); then `FUN_00ee1688`'s offsets added (`0x00938a88`) and the point stored by `FUN_0094f700`, which sets the bar holder's x and y (`FUN_0094fa38`). With no clip the point starts at 0
    - libg: the character row loader, the function at `0x00ee1d98`: it resolves the `AttachedCharacter` column (string at `0x004021fa`) through the character table's lookup `0x00f191a4`, the same call that resolves `SpawnCharacter`, `MorphCharacter`, `DeathSpawnCharacter` and `ClonedVersion`, and stores the row it returns at `0x2f8` (`0x00ee22b4`), with no branch around the store; it stores `FileName` at `0x7d0`, `BlueExportName` at `0x7d8`, `RedExportName` at `0x7e0`, `BlueTopExportName` at `0x7e8`, `RedTopExportName` at `0x7f0` (from `0x00ee38b0`); then it calls `0x00ede618` (`0x00ee3ea0`) on the same row, which copies `0x7d8` and `0x7e0` into `0x2c8` and `0x2d0` only when `0x2f8` is set and `IsBuilding` (string at `0x003ed365`) is true, zeroing them otherwise (`0x00edf8a0`)
    - libg: the getters `0x00ee03ac`, `0x00ee03d8`, `0x00ee0404`, which follow `0x2f8` while `IsBuilding` is set and return the attached row's `FileName`, `BlueExportName` and `RedExportName`: the building's body is drawn from its attached character, and its own exports become the base clip the bar reads
    - libg: `FUN_00e1270c`, which replaces the point with one projected from a 3D model when the entity has one
    - libg: the first other branch, at `0x009373ac`: `FUN_01094058` returns whether the entity's field `0x78` is 100. That field is the entity's player index. Its getter `FUN_01093d3c` is passed to `FUN_00e37430`, which returns null for 100 and reports an error above 5, and to `FUN_00e339d0`, which indexes the battle's player list (`0x2e8`) by it; its setter is `0x01094050`. When it is 100, the bar's clip is the row's own `BlueTopExportName` (`FUN_00ee04e0`, field `0x7e8`) on either side
    - libg: the second, `FUN_01082908`, a tower skin set's answer for the entity's row (`0x48`). It asks up to three sets in turn, each through the set's interface at `+0x68`, vtable slot `0x48`, with the row, and the first answer wins. (1) The battle's arena row's set (`FUN_00e43334`: field `0x2d8`, else `0xd0`; `FUN_00ec7bf0` reads `0x1a8`, which the arenas loader `FUN_00ec56bc` fills from `FixedTowerSkinSet`). (2) When `FUN_00e37430` finds an avatar for the entity's player (`FUN_011cc5b4` compares the player's account id with the avatars in six slots, `0xd8` to `0x100`; `hud-028`), that player's selected set: the player entry's `+0x10`, then `FUN_012d2408`, the set at `+0x50`, asked only when its id (vtable slot `0x30`) is not `0x52f83c1`, which is 87000001, the `Default` set (`FUN_012d1354` starts the holder on that id). (3) The game mode's set: the battle's settings at `0x1b0` are decoded from the battle JSON by `FUN_00e18bec`, whose field `0x18` is read with the key at `0x1b58ff8`, `gamemode` (set by the static initializer at `0x00e197dc`); the game mode loader stores `SkinSet` at `0x1c8` (`0x00f2dfcc` to `0x00f2e008`), resolved by the same `FUN_00f1a460` as `FixedTowerSkinSet`
    - libg: what `FUN_00936e58` does with an answer (`0x00937640` to `0x009376c4`): when the row's `IsSummoner` (byte `0x572`, `FUN_00ee02bc`) is clear and its `IsSummonerTower` (byte `0x571`, `FUN_00ee02c4`) is set, the bar's clip is the answer's slot `0x20` for the own side or `0x28` for the other, and the top's is `0x30` or `0x38`. Otherwise slot `0x20` or `0x28` replaces only the body's name, and the bar's clip stays the row's. Slot `0x18` gives the file. The character row loader stores `IsSummonerTower` at `0x00ee2f04` and `IsSummoner` at `0x00ee2f20`
    - table: `csv_logic/characters/king_tower.toml` `KingTower` (`BlueExportName` `KingTower_blue`, `RedExportName` `KingTower_red`, `HealthBarOffsetYBlue` 170, `HealthBarOffsetYRed` -30, `IsBuilding`, `IsSummoner`, no `IsSummonerTower`, no `AttachedCharacter`), `princesstower.toml` `PrincessTower` (`AttachedCharacter` `TowerPrincess`, `StarTower_base_blue`, `StarTower_base_red`, 62, -12, `IsBuilding`, `IsSummonerTower`, no `IsSummoner`, `BlueTopExportName` `StarTower_top_blue`); the tower troops' rows `Cannoneer`, `DaggerDuchess` and `ChefTower` likewise set `IsSummonerTower` and `SkinType` `PrincessTower` over the same base clips, and the Goblin Queen's tower `SkinType` `NoSkin`; baked by `bake_hud.py` as each unit's `offsetYBlue` and `offsetYRed`, and by `bake_roster.py` as each arena tower's `troop`
    - table: `csv_logic/tower_skin_sets.toml`: the `Default` and `Flood` sets give `PrincessTower` `ExportName` `StarTower_base_blue` and `ExportNameRed` `StarTower_base_red`, the row's own names, and `tower_skin_sets.csv` gives both the file `sc/building_tower.sc`; `GoldRush`, `GemRush` and `ElixerPump` name clips of their own. The other 157 rows of the csv (`UseChronosId`) each name a file of their own and have no names in the toml. `csv_logic/game_modes.csv`: `SkinSet` is empty for `Ladder`, `Ranked1v1_NewArena` and `Challenge_AllCards_EventDeck_NoSet`, and set (`GoldRush` or `ElixerPump`) for 20 other rows. `csv_logic/arenas.csv`: `FixedTowerSkinSet` is set only for `Arena_Flood` (`Flood`) and `Arena_AllRandom_Princess` (`TowerSkin1033`)
    - fork: crforge's `ReplayScenario` plays only `Ladder`, `Ranked1v1_NewArena` and `Challenge_AllCards_EventDeck_NoSet`, and refuses such a mode when a column outside its listed exceptions (none of them `SkinSet`) differs from `Ladder`'s. It carries each player's `hbd[i].sk` (its `ats` the selected set, 87000001 in its test replay) without consuming it, and its presentation API has no tower skin
    - asset: sc/building_tower.sc, first-frame tops `StarTower_base_blue` -65, `StarTower_base_red` -65.5 (and `KingTower_blue` -80.75, `KingTower_red` -75, which the client does not read for the bar)
- version: code 16.402.20; data and art 16.635.3
- method: as `hud-020`; the two other branches by decompiles on the 16.402.20 project and a Capstone disassembly of its dumped memory (the columns stored at `0x571`, `0x572` and `0x1c8`, and the JSON key at `0x1b58ff8`), and the skin tables from the 16.635.3 package; the loader's column names were read by a Capstone disassembly of `libg.decrypted.so` (each `adrp`/`add` pair's string, then the lookup and the store after it), the caller of `0x00ede618` by scanning every `bl` in the file, and the tower rows by `bake_roster.py`'s merged rows over the 16.635.3 package (the lock's hashes for both toml files match). The tops were computed from a roster bake's `building_tower.json` by the same rule as `ScArt.top`.
- confidence: Known for the arithmetic, the side, and that `0x2f8` is the row's `AttachedCharacter`, so the princess towers read their clip and the plain `KingTower` reads none. Believed that the table's lookup returns null for an empty name (the lookup through vtable slot `0x40` was not read; each reader of `0x2f8` read here tests it for null). Known for the two other branches: what each reads, the order of the skin sets, that the player's set is skipped when it is `Default`, and the `IsSummonerTower` gate, so that no skin set moves the King's bar. Known on 16.635.3 that no game mode crforge plays names a `SkinSet`. Believed that the first branch is not taken for a replay's towers: each belongs to one of the battle's two players, so its index is 0 or 1 (which code sets a tower's index was not read). Known since `hud-028` that a set answers a row by its `SkinType` (the loader stores it at `0x148` as 0 `NoSkin`, 1 `KingTower`, 2 `PrincessTower`, at `0x00ee1f78` to `0x00ee2000`; the set's lookup, slot `0x48`, gives the `KingTower` or `PrincessTower` names for 1 or 2), so the tower troops take the `PrincessTower` names. Known since `hud-028` that the slots return the names object's fields in the order a chronos set builds `_blue`, `_red`, `_blue_top`, `_red_top`; Believed that a toml set's `ExportName`, `ExportNameRed`, `TopExportName` and `TopExportNameRed` fill them in that order (only `ExportName` was read); with that, the `Default` and `Flood` sets give the princess towers the row's own clip in the same file, so the same anchor. Not established: where the arena row at `0xd0` comes from for a replay (only two event arenas name a fixed set). Read since in `hud-028`: the player's selected set is filled from the replay's `hbd[i].sk` (its `ats`, rerolled from `ss` as the player is set), and `FUN_00e37430` finds avatar `i` for a replay's player `i`. So a replay whose player's set is not `Default` has that player's princess bars anchored on the set's base clip, while the renderer draws the default art and anchors on its clip (issue #81). The bar's scale on the client (the layer's) is not followed: the renderer keeps the HUD's.

### hud-022: What `BATTLE_HUD_TRANSPERANCY_PERCENT` does
- decision: nothing drawn changes. No read code applies it to the panels, which stay opaque; the banners stay at alpha 1, a tracked gap.
- source:
    - libg: the HUD setup `FUN_009cd4ec`, which stores the global (`0x4d4`, loaded at `0x00efb194`) over 100 at `0x3ec` when the shown battle's player (`FUN_00e2b088`) is not the local one, and 1 otherwise; its readers `FUN_009d4f44` (the banner maker) and `FUN_009d38c4` (`print_endTimer`), which pass it to `FUN_0133cbc0`, a display object's alpha
    - table: csv_client/client_globals.csv: `BATTLE_HUD_TRANSPERANCY_PERCENT` 50
- version: code 16.402.20; data 16.635.3
- method: decompile read.
- confidence: Known for what reads it and that it is an alpha; Believed for the condition's meaning.

### hud-023: How the elixir bar moves
- decision: the body moves only when the whole elixir changes. For 0.255 s it runs from one whole number below the new one to the new one, past it by a fifth of a step, and swings back to rest on it. The `ghost` under it scales to the elixir in hundredths over the bar, with no end. The number stretches across and squashes down while the body moves. `bar_tip` plays once from its first frame at each change of the whole elixir, at that whole number's place plus 2. `bar_flow` plays from its first frame when the bar becomes full, in place, and is hidden otherwise. `elixirRequirementBar` is hidden. The bake keeps `ghost`.
- source:
    - libg: the panel picker `FUN_009d9d30` (ELF vaddr `0x8d9d30`): in a replay, side 0 takes `Replay_HUD_player_bottomMiddle` and side 1 `Replay_HUD_enermy_topMiddle`; otherwise `HUD_player` or a 2v2 variant
    - libg: that panel's update, `FUN_009dbebc` (`0x8dbebc`, called from `FUN_009db8e0`). Each frame the `ghost`'s helper gets `FUN_010a1d10` over the most elixir times 100, and `elixirRequirementBar` is shown only when the replay test `FUN_009ce3f8`, the same test that picks the replay's exports, is false and a value from `FUN_009db660` (not read) is above 0. When the whole elixir `FUN_010a1c84(player, 1)` differs from the one stored at `0x260`, the number is set, the timer at `0x218` is set to 0.255 (`0x3e828f5c`), and `bar_tip`'s x is set to the bar's length times the whole elixir over the most, plus the body's x, plus 2, played from frame 0 to its last (`FUN_01341f50`). While the timer is above 0 it falls by the frame's time, the body's helper gets `FUN_01533fb0((n - 1) / max, n / max, 1 - t / 0.255, 0.25, |step| * 0.2, 0.75)`, and the number's two virtual scale calls (slots `0x38` and `0x40`) take `1 + 0.08 sin(36.96 t)` and `1 - 0.08 sin(36.96 t)`, which is 3 pi over 0.255. The clip at `0x1d8` is shown and played from frame 0, with `elixir_warning`, when the elixir in hundredths reaches the most
    - libg: the two-player panel's update, `FUN_009df150` (`0x8df150`, called from `FUN_009d1e6c`), the class whose setup holds `elixir_bar`, `elixir_bar_2`, `ghost`, `bar_tip`, `bar_flow`, `elixirRequirementBar` and `elixirAmount` (from `0x009de0d4`). It runs the same rule with the timer's length read from `0x0043c864`, which holds 0.255, and the sine as `sin(3 pi t / 0.255)`. It hides `elixirRequirementBar` on every frame, and it names the full-bar clip: `bar_flow`, the setup's field after `bar_tip`
    - libg: the move `FUN_01533fb0(from, to, p, a, r, d)`: `from` while `p < 0`; while `p < a`, `from + (to - from + s) p / a`, with `s` = `r` signed as `to - from`; while `p < a + d`, `to + sin((p - a) (pi / 2) / a + pi / 2) (1 - (p - a) / d) s`; then `to`
    - libg: the bar helper (vtable `0x01997770`, made by `FUN_009b2368(length, clip, end)`): `FUN_009b2490(share)` sets the clip's x scale to `(length - end width) * share * scale / width` and puts the end at the clip's right edge; the `ghost`'s helper is made with no end
    - libg: `FUN_010a1c84` (the whole elixir: the player's `0x2f8` over 10000, less `FUN_01099808`, clamped to 0 and the most) and `FUN_010a1d10` (the same in hundredths, clamped)
    - asset: sc/ui.sc, `elixir_bar` (clip 1599): `ghost` (clip 1587) is placed under `bar_end` and `bar_body`, on the same shape as the body; `elixirAmount` is placed at scale 1
- version: code 16.402.20; art 16.635.3
- method: Ghidra queries over a private copy of the analysed project (FIND on the child names, XREFS, DECOMPILE, VTBL on the helper, PTRS on `0x01a7f388` and `0x0043c860`); the asset through `bake_hud.py`'s SC reader.
- confidence: Known for the move, its length, the `ghost`'s share, the tip's place and play, the flow's trigger and that the requirement bar is hidden in a replay. Believed: that `bar_flow` loops once played (it is started by setting the play state to 0, not by a frame range), that slots `0x38` and `0x40` are the x and y scales, that the API's `wholeElixir` is the client's `FUN_010a1c84` (`FUN_01099808` was not read), and that a replay's 1v1 panels take the first update's class (both read classes give the same rules here). Not followed: the panel update shows the body and `ghost` only while a player field at `0x2fc` is above 0, which was not identified, and they are always drawn; when the elixir rises by more than 1 at once, it plays `bar_refund` and a clip at `0x1f0`, neither in the replay's export; when a field it reads exceeds the most elixir it takes the whole elixir unclamped; the client starts the move on the frame after the change and the renderer at the change's tick; and where the client's stored whole elixir starts was not read, so a run's first frame is taken as settled.

### hud-025: Playing from the drawn hand
- decision: the plugin answers the host's `cardCommandAt` from the hand cells its last paint drew: a press on a card selects it; a release away from the hand after it plays the card at the position drawn under the release; a release back on the hand keeps it selected; a press away from the hand with a card selected plays it there. (Revised by `hud-027`: a press and release on the selected card no longer lets it go, and the selected card's raise is the client's rule, not the chosen 0.15 of its cell.)
- source:
    - crforge: presentation-api/src/main/java/org/crforge/presentation/PresentationPlugin.java (`cardCommandAt`), CardCommand.java, PresentContext.java (`selectedSide`, `selectedSlot`), fork `a8877a5f`
    - crforge: desktop/src/main/java/org/crforge/desktop/screen/DebugGameScreen.java (`askedOfHand`, `playAsked`, `selectCard`, `updateHover`), fork `a8877a5f`
    - asset: sc/ui.sc, the `cardArea` marker of `Replay_HUD_player_bottomMiddle` and `Replay_HUD_enermy_topMiddle` (the cells, as `hud-layout` places the cards)
- version: fork `a8877a5f`; clips 16.635.3
- method: code read of the fork; the plugin's own painter for the cells.
- confidence: Known for what the host does with each command. The input moves were chosen here; `hud-026` and `hud-027` read the client's since.

### hud-026: The card item's touch handlers, read in part
- decision: nothing drawn changes. A press on a hand card selects it, as the renderer already does (`hud-025`); the client's drag threshold is recorded, not followed.
- source:
    - libg: the card item class (vtable `0x019996c0`), its own slots 34 to 37: `FUN_009e2894` (a press), `FUN_009e2948` (a move), `FUN_009e2c04` (a release), `FUN_009e2e38` (a cancel). On a press with no touch held (`+0x2a4` is -1), the item keeps the touch's id and point and, when its flag at `+0x280` is 0, calls `FUN_009e11b4(item, 1, 1, 0)` and then sets the HUD's index of the item's card through `FUN_009d54fc` and `FUN_009d53d4`. On a move of the same touch, while the item is not dragging (`+0x318` is 0), it starts a drag (`FUN_009e2a74`) once the squared distance from the press point is over 225, that is 15 of the touch's units; while dragging it moves the card (`FUN_009e29f4`). A release takes its point, tests it with `FUN_00ce1500` and goes through `FUN_009e1004`, whose branches were not followed. A cancel calls `FUN_009e1004(-1, -1, item, 0, 1)`
    - libg: `TID_NO_SPELL_SELECTED_TAP` is referenced from `FUN_00ce1120`, the battle screen's touch handler, not followed
- version: 16.402.20
- method: decompile read (Ghidra, `PTRS` on the vtable, `DECOMPILE` of the slots).
- confidence: Known for the handlers' arithmetic and calls. Believed that `+0x280` marks a card that cannot be played. The touch's units are Unknown. `hud-027` reads the calls left open here: the selection, the release and the selected card's look.

### hud-027: The selected card, the release and the drag, read
- decision: a press on a hand card selects it, the selected one included, and nothing lets it go but a play, another card's selection or a new card in the slot: the plugin no longer answers a second tap on the selected card with a let-go. The selected card's raise is the client's: 17 of its parent's units towards the arena, run over 0.24 s by `FUN_01533fb0` with reach 0.2, overshoot 5 and swing 0.8, and back the same way when let go, timed by the wall clock. The selected frame, the select sound, the drag's look, the deploy ghost, the no-card tap text and the deploy-area overlay are not drawn, tracked in `hand-input`.
- source:
    - libg: `FUN_009e11b4(item, select, ...)` (called by the press `FUN_009e2894` with 1): when the item's selected flag `+0x319` differs, sets it, zeroes the raise timer `+0x320`, and calls the card display embedded at `+0x130` (class vtable `0x0199d1c8`, made by `FUN_00a0a7d8` from the base setup `FUN_009b25e8`), slot 4 (`0x00a0c2fc`), with `DAT_01a7f3d0` to select or `DAT_01a7f3c8` to let go; on a select with its third argument set, `FUN_009e12e4`, which plays a sound named by the card's data; and, for a card whose test fails, the messages `TID_CANNOT_MIRROR_CHAMPION` or `TID_CANNOT_USE_MIRROR_FIRST`
    - libg: slot 4 calls `FUN_013424b0` on the display's frame clip at `+0x28`, which finds the frame whose label equals the string and goes to it. The two pointers hold `0x01b49c90` and `0x01b49c80`, static strings built at `0x00a0c324` (code at `0x0090c324` of the dumped image) from `"0"` (`0x01b49c80`), `"1"` (`0x01b49c90`) and `"3"` (`0x01b49ca0`). The frame clip is made by `FUN_00a0acc8`: `card_item_frame` with no card, else the clip named by `FUN_00ed5058` from the card's rarity row's `+0x2e0`. It is skipped only when the display's flags have bit 4, or bit 11 with a card. A hand item's display takes its flags from the table at `0x0043c848` by its type, `0x200` for types 0 and 1
    - libg: the panel's `FUN_009d53d4(hud, index, slot)` calls the panel's `FUN_009db448(slot)`, which, for each of its four items not being dragged (`FUN_009e3090`, `+0x318`), calls `FUN_009e11b4(item, i == slot, 1, 0)`. `FUN_009d54fc` finds the panel's index for the card's player
    - libg: the item's per-frame update `FUN_009e1408` (called from `FUN_009d9084` and `FUN_009dc37c`): when not dragging (`+0x318` is 0), once its arrival timer `+0x350` has reached its length `+0x354`, and while `+0x320` is under 0.24, adds the frame's time to `+0x320` and sets the display object's y (`+0x24`) to `FUN_01533fb0(from, to, clamp(t * 4.166667, 0, 1), 0.2, 5.0, 0.8)`. Here `to` is the item's place `+0x2b8` plus -17 when `+0x2a0` is 0 and +17 otherwise, and `from` is the place, both swapped when the item is not selected. The arrival's end sets `+0x320` to 0.24 (`0x3e75c28f`)
    - libg: the release `FUN_009e2c04` and `FUN_009e1004(item, letGo, 1)`. Not dragging: under the globals' `+0x2dc` (`FUN_00f16208`) and the battle's mode at `+0x18` being 0, a command of kind 1 is made with the card's slot (`FUN_009e0ab8`, `FUN_00e4f7e8`, `FUN_00e4fa48`) and handed to `FUN_00ce62a4`; the card is not moved and not let go. Dragging: the final move `FUN_009e29f4(x, y, item, 1)` returns `FUN_009e1fb8`'s answer, which is `FUN_00ce1634`'s only once the ghost is showing (`+0x31c`) and 0 otherwise; `FUN_009e1004` then sets the card's scale and alpha to 1, shows it, puts it back on `+0x2b4`, `+0x2b8`, and lets it go only when that answer is set. A cancel (`FUN_009e2e38`) and a reset (`FUN_009e2fc0`) let it go too, and `FUN_009e0b84` lets it go when a new card arrives in the slot
    - libg: the drag `FUN_009e2a74` (sets `+0x318`, keeps the press's offset from the card's origin at `+0x2c8`, `+0x2cc`, selects, and puts the item above its siblings through `FUN_009d57f8`) and its move `FUN_009e1fb8`: the card at the pointer plus that offset times its fade; the fade `min(1, 1 - (d / range)^4)`, with `d` the pointer's way past the hand towards the line `FUN_009583bc(0, rows * 500)` and `rows` the globals' `+0x1c8`, flipped by the arena's flip test `FUN_00958430` and `+0x2a0`; at a fade of 0 or less the card is hidden at 0.01, and the ghost `+0x2e0` (`FUN_009d95ac` from the card's data `+0x1d8`) is made and set, through its slot `0x18`, to `1 - fade`
    - libg: the battle screen's touch handler `FUN_00ce1120`: with a card selected (`FUN_009d7178`) it calls `FUN_009d6ffc`; with none, unless `FUN_00e33844`, `FUN_00e33664` or `FUN_00e360a8` holds, it shows `TID_NO_SPELL_SELECTED_TAP` at the tap's y in colour `0xffff3366` (`FUN_0098cb54`)
    - asset: sc/ui.sc, `card_item_frame` (clip 8375): labels `0`, `1`, `3` on frames 0, 1, 2; frame 0 places shape 3266 (x -64 to 64, y -79.3 to 81.1); frame 1 also places shape 3267 (x -80 to 80, y -96.5 to 96.5) before it, at scale 0.9697 and 1.2 down, colour multiply 255 and add 200 per channel; frame 2 places 3267 at scale 0.9795, black, alpha 179, add 102, 255, 255. `card_item_frame_legendary` and `card_item_frame_champion` add their own layer on frame 1. No clip of the package's `.sc` files has an in-battle card's `selected` label
- version: code 16.402.20; art 16.635.3
- method: Ghidra queries over a private copy of the analysed project (DECOMPILE, XREFS, VTBL, PTRS, FUNC), a Capstone scan of the dumped 16.402.20 image (`captured/libg.decrypted.so`, whose strings and code match the project's at its addresses less `0x100000`) for the `adrp`/`add` pairs reaching `0x01b49c80` and for the readers of `+0x319` and `+0x320`, and `bake_roster.read_sc` over the 16.635.3 package's `.sc` files for the frame labels, placements, colours and shape points.
- confidence: Known for the selection's arithmetic and labels, the raise's rule, the release's paths in the item, the drag's fade as a fourth power and the ghost's alpha, and the art. Believed: what the fade's distance and range measure, read from the decompile's points (the conversions `FUN_009583bc` and `FUN_0133c788` were not read); that `+0x2a0` is 0 for the bottom hand, so its card moves up, towards the arena; that the 17 units are the panel's, which the renderer draws at the stage's scale (the card's parent was not read); that no path outside the item lets go of a card on a tap, the panel's dispatch of touches not being read; that `FUN_00ce1634` and `FUN_009d6ffc` play the card; and that the frame clip with a card is the rarity's `card_item_frame` variant. Not established: what the kind-1 command a tap's release sends is, the meaning of the globals' `+0x2dc` and `+0x1c8`, and the deploy ghost's and the sound's art.

### hud-028: A replay's tower skin set, read
- decision: nothing drawn changes. The client takes a replay's player's tower skin set from `battle.hbd[i].sk`, rerolled from its `ss` list as the player is set, and a chronos set's clips are named in code. crforge does not pass the set on (issue #81), so the renderer keeps the default art and the default anchor, a tracked gap in `tower-bars-under-panels` (superseded by `hud-029`, which passes and draws the set).
- source:
    - libg: the replay loader `FUN_012cfb20` (strings `replay load without battle or plugin`, `cannot find battle object from replay json`): it seeds the home object's random from the replay's `rndSeed` (`FUN_011c9968`: the seed at `+0x9c`, the random at `+0xa0`) and, with a battle, hands the replay's `battle` object to the battle's JSON load `FUN_012ce74c`. The keys are runtime strings built by a static initializer (`battle`, `endTick`, `checksums`, `cmd`, `rndSeed`, `evt`, `time`, `srq`, `srs`, and in a second run `deck`, `avatar`, `location`, `NPC`, `NPC_f`, `arena`, `tournament`, `gr_id`, `event`, `cwl`, `cwl2`, `hbd`)
    - libg: `FUN_012ce74c`, for each entry of `hbd`: a player data object (`FUN_01127418`, 0xf8 bytes, the class `FUN_011e66ec` decodes for `m_homeBattleData`), loaded from the entry by `FUN_011286cc`, then set as the battle's player `i` by `FUN_00e338c4`, which stores it in the battle's player list (`0x2e8`) that `FUN_00e339d0` indexes. Then up to six avatars from keys built on `avatar`, each handed to `FUN_011cc4d0(home, i, ...)`
    - libg: `FUN_011cc4d0` keeps avatar `i` at the home's `0xd8 + 8i` and, with a battle, `FUN_00e36eb4` copies that avatar's account id (`avatar + 0x20`) into the battle's player id at `0x30 + 8i`. `FUN_00e37430(battle, i)` passes that id to `FUN_011cc5b4`, which compares it with the avatars in six slots, `0xd8` to `0x100` (not three, as `hud-021` had it), so it finds avatar `i`
    - libg: `FUN_011286cc` reads the entry's `sk` (its static initializer builds `em`, `sa`, `sk`, `di`) into the holder at the player data's `+0x10`, the holder `FUN_01082908` reads, through `FUN_012d1b7c`: `os` to the list at `0x20`, `ss` to the list at `0x40`, `ats` to the id at `0x58` and, at `0x50`, the set with that id (slot `0x30`) from the holder's list of every set, which its constructor `FUN_012d1354` fills from the table, or null when none has it; `rnd` to `0x5c` (keys `os`, `ns`, `ats`, `ss`, `rnd` from their static initializer). The binary decoder `FUN_012d171c` fills the same fields from a stream
    - libg: `FUN_00e338c4`, as the player is set: when the holder's `ss` list is not empty, its entry at `FUN_011cb16c(home)` (the home's random at `+0xa0`, a xorshift reduced modulo the list's length, `FUN_01394bb4`), and when it is empty the id 87000001 (the constant at `0x004401dc`); a non-zero id is handed to `FUN_012d246c`, which makes it the selected set only when `os` holds it
    - libg: `FUN_012d196c` (from `FUN_00dc9d94`), a check of a replay's JSON: for each `battle.hbd[i].sk.ats` that is not 0 and names no set, it writes 87000001, when a globals test holds (`FUN_00f16210` null, or its byte `0x5d9` set)
    - libg: the set row loader `FUN_012d3934`: `SC` at `0xe0`, `UseChronosId` at `0xf0`, `Id` at `0xf4`, `KingDeathFx`, `PrincessDeathFx`, `AvailableForShopOffer`, `Collectable` (columns cached by `FUN_012d3a2c`); then `FUN_012d321c` stores the set's id at `0x70`, which the set's interface (`+0x68`) returns from slot `0x30`: `Id` for a plain row, `FUN_010db6b4(94, Id)`, that is 94000000 + `Id` % 1000000, for a chronos row
    - libg: `FUN_012d321c` makes a names object (vtable `0x01a531f8`) for `KingTower` at `0xa8` and one for `PrincessTower` at `0xb0`, each with the set's `SC` as its file. When the set's toml table has that tower's table, `FUN_012d0dbc` reads its names (`ExportName` into `+0x28` read; the keys `ExportNameRed`, `TopExportName`, `TopExportNameRed`, `ParticleBaseExportName`, `ParticleDebrisExportName` come from the same static initializer). When it has none, `FUN_012d0b84` builds them from `kingtower` or `princesstower`: `%s_%s` with `blue` into `+0x28` and `red` into `+0x38`, `%s_%s_%s` with `top` into `+0x48` and `+0x58`, then `particle_base` into `+0x68` and `particle_debris` into `+0x78`. The object's slots `0x18` to `0x48` return `+0x10` (the file), `+0x28`, `+0x38`, `+0x48`, `+0x58`, `+0x68`, `+0x78`, and slot `0x58` returns 1.0
    - libg: the set's answer for a row, its interface's slot `0x48` (`0x012d3890`): the row's `SkinType` (`0x148`) 0 gives no answer, 1 the `KingTower` names, 2 the `PrincessTower` names, and any other a lookup by the row in a map at the set's `0xb8`, not read
    - table: `csv_logic/tower_skin_sets.csv`: 162 rows; `Default` (87000001), `GoldRush`, `GemRush`, `ElixerPump`, `Flood` (87000007) in `sc/building_tower.sc`; 157 with `UseChronosId`, `Id` 1 to 2004, each in a file of its own. `csv_logic/tower_skin_sets.toml` has tables only for the five plain rows. `csv_client/tower_skins_ui.csv` gives `SkinSetGlobalId` 94000001 for `towerskins_01_shark_tank`, the chronos id of `TowerSkin1`
    - asset: each of the 157 chronos `.sc` files exports `kingtower_blue`, `kingtower_red`, `princesstower_blue`, `princesstower_red`, `princesstower_blue_top` and `princesstower_red_top`
    - fork: `Scenarios.java` (test fixtures) and `desktop/src/test/resources/replays/archer_queen_every_field.json` give `sk` as `os` [87000001], `ss` [87000001], `ats` 87000001, `rnd` false; `ReplayFormat` lists `sk` among the player data's fields it carries without consuming; the presentation API has no tower skin field
- version: code 16.402.20; data and art 16.635.3
- method: Ghidra queries over a private copy of the analysed project (DECOMPILE, FUNC, XREFS, VTBL, PTRS); the runtime key strings and the stores Ghidra's decompiles cut short by a Capstone disassembly of `captured/libg.decrypted.so` (each `adrp`/`add` pair reaching a key's address, and the literal its static initializer builds there); the tables by LZMA unpacking from the 16.635.3 package; the exports by `bake_roster.read_sc` over every chronos file.
- confidence: Known: that a replay's `hbd[i].sk.ats` is loaded as player `i`'s selected set; that the client finds avatar `i` for player `i` when the replay names that avatar; the reroll as the player is set; a chronos set's id and clip names; and that a set answers a row by its `SkinType`, which settles `hud-021`'s belief. So a player whose set, after that reroll, is not `Default` has princess towers drawn from the set's file and their bars anchored on its `ExportName` or `ExportNameRed` (for a chronos set `princesstower_blue` or `princesstower_red` in its own file), and the King's body from its `KingTower` names, the bar staying at its place. Believed: that the toml's other keys go to the slots in the order their names were built (only `ExportName` into `+0x28` was read), and that the avatar keys are `avatar0` to `avatar5` (the fork's replays name `avatar0` and `avatar1`; the joining code was not read). Not established: which `ss` entry the client takes when the list has more than one, which depends on whether anything draws from the home's random between the seed and the player's setting; when the list has one entry it is that entry. The check of `ats` runs only under a globals test not identified. Not followed: the renderer cannot draw any of this, since crforge passes no set (issue #81).

### hud-029: Drawing a replay's tower skin sets
- decision: each side's towers are drawn in the tower skin set its player's replay data selects, by `hud-028`'s rule, and a princess tower's bar is anchored on that set's base clip. The fork passes each battle player's raw `battle.hbd[i].sk` and the replay's `rndSeed` at battle start (`BattleStart.towerSkins`, crforge fork `f3e0ae79`); the plugin works out the selected set (`TowerSkins`): `ats`; then the `ss` entry, or `Default`'s id 87000001 when `ss` is empty, taken when `os` holds it and it is not 0. When `ss` has more than one entry and the picks it could make come out differently, the side is drawn in its rows' own art, since which one the client's random takes is not established. A selected set that is `Default`, or whose id names no row of the table, asks nothing, as on the client. A set answers a row by its `SkinType`: `PrincessTower` rows (the princess tower and the tower troops' towers, which also set `IsSummonerTower` and not `IsSummoner`) take the set's file for their base, its `ExportName` or `ExportNameRed` as the base and the bar's clip, and its top names as the top, with no top where the set names none; `KingTower` rows take the set's file and names for the body only, keeping the bar at their place and their ruler. The bake keeps every set but `Default` in `arena.json`'s `skinSets` by the client's id (a plain row's `Id`; 94000000 plus `Id` modulo 1000000 for a chronos row), with the `KingTower` body names and the `PrincessTower` body and top names: a plain set's from its toml table, a chronos set's built from `kingtower` and `princesstower`. An export it cannot show is left out and listed in the manifest's gaps, and the tower whose shown export is left out keeps its row's art.
- source:
    - fork: `presentation-api` `BattleStart(arenaWidthUnits, arenaHeightUnits, tick, towerSkins, rndSeed, replay)` and `TowerSkinFrame(player, os, ss, ats, rnd)`, passed unchanged from the replay file (crforge fork `f3e0ae79`, its PR 11)
    - libg: as `hud-021` and `hud-028`: the reroll in `FUN_00e338c4` and `FUN_012d246c`, the `Default` test in `FUN_01082908`, the `SkinType` answer at `0x012d3890`, the names objects of `FUN_012d321c`, `FUN_012d0dbc` and `FUN_012d0b84`, and what `FUN_00936e58` does with an answer
    - table: `csv_logic/tower_skin_sets.csv` (162 rows: 161 baked, `Default` not), `csv_logic/tower_skin_sets.toml` (`GoldRush`, `GemRush`, `ElixerPump` and `Flood` name their own clips; `ElixerPump` names no top), the tower rows' `SkinType`, `IsSummonerTower` and `IsSummoner`
    - asset: `sc/building_tower.sc` and the 157 `sc/towerskin_season_*.sc` files, baked by `bake_roster.py`
- version: code 16.402.20; data and art 16.635.3; fork `f3e0ae79`
- method: the rule carried from the reads of `hud-021` and `hud-028`; the bake over the 16.635.3 package; unit tests (`TowerSkinsTest`, `test_bake_roster.py`). No render was made: staging renders.
- confidence: Known for the selection when `ss` has at most one entry or every pick agrees, for the ids, for the chronos names, and for which rows a set answers and which bars it moves. Believed, as in `hud-028`: that a plain set's `ExportNameRed`, `TopExportName` and `TopExportNameRed` fill the slots in that order; that the replay names avatar `i` for each player, so that the player's set is asked (the API does not tell the avatars; the fork's replays name `avatar0` and `avatar1`); and that no fixed arena set applies (the API tells no arena, `arena-choice`). Approximated or not followed, tracked in `tower-skins`: an `ss` of more than one entry whose picks differ; exports the bake cannot show (a mask in `TowerSkin1064`'s four bodies and in `TowerSkin47`'s `princesstower_red_top`, a scaling grid in `TowerSkin1058`'s `princesstower_blue_top`); a set's `KingDeathFx` and `PrincessDeathFx`, and its `particle_base` and `particle_debris` names, which are not drawn (the ruins and death effects stay the rows' own). Checked on the bake: every set's King body has `king_dummy` at its top level, so the ruler stands in it, and its `idle`, `start` and `stop` labels, which the waking frames are read by; 128 of the 161 sets' King bodies have no `turret` child, so nothing is turned on them, and a ruler with no turret is now posed (it was dropped before). That the client turns nothing on such a body is Believed (its turret code finds no child).

### hud-030: The drag, the deploy ghost and the deploy-area overlay, read and drawn
- decision: the plugin follows the pointer through a drag from the hand (the fork's `pointerMoved`, fork `31173539`) and draws the dragged card by the client's fade towards a deploy line, taken at the arena's near edge; a drag's release plays only once the card has faded out, when the client's ghost shows. It draws the ghost as each unit of the host's `PlacementPreview` standing in its 2D art at alpha `1 - fade`, and the client's deploy-area overlay for the selected card's side, from that side's `SideFrame.deployArea`, with the client's pieces, opening timers and fade, shown while a card is selected. The 13 `deployArea_*` exports join the HUD bake.
- source:
    - libg: the drag's move `FUN_009e1fb8` (`hud-027`), read again for its geometry: the line is `FUN_009583bc(arena, 0, rows × 500)` with `rows` the logic globals' (`FUN_00f16208`) `+0x1c8`, or `FUN_00e358a8(battle)` (the battle's `+0x18c`, the length in half tiles) less it, chosen by the arena's flip (`FUN_00958430`, `+0x1b9`) and the item's `+0x2a0`; `FUN_009583bc` maps a battle point to the screen (`× 0.002` tiles, flipped when `+0x1b9` is set) and `FUN_009582a4` maps back; the fade, the card's alpha (`FUN_0133cbc0`), scale (`FUN_0133c564`), its place at the offset times the fade (`FUN_0133c548`) and the item at the pointer (`FUN_0133c550`); at a fade of 0 or less the card is hidden and the fade taken as 0.01; once hidden, a ghost is made (`FUN_009d95ac`) and kept (`+0x31c`); each frame after, its slot `0x68` (an update) and, under `FUN_0095a398` (the arena's `+0x1bd`), its slot `0x18` with `1 - fade`, then `FUN_00ce1634`
    - libg: `FUN_009e2a74`, the drag's start: the offset is the item's origin on the stage (`FUN_0133c724`) less the pointer, at the drag's start
    - libg: `FUN_00ce1634`: the pointer's battle point (`FUN_009582a4`); refused when past the same line (`y ≥ (len - rows) × 500`, or `y < rows × 500` when flipped) or under a test of the battle's `+0x340` not followed; the placement search `FUN_0109e16c`, whose point the ghost takes (slot `0x20`), refused when it finds none; the ghost's slot `0x60` with the point and the refusal
    - libg: `FUN_009d95ac`, the ghost's maker: classes for `GoblinDrill`, `Cannon`, `Musketeer`, `MegaMinionHero`, `BarbBarrelHero`, `MinionHordeEvo` and a general one (`FUN_009e3fd4`, vtable `0x01999890`); the general one's set-up (slot 2, `FUN_009e4348`) makes a character for each unit (`FUN_0108a168`, `FUN_01094050`) and its update (slot 12, `FUN_009e4eb4`) plays `appear` to `appear_end` on a child; its slot 3 (`0x009e4dcc`) sets its alpha and shows it while the alpha is above 0.01
    - libg: the overlay, an arena child (the arena's `+0xd8`, `FUN_00956f20`), made by `FUN_009d0d08` through `FUN_009699d8`: a grid of `width / 2` by `length / 2` tiles (`FUN_00e358a0`, `FUN_00e358a8`), three per-tile arrays (marked `+0x138`, marked this frame `+0x140`, a timer `+0x130`) and the 13 exports by name from `sc/ui.sc` (`deployArea_base` at `+0x158`, the others at `+0x160` in the order side top, right, bottom, left; corner right top, right bottom, left bottom, left top; inner corner top right, bottom right, bottom left, top left)
    - libg: its update `FUN_00969d44(dt)`: for each object whose slot `0x138` holds and whose slot `0x10` is 5, of the row `FUN_0107e050`: two paths by the row's flags `+0x571`, `+0x544`, `+0x572`, `+0x573`, each taking the object's team (`FUN_01094124` or `FUN_0109408c`) against `FUN_00e39718(battle, …)` and the row's sizes `FUN_00ee0bc0` (`+0x80c`) and `FUN_00ee0bc8`, in half tiles; the rectangle `pos / 500 ± size`, halved to tiles and clamped, is marked with "not the viewer's team" in `+0x138`, 1 in `+0x140` and 0 in the timer (on the second path only for other teams, the height less 12 when `+0x168` is 1, the width doubled under `FUN_00e36e90` and `+0x572`); with a selected card whose `+0x17f` (`FUN_00f7e9f4`) is set, each row holding a tile marked in both is marked whole; unless `FUN_00e36084(battle)`, six tiles at each end of row 0 (row `len - 1` when flipped) are cleared with their timers; then each tile not marked has its timer run down by `dt` to 0, and each marked one not marked this frame is cleared with a timer of `|len / 2 / 2 - row| × 0.04 + 0.24`
    - libg: its layout `FUN_0096a610`: for each tile marked or with a timer above 0, the base's shape at the tile's centre (`FUN_00957ffc(2 col + 1, 2 row + 1)`), scaled by `clamp(timer × 4.166667, 0, 1)` when not marked; then each piece by its neighbours (above at `row + s`, right at `col - s`, with `s` -1, or 1 when flipped): side top when the tile above is not drawn and both upper corners have one of their three drawn, and so on round; an outer corner when none of a corner's three is drawn; an inner corner when the two sides are drawn and the diagonal is not; each piece through `FUN_0096af30`, the export's first shape placed by its first element's matrix at the tile's centre
    - libg: its fade `FUN_009caf60`, from the HUD's update `FUN_009d1e6c`: the alpha (a byte at `+0xc`) moves by `6 × dt` towards 1 while the show flag (the HUD's `+0x368`'s `+8`) is set and three battle tests do not hold, by `-6 × dt` else; the flag is set by `FUN_009cb0f4` from a card's kind (fields at its `+0x17c` and others, not identified), with a hold timer at `+0x10`; the client globals' (`FUN_00f16210`) `+0x320` set keeps the overlay hidden while its alpha is 0
    - asset: `sc/ui.sc` (16.635.3): the 13 exports, each one shape; `deployArea_base` spans 30 by 24 art units, a 1000-unit tile in the arena's layer (15 and 12 art units for every 500 game units)
    - crforge: `PresentationPlugin.pointerMoved`, `SideFrame.deployArea`, `PresentContext.placement`, `DeployArea`, `PlacementPreview`, fork `31173539`
    - asset: `csv_logic/globals.csv` and `csv_client/client_globals.csv` (16.635.3): no row names a deploy line; `SPELL_DRAG_OBJECT_ALPHA` is 50
- version: code 16.402.20; art and data 16.635.3; fork `31173539`
- method: Ghidra queries over a private copy of the analysed project (DECOMPILE, XREFS, FUNC, VTBL, PTRS, FIND, IMM); `bake_roster.read_sc` over the 16.635.3 package's `sc/ui.sc`; a search of the IMM sites storing to `+0x1c8`, `+0x2dc` and `+0x759` for the globals' loader, which found none.
- confidence: Known for the drag's and the overlay's arithmetic, the pieces' rule, the timers, the fade and the art. Believed: that `rows` is 0 or less (a positive one would refuse the viewer's back rows); that the overlay's marked objects are the other side's standing towers, which the fork's deploy mask stands for; that the ghost's characters stand at the placement's creation points. Not established: the `+0x1c8` global; when the overlay's show flag is set; the ghost's own look; `FUN_00e36084`; the row-filling card field and the `+0x168` mode. The global, the show flag, `FUN_00e36084`, the row-filling field and the mode were read in `hud-032`.

### hud-031: The stage's size, read
- decision: the HUD's stage is the view's pixels over the scale `min(h / w, 1.77) × w / 1024`, with its width and height kept as whole units (at 9:16, 578 by 1028). The HUD's clips, the bars and the deploy timer are drawn at that scale, and the layout's anchors take its whole units. It replaces the chosen stage width of 640. The host's rectangle has no insets, so none are taken off.
- source:
    - libg: the scale's maker `FUN_00872a70`, called by the resize paths `FUN_00877c6c` and `FUN_00875008`: `w` from `FUN_015422ec` and `h` from `FUN_015422f8` (the screen's size, set from `Java_com_supercell_titan_GameApp_createGameMain` and `FUN_015441b4`), less the inset `FUN_01542680` and the larger of the inset `FUN_015426a0` and the main object's `+1000` when either is set; returns `min(h / w, 1.77) × w × 0.0009765625`
    - libg: the stage's setter `FUN_013562e4` stores that scale at the stage's `+0x188` and its width and height, `(int)((x1 − x0) / scale)` and `(int)((y1 − y0) / scale)` of its pixel rectangle at `+0x3c`, at `+0x2ac` and `+0x2b0`; the stage's constructor `FUN_01355b64` starts the scale at 1
    - libg: the battle screen's stage size `FUN_00876cf8` and `FUN_00876d68`: `+0x2ac` or `+0x2b0` less the stage's side margins over the scale, read by the resize handler `FUN_00ce0314` into the globals the camera setup `FUN_00cdefac` (`hud-020`) and the HUD's anchors use
    - libg: the battle screen adds the battle HUD [`FUN_009d8154`, `FUN_00cde59c`] as a child of the main object's `+0x160` (the main object `_DAT_01b304a0`, `FUN_00870758`); the HUD's constructor `FUN_009cd390` and setup `FUN_009cd4ec` set no scale on it
- version: 16.402.20
- method: Ghidra queries over a private copy of the analysed project (DECOMPILE, XREFS, IMM on `0x188` and `0x2ac`); `HudTest`, `HandInputTest`.
- confidence: Known for the arithmetic and the whole units. Believed that `FUN_015422ec` gives the width: the inset is subtracted from the other one, and the camera's 1:2 test (`FUN_00cdefac`) reads them as width over height. Believed that the main object's `+0x160` is at the stage's scale: where it is made was not found. The insets are not identified and not taken (`hud-layout`).

### hud-032: The deploy line's global, the overlay's show flag and its other branches, read
- decision: the deploy line stays at the arena's near edge, now read: the logic global it is drawn from is 0 in this build. The deploy-area overlay shows by the client's flag for the selected card's own row (`DeployOverlay.show`), not for every selected card, and a card whose `FullLaneDeploy` is set closes each row it marks a tile of across the arena's width. The back row's ends are cleared and the `+0x168` mode stays 0, as the client does in every battle whose game mode has no `TargetTouchdowns`, which is every battle the battle core runs. The HUD bake carries each card's `deploy` columns.
- source:
    - libg: the logic globals' maker `FUN_00f367f4` (from the tables' factory `FUN_00f15e64`, `operator new(0x8b8)`) and their loader `FUN_00f36d5c`, both calling the reset `FUN_00f36aac`, which zeroes `+0x1a4` to `+0x283` (`stp q0, q0` from `+0x1a4`, `q0` zero, at `0x00f36b30`); the loader reads each global by a name built with an `adrp`/`add` pair that Ghidra does not resolve, found by scanning the code for pairs naming the 16.635.3 `globals.csv` row names: `MAX_MANA` to `+0x1a8`, `MELEE_RANGE_LIMIT`, `_MEDIUM` and `_CLOSE` to `+0x1bc`, `+0x1c0` and `+0x1c4`, `DAMAGE_INCREASE_PERCENT_PER_SPELL_LEVEL` to `+0x1cc`, `RECORD_TOUCH_EVENTS` to `+0x2dc`, `ADD_CHARACTER_RANGE_TO_RADIUS` to `+0x360`. No store in the maker or the loader (`0x00f367f4` to `0x00f46000`) reaches `+0x1c8`; of the functions that call `FUN_00f16208` and store to an offset `0x1c8`, none stores to the globals (`FUN_00eb1d0c`'s store is to `FUN_010fee0c`'s object)
    - libg: the spell rows' loader `FUN_00f7c738`: `Radius` to `+0x158`, `OnlyOwnTroops` `+0x170`, `CanDeployOnEnemySide` `+0x172`, `TouchdownLimitedDeploy` `+0x173`, `SummonCharacter` `+0xa8`, `SummonCharacterSecond` `+0xb0`, `SummonNumber` `+0x150` (at least 1), `SummonCharacterSecondCount` `+0x164`, `Projectile` `+0xc0`, `AreaEffectObject` `+0x118`, `SpellAsDeploy` `+0x17c`, `FullLaneDeploy` `+0x17f`; the getters `FUN_00f7e954` (`+0x170`), `FUN_00f7e964` (`+0x172`), `FUN_00f7e96c` (`+0x173`), `FUN_00f7e97c` (`+0xc0`), `FUN_00f7e9a4` (`+0x118`), `FUN_00f7e70c` (`+0x158`), `FUN_00f7e9f4` (`+0x17f`); `FUN_00f7e840`, the first summoned row: `SummonCharacter`, else `SummonCharacterSecond` with its count above 0, else the list at `+0x2e8` (`SummonCharactersList`, no column in the 16.635.3 tables)
    - libg: the overlay's flag `FUN_009cb0f4(state, card, ghost, point)`, from `FUN_009dc37c` with the card of the hand item that is selected or dragged (`FUN_009e30b8`), or none: with no card the flag is cleared. With a card that summons, the mode is 2 (1 when `CanDeployOnEnemySide`), 3 when its `Radius` is above 0 and it may not deploy on the other side; with one that may and has a `Radius`, the flag is not touched. With one that does not summon: mode 0 with a second flag set when it has a `Projectile` and `SpellAsDeploy`; else mode 1 when `OnlyOwnTroops`; else mode 3 when `SpellAsDeploy` and not `CanDeployOnEnemySide`, 0 otherwise. While the state's hold timer `+0x10` is 0 or less, the flag `+8` is set for modes 2, 3 and 4 and for the second flag, cleared else. With `TouchdownLimitedDeploy` and `FUN_00e36084(battle)`, the mode becomes 2 when the second flag is not set, and `+0xc` takes `FUN_00e36084`, else `+0xc` is 0; `FUN_009caf60` hands `+0xc` to the overlay's `+0x168` (`FUN_0096ada0`, which clears the grid when it changes)
    - libg: `FUN_00e36084(battle)` and `FUN_00e36ea0`: the battle's game mode row (`+0x1b0`'s `+0x18`) is not null and `FUN_00f2d5a4` holds, its `+0x110` is not 0; the game modes' loader `FUN_00f2dd44` reads `TargetTouchdowns` to `+0x110`
    - libg: the overlay's update `FUN_00969d44` (`hud-030`): with the selected card's `+0x17f` (`FullLaneDeploy`) set, every row holding a tile marked in both arrays is marked across its width with its timers 0, before the back row's ends are cleared
    - libg: the hold timer `+0x10`: the state's maker `FUN_009caf28` zeroes it, `FUN_009caf60` runs it down and clears the flag when it ends; no writer that sets it was found (the state's vtable `0x019987d0`, the HUD's `+0x368` sites)
    - libg: `SPELL_DRAG_OBJECT_ALPHA`'s name is built at `0x00ef2758` in the client globals' loader, which stores it as a whole number at `+0x1ac`; no reader of the client globals' `+0x1ac` was found (the reads of an offset `0x1ac` near the hand's code at `0x009de0cc` to `0x009de7a4` are of another object)
    - libg: the general ghost's set-up and update, read further: `FUN_009e4858` makes each unit through `FUN_0108a168` and `FUN_01094050` and adds it to the battle's layer `+0x308`; `FUN_009e4994` adds `spell_placement_text` with `TID_SPELL_ITEM_LEVEL_SHORT` and the card's level, tinted from 4 colours (`0xffffffff`, `0xffffffaa`, `0xffffcc44`, `0xffffffaa`) for a level above 0; `FUN_009e4bf4` an effect for a level above 0; `FUN_009e4eb4` plays `appear` to `appear_end` on one of up to 4 children chosen by the summoned row's count (`FUN_00ee07ec`), at the scale count / that child's count, and places the units by the formation code `FUN_00e42ce0`
    - table: `game_modes.json` (16.635.3): `Ladder` has no `TargetTouchdowns`; nine Touchdown modes have it. The fork's `LadderMatch.GAME_MODE` is `Ladder`, and its replays refuse other modes
    - table: the five card tables (16.635.3): `FullLaneDeploy` is set for `RoyalRecruits`, `RoyalRecruits_Chess`, `SkeletonWarriors_SpookyChess`, `GoblinRocketSilo`, `RoyalRecruits_EV1` and `RoyalRecruits_hero`
- version: code 16.402.20; data 16.635.3; fork `31173539`
- method: Ghidra queries over a private copy of the analysed project (DECOMPILE, XREFS, FUNC, PTRS, IMM, FIND); a Capstone scan of `libg.decrypted.so` for the `adrp`/`add` pairs naming each logic global and `SPELL_DRAG_OBJECT_ALPHA`, and a listing of every store in the globals' maker and loader; the rule's outcome over every card row of the 16.635.3 tables.
- confidence: Known: that the loader never sets `+0x1c8` and its reset zeroes it, so `rows` is 0 and the line is the arena's near edge; the show flag's rule from the card's columns, the full-lane rows and `FUN_00e36084`'s test, for 16.402.20's code. Believed: that no other code writes the globals' `+0x1c8` (the search covered functions calling `FUN_00f16208`, not those reaching the object another way); that the hand item's card is the card's own row while its next play is evolved (not read; the evolved and hero rows of 16 cards answer the flag otherwise). Not established: the hold timer's writer; `SPELL_DRAG_OBJECT_ALPHA`'s reader; the ghost's own look.
