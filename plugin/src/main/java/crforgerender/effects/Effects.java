package crforgerender.effects;

import crforgerender.effects.EffectRun.Options;
import crforgerender.effects.EffectTable.Effect;
import crforgerender.effects.EffectTable.Row;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeMap;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.TickFrame;

/**
 * Plays the game's effects from the ticks told: it reads the battle's values and never reaches back
 * into it, and its random stream is its own, seeded from the trace. Which moment fires which column
 * is docs/findings/effects.md; what is not fired is docs/parity/effects.md.
 */
public final class Effects {

  private static final int TICK_MS = 50;

  private final EffectTable table;

  private final ClipFacts clips;

  private final List<EffectRun> runs = new ArrayList<>();

  /** Every entity told last tick, by id. */
  private Map<Integer, EntityFrame> known = new TreeMap<>();

  /** What lasts as long as its owner, by owner id. */
  private final Map<Integer, List<EffectRun>> lasting = new HashMap<>();

  private final Set<Integer> continuing = new HashSet<>();

  private boolean first = true;

  private int firedThisTick;

  private int tick;

  private int bottomSide;

  /**
   * Starts a battle's effects.
   *
   * @param table the bake's table
   * @param clips what runs need of clips
   */
  public Effects(EffectTable table, ClipFacts clips) {
    this.table = table;
    this.clips = clips;
  }

  /**
   * Takes a tick: advances what plays by the tick's time, then fires what the change from the last
   * tick shows.
   *
   * @param frame the tick
   * @param viewBottomSide the side at the bottom of the view
   */
  public void tick(TickFrame frame, int viewBottomSide) {
    tick = frame.tick();
    bottomSide = viewBottomSide;
    firedThisTick = 0;
    Map<Integer, EntityFrame> now = new TreeMap<>();
    for (EntityFrame entity : frame.entities()) {
      now.put(entity.id(), entity);
    }
    if (!first) {
      for (EffectRun run : runs) {
        EntityFrame owner = now.get(run.ownerId);
        if (owner != null) {
          run.follow(owner.x(), owner.y(), owner.height());
        }
        run.step(TICK_MS);
      }
    }
    for (EntityFrame entity : frame.entities()) {
      if (!known.containsKey(entity.id())) {
        appeared(entity, now);
      }
      lastingStart(entity);
    }
    for (Map.Entry<Integer, EntityFrame> gone : known.entrySet()) {
      if (!now.containsKey(gone.getKey())) {
        left(gone.getValue());
      }
    }
    runs.removeIf(EffectRun::finished);
    known = now;
    first = false;
  }

  /**
   * An entity appeared. At a battle's first tick told nothing has just happened, as a step back's
   * first tick may be far into the battle (docs/parity/README.md, step-back-history).
   */
  private void appeared(EntityFrame entity, Map<Integer, EntityFrame> now) {
    switch (entity.kind()) {
      case PROJECTILE -> {
        if (first) {
          break;
        }
        launched(entity, now);
      }
      case TROOP, BUILDING -> {
        if (!first) {
          fire("SpawnEffect", entity);
        }
      }
      case AREA_EFFECT -> areaAppeared(entity);
      case TOWER -> {
        // Nothing fires as a tower appears.
      }
    }
  }

  /** A new projectile: its owner's launch effect at it (W-05's G6), and its own trail. */
  private void launched(EntityFrame projectile, Map<Integer, EntityFrame> now) {
    EntityFrame owner = owner(projectile, now);
    if (owner != null) {
      Row row = entityRow(owner);
      String effect = row == null ? null : row.columns().get("ProjectileEffect");
      if (effect != null) {
        start(effect, owner, projectile.x(), projectile.y(), projectile.height(), heading(owner), Options.NONE);
      }
    }
    Row row = table.row(projectile.name(), "PROJECTILE");
    String trail = row == null ? null : row.columns().get("TrailEffect");
    if (trail != null) {
      EffectRun run =
          start(trail, projectile, projectile.x(), projectile.y(), projectile.height(), 0, Options.NONE);
      if (run != null) {
        lasting.computeIfAbsent(projectile.id(), key -> new ArrayList<>()).add(run);
      }
    }
  }

