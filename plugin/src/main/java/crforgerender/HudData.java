package crforgerender;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.HashMap;
import java.util.Map;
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

  /** A card's icon. */
  record Icon(String sc, String export) {}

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
   * @param markDelayMs the DeployDelay of the card's one character, whose units the play hands a mark
   *     each, or 0 for none: a card with a second character, a row that tunnels or has no delay
   * @param markMs that character's DeployTime, the mark's modulus
   */
  record DeployTimer(
      String player, int playerMs, String enemy, int enemyMs, int units, int markDelayMs, int markMs) {

    /** As before marks: no mark. */
    DeployTimer(String player, int playerMs, String enemy, int enemyMs, int units) {
      this(player, playerMs, enemy, enemyMs, units, 0, 0);
    }

    /**
     * The deploy time a unit of a play waits before its drop: the k-th of n, {@code (delay × k / n)
     * mod DeployTime}, as 16.402.20's card play construction hands it to the unit's graphics; 0 with
     * no mark.
     */
    int markMs(int index, int count) {
      if (markDelayMs <= 0 || markMs <= 0 || count <= 0) {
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

  private final Map<String, CardDeploy> deploys = new HashMap<>();

  private final Map<String, String> labels = new HashMap<>();

  private final Map<String, Font> fonts = new HashMap<>();

  private final ReplayFraming replayFraming;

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
      icons.put(card.name(), new Icon(card.getString("sc"), card.getString("export")));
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
                mark == null ? 0 : mark.getInt("ms")));
      }
      String form = card.getString("evolved", null);
      if (form != null) {
        evolved.put(card.name(), form);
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
    JsonValue framing = root.get("replayFraming");
    replayFraming = new ReplayFraming(framing.getInt("height"), framing.getInt("offset"));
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

  /**
   * What the deploy-area overlay reads of a card's own row, {@link CardDeploy#NONE} for one the bake has
   * none for. Which row the client's hand item holds while its next play is evolved was not read: the
   * renderer reads the card's own row (docs/parity/README.md, hand-input).
   */
  CardDeploy deploy(String card) {
    return deploys.getOrDefault(card, CardDeploy.NONE);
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
   * a king tower's `Summoner` clip holds a mask, and evolved, shield and segmented rows are not baked
   * (docs/parity/README.md, hud-gaps).
   */
  BarRow bar(String name, EntityKind kind) {
    return bars.get(barRow(units.containsKey(name) ? units.get(name).row() : null, kind));
  }

  /** The baked row standing for a table's row. */
  static String barRow(String row, EntityKind kind) {
    if (kind == EntityKind.TOWER) {
      return "Tower";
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
