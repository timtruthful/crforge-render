package crforgerender.effects;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What the effects bake wrote (tools/bake/bake_effects.py, effects.json), as plain values. */
public final class EffectTable {

  /**
   * One timed component of an effect: exactly one of a clip, an emitter, a nested effect or a filter.
   *
   * @param sc the clip's file, or null
   * @param export the clip, or null
   * @param emitter the emitter's name, or null
   * @param effect the nested effect's name, or null
   * @param timeMs when it starts after its effect does
   * @param layer the scene layer it draws in
   * @param scalePercent its RenderableScale
   * @param filter the filter's key, or null: it recolours the unit the effect is on
   * @param flashWidth a clip's FlashWidth, 0 for none: with a target, it is turned to it, and stretched
   *     to reach it if positive
   */
  public record Part(
      String sc,
      String export,
      String emitter,
      String effect,
      int timeMs,
      String layer,
      int scalePercent,
      String filter,
      int flashWidth) {

    /** A clip, an emitter or a nested effect, as before filters and beams were read. */
    public Part(String sc, String export, String emitter, String effect, int timeMs, String layer, int scalePercent) {
      this(sc, export, emitter, effect, timeMs, layer, scalePercent, null, 0);
    }
  }

  /**
   * A filter clip, as the client reads it: on each frame, its first child's colour (multiply RGBA, add
   * RGB, 0 to 255) and matrix (a, b, c, d, tx, ty, in clip units).
   *
   * @param name its key
   * @param fps its frame rate
   * @param colors seven a frame
   * @param matrices six a frame
   */
  public record Filter(String name, int fps, int[] colors, float[] matrices) {

    /** How many frames it has. */
    public int frames() {
      return colors.length / 7;
    }

    /** How long it runs once, in milliseconds: the client's frame time times its frames. */
    public int durationMs() {
      return (int) (1f / fps * frames() * 1000);
    }
  }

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
   * @param deployFilter a character's or building's DeployBaseAnimExportName, an export of the client's
   *     own filter file, or null: the clip its art plays as it starts deploying (docs/findings/deploy.md)
   * @param useAnimator UseAnimator at the end of the row's AttachedCharacter chain: a row with directional
   *     clips plays its deploy clip only with it
   * @param spawnDeployFilter its SpawnDeployBaseAnim, or null: on a character or building, the clip 16.402.20's
   *     batch maker names for a unit of this row it makes; on an area effect, the clip its own spawner names
   *     for each unit it makes (docs/findings/deploy.md, "Who names a made unit's clip")
   * @param deathSpawnDeployFilter a character's or building's DeathSpawnDeployBaseAnim, or null: the clip its
   *     death spawn names for its units, ahead of its own deployFilter
   * @param dashFilter a character's DashFilter, an export of the client's own filter file, or null: it
   *     loops on the unit while its dash wind-up runs (docs/findings/dash-leap.md)
   * @param dashCooldownMs the row's DashCooldown, the wind-up's length, where it has a dash filter
   */
  public record Row(
      Map<String, String> columns,
      boolean flyingBody,
      String projectile,
      boolean loopMove,
      Map<String, Integer> numbers,
      boolean kamikaze,
      String filter,
      String hitFilter,
      String cloneFilter,
      String deployFilter,
      boolean useAnimator,
      String spawnDeployFilter,
      String deathSpawnDeployFilter,
      String dashFilter,
      int dashCooldownMs) {

    /** A row as before colours were read. */
    public Row(
        Map<String, String> columns, boolean flyingBody, String projectile, boolean loopMove, Map<String, Integer> numbers) {
      this(columns, flyingBody, projectile, loopMove, numbers, false, null, null, null, null, false);
    }

    /** A row as before its makers' clips and dash filter were read. */
    public Row(
        Map<String, String> columns,
        boolean flyingBody,
        String projectile,
        boolean loopMove,
        Map<String, Integer> numbers,
        boolean kamikaze,
        String filter,
        String hitFilter,
        String cloneFilter,
        String deployFilter,
        boolean useAnimator) {
      this(
          columns, flyingBody, projectile, loopMove, numbers, kamikaze, filter, hitFilter, cloneFilter, deployFilter,
          useAnimator, null, null, null, 0);
    }

    int number(String column) {
      return numbers.getOrDefault(column, 0);
    }
  }

