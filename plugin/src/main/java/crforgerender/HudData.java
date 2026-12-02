package crforgerender;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.crforge.presentation.CardForm;
import org.crforge.presentation.CardFrame;
import org.crforge.presentation.EntityKind;

/** The HUD bake's tables (tools/bake/bake_hud.py): bars, card icons, labels and fonts. */
final class HudData {

  /** The clips of one row of the client's health bar table. */
  record BarRow(String player, String enemy, String playerNumber, String enemyNumber) {}

  /**
   * A unit row's bar.
   *
   * @param row the health bar row it names
   * @param offsetY HealthBarOffsetY
   * @param offsetYBlue HealthBarOffsetYBlue, which the client adds for the viewer's own side
   * @param offsetYRed HealthBarOffsetYRed, which it adds for the other side
   */
  record UnitBar(String row, int offsetY, int offsetYBlue, int offsetYRed) {}

  /**
   * How a replay frames the battle (client_globals): the battle units shown down the screen, and how
   * far above the arena's far edge they start.
   */
  record ReplayFraming(int height, int offset) {}

  /**
   * A card's icon, and the frame clips its card display draws around it for each form of its next play.
   *
   * @param sc the baked file holding the icon
   * @param export the icon's export
   * @param frame the frame clip of the card's base form, by its rarity (16.402.20, {@code FUN_00a0acc8}):
   *     {@code card_item_frame}, {@code _legendary} or {@code _champion}; empty for none
   * @param evolvedFrame the same of its evolved form ({@code card_item_frame_evolution} and its legendary
   *     one), for a card with an evolved row; empty for none
   * @param heroFrame the same of its hero form ({@code card_item_frame_hero} and its legendary one), for
   *     a card with a hero row; empty for none
   * @param evolvedTop the battle top diamond its display adds in an evolution slot ({@code
   *     card_item_evolution_cycle} or its legendary one, 16.402.20 {@code FUN_00a0b0a8}), for a card with
   *     an evolved row; empty for none
   * @param heroTop the same in a hero slot ({@code card_item_hero_top_in_game} or its legendary one), for
   *     a card with a hero row; empty for none
   */
  record Icon(
      String sc, String export, String frame, String evolvedFrame, String heroFrame, String evolvedTop, String heroTop) {

    Icon(String sc, String export, String frame) {
      this(sc, export, frame, "", "");
    }

    Icon(String sc, String export, String frame, String evolvedFrame, String heroFrame) {
      this(sc, export, frame, evolvedFrame, heroFrame, "", "");
    }

    /**
     * The battle top diamond a card's display adds, empty for none: its slot's form's (16.402.20, {@code
     * FUN_00a0b0a8} with the display's flag bit 9, which both the hand's and the next card's displays set,
     * takes the form {@code FUN_00ed4c2c} gives of the card's form flags, the evolution form before the
     * hero). The fork tells an evolution slot's card by its {@link CardFrame#evolutionNeed} (presentation
     * API 1.11 also for a card in both an evolution slot and the hero slot, which so takes the evolution
     * diamond) and a hero slot's by {@link CardFrame#hero}, which it sets whenever that card's next play is
     * not evolved.
     */
    String top(CardFrame card) {
      if (card.evolutionNeed() > 0) {
        return evolvedTop;
      }
      return card.hero() ? heroTop : "";
    }

    /** The frame clip of a form, empty for none. */
    String frame(CardForm form) {
      return switch (form) {
        case EVOLVED -> evolvedFrame;
        case HERO -> heroFrame;
        default -> frame;
      };
    }
  }

  /**
   * What the client's deploy-area overlay reads of a card (16.402.20, {@code FUN_009cb0f4} and {@code
   * FUN_00969d44}; docs/findings/hud.md, "The deploy-area overlay").
   *
   * @param summons its first summoned row is not empty: a SummonCharacter, or a SummonCharacterSecond
   *     with a SummonCharacterSecondCount above 0
   * @param radius its Radius is above 0
   * @param projectile it names a Projectile
   * @param spellAsDeploy its SpellAsDeploy
   * @param enemySide its CanDeployOnEnemySide
   * @param ownTroops its OnlyOwnTroops
   * @param fullLane its FullLaneDeploy
   */
  record CardDeploy(
      boolean summons,
      boolean radius,
      boolean projectile,
      boolean spellAsDeploy,
      boolean enemySide,
      boolean ownTroops,
      boolean fullLane) {

    /** A card with none of them set, as the bake leaves out. */
    static final CardDeploy NONE = new CardDeploy(false, false, false, false, false, false, false);
  }

