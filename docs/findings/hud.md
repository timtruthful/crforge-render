# HUD: art, fonts and values

Client 16.635.7, data 16.635.3 (see [`version-migration.md`](version-migration.md)). Sources for each decision are in [`../provenance/hud.md`](../provenance/hud.md).

Asset facts come from the package above. Client rules come from a code read of the 16.402.20 capture, the only client code available (`event-emission.md`), so each is a rule of that build applied to this one's data. Nothing here has been compared with the real game: no real-client recording exists.

## Answer

- **Which `.sc` holds the battle HUD? Known: `sc/ui.sc`.** It exports the HUD's clips by name, which narrows the open "HUD `.sc` set" of [`coverage-inventory.md`](coverage-inventory.md) for the parts below. Whether the client loads other files for the HUD is **Unknown**. `sc/ui_spectate_hud.sc` and `sc/ui_battle_banners.sc` exist and were not opened.
- **Which fonts? Known for the two the HUD's numbers and labels use.** The name a text field holds equals the name table of a shipped font, so the two need no substitution.
- **Do the values reach the plugin? Yes, on the fork's `main`.** Commit `b2c663a9` adds the values below to the API, and the plugin's `Hud.java` reads them.

## Values

Fields on the fork's `main`, as their Javadoc describes them. That each stands for the HUD part beside it is **Believed**, from the Javadoc. How the client drives its clips from its own values is under [How the client drives it](#how-the-client-drives-it).

| HUD part | Field |
|---|---|
| Timer | `TickFrame.sectionLeftMs`, `section`, `ended` |
| Overtime label and clip | `TickFrame.overtime` |
| 2x and 3x | `TickFrame.elixirRate`: 1, 2 or 3, and 0 outside a match |
| Elixir bar and number | `SideFrame.elixir` in ten-thousandths, `wholeElixir` |
| Crowns | `SideFrame.crowns` |
| Hand and next card | `SideFrame.hand`, `next`, each a `CardFrame` with `name` and `cost`. `CardFrame.NONE` is an empty slot |
| Next card's countdown | `SideFrame.nextCardCooldownLeftMs` |
| HP bars and tower HP | `EntityFrame.hitPoints`, `maxHitPoints`, `shield`, `maxShield` |
| Level on a bar | `EntityFrame.level`, counted from 1 across rarities, on the fork's `main` from `d12a73e1`. `EntityFrame.NO_LEVEL` (0) for a frame built without one |
| Player and clan names, `clan_icon` | Nothing. A replay's file holds each side's `avatar<n>.name` and no clan, and the API passes neither to a plugin: `BattleStart` holds only the arena's size and the tick |

## Clips

From `sc/ui.sc`: 2,091 exports, 4,896 clips, 6 atlases (`ui_0.sctx` to `ui_5.sctx`). Tags are **Known** for the clip, its children's names and their placements. What a name is for is **Believed**, from the name alone.

| HUD part | Export | What it holds |
|---|---|---|
| Hand and elixir, player's view | `HUD_player` | `darken`, `panel`, `slots` (4 placed), `elixir_bar`, `elixir_warning`, text `cardArea`, `nextCard1`, `NextSpellTimer`, `TID_NEXT_CARD`, `ability_location` |
| Hand and elixir, replay view | `Replay_HUD_player_bottomMiddle`, `Replay_HUD_enermy_topMiddle` | `panel_back`, `darken`, `panel`, `elixir_bar`, `cardArea`, `nextCard1`, `TID_NEXT_CARD`, `clan_icon`, text `player`, `clan`, `elixir_warning` |
| Timer | `HUD_topRight`, `HUD_topRight_replay` | An unnamed backing, `timeLeft`, `TID_TIME_LEFT`, `elixirRegen` |
| Timer in overtime | `HUD_topRight_overtime`, `HUD_topRight_replay_overtime` | `timeLeft`, `TID_OVERTIME`, `elixirRegen` |
| Double elixir, on its own | `HUD_topRight_double_elixir` | `elixirRegen` only |
| Crowns | `HUD_rightMiddle` | `crowns_blue` (`starPlayer`, `scorePlayer`), `crowns_red` (`starEnemy`, `scoreEnemy`), `cheer_button_blue`, `cheer_button_red` |
| Opponent's name | `HUD_topLeft` | `enemyName`, `enemyClan`, `enemyTrophies`, `enemyRankedRating`, `enemyRankedLeague`, `clan_icon`, `darken` |

