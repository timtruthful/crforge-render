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
import java.util.function.ToIntFunction;
import org.crforge.presentation.DeathFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.StatusFrame;
import org.crforge.presentation.StrikeFrame;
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

  private final ToIntFunction<EntityFrame> lifts;

  private final List<EffectRun> runs = new ArrayList<>();

  /** Every entity told last tick, by id. */
  private Map<Integer, EntityFrame> known = new TreeMap<>();

  /** What lasts as long as its owner, by owner id. */
  private final Map<Integer, List<EffectRun>> lasting = new HashMap<>();

  private final Set<Integer> continuing = new HashSet<>();

  /** What each buff on an entity plays, by entity id and buff row: docs/findings/effects.md. */
  private final Map<Integer, Map<String, Buff>> buffs = new HashMap<>();

  /** A buff's lasting effects on one entity. */
  private static final class Buff {
    final Row row;

    EffectRun before;

    EffectRun lasting;

    EffectRun top;

    Buff(Row row) {
      this.row = row;
    }

    void stop() {
      for (EffectRun run : new EffectRun[] {before, lasting, top}) {
        if (run != null) {
          run.stop();
        }
      }
    }
  }

  private boolean first = true;

  private int firedThisTick;

  private int tick;

  private int bottomSide;

  /**
   * Starts a battle's effects.
   *
   * @param table the bake's table
   * @param clips what runs need of clips
   * @param lifts how far above the ground an entity's body shows, in game units: what is at it shows
   *     as high
   */
  public Effects(EffectTable table, ClipFacts clips, ToIntFunction<EntityFrame> lifts) {
    this.table = table;
    this.clips = clips;
    this.lifts = lifts;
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
        EntityFrame at = now.get(run.followId);
        run.follow(at, at == null ? 0 : lifts.applyAsInt(at));
        run.step(TICK_MS);
      }
    }
    for (EntityFrame entity : frame.entities()) {
      if (!known.containsKey(entity.id())) {
        appeared(entity, now);
      }
      lastingStart(entity);
    }
    for (DeathFrame death : frame.deaths()) {
      died(death, now);
    }
    for (StrikeFrame strike : frame.strikes()) {
      struck(strike, now);
    }
    for (EntityFrame entity : frame.entities()) {
      statuses(entity);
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
   * Takes a change of view with no tick told, as the units' art does: what plays goes on in its
   * side's version for the new view, its clocks held, so that flipping back returns the same picture.
   *
   * @param viewBottomSide the side now at the bottom of the view
   */
  public void flipView(int viewBottomSide) {
    bottomSide = viewBottomSide;
    runs.forEach(run -> run.flipView(viewBottomSide));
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
        start(
            effect, owner, projectile, projectile.x(), projectile.y(), owner.headingX(), owner.headingY(),
            Options.NONE);
      }
    }
    Row row = table.row(projectile.name(), "PROJECTILE");
    String trail = row == null ? null : row.columns().get("TrailEffect");
    if (trail != null) {
      EffectRun run = start(trail, projectile, projectile, projectile.x(), projectile.y(), 0, 0, Options.ATTACHED);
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
        EffectRun run = start(effect, area, area, area.x(), area.y(), 0, 0, new Options(true, false, false, false, 0));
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
      EffectRun run =
          start(effect, entity, entity, entity.x(), entity.y(), entity.headingX(), entity.headingY(), Options.NONE);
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
    Map<String, Buff> buffsHeld = buffs.remove(last.id());
    if (buffsHeld != null) {
      buffsHeld.values().forEach(Buff::stop);
    }
    if (last.kind() == EntityKind.PROJECTILE) {
      ended(last);
    }
  }

  /**
   * A death the battle told: the dying row's effect, or a buff's override of it, at where it died
   * (W-05's G6: the object's death routine). A tower's lasting ruin is the arena's.
   */
  private void died(DeathFrame death, Map<Integer, EntityFrame> now) {
    EntityFrame entity = now.containsKey(death.id()) ? now.get(death.id()) : known.get(death.id());
    if (entity == null) {
      return;
    }
    boolean tower = entity.kind() == EntityKind.TOWER;
    String effect = null;
    for (StatusFrame status : entity.statuses()) {
      Row buff = table.row(status.name(), "BUFF");
      if (buff != null && buff.columns().containsKey("DeathEffectOverride")) {
        effect = buff.columns().get("DeathEffectOverride");
        break;
      }
    }
    if (effect == null) {
      Row row = tower ? table.row(entity.name(), "BUILDING") : entityRow(entity);
      effect = row == null ? null : row.columns().get("DeathEffect");
    }
    if (effect != null) {
      Options options = tower ? new Options(false, true, false, false, 0) : Options.NONE;
      start(effect, entity, entity, death.x(), death.y(), entity.headingX(), entity.headingY(), options);
    }
  }

  /**
   * A strike the battle told: the attacker's damage effect, or its special one for a special hit
   * where the row has one, at the victim and kept to it (W-05's G6: the damage packet).
   */
  private void struck(StrikeFrame strike, Map<Integer, EntityFrame> now) {
    EntityFrame attacker = now.containsKey(strike.attackerId()) ? now.get(strike.attackerId()) : known.get(strike.attackerId());
    EntityFrame victim = now.containsKey(strike.victimId()) ? now.get(strike.victimId()) : known.get(strike.victimId());
    if (attacker == null || victim == null) {
      return;
    }
    Row row = entityRow(attacker);
    if (row == null) {
      return;
    }
    String effect = strike.special() ? row.columns().get("DamageEffectSpecial") : null;
    if (effect == null) {
      effect = row.columns().get("DamageEffect");
    }
    if (effect != null) {
      start(effect, attacker, victim, victim.x(), victim.y(), attacker.headingX(), attacker.headingY(), Options.NONE);
    }
  }

  /**
   * An entity's buffs this tick (16.402.20's buff graphics object): as one appears, its Effect once,
   * and its PreContinuousEffect or else its ContinuousEffect, and its TopEffect, attached. The
   * ContinuousEffect follows the PreContinuousEffect once that ends or its exclusive time passes.
   * All stop as the buff goes. At a battle's first tick told, a buff already on shows only what
   * lasts.
   */
  private void statuses(EntityFrame entity) {
    Map<String, Buff> held = buffs.get(entity.id());
    Set<String> names = new HashSet<>();
    for (StatusFrame status : entity.statuses()) {
      names.add(status.name());
    }
    if (held != null) {
      for (Iterator<Map.Entry<String, Buff>> each = held.entrySet().iterator(); each.hasNext(); ) {
        Map.Entry<String, Buff> buff = each.next();
        if (!names.contains(buff.getKey())) {
          buff.getValue().stop();
          each.remove();
        } else {
          advance(entity, buff.getValue());
        }
      }
    }
    for (StatusFrame status : entity.statuses()) {
      if (held != null && held.containsKey(status.name())) {
        continue;
      }
      Row row = table.row(status.name(), "BUFF");
      if (row == null) {
        continue;
      }
      Buff buff = new Buff(row);
      buffs.computeIfAbsent(entity.id(), key -> new HashMap<>()).put(status.name(), buff);
      held = buffs.get(entity.id());
      String once = row.columns().get("Effect");
      if (once != null && !first) {
        start(once, entity, entity, entity.x(), entity.y(), 0, 0, percent(row, "EffectScale"), Options.NONE);
      }
      String before = row.columns().get("PreContinuousEffect");
      if (before != null) {
        buff.before = lasting(entity, before, percent(row, "PreContinuousEffectScale"), false, 0);
      } else {
        startLasting(entity, buff);
      }
      String top = row.columns().get("TopEffect");
      if (top != null) {
        buff.top = lasting(entity, top, 1f, false, topLift(row));
      }
    }
  }

  private void advance(EntityFrame entity, Buff buff) {
    if (buff.before == null || buff.lasting != null) {
      return;
    }
    int exclusive = buff.row.number("PreContinuousEffectExclusiveTime");
    if (buff.before.finished() || (exclusive > 0 && buff.before.elapsedMs() >= exclusive)) {
      buff.before.stop();
      startLasting(entity, buff);
    }
  }

  private void startLasting(EntityFrame entity, Buff buff) {
    String effect = buff.row.columns().get("ContinuousEffect");
    if (effect != null) {
      boolean loop = buff.row.number("LoopContinuousEffect") != 0;
      buff.lasting = lasting(entity, effect, percent(buff.row, "ContinuousEffectScale"), loop, 0);
    }
  }

  private EffectRun lasting(EntityFrame entity, String effect, float scale, boolean loop, int lift) {
    return start(
        effect, entity, entity, entity.x(), entity.y(), 0, 0, scale, new Options(false, false, true, loop, lift));
  }

  /** A buff's scale column as a share, 1 for none. */
  private static float percent(Row row, String column) {
    int value = row.number(column);
    return value == 0 ? 1f : value / 100f;
  }

  /**
   * TopEffectVerticalOffset in game units: the client lifts by twice it over the screen's y scale,
   * in scene units, and a scene unit's height shows half (Believed: the scale is a run-time global,
   * read as the file's 12).
   */
  private static int topLift(Row row) {
    return (int) (row.number("TopEffectVerticalOffset") * 2 / 12f * Particle.GAME_UNITS / 2f);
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
    start(effect, last, last, x, y, dx, dy, Options.NONE);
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
      start(effect, entity, entity, entity.x(), entity.y(), entity.headingX(), entity.headingY(), Options.NONE);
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
      String name, EntityFrame owner, EntityFrame at, float x, float y, float dx, float dy, Options options) {
    return start(name, owner, at, x, y, dx, dy, 1f, options);
  }

  /**
   * Starts an effect: its side's version is its owner's, and it is placed at, and kept to, another
   * entity. Its angle is the field direction given, on this view's screen.
   */
  private EffectRun start(
      String name,
      EntityFrame owner,
      EntityFrame at,
      float x,
      float y,
      float dx,
      float dy,
      float scale,
      Options options) {
    Effect row = table.effect(name);
    if (row == null) {
      return null;
    }
    boolean blue = owner.side() == bottomSide;
    int angleView = dx == 0 && dy == 0 ? -1 : bottomSide;
    EffectRun run =
        new EffectRun(
            table, clips, seed(name, owner, x, y), row, blue, scale, screenAngle(dx, dy), angleView, options,
            owner.id(), owner.side(), at.id(), x, y, lifts.applyAsInt(at));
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