  /**
   * The deploy timer a play of a card shows (docs/findings/deploy.md): the row whose DeployTime it runs
   * over, for a play of the viewer's own side and of the other, and how many units the play makes.
   *
   * @param player the row for the viewer's own side, or null for no timer
   * @param playerMs its DeployTime
   * @param enemy the row for the other side, or null for no timer
   * @param enemyMs its DeployTime
   * @param units the units a play makes, as the client counts them
   * @param markDelayMs the DeployDelay of the card's first character, whose units the play hands a mark
   *     each, or 0 for none: a row that tunnels or has no delay
   * @param markMs that character's DeployTime, the mark's modulus; 0 for an angle mark
   * @param angleMark whether the card has a second character, whose play marks its units by their
   *     formation offset's angle ({@link CardPlays#marks}) rather than by their index
   */
  record DeployTimer(
      String player,
      int playerMs,
      String enemy,
      int enemyMs,
      int units,
      int markDelayMs,
      int markMs,
      boolean angleMark) {

    /** As before marks: no mark. */
    DeployTimer(String player, int playerMs, String enemy, int enemyMs, int units) {
      this(player, playerMs, enemy, enemyMs, units, 0, 0, false);
    }

    /** A mark by the units' index, or none. */
    DeployTimer(String player, int playerMs, String enemy, int enemyMs, int units, int markDelayMs, int markMs) {
      this(player, playerMs, enemy, enemyMs, units, markDelayMs, markMs, false);
    }

    /**
     * The deploy time a unit of a play waits before its drop: the k-th of n, {@code (delay × k / n)
     * mod DeployTime}, as 16.402.20's card play construction hands it to the unit's graphics; 0 with
     * no mark.
     */
    int markMs(int index, int count) {
      if (angleMark || markDelayMs <= 0 || markMs <= 0 || count <= 0) {
        return 0;
      }
      return (int) ((long) markDelayMs * index / count % markMs);
    }
  }

  /** One glyph: its advance, its cell's size and where its two layers sit in the atlas. */
  record Glyph(float advance, int width, int height, int fillX, int fillY, int outlineX, int outlineY) {}

  /** One baked font: its atlas, the size its glyphs were drawn at, its metrics and its glyphs. */
  record Font(ScArt.Atlas atlas, int size, int ascent, int descent, int pad, Map<Character, Glyph> glyphs) {

    /** A character's glyph, or null for one the bake did not draw. */
    Glyph glyph(char c) {
      return glyphs.get(c);
    }
  }

  private final Map<String, BarRow> bars = new HashMap<>();

  private final Map<String, UnitBar> units = new HashMap<>();

  private final Map<String, Icon> icons = new HashMap<>();

  private final Map<String, DeployTimer> timers = new HashMap<>();

  private final Map<String, String> evolved = new HashMap<>();

  private final Map<String, String> heroes = new HashMap<>();

  private final Map<String, Integer> summonDelays = new HashMap<>();

  private final Set<String> mirrors = new HashSet<>();

  /** The cards whose cost badge shows {@code TID_MANA_UNKNOWN}. */
  private final Set<String> manaUnknown = new HashSet<>();

  /** The baked file of each frame clip not in the HUD's own. */
  private final Map<String, String> frameFiles = new HashMap<>();

  private final Map<String, CardDeploy> deploys = new HashMap<>();

  private final Map<String, String> rarities = new HashMap<>();

  private final Map<String, String> labels = new HashMap<>();

  private final Set<String> holdsOverlay = new HashSet<>();

  private final int dragObjectAlpha;

  /** The cards whose area radius is above 0, whose ghost shows no placement marker. */
  private final Set<String> areas = new HashSet<>();