**Elixir bar.** `elixir_bar` holds `bar_bg`, `ghost`, `bar_end`, `bar_body`, `elixirBarLeft`, `elixirBarLeftNumbers`, `elixirRequirementBar` (11 frames), dividers `d1` to `d9` and, in the player's version, `bar_refund`. The replay version also holds `bar_tip` (25 frames) and `bar_flow` (30 frames). The player's and replay's bars are different clips with different widths. In the replay bar, **Known** for the frames: `bar_tip` fades out over frames 0 to 23, its art left of its origin, and frame 24 is empty. `bar_flow` crosses the whole bar over its 30 frames. `elixirRequirementBar`'s frame 0 is empty and frame n reaches n elixir. `ghost` is placed under `bar_end` and `bar_body` and draws the body's shape. What drives them is under [How the client drives it](#how-the-client-drives-it). `elixir_warning` holds the text field `TID_MANA_BAR_FULL_NOTIFICATION_vcenter`.

**Banners.** Exports `print_60secondsLeft_overtime` (71 frames), `print_30secondsLeft` (80), `print_elixir_speed` (80), `print_extra_time` (139), `print_60secondsLeft`, `print_endTimer`, `print_tiebreaker`, all at 30 frames a second. Their words are text fields named for `texts.csv` rows: `TID_60` "60", `TID_30` "30", `TID_SECONDS` "Seconds", `TID_LEFT` "Left", and `TID_ELIXIR_MULTIPLIER` "X<num> Elixir" for the rate's `txt`. **Known** for the clips and rows.

