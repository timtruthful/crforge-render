package crforgerender.effects;

import crforgerender.effects.EffectTable.Filter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The filters on each unit and its nudge slot, by the client's rules (docs/findings/effects-colour.md,
 * docs/findings/deploy.md): what recolours a unit's art, and what nudges it as it is hit or drops in.
 */
final class Looks {

  private static final int TICK_MS = 50;

  /** The client's hit clips, by the direction a unit is pushed on screen, in its order. */
  private static final String[] HIT_WAYS = {"_down", "_left", "_up", "_right"};

  /**
   * One filter playing on a unit (16.402.20's filter object): its clock, the frame it shows, and an end
   * unless it loops.
   */
  static final class Running {
    final Filter filter;

    final boolean loop;

    /** Whether its matrix is composed into the unit's too: the filter object's transform flag. */
    final boolean transform;

    /** The clock this tick's frame is read at. */
    int elapsed;

    boolean done;

    Running(Filter filter, boolean loop) {
      this(filter, loop, false);
    }

    Running(Filter filter, boolean loop, boolean transform) {
      this.filter = filter;
      this.loop = loop;
      this.transform = transform;
    }

    /**
     * Advances by a tick. The client checks the end before it reads a frame: a filter that does not loop
     * shows nothing once its clock reaches its length, and a looping one wraps.
     */
    void step(int ms) {
      elapsed += ms;
      int length = Math.max(1, filter.durationMs());
      if (loop) {
        elapsed %= length;
      } else if (elapsed >= length) {
        done = true;
      }
    }

    /** The frame its clock shows: its share of the length, over the frames. */
    int frame() {
      int length = Math.max(1, filter.durationMs());
      int frames = filter.frames();
      int at = elapsed * frames / length;
      return Math.max(0, Math.min(frames - 1, at));
    }

    void stop() {
      done = true;
    }
  }

  /**
   * The clip in a unit's one nudge slot (16.402.20's character graphics, `+0x4c0`): a hit's, the row's
   * four clips with the push on the field, or the row's deploy clip, and its clock. A new one replaces
   * the one there.
   */
  private static final class Hit {
    final String base;

    final float dx;

    final float dy;

    /** A deploy clip, or null for a hit's. */
    final Filter fixed;

    int elapsed;

    Hit(String base, float dx, float dy) {
      this.base = base;
      this.dx = dx;
      this.dy = dy;
      this.fixed = null;
    }

    Hit(Filter fixed) {
      this.base = null;
      this.dx = 0;
      this.dy = 0;
      this.fixed = fixed;
    }
  }

  private final EffectTable table;

  private final Map<Integer, List<Running>> filters = new TreeMap<>();

  private final Map<Integer, Hit> hits = new TreeMap<>();

  Looks(EffectTable table) {
    this.table = table;
  }

  /** Advances every filter and nudge by a tick, and drops what ended. */
  void step() {
    for (Iterator<List<Running>> each = filters.values().iterator(); each.hasNext(); ) {
      List<Running> list = each.next();
      for (Running running : list) {
        if (!running.done) {
          running.step(TICK_MS);
        }
      }
      list.removeIf(running -> running.done);
      if (list.isEmpty()) {
        each.remove();
      }
    }
    for (Iterator<Hit> each = hits.values().iterator(); each.hasNext(); ) {
      Hit hit = each.next();
      hit.elapsed += TICK_MS;
      Filter clip = hit.fixed != null ? hit.fixed : table.ownFilter(hit.base + HIT_WAYS[0]);
      if (clip == null || frameOf(hit.elapsed, clip) >= clip.frames()) {
        each.remove();
      }
    }
  }

  /**
   * Starts a filter on a unit, its clock at 0.
   *
   * @return its handle, or null for no such filter
   */
  Running start(int id, Filter filter, boolean loop) {
    return start(id, filter, loop, false);
  }

  /**
   * Starts a filter on a unit, its clock at 0, with its matrix composed into the unit's where {@code
   * transform} is set, as 16.402.20's filter object does with its transform flag.
   *
   * @return its handle, or null for no such filter
   */
  Running start(int id, Filter filter, boolean loop, boolean transform) {
    if (filter == null) {
      return null;
    }
    Running running = new Running(filter, loop, transform);
    filters.computeIfAbsent(id, key -> new ArrayList<>()).add(running);
    return running;
  }

  /**
   * A hit on a unit whose row names a hit clip: it plays from its start, pushed along the field
   * direction given (16.402.20's character graphics). A new hit restarts it.
   */
  void hit(int id, String base, float dx, float dy) {
    if (base != null && table.ownFilter(base + HIT_WAYS[0]) != null) {
      hits.put(id, new Hit(base, dx, dy));
    }
  }

  /**
   * A unit starting to deploy, whose row names a deploy clip: it plays from its start in the hit's slot,
   * its matrix alone, replacing a hit's (16.402.20's character graphics; docs/findings/deploy.md). A
   * hit after it replaces it in turn.
   */
  void deploy(int id, Filter clip) {
    if (clip != null && clip.frames() > 0) {
      hits.put(id, new Hit(clip));
    }
  }

  /** A unit left: what is on it goes. */
  void left(int id) {
    List<Running> list = filters.remove(id);
    if (list != null) {
      list.forEach(Running::stop);
    }
    hits.remove(id);
  }

  /**
   * A unit's look at this tick, or null for none: its filters' colours combined in the order they
   * started, and its nudge slot's matrix.
   */
  Look look(int id, int viewBottomSide) {
    Look look = Look.NONE;
    List<Running> list = filters.get(id);
    if (list != null) {
      for (Running running : list) {
        if (!running.done) {
          look = look.withColor(running.filter.colors(), running.frame() * 7);
          if (running.transform) {
            look = look.withMatrix(running.filter.matrices(), running.frame() * 6);
          }
        }
      }
    }
    Hit hit = hits.get(id);
    if (hit != null) {
      Filter clip =
          hit.fixed != null
              ? hit.fixed
              : table.ownFilter(hit.base + HIT_WAYS[way(hit.dx, hit.dy, viewBottomSide)]);
      if (clip != null) {
        int frame = Math.min(clip.frames() - 1, frameOf(hit.elapsed, clip));
        look = look.withMatrix(clip.matrices(), frame * 6);
      }
    }
    return look.none() ? null : look;
  }

  /** A hit clip's frame at a clock: whole frames at its rate. */
  private static int frameOf(int elapsedMs, Filter clip) {
    return (int) ((long) elapsedMs * clip.fps() / 1000);
  }

  /**
   * Which of the four clips pushes along a field direction on a view's screen: the quarter of the
   * screen it points into, centred on down, left, up and right (**Believed**: the client picks by the
   * same quarters from a vector whose source was not traced; the push is taken as away from the hitter).
   */
  static int way(float dx, float dy, int view) {
    float degrees = EffectRun.screenAngle(dx, dy, view);
    if (dx == 0 && dy == 0) {
      degrees = 90;
    }
    // Clockwise on a screen whose y runs down: 0 right, 90 down, 180 left, 270 up.
    int quarter = Math.floorMod((int) Math.floor((degrees + 45) / 90), 4);
    return switch (quarter) {
      case 0 -> 3;
      case 1 -> 0;
      case 2 -> 1;
      default -> 2;
    };
  }
}
