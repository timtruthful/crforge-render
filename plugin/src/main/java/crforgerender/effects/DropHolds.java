package crforgerender.effects;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.TickFrame;

/**
 * The drops held until a mark (16.402.20's character graphics; docs/findings/deploy.md): a unit made
 * deploying with directional clips and UseAnimator takes the mark its play hands it, and its graphics
 * hold its drop clip and its SpawnEffect, at the client's drag alpha, until the deploy time run passes
 * the mark. Kept apart from the effects so that the sound, which plays no picture, holds the same
 * SpawnEffect to the same tick.
 */
public final class DropHolds {

  private static final int TICK_MS = 50;

  /**
   * A unit whose drop the client's graphics release once it has run its mark's deploy time.
   *
   * @param id the unit
   * @param filter its drop clip, or "" for a row with none
   */
  public record Release(int id, String filter) {}

  private record Held(int startTick, int markMs, String filter) {}

  private final Map<Integer, Held> held = new TreeMap<>();

  private final Set<Integer> started = new TreeSet<>();

  private final List<Release> released = new ArrayList<>();

  private Set<Integer> known = Set.of();

  private boolean first = true;

  /**
   * Takes a tick. A unit first told this tick, deploying, with a mark above 0 and a row that holds its
   * drop, is held from this tick; a held unit whose deploy time run, on the tick clock since it was
   * first told, has reached its mark is released; one gone or no longer deploying first is let go
   * unreleased, as the client's graphics start the drop only while the unit deploys. At a battle's first
   * tick told nothing has just started, so nothing is held.
   *
   * @param frame the tick
   * @param marks the marks the tick's plays hand their units, by unit id
   * @param holder a unit's drop clip when its row holds the drop to a mark (directional clips, UseAnimator
   *     and a drop clip), else null
   */
  public void tick(TickFrame frame, Map<Integer, Integer> marks, Function<EntityFrame, String> holder) {
    started.clear();
    released.clear();
    int tick = frame.tick();
    Map<Integer, EntityFrame> now = new TreeMap<>();
    for (EntityFrame entity : frame.entities()) {
      now.put(entity.id(), entity);
    }
    if (!first) {
      for (EntityFrame entity : now.values()) {
        int mark = marks.getOrDefault(entity.id(), 0);
        if (known.contains(entity.id()) || entity.state() != EntityState.DEPLOYING || mark <= 0) {
          continue;
        }
        String filter = holder.apply(entity);
        if (filter != null) {
          held.put(entity.id(), new Held(tick, mark, filter));
          started.add(entity.id());
        }
      }
    }
    for (Iterator<Map.Entry<Integer, Held>> each = held.entrySet().iterator(); each.hasNext(); ) {
      Map.Entry<Integer, Held> hold = each.next();
      EntityFrame entity = now.get(hold.getKey());
      if (entity == null || entity.state() != EntityState.DEPLOYING) {
        each.remove();
      } else if ((tick - hold.getValue().startTick()) * TICK_MS >= hold.getValue().markMs()) {
        released.add(new Release(hold.getKey(), hold.getValue().filter()));
        each.remove();
      }
    }
    known = now.keySet();
    first = false;
  }

  /**
   * Which units hold their drop to a mark, by the effects bake's rows and the art: a unit whose row has
   * directional clips and UseAnimator, whose graphics take a mark and hold its SpawnEffect and alpha to
   * it, drop clip or none. Its drop clip, or "" for a row with none (its release starts no clip); null
   * for a unit that holds nothing.
   */
  public static Function<EntityFrame, String> holder(EffectTable table, ClipFacts clips) {
    return entity -> {
      EffectTable.Row row = table.row(entity.name(), "CHARACTER");
      if (row == null) {
        row = table.row(entity.name(), "BUILDING");
      }
      if (row == null || !row.useAnimator() || !clips.directional(entity)) {
        return null;
      }
      return row.deployFilter() == null ? "" : row.deployFilter();
    };
  }

  /** Whether a unit's drop is held after the last tick taken: it shows at the drag alpha. */
  public boolean holding(int id) {
    return held.containsKey(id);
  }

  /** The units held from the last tick taken: their SpawnEffect waits for their release. */
  public Set<Integer> started() {
    return Collections.unmodifiableSet(started);
  }

  /** The units released on the last tick taken, in id order: their drop and SpawnEffect start. */
  public List<Release> released() {
    return List.copyOf(released);
  }
}
