package crforgerender;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What the bake found for each row of the 2D roster (tools/bake/bake_roster.py, roster.json). */
final class Roster {

  /** What a side's clips are: one timeline, directional clips by token, or both. */
  record ClipSet(String exact, Map<String, int[]> tokens) {

    boolean has(String token) {
      return tokens.containsKey(token);
    }
  }

  /** One SWF component of an area effect's effect, flattened out of any nesting. */
  record Component(String sc, String export, int timeMs, String layer, int scalePercent) {}

  /** One effect column of an area effect row. */
  record EffectParts(String column, boolean loop, List<Component> blue, List<Component> red) {}

  /**
   * A row's silhouette, in its columns' own terms (docs/findings/character-shadow.md).
   *
   * @param scaleX its width, in percent of the body's
   * @param scaleY its height, in percent of the body's: positive turns it upside down
   * @param skew how far it leans, in percent
   * @param x how far right it sits, in clip units
   * @param y how far down it sits, in clip units
   */
  record Shadow(int scaleX, int scaleY, int skew, int x, int y) {}

  /**
   * The columns of a row that hides while it does not attack (docs/findings/hiding-buildings.md).
   *
   * @param hideTimeMs how long it takes to go down, and the hide counter's value while hidden
   * @param upTimeMs how long it takes to come back up from hidden
   */
  record Hide(int hideTimeMs, int upTimeMs) {}

  /**
   * The columns that pick a row's attack clip, as client 16.402.20's loader builds them
   * (docs/findings/attack-clips.md; {@link AttackClips}).
   *
   * @param sequence the attack sequence's order, each step an entry; empty for a row of one step
   * @param sequenceMode its {@code AttackSequenceMode}: 0 {@code None}, 1 {@code StaticLoop}, 3
   *     {@code Hittime}
   * @param stateCount its {@code AttackStateCount}, 0 where it is under 2
   * @param finishTimeMs its {@code AttackFinishTime}
   * @param resetHitTimerWhenNoTarget its {@code ResetHitTimerWhenNoTarget}
   * @param visualHitSpeedMs the first step's {@code VisualHitSpeed}, 0 for none
   */
  record Attack(
      List<Integer> sequence,
      int sequenceMode,
      int stateCount,
      int finishTimeMs,
      boolean resetHitTimerWhenNoTarget,
      int visualHitSpeedMs) {

    /** A row of one step, which always shows {@code attack1} by these columns. */
    static final Attack NONE = new Attack(List.of(), 0, 0, 0, false, 0);
  }

  /**
   * The columns client 16.402.20's character graphics update times a dash's clips by
   * (docs/findings/dash-leap.md): the wind-up runs {@code DashCooldown}, the flight {@code
   * DashConstantTime}, the landing hold {@code DashLandingTime}, and a row with {@code JumpHeight}
   * shows its run variant through the wind-up.
   */
  record Dash(int cooldownMs, int constantTimeMs, int landingTimeMs, int jumpHeight) {

    /** A row that does not dash or jump. */
    static final Dash NONE = new Dash(0, 0, 0, 0);
  }

  /** A location's shadow columns, and the global for how far their edge spreads. */
  record ShadowLook(int r, int g, int b, int a, int offsetX, int offsetY, int blurDistance) {}

  /**
   * A row's art. {@code turretMovement} is the row's TurretMovement where the client poses its
   * {@code turret} child (HasRotationOnTimeline with no UseAnimator), and -1 where it does not;
   * {@code projectile} is then the row's Projectile, or null. {@code ingamePathfindVisible} is the
   * row's IngamePathfindVisible, by which the client shows the run in state INGAME_PATHFIND
   * ({@link Scene.Units#action}).
   */
  record Row(
      String name,
      String kind,
      String sc,
      String blue,
      String red,
      ClipSet blueClips,
      ClipSet redClips,
      String blueShield,
      String redShield,
      ClipSet blueShieldClips,
      ClipSet redShieldClips,
      String blueTop,
      String redTop,
      int scalePercent,
      int hitSpeedMs,
      int loadTimeMs,
      int deployTimeMs,
      int flyingHeight,
      boolean rotationOnTimeline,
      int turretMovement,
      String projectile,
      boolean use360Frames,
      int speed,
      boolean flyingBody,
      boolean shadowDisableRotate,
      String blueShadow,
      String redShadow,
      Shadow shadow,
      Hide hiding,
      Attack attack,
      boolean ingamePathfindVisible,
      List<EffectParts> effects,
      Dash dash) {

    boolean hasOwnArt() {
      return sc != null;
    }
  }

  final Map<String, Row> rows;

  /** Null for a roster that names none, which draws no shadows. */
  final ShadowLook shadowLook;