  /**
   * Which entity a new projectile came from: the API does not say. The effect depends only on the
   * row, so this is the nearest of the side's rows that fire it, those attacking first
   * (docs/parity/effects.md, projectile-owner).
   */
  private EntityFrame owner(EntityFrame projectile, Map<Integer, EntityFrame> now) {
    List<String> rows = table.owners(projectile.name());
    EntityFrame best = null;
    long bestScore = Long.MAX_VALUE;
    for (EntityFrame entity : now.values()) {
      if (entity.side() != projectile.side() || !rows.contains(entity.name())) {
        continue;
      }
      long dx = entity.x() - projectile.x();
      long dy = entity.y() - projectile.y();
      long score = dx * dx + dy * dy + (entity.state() == EntityState.ATTACKING ? 0 : 1L << 40);
      if (score < bestScore) {
        bestScore = score;
        best = entity;
      }
    }
    return best;
  }

  /** An area effect's effects: its clips are the roster's to draw, the emitters ours. */
  private void areaAppeared(EntityFrame area) {
    Row row = table.row(area.name(), "AEO");
    if (row == null) {
      return;
    }
    for (String column : new String[] {"ScaledEffect", "LoopingEffect", "OneShotEffect"}) {
      String effect = row.columns().get(column);
      if (effect != null) {
        EffectRun run = start(effect, area, area.x(), area.y(), 0, 0, new Options(true, false));
        if (run != null) {
          lasting.computeIfAbsent(area.id(), key -> new ArrayList<>()).add(run);
        }
      }
    }
  }

  /** What a character holds while it is out of deploying. */
  private void lastingStart(EntityFrame entity) {
    if (entity.deploying() || continuing.contains(entity.id())) {
      return;
    }
    if (entity.kind() != EntityKind.TROOP && entity.kind() != EntityKind.BUILDING) {
      return;
    }
    continuing.add(entity.id());
    Row row = entityRow(entity);
    String effect = row == null ? null : row.columns().get("ContinuousEffect");
    if (effect != null) {
      EffectRun run = start(effect, entity, entity.x(), entity.y(), 0, heading(entity), Options.NONE);
      if (run != null) {
        lasting.computeIfAbsent(entity.id(), key -> new ArrayList<>()).add(run);
      }
    }
  }

  /** An entity left: what it held stops, and what its leaving shows fires. */
  private void left(EntityFrame last) {
    List<EffectRun> held = lasting.remove(last.id());
    if (held != null) {
      held.forEach(EffectRun::stop);
    }
    continuing.remove(last.id());
    switch (last.kind()) {
      case PROJECTILE -> ended(last);
      case TROOP, BUILDING -> {
        if (died(last)) {
          fire("DeathEffect", last);
        }
      }
      case TOWER -> {
        Row row = table.row(last.name(), "BUILDING");
        String effect = row == null ? null : row.columns().get("DeathEffect");
        if (effect != null) {
          start(effect, last, last.x(), last.y(), 0, 0, new Options(false, true));
        }
      }
      case AREA_EFFECT -> {
        // What it held has stopped.
      }
    }
  }

  /**
   * Whether an entity's leaving is taken for a death: the API tells no cause, so all but a morph
   * and a removal the state names are (docs/parity/effects.md, death-moment).
   */
  private static boolean died(EntityFrame last) {
    return last.state() != EntityState.MORPHING
        && last.state() != EntityState.FOLLOWING_REMOVED
        && last.state() != EntityState.FOLLOWING_REMOVED_BUILDING;
  }

  /**
   * A projectile ended. At its end point, by the client's impact routine: a flying body's death
   * effect, any other's hit effect. It ended there, or by a removal the API does not tell apart.
   */
  private void ended(EntityFrame last) {
    Row row = table.row(last.name(), "PROJECTILE");
    if (row == null) {
      return;
    }
    String effect = row.columns().get(row.flyingBody() ? "DeathEffect" : "HitEffect");
    if (effect == null) {
      return;
    }
    boolean aimed = last.aimX() != 0 || last.aimY() != 0;
    float x = aimed ? last.aimX() : last.x();
    float y = aimed ? last.aimY() : last.y();
    float dx = x - last.x();
    float dy = y - last.y();
    start(effect, last, x, y, last.height(), screenAngle(dx, dy), Options.NONE);
  }

