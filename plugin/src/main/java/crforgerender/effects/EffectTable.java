package crforgerender.effects;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What the effects bake wrote (tools/bake/bake_effects.py, effects.json), as plain values. */
public final class EffectTable {

  /**
   * One timed component of an effect: exactly one of a clip, an emitter or a nested effect.
   *
   * @param sc the clip's file, or null
   * @param export the clip, or null
   * @param emitter the emitter's name, or null
   * @param effect the nested effect's name, or null
   * @param timeMs when it starts after its effect does
   * @param layer the scene layer it draws in
   * @param scalePercent its RenderableScale
   */
  public record Part(
      String sc, String export, String emitter, String effect, int timeMs, String layer, int scalePercent) {}

  /**
   * One effect.
   *
   * @param name its row
   * @param parts its components in list order
   * @param scalePercent its Scale
   * @param loop whether it never ends by itself
   * @param forcedMs its ForcedLength, 0 for none
   * @param follow whether it keeps to its owner's position
   * @param enemy the row shown for the other side, or null for this one
   */
  public record Effect(
      String name, List<Part> parts, int scalePercent, boolean loop, int forcedMs, boolean follow, String enemy) {}

  /** One clip a particle may show. */
  public record Clip(String sc, String export) {}

  /** One emitter: the fields its particles read, by the names of the emitters table. */
  public record Emitter(
      String name, List<Clip> clips, Map<String, Integer> ints, Set<String> flags, String enemy, boolean ruin) {

    int get(String field) {
      return ints.getOrDefault(field, 0);
    }

    boolean is(String flag) {
      return flags.contains(flag);
    }
  }

  /**
   * One entity table's use of a row name.
   *
   * @param numbers a buff's numbers its effects read, by column
   */
  public record Row(
      Map<String, String> columns,
      boolean flyingBody,
      String projectile,
      boolean loopMove,
      Map<String, Integer> numbers) {

    int number(String column) {
      return numbers.getOrDefault(column, 0);
    }
  }

  private final Map<String, Map<String, Row>> rows = new HashMap<>();

  private final Map<String, Effect> effects = new HashMap<>();

  private final Map<String, Emitter> emitters = new HashMap<>();

  private final Map<String, List<String>> owners = new HashMap<>();

  private EffectTable(JsonValue root) {
    Set<String> ruins = new HashSet<>();
    for (JsonValue ruin : root.get("ruins")) {
      ruins.add(ruin.asString());
    }
    for (JsonValue value : root.get("effects")) {
      effects.put(value.name(), effect(value));
    }
    for (JsonValue value : root.get("emitters")) {
      emitters.put(value.name(), emitter(value, ruins.contains(value.name())));
    }
    for (JsonValue byName : root.get("rows")) {
      Map<String, Row> sections = new HashMap<>();
      for (JsonValue section : byName) {
        Row row = row(section);
        sections.put(section.name(), row);
        if (row.projectile() != null) {
          owners.computeIfAbsent(row.projectile(), key -> new ArrayList<>()).add(byName.name());
        }
      }
      rows.put(byName.name(), Map.copyOf(sections));
    }
  }

  private static Effect effect(JsonValue value) {
    List<Part> parts = new ArrayList<>();
    for (JsonValue part : value.get("parts")) {
      parts.add(
          new Part(
              part.getString("sc", null),
              part.getString("export", null),
              part.getString("emitter", null),
              part.getString("effect", null),
              part.getInt("timeMs"),
              part.getString("layer"),
              part.getInt("scale")));
    }
    return new Effect(
        value.name(),
        List.copyOf(parts),
        value.getInt("scale"),
        value.getBoolean("loop"),
        value.getInt("forcedMs"),
        value.getBoolean("follow"),
        value.getString("enemy", null));
  }

  private static Emitter emitter(JsonValue value, boolean ruin) {
    List<Clip> clips = new ArrayList<>();
    Map<String, Integer> ints = new HashMap<>();
    Set<String> flags = new HashSet<>();
    for (JsonValue field : value) {
      if (field.name().equals("clips")) {
        for (JsonValue clip : field) {
          clips.add(new Clip(clip.getString(0), clip.getString(1)));
        }
      } else if (field.isBoolean()) {
        flags.add(field.name());
      } else if (field.isNumber()) {
        ints.put(field.name(), field.asInt());
      }
    }
    return new Emitter(value.name(), List.copyOf(clips), Map.copyOf(ints), Set.copyOf(flags), value.getString("enemy", null), ruin);
  }

  private static Row row(JsonValue value) {
    Map<String, String> columns = new HashMap<>();
    JsonValue found = value.get("columns");
    if (found != null) {
      for (JsonValue column : found) {
        columns.put(column.name(), column.asString());
      }
    }
    Map<String, Integer> numbers = new HashMap<>();
    JsonValue held = value.get("numbers");
    if (held != null) {
      for (JsonValue number : held) {
        numbers.put(number.name(), number.asInt());
      }
    }
    return new Row(
        Map.copyOf(columns),
        value.getBoolean("flyingBody", false),
        value.getString("projectile", null),
        value.getBoolean("loopMove", false),
        Map.copyOf(numbers));
  }

  /**
   * Parses a bake's effects.json.
   *
   * @param json the file's text
   * @return the table
   */
  public static EffectTable parse(String json) {
    return new EffectTable(new JsonReader().parse(json));
  }

  /** A row's use in a section (CHARACTER, BUILDING, PROJECTILE, AEO, BUFF), or null. */
  public Row row(String name, String section) {
    Map<String, Row> sections = rows.get(name);
    return sections == null ? null : sections.get(section);
  }

  Effect effect(String name) {
    return effects.get(name);
  }

  Emitter emitter(String name) {
    return emitters.get(name);
  }

  /** The rows that fire a projectile, by its row. */
  List<String> owners(String projectile) {
    return owners.getOrDefault(projectile, List.of());
  }

  /** Whether an effect, or one it nests, runs an emitter. */
  boolean hasEmitter(String name) {
    Effect effect = effects.get(name);
    if (effect == null) {
      return false;
    }
    for (Part part : effect.parts()) {
      if (part.emitter() != null || (part.effect() != null && hasEmitter(part.effect()))) {
        return true;
      }
    }
    return false;
  }
}