  private Roster(JsonValue root) {
    JsonValue look = root.get("shadowLook");
    shadowLook =
        look == null
            ? null
            : new ShadowLook(
                look.getInt("r"),
                look.getInt("g"),
                look.getInt("b"),
                look.getInt("a"),
                look.getInt("offsetX"),
                look.getInt("offsetY"),
                look.getInt("blurDistance"));
    Map<String, Row> found = new HashMap<>();
    for (JsonValue row : root.get("rows")) {
      found.put(row.name(), row(row));
    }
    // Held unmodifiable, in the same order: one parse can serve many battles (CrForgeRenderPlugin.Kept).
    rows = Collections.unmodifiableMap(found);
  }

  private static Row row(JsonValue value) {
    List<EffectParts> effects = new ArrayList<>();
    JsonValue components = value.get("components");
    if (components != null) {
      // In the order the bake's columns are told, which paints ground art first.
      for (String column : new String[] {"ScaledEffect", "LoopingEffect", "OneShotEffect"}) {
        JsonValue parts = components.get(column);
        if (parts != null) {
          effects.add(
              new EffectParts(
                  column,
                  parts.getBoolean("loop"),
                  parts(parts.get("blue")),
                  parts(parts.get("red"))));
        }
      }
    }
    return new Row(
        value.name(),
        value.getString("kind"),
        value.getString("sc", null),
        value.getString("blue", null),
        value.getString("red", null),
        clips(value.get("blueClips")),
        clips(value.get("redClips")),
        value.getString("blueShield", null),
        value.getString("redShield", null),
        clips(value.get("blueShieldClips")),
        clips(value.get("redShieldClips")),
        value.getString("blueTop", null),
        value.getString("redTop", null),
        value.getInt("scalePercent", 100),
        value.getInt("hitSpeedMs", 0),
        value.getInt("loadTimeMs", 0),
        value.getInt("deployTimeMs", 0),
        value.getInt("flyingHeight", 0),
        value.getBoolean("rotationOnTimeline", false),
        value.getInt("turretMovement", -1),
        value.getString("projectile", null),
        value.getBoolean("use360Frames", false),
        value.getInt("speed", 0),
        value.getBoolean("flyingBody", false),
        value.getBoolean("shadowDisableRotate", false),
        value.getString("blueShadow", null),
        value.getString("redShadow", null),
        shadow(value.get("shadow")),
        hiding(value.get("hiding")),
        attack(value.get("attack")),
        value.getBoolean("ingamePathfindVisible", false),
        List.copyOf(effects),
        dash(value.get("dash")));
  }

  private static Dash dash(JsonValue value) {
    if (value == null) {
      return Dash.NONE;
    }
    return new Dash(
        value.getInt("cooldownMs", 0),
        value.getInt("constantTimeMs", 0),
        value.getInt("landingTimeMs", 0),
        value.getInt("jumpHeight", 0));
  }

  /** Null for a row that does not hide. */
  private static Hide hiding(JsonValue value) {
    return value == null ? null : new Hide(value.getInt("hideTimeMs"), value.getInt("upTimeMs"));
  }

  private static Attack attack(JsonValue value) {
    if (value == null) {
      return Attack.NONE;
    }
    JsonValue order = value.get("sequence");
    List<Integer> sequence = new ArrayList<>();
    if (order != null) {
      for (int step : order.asIntArray()) {
        sequence.add(step);
      }
    }
    return new Attack(
        List.copyOf(sequence),
        value.getInt("sequenceMode", 0),
        value.getInt("stateCount", 0),
        value.getInt("finishTimeMs", 0),
        value.getBoolean("resetHitTimerWhenNoTarget", false),
        value.getInt("visualHitSpeedMs", 0));
  }

  private static Shadow shadow(JsonValue value) {
    if (value == null) {
      return null;
    }
    return new Shadow(
        value.getInt("scaleX"),
        // The client's loader: a row with no height of its own takes its width.
        value.getInt("scaleY") != 0 ? value.getInt("scaleY") : value.getInt("scaleX"),
        value.getInt("skew"),
        value.getInt("x"),
        value.getInt("y"));
  }

  private static List<Component> parts(JsonValue value) {
    List<Component> parts = new ArrayList<>();
    for (JsonValue part : value) {
      parts.add(
          new Component(
              part.getString("sc"),
              part.getString("export"),
              part.getInt("timeMs"),
              part.getString("layer"),
              part.getInt("scalePercent")));
    }
    return List.copyOf(parts);
  }

  static ClipSet clips(JsonValue value) {
    if (value == null) {
      return new ClipSet(null, Map.of());
    }
    Map<String, int[]> tokens = new HashMap<>();
    JsonValue found = value.get("tokens");
    if (found != null) {
      for (JsonValue token : found) {
        tokens.put(token.name(), token.asIntArray());
      }
    }
    return new ClipSet(value.getString("exact", null), Map.copyOf(tokens));
  }

  /**
   * Parses a bake's roster.json.
   *
   * @param json the file's text
   * @return the roster
   */
  static Roster parse(String json) {
    return new Roster(new JsonReader().parse(json));
  }

  Row row(String name) {
    return rows.get(name);
  }
}