  /**
   * What 16.402.20's batch maker reads of a character or building row it makes a unit of
   * (docs/findings/deploy.md, "Other makers' marks" and "A made unit's deploy timer").
   *
   * @param deployTimeMs its DeployTime, the mark's and the timer's length when the maker hands none
   * @param deathSpawnDeployTimeMs its DeathSpawnDeployTime, the deploy time its death spawn hands its units
   *     when 1 or more
   * @param spawnWithDeploy its SpawnCharacterWithDeploy: its spawner sets the batch maker's mark flag
   * @param tunnels its SpawnPathfindSpeed is above 0: it tunnels in, and takes no mark and no timer
   * @param madeTimer the batch maker makes a deploy timer for a unit of it: no hit points at level 0, a
   *     DeployTime of 1 to 9999 ms, no tunnelling, no BoostItems and no DeployTimerDelay
   */
  public record Made(
      int deployTimeMs, int deathSpawnDeployTimeMs, boolean spawnWithDeploy, boolean tunnels, boolean madeTimer) {

    /** A row the bake wrote none of these for. */
    public static final Made NONE = new Made(0, 0, false, false, false);
  }

  /**
   * An ActionSpawn row, whose run (16.402.20's {@code FUN_00fcf4dc}) makes its units through the batch
   * maker: with UseDeploy it sets the mark's flag, its Count the batch's count and its DeployTime the deploy
   * time when 1 or more.
   */
  public record ActionSpawn(boolean useDeploy, int count, int deployTimeMs) {}

  private final Map<String, Map<String, Row>> rows = new HashMap<>();

  private final Map<String, Map<String, Made>> made = new HashMap<>();

  private final Map<String, ActionSpawn> actionSpawns = new HashMap<>();

  /** The buffs whose death spawn sets the mark's flag (DeathSpawnDeployDelay), with their DeathSpawnCount. */
  private final Map<String, Integer> deathSpawnDeployBuffs = new HashMap<>();

  private final Map<String, Effect> effects = new HashMap<>();

  private final Map<String, Emitter> emitters = new HashMap<>();

  private final Map<String, List<String>> owners = new HashMap<>();

  private final Map<String, Filter> filters = new HashMap<>();

  /** Each buff's Scale its carrier's body takes, by row: docs/findings/unit-art-scale.md. */
  private final Map<String, Integer> buffScales = new HashMap<>();

  /** Each buff's Scale its carrier grows to through its filter, by row: docs/findings/unit-art-scale.md. */
  private final Map<String, Integer> filterScales = new HashMap<>();

  /** The rows whose body clip is in their body node, with no directional clips (no UseAnimator). */
  private final Set<String> bodyNodeRows = new HashSet<>();

  /** The file the client's own filters are in, and its clone look. */
  private final String filterFile;

  private final String cloneFilter;

  private EffectTable(JsonValue root) {
    JsonValue baked = root.get("filters");
    if (baked != null) {
      for (JsonValue value : baked) {
        filters.put(value.name(), filter(value));
      }
    }
    filterFile = root.getString("filterFile", "effects");
    cloneFilter = root.getString("cloneFilter", null);
    JsonValue scales = root.get("buffScales");
    if (scales != null) {
      for (JsonValue value : scales) {
        buffScales.put(value.name(), value.asInt());
      }
    }
    JsonValue growths = root.get("filterScales");
    if (growths != null) {
      for (JsonValue value : growths) {
        filterScales.put(value.name(), value.asInt());
      }
    }
    JsonValue bodyNodes = root.get("bodyNodeRows");
    if (bodyNodes != null) {
      for (JsonValue value : bodyNodes) {
        bodyNodeRows.add(value.asString());
      }
    }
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
    JsonValue makers = root.get("makers");
    if (makers != null) {
      JsonValue spawns = makers.get("actionSpawns");
      if (spawns != null) {
        for (JsonValue value : spawns) {
          actionSpawns.put(
              value.name(),
              new ActionSpawn(
                  value.getBoolean("useDeploy", false), value.getInt("count", 0), value.getInt("deployTime", 0)));
        }
      }
      JsonValue buffs = makers.get("deathSpawnDeployBuffs");
      if (buffs != null) {
        for (JsonValue value : buffs) {
          deathSpawnDeployBuffs.put(value.name(), value.getInt("deathSpawnCount", 0));
        }
      }
    }
    for (JsonValue byName : root.get("rows")) {
      Map<String, Row> sections = new HashMap<>();
      Map<String, Made> madeSections = new HashMap<>();
      for (JsonValue section : byName) {
        Row row = row(section);
        sections.put(section.name(), row);
        Made facts =
            new Made(
                section.getInt("deployTime", 0),
                section.getInt("deathSpawnDeployTime", 0),
                section.getBoolean("spawnWithDeploy", false),
                section.getBoolean("tunnels", false),
                section.getBoolean("madeTimer", false));
        if (!facts.equals(Made.NONE)) {
          madeSections.put(section.name(), facts);
        }
        if (row.projectile() != null) {
          owners.computeIfAbsent(row.projectile(), key -> new ArrayList<>()).add(byName.name());
        }
      }
      rows.put(byName.name(), Map.copyOf(sections));
      if (!madeSections.isEmpty()) {
        made.put(byName.name(), Map.copyOf(madeSections));
      }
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
              part.getInt("scale"),
              part.getString("filter", null),
              part.getInt("flashWidth", 0)));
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