  /**
   * Fires a column of an entity's row at the entity.
   *
   * @param column the effect's column
   * @param entity the entity
   */
  public void fire(String column, EntityFrame entity) {
    Row row = entityRow(entity);
    String effect = row == null ? null : row.columns().get(column);
    if (effect != null) {
      start(effect, entity, entity.x(), entity.y(), 0, heading(entity), Options.NONE);
    }
  }

  /**
   * An attacker's strike reached a victim: the attacker's damage effect, at the victim.
   *
   * @param attacker who struck
   * @param victim who was struck
   */
  public void struck(EntityFrame attacker, EntityFrame victim) {
    Row row = entityRow(attacker);
    String effect = row == null ? null : row.columns().get("DamageEffect");
    if (effect != null) {
      start(effect, attacker, victim.x(), victim.y(), 0, heading(attacker), Options.NONE);
    }
  }

  /**
   * Whether the entity's effects draw it, so that it needs no stand-in: an area effect drawn only by
   * particles.
   *
   * @param entity the entity
   * @return whether it does
   */
  public boolean drawsArea(EntityFrame entity) {
    if (entity.kind() != EntityKind.AREA_EFFECT) {
      return false;
    }
    Row row = table.row(entity.name(), "AEO");
    return row != null && row.columns().values().stream().anyMatch(table::hasEmitter);
  }

  private Row entityRow(EntityFrame entity) {
    Row row = table.row(entity.name(), "CHARACTER");
    return row != null ? row : table.row(entity.name(), "BUILDING");
  }

  private float heading(EntityFrame entity) {
    return screenAngle(entity.headingX(), entity.headingY());
  }

  /** A direction on screen, in degrees clockwise from +x: scene units have y down the screen. */
  private float screenAngle(float dx, float dy) {
    if (dx == 0 && dy == 0) {
      return 0;
    }
    double screenX = bottomSide == 0 ? dx : -dx;
    double screenY = bottomSide == 0 ? -dy : dy;
    return (float) StrictMath.toDegrees(StrictMath.atan2(screenY, screenX));
  }

  private EffectRun start(
      String name, EntityFrame owner, float x, float y, int height, float angle, Options options) {
    Effect row = table.effect(name);
    if (row == null) {
      return null;
    }
    boolean blue = owner.side() == bottomSide;
    Effect effect = blue || row.enemy() == null ? row : table.effect(row.enemy());
    if (effect == null) {
      return null;
    }
    EffectRun run =
        new EffectRun(
            table, clips, seed(name, owner, x, y), effect, blue, 1f, angle, options, owner.id(), owner.side(), x, y, height);
    runs.add(run);
    firedThisTick++;
    return run;
  }

  /** Apart from the battle's source, from which nothing here ever draws: W-13's trace-seeded stream. */
  private SplittableRandom seed(String name, EntityFrame owner, float x, float y) {
    long seed = 17L;
    seed = 31 * seed + name.hashCode();
    seed = 31 * seed + owner.id();
    seed = 31 * seed + tick;
    seed = 31 * seed + firedThisTick;
    seed = 31 * seed + (long) x;
    seed = 31 * seed + (long) y;
    return new SplittableRandom(seed);
  }

  /**
   * What the effects show at a refresh, in the order they fired.
   *
   * @param share how far between the last two ticks the refresh is, 0 to 1
   * @param viewBottomSide the side at the bottom of the view
   * @return the parts
   */
  public List<Part> parts(float share, int viewBottomSide) {
    List<Part> out = new ArrayList<>();
    for (Iterator<EffectRun> each = runs.iterator(); each.hasNext(); ) {
      each.next().parts(share, viewBottomSide, out);
    }
    return out;
  }
}
