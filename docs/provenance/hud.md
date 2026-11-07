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
- confidence: Known for the format, threshold and rows; Believed for rounding up.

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
- confidence: Known for the geometry; Believed for the share being the elixir over 10.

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

### hud-013: The elixir bar's tip, flow and requirement clips run by chosen rules
- decision: `bar_tip` sits with its right edge on the fill's end, narrowed to stay on the bar. `bar_flow` is scaled from the bar's left end to the share the fill covers. Both loop on their own clocks. `elixirRequirementBar` shows the frame of the cost of the hand's cheapest card.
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
