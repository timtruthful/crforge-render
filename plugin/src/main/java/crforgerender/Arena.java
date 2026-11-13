package crforgerender;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What the bake found for the arena and the towers (tools/bake/bake_roster.py, arena.json). */
final class Arena {

  /** The arena the location's art is laid out for, in game units. */
  static final int WIDTH = 18000;

  static final int LENGTH = 32000;

  /**
   * One piece of the location's art.
   *
   * @param sc the file of the art
   * @param export the export
   * @param x along the location's width, in game units
   * @param y down the location, in game units: 0 at the far edge of the arena
   */
  record Deco(String sc, String export, int x, int y) {}

  /**
   * A tower's troop, which stands on it. {@code blueTop} and {@code redTop} are the part its own row
   * draws over it, as a unit's top, or null.
   */
  record Troop(
      String row,
      String sc,
      String blue,
      String red,
      Roster.ClipSet blueClips,
      Roster.ClipSet redClips,
      int height,
      String blueTop,
      String redTop) {}

  /** The art a tower's ruler takes in place of the {@code king_dummy} child. */
  record Ruler(String sc, String blue, String red) {}

  /** What a destroyed tower leaves. */
  record Ruin(String sc, String export) {}

  /**
   * The names a tower skin set gives one tower, as the client's names object holds them (docs/provenance/hud.md,
   * hud-028): the body's export for the viewer's side and the other, and the top's. A part the set
   * names none of, or that the bake could not show, is null.
   */
  record SkinNames(String blue, String red, String blueTop, String redTop) {

    static final SkinNames NONE = new SkinNames(null, null, null, null);
  }

  /**
   * A tower skin set: its row's name, its file, and the names it gives the towers whose row's
   * SkinType is {@code KingTower} or {@code PrincessTower}.
   */
  record SkinSet(String name, String sc, SkinNames king, SkinNames princess) {

    /** The names the set gives a row of this SkinType, or null for a type it answers none for. */
    SkinNames names(String skinType) {
      return switch (skinType == null ? "" : skinType) {
        case "KingTower" -> king;
        case "PrincessTower" -> princess;
        default -> null;
      };
    }
  }

  /**
   * A tower's art. Parts it has not are null. {@code turretMovement} is the row's TurretMovement where
   * it sets HasRotationOnTimeline, so the client poses its {@code turret} child, and -1 where it does
   * not; {@code projectile} is the row's Projectile, or null. {@code skinType} is the row's SkinType
   * when a skin set answers it, or null; {@code skinBar} whether the row has IsSummonerTower and no
   * IsSummoner, so that a set's body clip is also its bar's (hud-021).
   */
  record Tower(
      String sc,
      String blue,
      String red,
      String blueTop,
      String redTop,
      int hitSpeedMs,
      int loadTimeMs,
      int turretMovement,
      String projectile,
      Troop troop,
      Ruler ruler,
      Ruin ruin,
      String skinType,
      boolean skinBar) {}

  final String location;

  final Deco ground;

  final List<Deco> decos;

  final Map<String, Tower> towers;

  /** The tower skin sets but {@code Default}, by the id the client knows each by. */
  final Map<Integer, SkinSet> skinSets;

  private Arena(JsonValue root) {
    location = root.getString("location");
    JsonValue groundValue = root.get("ground");
    // The ground's origin is on the middle of the arena's far edge.
    ground = new Deco(groundValue.getString("sc"), groundValue.getString("export"), WIDTH / 2, 0);
    List<Deco> placed = new ArrayList<>();
    for (JsonValue deco : root.get("decos")) {
      placed.add(
          new Deco(
              deco.getString("sc"),
              deco.getString("export"),
              deco.getInt("x"),
              deco.getInt("y")));
    }
    decos = List.copyOf(placed);
    Map<String, Tower> found = new HashMap<>();
    for (JsonValue tower : root.get("towers")) {
      found.put(tower.name(), tower(tower));
    }
    towers = Map.copyOf(found);
    Map<Integer, SkinSet> sets = new HashMap<>();
    JsonValue skins = root.get("skinSets");
    if (skins != null) {
      for (JsonValue set : skins) {
        sets.put(
            Integer.parseInt(set.name()),
            new SkinSet(
                set.getString("name"),
                set.getString("sc"),
                names(set.get("KingTower")),
                names(set.get("PrincessTower"))));
      }
    }
    skinSets = Map.copyOf(sets);
  }

  private static SkinNames names(JsonValue value) {
    if (value == null) {
      return SkinNames.NONE;
    }
    return new SkinNames(
        value.getString("blue", null),
        value.getString("red", null),
        value.getString("blueTop", null),
        value.getString("redTop", null));
  }

  private static Tower tower(JsonValue value) {
    JsonValue troop = value.get("troop");
    JsonValue ruler = value.get("ruler");
    JsonValue ruin = value.get("ruin");
    return new Tower(
        value.getString("sc"),
        value.getString("blue"),
        value.getString("red"),
        value.getString("blueTop", null),
        value.getString("redTop", null),
        value.getInt("hitSpeedMs"),
        value.getInt("loadTimeMs"),
        value.getInt("turretMovement", -1),
        value.getString("projectile", null),
        troop == null
            ? null
            : new Troop(
                troop.getString("row"),
                troop.getString("sc"),
                troop.getString("blue"),
                troop.getString("red"),
                Roster.clips(troop.get("blueClips")),
                Roster.clips(troop.get("redClips")),
                troop.getInt("height"),
                troop.getString("blueTop", null),
                troop.getString("redTop", null)),
        ruler == null
            ? null
            : new Ruler(ruler.getString("sc"), ruler.getString("blue"), ruler.getString("red")),
        ruin == null ? null : new Ruin(ruin.getString("sc"), ruin.getString("export")),
        value.getString("skinType", null),
        value.getBoolean("skinBar", false));
  }

  /**
   * Parses a bake's arena.json.
   *
   * @param json the file's text
   * @return the arena
   */
  static Arena parse(String json) {
    return new Arena(new JsonReader().parse(json));
  }
}
