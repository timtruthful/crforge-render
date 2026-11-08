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
| Level on a bar | Nothing for an entity. `CardFrame.level` is per card, so this is an open gap |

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

**Elixir bar.** `elixir_bar` holds `bar_bg`, `ghost`, `bar_end`, `bar_body`, `elixirBarLeft`, `elixirBarLeftNumbers`, `elixirRequirementBar` (11 frames), dividers `d1` to `d9` and, in the player's version, `bar_refund`. The replay version also holds `bar_tip` (25 frames) and `bar_flow` (30 frames). The player's and replay's bars are different clips with different widths. In the replay bar, **Known** for the frames: `bar_tip` fades out over frames 0 to 23, its art left of its origin, and frame 24 is empty. `bar_flow` crosses the whole bar over its 30 frames. `elixirRequirementBar`'s frame 0 is empty and frame n reaches n elixir. What drives the three is under [Unknown](#unknown). `elixir_warning` holds the text field `TID_MANA_BAR_FULL_NOTIFICATION_vcenter`.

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
| Timer and overtime clips | Moving into overtime plays `out_start` to `out_end` on the normal clip and `in_start` to `in_end` on the overtime clip |
| Multiplier | `elixirRegen` is hidden at a rate value of 10 or below. Otherwise its `elixir` text is `x%d` of the value over 10, or `x%d.%d` for a fraction, and the clip plays from frame 0 to its last, once |
| Rate value | `ElixirRateVisible` in `csv_logic/battle_timelines.csv`: 10, 20, 30 on `Default` (**Known data**). So 3x is shown, as `x3` |
| Health bar frame | `(1 - hp / max) * (frames - 1)`, clamped, so frame 0 is full. `hpNumber` shows the hit points |
| Elixir bar | The body keeps its origin and scales its width to `(bar - end) * share`. The end sits at the body's right edge |

**Sections (Known data, Known crforge).** On `Default`, section 0 is 180 s `Normal` and section 1 is 120 s `Overtime`, so the API's `sectionLeftMs` is the clock the HUD prints. `RampUp` has the same two section lengths.

**Believed:**

- The bar's share is the elixir over 10. The setter was read, and its caller was not.
- A clock's seconds round up. The accessor returning seconds was not read.
- `d1` to `d9` are placed at tenths of the bar. Their authored positions span about 45 units of a bar over 400 wide, so they are moved at run time, but that code was not read.
- Text is vertically centred in its box, and the `align` byte's low bits mean 0 left, 1 right, 2 centre. The flag's bit 2 means outlined.

## Unknown

- **The stage's size.** The client takes it from the device. The renderer uses a width of 640, which holds the layout's reach of 289 from the centre.
- **How the client fits the arena around the panels.** Its tilted camera was not derived, and `REPLAY_BACKGROUND_Y_SIZE` and `REPLAY_BACKGROUND_Y_OFFSET` were not read in use. The renderer's straight-down view lays the panels over the arena: see `hud-layout` in the parity list.
- **Where the hand's cards sit.** The code reading `cardArea` was not followed. The renderer spreads the hand across the `cardArea` box and the next card in the `nextCard1` box.
- **A card's look when it cannot be played,** the cost badge's placement, and the hand's animation. The renderer halves the colours of an unplayable hand card's icon.
- **What drives `bar_tip`, `bar_flow` and `elixirRequirementBar`.** The renderer's choices are in the parity list, `hud-elixir`.
- **When a bar shows for a hidden or deploying unit.** The renderer draws the bar by the same rule as any other, see `health-bar` in the parity list.
- **When a bar shows.** Which of a row's clips shows when a unit is undamaged is inferred from its column names.
- **The client's text rasterizer,** outlines included.

The API offers one arena rectangle (`PresentContext`), and the host maps clicks and hovers across it as the whole arena. The renderer treats it as the stage as well, and the panels overlay the arena. With no location the arena fills it, and on a plain tile map, at 9:16, the panels cover about 4.25 tiles at the top and 4.44 at the bottom. On the standard arena the location's camera draws the arena inside it, so the host's mapping no longer lines up with what is drawn: `camera` and `hud-layout` in the parity list.