  private static Filter filter(JsonValue value) {
    JsonValue frames = value.get("frames");
    int count = frames.size;
    int[] colors = new int[count * 7];
    float[] matrices = new float[count * 6];
    int at = 0;
    for (JsonValue frame : frames) {
      for (int i = 0; i < 7; i++) {
        colors[at * 7 + i] = frame.get(i).asInt();
      }
      for (int i = 0; i < 6; i++) {
        matrices[at * 6 + i] = frame.get(7 + i).asFloat();
      }
      at++;
    }
    return new Filter(value.name(), value.getInt("fps"), colors, matrices);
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
        Map.copyOf(numbers),
        value.getBoolean("kamikaze", false),
        value.getString("filter", null),
        value.getString("hitFilter", null),
        value.getString("cloneFilter", null),
        value.getString("deployFilter", null),
        value.getBoolean("useAnimator", false),
        value.getString("spawnDeployFilter", null),
        value.getString("deathSpawnDeployFilter", null),
        value.getString("dashFilter", null),
        value.getInt("dashCooldownMs", 0));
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

  /**
   * What the batch maker reads of a unit's row, its character row else its building row; {@link
   * Made#NONE} for a row the bake wrote none of it for.
   */
  public Made made(String name) {
    Map<String, Made> sections = made.get(name);
    if (sections == null) {
      return Made.NONE;
    }
    Made character = sections.get("CHARACTER");
    return character != null ? character : sections.getOrDefault("BUILDING", Made.NONE);
  }

  /** An ActionSpawn row by its name, or null for a row of another class or one the bake has not. */
  public ActionSpawn actionSpawn(String name) {
    return actionSpawns.get(name);
  }

  /**
   * Whether a buff's death spawn sets the batch maker's mark flag (its DeathSpawnDeployDelay): its
   * DeathSpawnCount, or -1 for a buff that does not.
   */
  public int deathSpawnDeployCount(String buff) {
    return deathSpawnDeployBuffs.getOrDefault(buff, -1);
  }

  /**
   * The percent a buff scales its carrier's body by, or 0 for a buff that does not: 16.402.20's buff
   * list on a character's graphics (docs/findings/unit-art-scale.md, "The buff factor").
   *
   * @param buff the buff's row
   * @return its Scale, or 0
   */
  public int buffScalePercent(String buff) {
    return buffScales.getOrDefault(buff, 0);
  }

  /**
   * The Scale a buff grows its carrier to through its filter, or 0 for a buff that does not: 16.402.20's
   * buff graphics object, for a row that names a filter and a Scale (docs/findings/unit-art-scale.md, "A
   * buff with a filter scales through it").
   *
   * @param buff the buff's row
   * @return its Scale, or 0
   */
  public int filterScalePercent(String buff) {
    return filterScales.getOrDefault(buff, 0);
  }

  /**
   * Whether a row draws its body in its body node, with no directional clips (no UseAnimator): the
   * filter's growth replaces that node's scale in 16.402.20, where it multiplies a directional clip's.
   *
   * @param row the character or building row
   * @return true for such a row
   */
  public boolean drawsInBodyNode(String row) {
    return bodyNodeRows.contains(row);
  }

  /** A filter by its key, or null. */
  Filter filter(String key) {
    return key == null ? null : filters.get(key);
  }

  /** A filter of the client's own file by its export, or null. */
  Filter ownFilter(String export) {
    return export == null ? null : filters.get(filterFile + ":" + export);
  }

  /** The clone look when a row names none: its export. */
  String cloneFilter() {
    return cloneFilter;
  }

  Effect effect(String name) {
    return effects.get(name);
  }

  Emitter emitter(String name) {
    return emitters.get(name);
  }

  /** The rows that fire a projectile, by its row. */
  List<String> owners(String projectile) {
    return Collections.unmodifiableList(owners.getOrDefault(projectile, List.of()));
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
