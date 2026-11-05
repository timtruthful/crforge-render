package crforgerender;

import crforgerender.effects.ClipFacts;
import crforgerender.effects.EffectTable;
import crforgerender.effects.Effects;
import crforgerender.effects.Part;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.TickFrame;

/**
 * Where the effects package meets the scene: gives it ticks, tells it what only clip progress shows
 * (W-05: footsteps and wind-up), and paints what it returns.
 */
final class EffectsHook implements Scene.Overlay, ClipFacts {

  /** W-16's scene layers, lowest first: the order within a scene's paint group. */
  private static final List<String> LAYERS =
      List.of(
          "Background1", "Background2", "Background3", "Base", "Shadow", "ShadowGameObjects", "Reflection",
          "IllegalPlace", "Ground", "GroundAbility", "Object", "Above", "HealthBars", "Overlay");

  /** Ticks a derived strike waits for its victim's hit points to fall: the battle's hit queue drains later. */
  private static final int STRIKE_WAIT_TICKS = 1;

  private record Strike(EntityFrame attacker, int victimId, int tick) {}

  private final EffectTable table;

  private final Roster roster;

  private final ArtLibrary library;

  private final Effects effects;

  private final Map<String, int[]> facts = new HashMap<>();

  private final Map<Integer, Scene.Sprite> poses = new HashMap<>();

  private final Map<Integer, EntityFrame> before = new HashMap<>();

  private final List<Strike> strikes = new ArrayList<>();

  EffectsHook(EffectTable table, Roster roster, ArtLibrary library) {
    this.table = table;
    this.roster = roster;
    this.library = library;
    effects = new Effects(table, this);
  }

  /** Takes a tick, after the units have. */
  void tick(TickFrame frame, int viewBottomSide, Scene.Units units) {
    effects.tick(frame, viewBottomSide);
    Map<Integer, Scene.Sprite> nowPoses = new HashMap<>();
    for (EntityFrame entity : frame.entities()) {
      if (entity.kind() != EntityKind.TROOP && entity.kind() != EntityKind.BUILDING) {
        continue;
      }
      Scene.Sprite pose = units.pose(entity, frame.tick());
      if (pose == null) {
        continue;
      }
      nowPoses.put(entity.id(), pose);
      moments(entity, pose, poses.get(entity.id()), frame);
    }
    strikesLanded(frame);
    poses.clear();
    poses.putAll(nowPoses);
    before.clear();
    frame.entities().forEach(entity -> before.put(entity.id(), entity));
  }

  private void moments(EntityFrame entity, Scene.Sprite pose, Scene.Sprite last, TickFrame frame) {
    ScArt.Clip clip = library.art(pose.sc()).export(pose.clip());
    if (clip == null) {
      return;
    }
    if (pose.clip().contains("_run")) {
      EffectTable.Row row = entityRow(entity);
      boolean looped = row != null && row.loopMove();
      if (!looped && last != null && pose.clip().equals(last.clip())) {
        footsteps(entity, clip, last.frame(), pose.frame());
      }
    } else if (pose.clip().contains("_attack")) {
      attack(entity, pose, clip, frame);
    }
  }

  /** A footstep fires as the walk passes either label (W-05). */
  private void footsteps(EntityFrame entity, ScArt.Clip clip, int from, int to) {
    for (String label : new String[] {"action_frame1", "action_frame2"}) {
      int at = clip.label(label);
      if (at >= 0 && passed(from, to, at)) {
        effects.fire("MoveEffect", entity);
      }
    }
  }

  /** Whether a looping clip going from a frame to another passed one, the last excluded. */
  static boolean passed(int from, int to, int at) {
    if (from == to) {
      return false;
    }
    return from < to ? from < at && at <= to : at > from || at <= to;
  }