  /** The placement marker's tile size by its first unit's row, for a building or a row morphing into one. */
  private final Map<String, Integer> placementTiles = new HashMap<>();

  private final Map<String, Font> fonts = new HashMap<>();

  private final ReplayFraming replayFraming;

  private final float[] cardImage;

  private HudData(JsonValue root) {
    for (JsonValue bar : root.get("bars")) {
      bars.put(
          bar.name(),
          new BarRow(
              bar.getString("player"),
              bar.getString("enemy"),
              bar.getString("playerNumber"),
              bar.getString("enemyNumber")));
    }
    for (JsonValue unit : root.get("units")) {
      units.put(
          unit.name(),
          new UnitBar(
              unit.getString("bar"), unit.getInt("offsetY"), unit.getInt("offsetYBlue"), unit.getInt("offsetYRed")));
    }
    for (JsonValue card : root.get("cards")) {
      icons.put(
          card.name(),
          new Icon(
              card.getString("sc"),
              card.getString("export"),
              card.getString("frame", ""),
              card.getString("evolvedFrame", ""),
              card.getString("heroFrame", ""),
              card.getString("evolvedTop", ""),
              card.getString("heroTop", "")));
      if (card.getBoolean("manaUnknown", false)) {
        manaUnknown.add(card.name());
      }
      if (card.getBoolean("area", false)) {
        areas.add(card.name());
      }
      JsonValue timer = card.get("deployTimer");
      if (timer != null) {
        JsonValue own = timer.get("player");
        JsonValue other = timer.get("enemy");
        JsonValue mark = timer.get("mark");
        timers.put(
            card.name(),
            new DeployTimer(
                own == null ? null : own.getString("row"),
                own == null ? 0 : own.getInt("ms"),
                other == null ? null : other.getString("row"),
                other == null ? 0 : other.getInt("ms"),
                timer.getInt("units"),
                mark == null ? 0 : mark.getInt("delayMs"),
                mark == null ? 0 : mark.getInt("ms", 0),
                mark != null && mark.getBoolean("angle", false)));
      }
      String form = card.getString("evolved", null);
      if (form != null) {
        evolved.put(card.name(), form);
      }
      String hero = card.getString("hero", null);
      if (hero != null) {
        heroes.put(card.name(), hero);
      }
      if (card.getInt("summonDelayMs", 0) > 0) {
        summonDelays.put(card.name(), card.getInt("summonDelayMs"));
      }
      if (card.getBoolean("mirror", false)) {
        mirrors.add(card.name());
      }
      String rarity = card.getString("rarity", null);
      if (rarity != null) {
        rarities.put(card.name(), rarity);
      }
      JsonValue deploy = card.get("deploy");
      if (deploy != null) {
        deploys.put(
            card.name(),
            new CardDeploy(
                deploy.getBoolean("summons", false),
                deploy.getBoolean("radius", false),
                deploy.getBoolean("projectile", false),
                deploy.getBoolean("spellAsDeploy", false),
                deploy.getBoolean("enemySide", false),
                deploy.getBoolean("ownTroops", false),
                deploy.getBoolean("fullLane", false)));
      }
    }
    for (JsonValue label : root.get("labels")) {
      labels.put(label.name(), label.asString());
    }
    for (JsonValue font : root.get("fonts")) {
      fonts.put(font.name(), font(font));
    }
    for (JsonValue row : root.get("holdsOverlay")) {
      holdsOverlay.add(row.asString());
    }
    dragObjectAlpha = root.getInt("dragObjectAlpha");
    if (root.has("placementTiles")) {
      for (JsonValue row : root.get("placementTiles")) {
        placementTiles.put(row.name(), row.asInt());
      }
    }
    JsonValue framing = root.get("replayFraming");
    replayFraming = new ReplayFraming(framing.getInt("height"), framing.getInt("offset"));
    cardImage = root.has("cardImage") ? root.get("cardImage").asFloatArray() : null;
    if (root.has("frameFiles")) {
      for (JsonValue frame : root.get("frameFiles")) {
        frameFiles.put(frame.name(), frame.asString());
      }
    }
  }

