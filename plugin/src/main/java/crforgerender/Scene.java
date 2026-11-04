package crforgerender;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.TickFrame;

/**
 * What one display refresh shows, in paint order, as plain values: a pure function of the ticks told
 * and the time between the last two. The same trace gives the same scenes, whatever the graphics
 * driver does with them, so a scene's text is what a determinism check compares.
 */
final class Scene {

  /** A unit's art: a clip's frame at a point, in game units. */
  record Sprite(int id, String clip, int frame, boolean mirrored, float x, float y) {}

  /**
   * A visible stand-in for something with no art yet (docs/parity/README.md), in game units.
   *
   * @param hp the hit points left as a share, or -1 for an entity without hit points
   */
  record Placeholder(
      int id, EntityKind kind, String name, int side, float x, float y, int radius, float hp) {}

  /** The unit's health bar: stand-in art, its art is not decoded yet. */
  record Bar(int id, int side, float x, float y, float hp) {}

  /** One item to paint: exactly one of the fields is set. */
  record Item(Sprite sprite, Placeholder placeholder, Bar bar) {}

  private final int tick;

  private final int bottomSide;

  private final List<Item> items;

  Scene(int tick, int bottomSide, List<Item> items) {
    this.tick = tick;
    this.bottomSide = bottomSide;
    this.items = List.copyOf(items);
  }

  int tick() {
    return tick;
  }

  int bottomSide() {
    return bottomSide;
  }

  List<Item> items() {
    return items;
  }

  /** Every value of the scene, one line an item. */
  String text() {
    StringBuilder out = new StringBuilder("scene tick=" + tick + " bottom=" + bottomSide + "\n");
    for (Item item : items) {
      out.append(item.sprite != null ? item.sprite : item.placeholder != null ? item.placeholder : item.bar);
      out.append('\n');
    }
    return out.toString();
  }

  /**
   * Keeps what a unit's clip needs from tick to tick. Its state is built from the ticks told: a step
   * back starts it again (docs/parity/README.md, step-back history).
   */
  static final class Units {

    private static final class Unit {
      final Facing facing;

      EntityState state;

      int stateTick;

      Unit(int directions) {
        facing = new Facing(directions);
      }
    }

    private final UnitArt art;

    private final String row;

    private final int directions;

    private final Map<Integer, Unit> units = new TreeMap<>();

    private int bottomSide;

    Units(UnitArt art, String row, int directions) {
      this.art = art;
      this.row = row;
      this.directions = directions;
    }

    /** Takes a tick: the states and facings of the units in it. */
    void tick(TickFrame frame, int viewBottomSide) {
      bottomSide = viewBottomSide;
      Map<Integer, Unit> kept = new TreeMap<>();
      for (EntityFrame entity : frame.entities()) {
        if (!isUnit(entity)) {
          continue;
        }
        Unit unit = units.get(entity.id());
        if (unit == null) {
          unit = new Unit(directions);
          // Before a first heading: facing the other side. Tracked, docs/parity/README.md.
          unit.facing.start(entity.side() == bottomSide ? 0 : directions - 1, frame.tick());
        }
        if (unit.state != entity.state()) {
          unit.state = entity.state();
          unit.stateTick = frame.tick();
        }
        unit.facing.update(entity.headingX(), entity.headingY(), bottomSide, frame.tick());
        kept.put(entity.id(), unit);
      }
      units.clear();
      units.putAll(kept);
    }

    boolean isUnit(EntityFrame entity) {
      return entity.kind() == EntityKind.TROOP && row.equals(entity.name());
    }