**2x and 3x.** The clip `elixirRegen` has 40 frames and holds a shape and a nested `elixir` clip. Icon exports `icon_mode_2x_elixir` and `icon_mode_3x_elixir` also exist, but they are named for game modes. The client shows the multiplier in `elixirRegen`, 3x included, by the rule under [How the client drives it](#how-the-client-drives-it).

## Health bars

`csv_client/health_bars.csv` names every bar, all in `sc/ui.sc`. **Known** for the rows:

| Row | Player export | Enemy export | Number-only exports | `MinimumHitpointValue` |
|---|---|---|---|---|
| `Small` | `hp_player_small` | `hp_enemy_small` | `hp_player_number`, `hp_enemy_number` | 0 |
| `Medium` | `hp_player_medium` | `hp_enemy_medium` | as above | 75 |
| `High` | `hp_player_high` | `hp_enemy_high` | as above | 150 |
| `Tower` | `hp_player_tower_withNumber` | `hp_enemy_tower_withNumber` | the same clips | none |
| `Summoner` | `hp_player_wizard` | `hp_enemy_wizard` | the same clips | none |

Shield, evolution, segmented and `Resurrection` rows exist in the same table. `csv_client/healthbars.toml` holds a second description, as client actions with parts such as `healthbar_player_bg` and `healthbar_player_bar_small`. Which of the two a battle uses on this build is **Unknown**. The renderer does not use `MinimumHitpointValue`: an entity's row is its own `HealthBar` column (`hud-002`, `hud-011`).

Each `hp_*` bar clip holds a `bar` child of **100 frames**, chosen by the share of hit points left, by the rule under [How the client drives it](#how-the-client-drives-it). The unit bars carry a `level` text field and the tower bars also carry `crown` and `hpNumber`.

## Text and fonts

Text fields are a separate chunk of the `.sc`, as a vector of 40-byte structs. `sc/ui.sc` has 2,706. **Known** for the offsets, except that the style bytes' meanings are not established:

| Offset | Type | Field |
|---|---|---|
| 0 | u16 | id |
| 4 | u32 | font name, an index into the file's strings |
| 8 | 4 × i16 | left, top, right, bottom |
| 16 | u32 | text colour, as `0xAARRGGBB` |
| 20 | u32 | outline colour, in the same form |
| 24, 28 | u32 | two string indices, both 0 on every HUD field read |
| 32 | 4 bytes | style. The third byte tracks the size of the field, so it is **Believed** to be the font size |

The colour order is **Believed**: `TID_OVERTIME` reads `0xffff9900`, an orange, and `TID_TIME_LEFT` `0xfffeecad`, a pale yellow.

Fonts named by text fields in `sc/ui.sc`:

| Font name | Fields | Shipped file | Status |
|---|---|---|---|
| `Supercell-Magic` | 1,969 | `font/supercell-magic_0.ttf` | **Known**: equals the file's name table |
| `SC CCBackBeat` | 661 | `font/sc_ccbackbeatregular.ttf` | **Known**: equals the file's name table |
| `Times New Roman` | 46 | none | **Unknown** |
| `Clash Regular` | 16 | none by that name; `clash_title_vi_th.ttf` is "Clash Title Regular", `clash_text_vi_th.ttf` "Clash Text Regular" | **Unknown** |
| `Arial` | 7 | none | **Unknown** |
| `Helvetica` | 5 | none. `cardArea` in the replay HUD uses it, and may be a layout marker rather than shown text (**Believed**) | **Unknown** |
| `CCBackBeat Light`, `Supercell Text Bold` | 1 each | none | **Unknown** |

Every timer, hit point and elixir field read uses one of the first two, so `font_name_substitution` does not block those. The bake bakes those two, and each field draws in the font it names. A reached field naming any other stays empty, and is listed in `hud-manifest.json`'s `gaps`: on this data, `cardArea` (`Helvetica`), which marks where the hand goes, and an unnamed field in `sc/ui_card_megaminion.sc` (`Times New Roman`), in an icon whose text is not drawn. Of the fields reached, only `clan` names `SC CCBackBeat`, and it stands empty (`hud-names` in the parity list), so no field drawn today shows that font. The fallback fonts `USE_ARABIC_FALLBACK_FONT` and `USE_JAPANESE_FALLBACK_FONT` in `client_globals.csv` matter only for other languages. How the client rasterizes text, outlines included, is **Unknown**.

Label text comes from `csv_client/texts.csv`: `TID_TIME_LEFT` "Time left:", `TID_OVERTIME` "Overtime", `TID_NEXT_CARD` "Next:". **Known**. That a field named `TID_X_vcenter` shows `TID_X` is **Believed**.

## How the client drives it

**Known code, 16.402.20**, unless a line says otherwise. Anchors are in the provenance.

| Part | Rule |
|---|---|
| Which layout | In a replay, side 0's panel is `Replay_HUD_player_bottomMiddle` and side 1's is `Replay_HUD_enermy_topMiddle`. Otherwise `HUD_player`. crforge plays replays, so the renderer takes the replay layout |
| Anchors, `W` and `H` the stage's size | Bottom panel at (W/2, H), top panel at (W/2, 0), `HUD_topRight_replay` and its overtime clip at (W/2, 0) in a 1v1, `HUD_rightMiddle` at (W, H/2) |
| Timer text | `TID_TIME_M_S`, the seconds zero-padded below 10 |
| Timer and overtime clips | Moving into overtime plays `out_start` to `out_end` on the normal clip and `in_start` to `in_end` on the overtime clip, both 15 frames at 30 a second. At that moment the normal clip's `elixirRegen` is hidden and the overtime clip's takes its place, hidden too, so the same update shows it again and it plays from frame 0 |
| Seconds on the clock | `(end - now + 999) / 1000`, clamped at 0: rounded up |
| Level badge | When a unit's or tower's bar is made, its `level` text is set to the entity's level index plus its rarity's offset plus 1: a level counted from 1 across rarities. When a second field of the entity is above 0, the text is restyled and recoloured `0xffffdb16`. What that field is was not read |
| 60 and 30 seconds left | When the clock's seconds cross from above 60 to 60 or below within one section, `print_60secondsLeft_overtime` plays, unless a timeline flag is set. Crossing 30 plays `print_30secondsLeft`, and wins when both cross at once. Each is placed at a point the camera code computes from the arena's size, believed to be the arena's middle on screen |
| A new elixir rate | A change of the rate value marks a banner due. It plays as `print_elixir_speed`, whose `txt` reads `TID_ELIXIR_MULTIPLIER` with `<num>` the value over 10, once no extra-time banner and no other banner is still playing |
| One banner at a time | The 60, 30 and rate banners share one slot: a new one deletes the one before |
| Overtime's start | `print_extra_time` is made when the match moves into overtime, unless a timeline field is 0 |
| The hand's places | `cardArea`'s box is split in eighths: the four cards are centred at 1/8, 3/8, 5/8 and 7/8 of its width and at half its height, each scaled to the box's height over a card's height. On creation each is given a delay of 0.6, 0.78, 0.96 and 1.14 |
| Multiplier | `elixirRegen` is hidden at a rate value of 10 or below. Otherwise its `elixir` text is `x%d` of the value over 10, or `x%d.%d` for a fraction, and the clip plays from frame 0 to its last, once |
| Rate value | `ElixirRateVisible` in `csv_logic/battle_timelines.csv`: 10, 20, 30 on `Default` (**Known data**). So 3x is shown, as `x3` |
| Health bar frame | `(1 - hp / max) * (frames - 1)`, clamped, so frame 0 is full. `hpNumber` shows the hit points |
| Elixir bar | The body keeps its origin and scales its width to `(bar - end) * share`. The end sits at the body's right edge. `ghost` scales to `bar * share` and has no end |
| The bar's motion | `ghost`'s share is the elixir in whole hundredths over the most, so it follows the elixir. The body's share moves only when the whole elixir changes: for 0.255 s it runs from `(n - 1) / 10` to `n / 10`, with `n` the new whole elixir, whether elixir was gained or spent. Over the first quarter of that time it runs linearly to past `n / 10` by a fifth of a step. Over the rest it swings back about `n / 10` on a cosine of a quarter turn per quarter of the time, its reach falling linearly to nothing, and rests there. The number's x scale is `1 + 0.08 sin(3 pi t / 0.255)` and its y scale `1 - 0.08 sin(3 pi t / 0.255)`, `t` the time left. So the body steps from whole number to whole number with a bounce, and the `ghost` fills between them |
| `bar_tip` | At each change of the whole elixir, its x is set to the whole elixir's share of the bar from the body's x, plus 2, and it plays once from frame 0. Before the first change it is hidden |
| `bar_flow` | Hidden until the elixir in hundredths reaches the most. It is then shown and plays from frame 0, in place, while `elixir_warning` plays once. Hidden again when the elixir falls below the most |
| `elixirRequirementBar` | Hidden in a replay. Outside one, the panel shows it from a value (`FUN_009db660`) that was not read |

**Sections (Known data, Known crforge).** On `Default`, section 0 is 180 s `Normal` and section 1 is 120 s `Overtime`, so the API's `sectionLeftMs` is the clock the HUD prints. `RampUp` has the same two section lengths.

**Believed:**

- The API's `wholeElixir` is the client's whole elixir. The client's subtracts a value (`FUN_01099808`) that was not read.
- `bar_flow` loops once played: it is started by setting its play state, not a frame range.
- The number's two scale calls are its x and y scales. They are virtual calls whose targets were not read.
- `d1` to `d9` are placed at tenths of the bar. Their authored positions span about 45 units of a bar over 400 wide, so they are moved at run time, but that code was not read.
- Text is vertically centred in its box, and the `align` byte's low bits mean 0 left, 1 right, 2 centre. The flag's bit 2 means outlined.

## Replay framing and tower bars

**Code, 16.402.20; data 16.635.3.** Anchors are in the provenance, `hud-020` to `hud-022`.

**The battle's units.** The client maps a game position to its battle layer by 15 units across and 12 along for every 500 game units (0.03 and 0.024 a game unit), mirrored for the other side, from an origin that centres the arena across (x from -270 to 270) and puts its far edge at y 0 and its near edge at y 768 (64 rows of 500). **Known.** The renderer's ground fit, 0.0298 and 0.024125 art units a game unit, was within 1 percent of these. Issue #43 then read that the ground's clip sits in this layer at scale 1 and a unit's at its row's `Scale`, and the camera now takes 0.03 and 0.024 ([`unit-art-scale.md`](unit-art-scale.md), `camera` in the parity list).

**The replay's framing.** When the battle's type is 3, the layout's own replay test, or 4, whose meaning was not read, and its mode is not of types 10 or 11, the camera's scale is the stage's height over `REPLAY_BACKGROUND_Y_SIZE` (1200), and the layer is moved so that its y `-REPLAY_BACKGROUND_Y_OFFSET` (-250) is at the top of the stage. The stage's height shows 1200 of the layer's units: 250 above the arena's far edge, the arena's 768, and 182 below its near edge. Across, the arena stays centred and the stage's width shows as many units as its aspect gives. Outside a replay the same rule uses `BACKGROUND_Y_SIZE` 1120 and `BACKGROUND_Y_OFFSET` 90, with the width as the limit for a stage narrower than 1:2. A third case, behind a flag of the game's settings not identified, uses 880 and 115. An extra shift is added when `DEFAULT_MAP_HEIGHT_TILES` (64) exceeds the arena's rows; on the standard arena it does not, so the shift is 0. **Known**, apart from one point: that the layer's parent puts the layer's origin at the stage's centre, which is what makes the arithmetic above come out, is **Believed**. The parent's own placement was not read, and the alternative puts half the arena off the stage.

**Tower bars.** When the client makes a building's bar, it reads the bounds of the clip that building shows on its side (the row's `BlueExportName` for the viewer's own side, `RedExportName` for the other), takes the top of them rounded up, adds `HealthBarOffsetY` and `HealthBarOffsetYBlue` for the viewer's own side or `HealthBarOffsetYRed` for the other, and sets the bar's holder there, at x 0, in the building's node. **Known** for the arithmetic, the rounding and the choice of side.

**Which towers read a clip.** The clip's fields are filled only when the row's pointer at `0x2f8` is set and `IsBuilding` is true; otherwise no clip is read and the bar's point is the tower's place plus the offsets alone. That pointer is the row's `AttachedCharacter`: the character row loader resolves the column through the character table, as it does `SpawnCharacter` and `DeathSpawnCharacter`, stores the row at `0x2f8`, and only then runs the code that fills the clip's fields. **Known** (code 16.402.20). The same pointer is what makes a building draw its body from its attached character: its own `BlueExportName` and `RedExportName` become the base under that character, and the bar reads the base's top. It is not the data's `Base` key. On 16.635.3 `PrincessTower` names `TowerPrincess`, so the princess towers read `StarTower_base_blue` or `StarTower_base_red`. `KingTower` names no attached character, so the King's tower reads no clip: its bar sits at its place plus the offsets. The renderer follows this, from the arena bake's `troop`, which is the row's `AttachedCharacter`. That the table's lookup returns null for an empty name is **Believed**: the lookup itself was not read, and each reader of the pointer read here tests it for null.

Three things in the same code are not followed or not fully established:

- Two branches choose other names (`hud-021`). Both are now identified. Neither moves the bars of the towers crforge's replays draw, except a player's chosen tower skin, which the renderer now follows (`hud-029`).
  - The entity's field `0x78` is its player index, and 100 means no player: the client's player lookups return nothing for 100. With no player the bar's clip is the row's `BlueTopExportName` on either side. A replay's towers each belong to one of its two players, so this is **Believed** not to apply; the code that sets a tower's index was not read.
  - `FUN_01082908` asks a tower skin set for the tower's names. It asks the arena's `FixedTowerSkinSet` first, then the player's selected set when that is not `Default`, then the game mode's `SkinSet`. An answer moves the bar only for a row with `IsSummonerTower` and without `IsSummoner`: the princess towers and the tower troops (Cannoneer, Dagger Duchess, Royal Chef), whose bar is then anchored on the set's base clip. The King's row sets `IsSummoner`, so a set changes only its body, and its bar stays at its place. **Known.** The `Default` and `Flood` sets name the princess tower's own clips in `sc/building_tower.sc`, so the anchor is the same: a set answers a row by its `SkinType`, 1 with its `KingTower` names and 2 with its `PrincessTower` names (**Known**, `hud-028`), and that its slots hold `ExportName` and `ExportNameRed` in that order is **Believed** for a set named in the toml (only `ExportName` was read). No game mode crforge plays names a `SkinSet` (**Known** on 16.635.3). `Arena1` names no fixed set; which arena row the client holds for a replay was not read.
  - What is left is the player's set (`hud-028`). A replay records each player's set (`hbd[i].sk`), and the client asks it: the replay's battle load reads `hbd[i]` as player `i`'s data and its `sk.ats` as the selected set, and finds avatar `i` for player `i`, so the avatar test passes. **Known.** As the player is set, the client rerolls the set: an entry of the player's `ss` list drawn by a random seeded from the replay's `rndSeed`, or `Default` when `ss` is empty, taken only when the player's `os` list holds it. With one `ss` entry that entry is taken; which one of several is taken is **not established**, since whether anything draws from that random first was not read. A player whose set is then not `Default` has princess bars anchored on that set's clip, and the client also draws that set's art. The 157 chronos sets have no names in the toml: the client builds them, `kingtower_blue`, `kingtower_red`, `princesstower_blue`, `princesstower_red`, `princesstower_blue_top`, `princesstower_red_top`, in the set's own file, and each of those files exports all six on 16.635.3; their ids are 94000000 plus the row's `Id`. **Known.** The fork passes each player's `sk` and the replay's `rndSeed` at battle start, and the renderer follows this rule (`hud-029`, `tower-skins` in the parity list): a side whose set is not `Default` has its princess towers drawn on the set's base and top and their bars anchored on that base, and its King's body in the set's art. A side whose set depends on which of several `ss` entries the random takes keeps the default art and anchor.
- When the entity has a 3D model, a point projected from the model replaces the sprite's. The renderer draws the towers in 2D, so it takes the sprite's.
- The bar's holder is in the building's node, so on the client it is drawn at the battle layer's scale. Which node holds it was not read; the renderer keeps drawing bars at the HUD's scale (`health-bar`).

On this data the anchors are, in clip units down the screen: own King 0 + 170 = 170 (below the arena's near edge), far King 0 - 30 = -30 (on its own art, since the bar clips are centred on their origin and the art's top is 75 up), own princess tower -65 + 62 = -3, far princess tower -65 - 12 = -77. Only a 1v1 is drawn; the 2v2 offsets are added in a 2v2 by the same getter.

**`BATTLE_HUD_TRANSPERANCY_PERCENT` (50).** It is not the panels' transparency. The client sets it, as a share, as the alpha of the clips its banner maker makes (`print_endTimer` among them) when the battle being shown is not the local player's own, and alpha 1 otherwise. No read code applies it to the panels, and the renderer draws them opaque. **Known** for where it goes; the condition's two objects are **Believed** from their use. The renderer draws its banners at alpha 1, a tracked gap (`hud-banners` in the parity list).

**What it means for the Kings.** At 9:16 the top panel `Replay_HUD_enermy_topMiddle` reaches 151 stage units below the top. On the client's stage (below), 1028.5 units high at 9:16, that is 14.7 percent of the height. The far King's bar is about 24 percent of the height below the top, on its tower's art. So the far King's bar is clear of the top panel. The own King's bar is about 93 percent of the height down, below the arena's near edge (about 85 percent), where the bottom panel lies; whether that panel covers it was not checked. Both hold at the client's stage size for a screen with no insets (`hud-030`). Nothing here has been compared with a real replay.

**The stage's size** (`hud-030`, code 16.402.20). The client's stage is the screen's pixels over a scale, `min(h / w, 1.77) × w / 1024`, where `w` and `h` are the screen's width and its height less its insets. So a screen up to 1.77 times as tall as it is wide is 1024 stage units high, and a taller one is 1024 / 1.77, about 578.5, units wide. The layout's reach of 289 from the centre just fits that width. The stage keeps both as whole units. At 9:16, 720 by 1280 pixels, that is 578 by 1028 units, at 1.2445 pixels a unit. The battle layer's scale is the stage's height over 1200 (the replay's framing, above), so the arena's framing in pixels does not depend on the stage's units. What does depend on them is the size of everything drawn at the HUD's scale against the arena. At 9:16 a HUD unit is 1200 / 1028.5 = 1.167 art units of the battle layer. **Known** for the arithmetic. **Believed:** which of the two screen globals is the width. The inset is subtracted from the other one, and the camera's 1:2 test reads them in that order. **Believed:** that the layer the battle HUD is added to is at the stage's scale. Its maker was not found. **The renderer takes this rule** on the host's rectangle, which has no insets. It replaces the chosen width of 640. At 9:16 the HUD's clips, the bars and the deploy timer are now drawn 10.6 percent larger than before, against the arena and against the view.

## Playing from the drawn hand

Issue #95. The fork's `PresentationPlugin.cardCommandAt` (fork `a8877a5f`) lets a plugin answer a press or a release of the main button on its rectangle with a `CardCommand`: select a side's hand slot, play the selected card at a battle position, or let it go. The debug screen carries each out through its own hand buttons' and clicks' path, so the host's rules decide every play: a card the side cannot play is not selected, a play off the side's deploy area or without the elixir is refused, and a play lands on the centre of the tile holding the position. **Known**, from the fork's code.

The renderer answers from where its last paint drew the hand: each of the four cards' cells of both panels' `cardArea`, in the host's pixels. A press on a card selects it, the selected one too. A release away from the hand after that press plays it at the battle position the reported camera drew under the release, a drag; back on the hand it stays selected. A press away from the hand with a card selected plays it there, a tap. With nothing selected, a press away from the hand stays the host's. The host tells the selection back in each `PresentContext`. Its panel's `elixirRequirementBar` stays hidden, as the client hides it in a replay.

**What the client's card item does** (16.402.20, card item class vtable `0x019996c0`, `hud-026` and `hud-027`):

- **A press selects, and a second tap does not let go.** A press on a card that is not flagged at `+0x280` (**Believed** to mark a card that cannot be played) calls `FUN_009e11b4(item, 1, ...)`, which selects the item whatever it was, and then the panel's `FUN_009db448` with the item's slot, which calls the same function on each of the four items with "is this the slot". So a press selects its card and lets the others go. Nothing in the item's press, move, release or cancel lets go of a card that was not dragged, so a tap on the selected card keeps it selected. The only lets-go are another card's selection, a drag that the placement code accepts (below), a cancel, and a new card arriving in the slot. **Known** for the item's code; the panel's dispatch of touches to the items was not read, which is why it stays **Believed** that no other path lets go. The renderer now follows it: it no longer lets go on a second tap.
- **A release.** Without a drag, the release goes through `FUN_009e1004(item, 1, 1)`. That does not move or let go of the card. Under a flag of the client's globals (`+0x2dc`, not identified), it builds a battle command of kind 1 with the card's slot and no position (`FUN_009e0ab8`) and hands it to the battle screen (`FUN_00ce62a4`). What that command is, is not established; it carries no position, so it is not a play at a point. After a drag, the last move (`FUN_009e29f4` and `FUN_009e1fb8` with the release flag) asks the placement code `FUN_00ce1634` only once the deploy ghost is showing, that is once the card has crossed onto the arena. Then `FUN_009e1004` puts the card back on its place at alpha and scale 1, and lets it go only when that placement answered true. A drag released back on the hand never shows the ghost, so the card stays selected, as here. **Known** for the item's code; `FUN_00ce1634` was not followed. That it plays the card, and that its answer is whether the play was taken, is **Believed**.
- **A tap on the arena** goes to the battle screen's handler `FUN_00ce1120`. With a card selected it calls `FUN_009d6ffc`, not read, which is **Believed** to play it there. With none selected, under three battle checks not read (`FUN_00e33844`, `FUN_00e33664`, `FUN_00e360a8`), it shows the text `TID_NO_SPELL_SELECTED_TAP` at the tap in colour `0xffff3366`. **Not drawn,** tracked in `hand-input`.
- **The selected card's look: a raise and a frame.**
  - **The raise.** The item's per-frame update `FUN_009e1408` moves the card, while it is not being dragged and once its own arrival is over, for 0.24 s after each select or let-go. Its y runs by `FUN_01533fb0`, the move the elixir bar uses (`hud-023`), with reach 0.2, overshoot 5 and swing 0.8. It goes from its place to 17 units off it when selected, and back when let go. The 17 is -17 when the item's `+0x2a0` is 0 and +17 otherwise. **Known** for the arithmetic. **Believed:** that `+0x2a0` is 0 for the bottom hand, so the card moves up the screen, towards the arena. It is the field the drag's code tests with the arena's flip. **Also Believed:** that the units are the panel's, which the renderer draws at the stage's scale; the card's parent was not read. The end of a card's arrival sets the timer to 0.24, so a new card does not bounce. **The renderer draws this rule.** It replaces the chosen raise of 0.15 of the cell, timed by the wall clock as the client times it by its frames. While the move runs, the cell a press hits stays the card's place.
  - **The frame.** The same select sends the item's card display (embedded at `+0x130`, class vtable `0x0199d1c8`) to frame label `"1"` of its frame clip. A let-go sends it to `"0"`. The labels are static strings built at `0x00a0c324`: `"0"`, `"1"` and `"3"`. The frame clip is `card_item_frame` with no card. With a card, it is a name taken from the card's rarity row (`FUN_00ed5058`, not read). A hand card's display, types 0 and 1 (flags `0x200`), makes it. In `sc/ui.sc` (16.635.3), frame `"1"` of `card_item_frame` adds a second shape (3267) under the frame's own shape (3266). It sits at 0.97 of its size and 1.2 units down, with 200 added to each colour channel. It reaches 13 to 14 units past the frame on every side, so the selected card gains a light border around it. `card_item_frame_legendary` and `card_item_frame_champion` add their own layer on `"1"`. **Known** for the labels and the art's placement. **Not drawn:** the renderer draws a hand card as its icon only, without the frame clips, so it has no frame to change. This stays a tracked gap in `hand-input`.
  - **A sound.** On a select, `FUN_009e12e4` plays a sound named by the card's data. Not played, tracked.
- **The drag's look** (`FUN_009e2a74` starts it, `FUN_009e1fb8` moves it). The drag starts once the pointer is more than 15 of the touch's units from the press. The card then follows the pointer, keeping the press's offset from its origin, and is put above the other cards. Its alpha and scale are `1 - (d / range)^4`, where `d` is how far the pointer has gone past the hand towards a line. That line lies a number of tiles in from the side's edge, 500 game units each, read from the client's globals (`+0x1c8`, not identified). Once the card has faded out it is hidden. The unit's deploy ghost (`FUN_009d95ac`, from the card's data) is then made at the pointer, at alpha `1 - ` the card's fade. **Known** for the arithmetic. **Not drawn:** the presentation API (fork `a8877a5f`) gives the plugin a press and a release, never the pointer between them. Drawing this needs a fork change.
- **The deploy-area overlay.** Not read here. The API carries neither a side's deploy area nor the host's placement preview, so this also needs a fork change. The fork API both need: [#117](https://github.com/timtruthful/crforge-render/issues/117); the rest: [#102](https://github.com/timtruthful/crforge-render/issues/102).

## Unknown

- **The screen's insets and the HUD's layer.** The client's stage takes the screen less a top inset and the larger of a second inset and a field of the game's main object (`+1000`), none of them identified. The host's rectangle has none, so the renderer takes none. The layer the battle HUD is added to (the game's main object's `+0x160`) was not found being made or scaled. The renderer draws it at the stage's scale (`hud-layout` in the parity list).
- **The hand's size.** The renderer's four cells put the cards' centres where the client does (above), but fit each icon to its cell rather than to the box's height over a card's height. The next card sits in the `nextCard1` box, whose reading code was not followed.
- **A card's look when it cannot be played,** the cost badge's placement, and the hand's motion. The renderer halves the colours of an unplayable hand card's icon. The card items' class was read for its creation, its staggered delays, its drag and its release back to its place (16.402.20, vtable at `0x019996c0`), but the per-frame update that moves a card when it is played and the next one takes its slot was not found. No rule for a card-play transition is established, so none is drawn.
- **The hand's input and a selected card's look.** Read in part. The press, the release, the selected card's raise and frame, and the drag's look were read. The press, the release back on the hand and the raise follow the client's rule. The selected frame, the drag's look, the deploy ghost and the deploy-area overlay are not drawn: [Playing from the drawn hand](#playing-from-the-drawn-hand).
- **Which part of `print_extra_time` plays, and where.** It has 139 frames: 0 to 58, labelled `suddendeath_start` to `suddendeath_end`, show `TID_SUDDEN_DEATH` and `TID_NEXT_STAR_WINS`; 59 to 138 show `TID_60S` ("+60s"), `TID_EXTRA` and `TID_TIME`. The client makes it by name with the generic banner maker and its placement and segment are set by code not followed, so it is not drawn.
- **Where the rate's banner goes, and every banner's scale.** The 60 and 30 seconds' banners are placed at the arena's middle (above) with a scale from a field not read. The rate's banner is made with no placement in the code read. The renderer puts all three at the stage's middle, centred along x on what each draws, at scale 1.
- **`print_endTimer`, `print_tiebreaker`, `finalScore`.** The final count's frame follows the time left past a threshold read from a field not resolved, and its show and hide depend on two battle flags not identified. Not drawn.
- **The level badge's gold restyle.** Its condition is a field of the entity the API does not carry.
- **What else drives the elixir bar.** The panel shows the body and `ghost` only while a player field at `0x2fc` is above 0, which was not identified. A gain of more than 1 elixir at once plays `bar_refund` and another clip, neither in the replay's export. Where the client's stored whole elixir starts was not read. The parity list, `hud-elixir`, says what the renderer does instead.
- **When a bar shows for a hidden or deploying unit.** The renderer draws the bar by the same rule as any other, see `health-bar` in the parity list.
- **When a bar shows.** Which of a row's clips shows when a unit is undamaged is inferred from its column names.
- **The client's text rasterizer,** outlines included.

The API offers one arena rectangle (`PresentContext`), and without a report from the plugin the host maps clicks and hovers across it as the whole arena. The renderer treats it as the stage as well. With no location the arena fills it, and on a plain tile map, at 9:16, the panels cover about 4.70 tiles at the top and 4.91 at the bottom. On the standard arena the replay's framing draws the arena inside it, and the plugin reports that camera to the host (`PresentationPlugin.arenaProjection`), so the host's mapping lines up with what is drawn: `camera`, `host-input` and `hud-layout` in the parity list.