  private static Font font(JsonValue font) {
    JsonValue atlas = font.get("atlas");
    Map<Character, Glyph> glyphs = new HashMap<>();
    for (JsonValue glyph : font.get("glyphs")) {
      int[] fill = glyph.get("fill").asIntArray();
      int[] outline = glyph.get("outline").asIntArray();
      glyphs.put(
          glyph.name().charAt(0),
          new Glyph(
              glyph.getFloat("advance"),
              glyph.getInt("w"),
              glyph.getInt("h"),
              fill[0],
              fill[1],
              outline[0],
              outline[1]));
    }
    return new Font(
        new ScArt.Atlas(atlas.getString("file"), atlas.getInt("width"), atlas.getInt("height")),
        font.getInt("size"),
        font.getInt("ascent"),
        font.getInt("descent"),
        font.getInt("pad"),
        Map.copyOf(glyphs));
  }

  static HudData parse(String json) {
    return new HudData(new JsonReader().parse(json));
  }

  /** A card's icon, or null for a card the bake has none for. */
  Icon icon(String card) {
    return icons.get(card);
  }

  /**
   * The deploy timer of a card's play, or null for a card whose play shows none: a spell, a row that
   * tunnels in. An evolved play reads its evolved card's row, where the card names one.
   */
  DeployTimer deployTimer(String card, boolean evolvedPlay) {
    String form = evolvedPlay ? evolved.get(card) : null;
    return timers.get(form != null ? form : card);
  }

  /** The deploy timer of a play that put a row down, or null for a row whose play shows none. */
  DeployTimer deployTimer(String row) {
    return timers.get(row);
  }

  /**
   * The row a play of a card in a form puts down, as 16.402.20's resolver ({@code FUN_00f7dbd8}) takes
   * it: the card's own for the basic form, else the first of its EvolvedSpells of the form played,
   * which the bake writes as its evolved or hero row, else the card's own (docs/findings/deploy.md).
   */
  String playedRow(String card, CardForm form) {
    String row =
        switch (form) {
          case EVOLVED -> evolved.get(card);
          case HERO -> heroes.get(card);
          default -> null;
        };
    return row != null ? row : card;
  }

  /**
   * The baked file a card display's frame clip is taken from: the first 16.635.3 file holding it,
   * {@code sc/ui.sc}'s for most, {@code sc/ui_card_items.sc}'s for the hero form's (16.402.20 makes every
   * frame from one file, {@code FUN_0130cc98}; approximated).
   */
  String frameFile(String frame) {
    return frameFiles.getOrDefault(frame, HudPainter.UI);
  }

  /**
   * Whether a card's cost badge shows {@code TID_MANA_UNKNOWN} rather than its cost: its row has Mirror
   * or ManaCostFromSummonerMana (16.402.20, {@code FUN_00f7ede4} in {@code FUN_00a08170}).
   */
  boolean manaUnknown(String card) {
    return manaUnknown.contains(card);
  }

  /** Whether a card is a Mirror: its play repeats its side's last card. */
  boolean mirror(String card) {
    return mirrors.contains(card);
  }

  /** A card's own SummonDeployDelay, 0 for none. */
  int summonDelayMs(String card) {
    return summonDelays.getOrDefault(card, 0);
  }

  /**
   * What the deploy-area overlay reads of a card's row, {@link CardDeploy#NONE} for one the bake has none
   * for. The client's hand item holds the row of its next play's form (16.402.20, the hand card's
   * descriptor and its resolver, docs/findings/hud.md, "The card's form"): an evolved or hero play reads
   * its evolved or hero row, where the card names one ({@link #playedRow}), else the card's own.
   */
  CardDeploy deploy(String card, CardForm form) {
    return deploys.getOrDefault(playedRow(card, form), CardDeploy.NONE);
  }

  /** Whether a row's death holds the deploy-area overlay: its NoDeploySizeW and H are both above 0. */
  boolean holdsOverlay(String row) {
    return holdsOverlay.contains(row);
  }