    /** The sprite an entity of the unit shows at a tick, at a point. */
    Sprite sprite(EntityFrame entity, int tick, float x, float y) {
      Unit unit = units.get(entity.id());
      String export = entity.side() == bottomSide ? art.blueExport : art.redExport;
      String action = action(entity.state());
      String name = export + "_" + action + "_" + (unit.facing.clip() + 1);
      UnitArt.Clip clip = art.clips.get(name);
      if (clip == null) {
        throw new IllegalStateException("no clip " + name);
      }
      int inState = tick - unit.stateTick;
      int frame =
          switch (action) {
            case "attack1" ->
                ClipClock.attackFrame(
                    attackTimerMs(art.loadTimeMs, inState),
                    art.hitSpeedMs,
                    clip.durationMs(),
                    clip.frames().size(),
                    clip.label("action_frame"));
            default -> ClipClock.loopFrame(inState, clip.fps(), clip.frames().size());
          };
      return new Sprite(entity.id(), name, frame, unit.facing.mirrored(), x, y);
    }

    /**
     * The attack timer of a unit attacking, derived, as the API does not tell it yet: the battle
     * credits the load time and advances the timer in the tick the attack starts (crforge {@code
     * core/.../pathfinding/target/AttackTimerAdvance.java} @
     * a6bf6f4f4a54212dc10ed70ee4b3fa0b00c8085c). It holds for a unit that starts attacking afresh;
     * a retarget keeps or rebases the battle's timer, which this cannot see
     * (docs/parity/README.md, attack-timer).
     */
    static int attackTimerMs(int loadTimeMs, int ticksInState) {
      return loadTimeMs + (ticksInState + 1) * ClipClock.TICK_MS;
    }

    /**
     * The clip of a battle state (W-05, "Clip selection"): moving runs, attacking attacks, and
     * anything else idles. Deploying falls back to idle as the client's does for a unit with no
     * deploy clip, which Archer is.
     */
    static String action(EntityState state) {
      return switch (state) {
        case MOVING, SPAWN_PATHFIND, INGAME_PATHFIND, ROUTE_FOLLOWING_ALTERNATE -> "run1";
        case ATTACKING -> "attack1";
        default -> "idle1";
      };
    }
  }

  /**
   * The scene of a refresh.
   *
   * @param previous the tick before the latest, or null for none
   * @param latest the latest tick
   * @param alpha how far from the previous to the latest the refresh is, 0 to 1
   * @param units the unit's clips
   * @param bottomSide the side at the bottom of the view
   * @return the scene
   */
  static Scene of(TickFrame previous, TickFrame latest, float alpha, Units units, int bottomSide) {
    Map<Integer, EntityFrame> before = new TreeMap<>();
    if (previous != null) {
      for (EntityFrame entity : previous.entities()) {
        before.put(entity.id(), entity);
      }
    }
    List<EntityFrame> ordered = new ArrayList<>(latest.entities());
    // Further from the viewer first. A stand-in for the client's order: docs/parity/README.md.
    ordered.sort(
        (p, q) -> {
          int byDepth =
              bottomSide == 0 ? Integer.compare(q.y(), p.y()) : Integer.compare(p.y(), q.y());
          return byDepth != 0 ? byDepth : Integer.compare(p.id(), q.id());
        });
    List<Item> items = new ArrayList<>();
    List<Item> bars = new ArrayList<>();
    for (EntityFrame entity : ordered) {
      EntityFrame from = before.get(entity.id());
      float x = lerp(from == null ? entity.x() : from.x(), entity.x(), alpha);
      float y = lerp(from == null ? entity.y() : from.y(), entity.y(), alpha);
      float hp = entity.maxHitPoints() > 0 ? (float) entity.hitPoints() / entity.maxHitPoints() : -1;
      if (units.isUnit(entity)) {
        items.add(new Item(units.sprite(entity, latest.tick(), x, y), null, null));
        bars.add(new Item(null, null, new Bar(entity.id(), entity.side(), x, y, hp)));
      } else {
        items.add(
            new Item(
                null,
                new Placeholder(
                    entity.id(),
                    entity.kind(),
                    entity.name(),
                    entity.side(),
                    x,
                    y,
                    entity.radius(),
                    hp),
                null));
      }
    }
    items.addAll(bars);
    return new Scene(latest.tick(), bottomSide, items);
  }

  private static float lerp(int from, int to, float alpha) {
    return from + (to - from) * alpha;
  }
}