  /** The wind-up fires as the attack rule enters its stretch, and a strike falls at the period (W-05). */
  private void attack(EntityFrame entity, Scene.Sprite pose, ScArt.Clip clip, TickFrame frame) {
    Roster.Row row = roster.row(entity.name());
    int label = clip.label("action_frame");
    label = label >= 0 ? label : clip.label("action_frame1");
    if (row == null || row.hitSpeedMs() <= 0 || label <= 0) {
      return;
    }
    int period = row.hitSpeedMs();
    int timer = Scene.Units.attackTimerMs(row.loadTimeMs(), pose.timeMs() / ClipClock.TICK_MS);
    int window = Math.min(period, clip.durationMs());
    int lead = Math.max(1, window * label / clip.frameCount());
    int start = period - lead;
    int was = timer - ClipClock.TICK_MS;
    if (timer % period >= start && (was % period < start || was / period < timer / period)) {
      effects.fire("AttackStartEffect", entity);
    }
    EffectTable.Row effectRow = entityRow(entity);
    boolean melee = effectRow != null && effectRow.projectile() == null;
    if (melee && entity.hasTarget() && was / period < timer / period) {
      EntityFrame victim = at(frame, entity.side(), entity.targetX(), entity.targetY());
      if (victim != null) {
        strikes.add(new Strike(entity, victim.id(), frame.tick()));
      }
    }
  }

  /** The entity of the other side standing at a target point, or null: the API gives only the point. */
  private static EntityFrame at(TickFrame frame, int side, int x, int y) {
    for (EntityFrame entity : frame.entities()) {
      if (entity.side() != side && entity.x() == x && entity.y() == y) {
        return entity;
      }
    }
    return null;
  }

  /** A derived strike counts once its victim's hit points or shield fall: docs/parity/effects.md. */
  private void strikesLanded(TickFrame frame) {
    Map<Integer, EntityFrame> now = new HashMap<>();
    frame.entities().forEach(entity -> now.put(entity.id(), entity));
    for (Iterator<Strike> each = strikes.iterator(); each.hasNext(); ) {
      Strike strike = each.next();
      EntityFrame victim = now.get(strike.victimId());
      EntityFrame last = before.get(strike.victimId());
      if (victim == null || frame.tick() - strike.tick() > STRIKE_WAIT_TICKS) {
        each.remove();
      } else if (last != null && victim.hitPoints() + victim.shield() < last.hitPoints() + last.shield()) {
        effects.struck(strike.attacker(), victim);
        each.remove();
      }
    }
  }

  private EffectTable.Row entityRow(EntityFrame entity) {
    EffectTable.Row row = table.row(entity.name(), "CHARACTER");
    return row != null ? row : table.row(entity.name(), "BUILDING");
  }

  @Override
  public void paint(float alpha, int bottomSide, BiConsumer<String, Scene.Sprite> add) {
    List<Part> parts = new ArrayList<>(effects.parts(alpha, bottomSide));
    parts.sort(Comparator.comparingInt(part -> LAYERS.indexOf(part.layer())));
    for (Part part : parts) {
      add.accept(
          part.layer(),
          new Scene.Sprite(
              part.id(), part.side(), part.source(), part.sc(), part.clip(), part.frame(), false, part.x(), part.y(),
              part.lift(), part.scale() * Scene.Units.GAME_UNITS_PER_CLIP_UNIT, part.angle(), part.timeMs(),
              part.alpha(), false));
    }
  }

  @Override
  public boolean drawsArea(EntityFrame entity) {
    return effects.drawsArea(entity);
  }

  private int[] fact(String sc, String export) {
    return facts.computeIfAbsent(
        sc + "/" + export,
        key -> {
          ScArt.Clip clip = library.art(sc).export(export);
          return clip == null ? new int[] {1, 0} : new int[] {Math.max(1, clip.frameCount()), clip.fps()};
        });
  }

  @Override
  public int frames(String sc, String export) {
    return fact(sc, export)[0];
  }

  @Override
  public int fps(String sc, String export) {
    return fact(sc, export)[1];
  }
}