  /**
   * A dragged card's ghost units' alpha: client_globals' SPELL_DRAG_OBJECT_ALPHA times 0.01, as 16.402.20's
   * gfx drag set-up takes it for a unit with no buffs (docs/findings/hud.md, "The deploy ghost").
   */
  /**
   * The card display's image box, in the display's units: left, top, right, bottom; or null when the
   * bake has none. 16.402.20's card display (its icon set-up {@code FUN_00a0bb28}) centres a card's
   * icon on the bounds of {@code card_item_image}'s {@code image} child and scales it to their width.
   */
  float[] cardImage() {
    return cardImage == null ? null : cardImage.clone();
  }

  float dragObjectAlpha() {
    return dragObjectAlpha * 0.01f;
  }

  /**
   * Whether a card's area radius is above 0 (16.402.20: the card row's {@code +0x180}, which {@code
   * FUN_00f7ee04} fills), so that its deploy ghost builds an area indicator and shows no placement marker
   * (docs/findings/hud.md, "The deploy ghost").
   */
  boolean area(String card) {
    return areas.contains(card);
  }

  /**
   * The placement marker's tile size for a play whose first unit is of this row: a building's, or that
   * of the building it morphs into, else 0 for the 1x1 marker at scale 1 ({@link PlacementMarker}).
   */
  int placementTiles(String row) {
    return placementTiles.getOrDefault(row, 0);
  }

  /**
   * A card's rarity row's name, or an empty string for one the bake has none for: the row whose
   * {@code SpellSelectedSound} the client plays as the card is selected (16.402.20: the card's {@code
   * Rarity} at {@code +0xa0}, its {@code SpellSelectedSound} at {@code +0x1b0}).
   */
  String rarity(String card) {
    return rarities.getOrDefault(card, "");
  }

  /** A label's English text, or an empty string. */
  String label(String id) {
    return labels.getOrDefault(id, "");
  }

  /** The font a text field names, or null for one the bake did not draw: its field stays empty. */
  Font font(String name) {
    return fonts.get(name);
  }

  /** How far a unit's row moves its bar, in stage units. */
  int offsetY(String name) {
    UnitBar unit = units.get(name);
    return unit == null ? 0 : unit.offsetY();
  }

  /**
   * How far a tower's row moves its bar for the side it is on, in clip units down the screen: its
   * HealthBarOffsetY plus HealthBarOffsetYBlue for the viewer's own side or HealthBarOffsetYRed for
   * the other, as the client's getter adds them in a 1v1 (docs/findings/hud.md, tower bars).
   *
   * @param name the row
   * @param own whether the entity is on the side at the bottom of the view
   */
  int sideOffsetY(String name, boolean own) {
    UnitBar unit = units.get(name);
    return unit == null ? 0 : unit.offsetY() + (own ? unit.offsetYBlue() : unit.offsetYRed());
  }

  /** How a replay frames the battle. */
  ReplayFraming replayFraming() {
    return replayFraming;
  }

  /**
   * The clips of an entity's bar. A row the bake leaves out falls back to the row of its own size:
   * evolved, shield and segmented rows are not baked (docs/parity/README.md, hud-gaps).
   */
  /** A king tower's bar row (csv_client/health_bars.csv, the KingTower rows' HealthBar). */
  static final String SUMMONER = "Summoner";

  BarRow bar(String name, EntityKind kind) {
    return bars.get(barRow(units.containsKey(name) ? units.get(name).row() : null, kind));
  }

  /**
   * The baked row standing for a table's row. 16.402.20 resolves a row's HealthBar by name ({@code
   * FUN_00edff7c} through {@code FUN_00f1a674}), and for a row naming none the bake has already put the
   * row its hit points choose ({@code MinimumHitpointValue}, docs/findings/hud.md, "Health bars"). A
   * tower takes its row's own `Tower` or `Summoner`, a king tower's, or the row of its size that the
   * bake resolved for it; a tower the bake does not know takes `Tower`.
   */
  static String barRow(String row, EntityKind kind) {
    if (kind == EntityKind.TOWER && (row == null || row.isEmpty() || row.equals("Tower") || SUMMONER.equals(row))) {
      return SUMMONER.equals(row) ? SUMMONER : "Tower";
    }
    if (row == null) {
      return "Medium";
    }
    if (row.startsWith("Small") || row.equals("Shield_small")) {
      return "Small";
    }
    if (row.startsWith("High")) {
      return "High";
    }
    return "Medium";
  }
}
