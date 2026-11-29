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
import org.crforge.presentation.AreaHitPassFrame;
import org.crforge.presentation.DashFrame;
import org.crforge.presentation.DeathCause;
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

  /** The owner and place of an effect at no entity: a card play's spell effect. */
  public static final int NO_OWNER = Integer.MAX_VALUE;

  /**
   * A card play as the client's play routine spawns its effects: the spell rows whose {@code Effect} it
   * plays at the placed point, in order, and the side that played.
   *
   * @param rows the rows, in the order their effects spawn
   * @param side the side that played
   * @param x the placed point along the arena's width
   * @param y along its length
   */
  public record Play(List<String> rows, int side, float x, float y) {}

  private final EffectTable table;

  private final ClipFacts clips;

  private final ToIntFunction<EntityFrame> lifts;

  private final List<EffectRun> runs = new ArrayList<>();

  /** Every entity told last tick, by id. */
  private Map<Integer, EntityFrame> known = new TreeMap<>();

  /** What lasts as long as its owner, by owner id. */
  private final Map<Integer, List<EffectRun>> lasting = new HashMap<>();

  private final Set<Integer> continuing = new HashSet<>();

  /** What recolours and nudges each unit: docs/findings/effects-colour.md. */
  private final Looks looks;

  /** The units whose clone look plays. */
  private final Set<Integer> cloned = new HashSet<>();

  /** The marks the plays of the tick about to be taken hand their units, by unit id (deployLook). */
  private final Map<Integer, Integer> marks = new HashMap<>();

  /** The plays of the tick about to be taken, in the order the API tells them. */
  private final List<Play> plays = new ArrayList<>();

  /** The drops held until their unit's deploy time run reaches its mark. */
  private final DropHolds drops = new DropHolds();

  /** Which units hold their drop to a mark. */
  private final java.util.function.Function<EntityFrame, String> holder;

  /** A beam lasting from an attacker to its victim, by attacker id: the inferno's. */
  private final Map<Integer, Beam> beams = new TreeMap<>();

  /** The entities a death was told for: their leaving is not a limit's (docs/parity/effects.md, limit). */
  private final Set<Integer> deathTold = new HashSet<>();

  /** The tick each unit was first told attacking, in its current attack. */
  private final Map<Integer, Integer> attackingSince = new HashMap<>();

  /** The units shown in the charge's slot last tick: its effect plays as one takes it (charged). */
  private final Set<Integer> charging = new HashSet<>();

  /** Each dashing unit's held DashEffect, by unit id, while it is told DASHING (dashing). */
  private final Map<Integer, EffectRun> dashing = new HashMap<>();

  /** Each unit's DashFilter while its told wind-up runs, by unit id (windUpLook). */
  private final Map<Integer, WindUp> windUps = new HashMap<>();

  /** A dash wind-up's filter on a unit, and the last tick its wind-up can run to. */
  private static final class WindUp {
    final Looks.Running filter;

    final int lastTick;

    WindUp(Looks.Running filter, int lastTick) {
      this.filter = filter;
      this.lastTick = lastTick;
    }
  }

  /** A lasting beam: whom it reaches, at which stage, and what plays it. */
  private static final class Beam {
    final int victimId;

    int stage;

    EffectRun run;

    Beam(int victimId) {
      this.victimId = victimId;
    }
  }

  /** What each buff on an entity plays, by entity id and buff row: docs/findings/effects.md. */
  private final Map<Integer, Map<String, Buff>> buffs = new HashMap<>();

  /** Each entity's buffs as last told, one per instance: their hits and removals are read from them. */
  private final Map<Integer, List<StatusFrame>> toldStatuses = new HashMap<>();

  /** A buff's lasting effects on one entity. */
  private static final class Buff {
    final Row row;

    EffectRun before;

    EffectRun lasting;

    EffectRun top;

    /** Its colour filter on the unit, or null. */
    Looks.Running filter;

    Buff(Row row) {
      this.row = row;
    }

    void stop() {
      for (EffectRun run : new EffectRun[] {before, lasting, top}) {
        if (run != null) {
          run.stop();
        }
      }
      if (filter != null) {
        filter.stop();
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
    looks = new Looks(table);
    holder = DropHolds.holder(table, clips);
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
      looks.step();
      for (EffectRun run : runs) {
        EntityFrame at = now.get(run.followId());
        run.follow(at, at == null ? 0 : lifts.applyAsInt(at));
        if (run.targetId() >= 0) {
          EntityFrame target = now.get(run.targetId());
          run.followTarget(target, target == null ? 0 : lifts.applyAsInt(target));
        }
        run.step(TICK_MS);
      }
      plays.forEach(this::played);
    }
    plays.clear();
    drops.tick(frame, MakerMarks.with(marks, frame, table), holder);
    for (EntityFrame entity : frame.entities()) {
      attacking(entity);
      cloneLook(entity);
      deployLook(entity, known.get(entity.id()));
    }
    releaseDrops(now);
    for (EntityFrame entity : frame.entities()) {
      EntityFrame before = known.get(entity.id());
      if (before == null) {
        appeared(entity, now);
      } else {
        landed(before, entity);
      }
      charged(entity);
      lastingStart(entity);
      dashing(entity);
    }
    windUpsEnd();
    if (!first) {
      dashes(frame, now);
    }
    for (AreaHitPassFrame pass : frame.areaHitPasses()) {
      areaHit(pass, now);
    }
    for (DeathFrame death : frame.deaths()) {
      if (now.containsKey(death.id()) || known.containsKey(death.id())) {
        deathTold.add(death.id());
      }
      died(death, now);
    }
    for (StrikeFrame strike : frame.strikes()) {
      struck(strike, now);
    }
    Set<Integer> dying = new HashSet<>();
    for (DeathFrame death : frame.deaths()) {
      dying.add(death.id());
    }
    for (EntityFrame entity : frame.entities()) {
      buffMoments(entity, dying.contains(entity.id()));
      statuses(entity);
    }
    beams(now);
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
   * first tick may be far into the battle (docs/parity/README.md, step-back-history): what lasts
   * starts, and no one-off fires.
   */
  private void appeared(EntityFrame entity, Map<Integer, EntityFrame> now) {
    switch (entity.kind()) {
      case PROJECTILE -> launched(entity, now);
      case TROOP, BUILDING -> {
        // A unit whose drop is held fires its SpawnEffect with the drop, as the client's does.
        if (!first && !drops.started().contains(entity.id())) {
          fire("SpawnEffect", entity);
        }
      }
      case AREA_EFFECT -> areaAppeared(entity);
      case TOWER -> {
        // Nothing fires as a tower appears.
      }
    }
  }

  /**
   * A new projectile: its owner's launch effect at it (W-05's G6), and its own trail. At a battle's
   * first tick told, only its trail.
   */
  private void launched(EntityFrame projectile, Map<Integer, EntityFrame> now) {
    EntityFrame owner = first ? null : owner(projectile, now);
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
   * (docs/parity/effects.md, projectile-launch).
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

  /**
   * An area effect's hit pass (16.402.20's area update, {@code FUN_0107a34c}; audio-037): the row's
   * HitEffect plays on the area's own graphics once per pass, after the pass's targets, whether or not
   * it hit anything. The API tells each pass in the frame after the tick it ran in, with the area's
   * point; an area whose life ended with its pass is taken as last told. The whole effect plays, as no
   * art of the area's draws it.
   */
  private void areaHit(AreaHitPassFrame pass, Map<Integer, EntityFrame> now) {
    Row row = table.row(pass.name(), "AEO");
    String effect = row == null ? null : row.columns().get("HitEffect");
    EntityFrame area = now.containsKey(pass.id()) ? now.get(pass.id()) : known.get(pass.id());
    if (effect == null || area == null) {
      return;
    }
    start(effect, area, area, pass.x(), pass.y(), 0, 0, Options.NONE);
  }

  /**
   * What a character holds while it is out of deploying, attached to it: the client spawns it with
   * the unit as owner as it does trails (docs/parity/effects.md, continuous-effect).
   */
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
      EffectRun run = start(effect, entity, entity, entity.x(), entity.y(), 0, 0, Options.ATTACHED);
      if (run != null) {
        lasting.computeIfAbsent(entity.id(), key -> new ArrayList<>()).add(run);
      }
    }
  }

  /**
   * A jump's landing: the 16.402.20 state setter, as a unit leaves logic state 5 (JUMPING) for another,
   * hands its row's LandingEffect to the unit's graphics (audio-026). The API tells states each tick, so
   * it fires on the first tick told out of JUMPING, at the unit as then told (docs/parity/effects.md,
   * landing).
   */
  private void landed(EntityFrame before, EntityFrame entity) {
    if (before.state() == EntityState.JUMPING && entity.state() != EntityState.JUMPING) {
      fire("LandingEffect", entity);
    }
  }

  /**
   * The dash moments the battle tells (fork PR #14), in its order: a wind-up's start plays the row's
   * DashStartEffect, as 16.402.20's targeting update hands it to the unit's graphics on loading the
   * dash wind-up timer from a timer at or under 0; a landing plays its LandingEffect, as the movement
   * update's dashing branch hands it over as it lands the dash. A dash's start plays nothing. Each
   * plays at the unit as told this tick, else as told last, and does not follow it: the graphics
   * hook spawns it at the unit, its owner, not attached (docs/findings/effects.md).
   */
  private void dashes(TickFrame frame, Map<Integer, EntityFrame> now) {
    for (DashFrame dash : frame.dashes()) {
      String column =
          switch (dash.moment()) {
            case WINDUP_STARTED -> "DashStartEffect";
            case LANDED -> "LandingEffect";
            case STARTED -> null;
          };
      EntityFrame entity = now.containsKey(dash.id()) ? now.get(dash.id()) : known.get(dash.id());
      if (column != null && entity != null) {
        fire(column, entity);
      }
      if (entity != null) {
        windUpLook(dash, entity);
      }
    }
  }

  /**
   * A dash wind-up's look: 16.402.20's character graphics update makes the row's DashFilter, looping
   * and with its transform flag, while the targeting component's dash wind-up timer ({@code +0x48})
   * is above 0, and drops it as the timer is not (docs/findings/dash-leap.md). The timer is loaded
   * with DashCooldown as the wind-up starts, and stepped by 50 the same visit, so it runs out
   * DashCooldown / 50 ticks on, where the dash starts. The API tells the start and the dash's start
   * (fork PR #14), not the timer: the filter plays from the told start to the told dash start, or to
   * where the timer would run out at an unscaled step, or to the unit's leaving. A wind-up cut short
   * and a timer reloaded by the dash's start (a row with no DashLandingTime) are not told, nor a step
   * a buff scales (docs/parity/effects.md, dash-filter).
   */
  private void windUpLook(DashFrame dash, EntityFrame entity) {
    switch (dash.moment()) {
      case WINDUP_STARTED -> {
        Row row = entityRow(entity);
        if (row == null || row.dashFilter() == null || row.dashCooldownMs() <= 0) {
          return;
        }
        stopWindUp(entity.id());
        Looks.Running filter = looks.start(entity.id(), table.ownFilter(row.dashFilter()), true, true);
        if (filter != null) {
          int ticks = (row.dashCooldownMs() + TICK_MS - 1) / TICK_MS;
          windUps.put(entity.id(), new WindUp(filter, tick + ticks - 2));
        }
      }
      case STARTED -> stopWindUp(entity.id());
      case LANDED -> {
        // Nothing of the wind-up's.
      }
    }
  }

  /** Drops the wind-up looks whose timer has run out by now. */
  private void windUpsEnd() {
    windUps.entrySet().removeIf(
        held -> {
          if (tick > held.getValue().lastTick) {
            held.getValue().filter.stop();
            return true;
          }
          return false;
        });
  }

  private void stopWindUp(int id) {
    WindUp held = windUps.remove(id);
    if (held != null) {
      held.filter.stop();
    }
  }

  /**
   * A dash's held effect: 16.402.20's character graphics update spawns the row's DashEffect at the unit,
   * it as owner, while its logic state is 3 (DASHING) and it holds none, and stops it as the state is
   * not, for a row that is not a building ({@code IsBuilding}, row {@code +0x573};
   * docs/findings/dash-leap.md). Its own FollowParent keeps it to the unit. A unit first told
   * dashing at a battle's first tick told takes it too, as what lasts starts there.
   */
  private void dashing(EntityFrame entity) {
    boolean dash = entity.state() == EntityState.DASHING && entity.kind() == EntityKind.TROOP;
    EffectRun held = dashing.get(entity.id());
    if (dash && !dashing.containsKey(entity.id())) {
      Row row = entityRow(entity);
      String effect = row == null ? null : row.columns().get("DashEffect");
      dashing.put(
          entity.id(),
          effect == null ? null : start(effect, entity, entity, entity.x(), entity.y(), 0, 0, Options.NONE));
    } else if (!dash && dashing.containsKey(entity.id())) {
      dashing.remove(entity.id());
      if (held != null) {
        held.stop();
      }
    }
  }

  /**
   * A charge: 16.402.20's character graphics update takes the charge's slot (3) for a MOVING unit
   * whose charge progress is 10000 or more when its art has a clip for it, and plays the row's
   * ChargeEffect as it takes the slot from another. A unit's graphics start in no slot, so one first
   * told charging plays it too, but not at a battle's first tick told. The hook spawns it at the unit,
   * not attached. A looping ChargeEffect would be spawned attached in the client; its stop was not
   * read and none loops on 16.635, so it plays once here (docs/parity/effects.md, dash-charge).
   */
  private void charged(EntityFrame entity) {
    boolean charged =
        entity.state() == EntityState.MOVING
            && entity.chargeProgress() >= EntityFrame.CHARGE_COMPLETE
            && clips.chargeClip(entity);
    if (charged && !charging.contains(entity.id()) && !first) {
      fire("ChargeEffect", entity);
    }
    if (charged) {
      charging.add(entity.id());
    } else {
      charging.remove(entity.id());
    }
  }

  /**
   * A spawner leaving at its limit: the 16.402.20 spawn routine, once a DestroyAtLimit row has used its
   * SpawnLimit, marks it to go and spawns its DestroyAtLimitEffect at its place through the world's
   * effect listener (audio-025). The API tells that leave as no death, so a row the bake keeps the
   * column for, gone with no death told, is taken as it, at where it was last told
   * (docs/parity/effects.md, limit).
   */
  private void limit(EntityFrame last) {
    if (deathTold.contains(last.id())) {
      return;
    }
    Row row = entityRow(last);
    String effect = row == null ? null : row.columns().get("DestroyAtLimitEffect");
    if (effect != null) {
      start(effect, last, last, last.x(), last.y(), 0, 0, Options.NONE);
    }
  }

  /** An entity left: what it held stops, and what its leaving shows fires. */
  private void left(EntityFrame last) {
    if (last.kind() == EntityKind.TROOP || last.kind() == EntityKind.BUILDING) {
      limit(last);
    }
    deathTold.remove(last.id());
    EffectRun dash = dashing.remove(last.id());
    if (dash != null) {
      dash.stop();
    }
    windUps.remove(last.id());
    List<EffectRun> held = lasting.remove(last.id());
    if (held != null) {
      held.forEach(EffectRun::stop);
    }
    continuing.remove(last.id());
    cloned.remove(last.id());
    attackingSince.remove(last.id());
    charging.remove(last.id());
    looks.left(last.id());
    toldStatuses.remove(last.id());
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
   * and at no angle (W-05's G6: the object's death routine). A tower's lasting ruin is the arena's.
   */
  private void died(DeathFrame death, Map<Integer, EntityFrame> now) {
    EntityFrame entity = now.containsKey(death.id()) ? now.get(death.id()) : known.get(death.id());
    if (entity == null) {
      return;
    }
    boolean tower = entity.kind() == EntityKind.TOWER;
    Row own = tower ? null : entityRow(entity);
    if (death.cause() == DeathCause.KAMIKAZE && own != null && own.kamikaze()) {
      kamikaze(own, entity, death);
      return;
    }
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
      start(effect, entity, entity, death.x(), death.y(), 0, 0, options);
    }
  }

  /**
   * A kamikaze's end (16.402.20): its attack's fire plays the row's KamikazeEffect at it, and marks it so
   * that its death plays no death effect, a buff's override neither. The API tells the death, not the
   * fire, so it plays at the death told (docs/parity/effects.md, kamikaze).
   */
  private void kamikaze(Row row, EntityFrame entity, DeathFrame death) {
    String effect = row.columns().get("KamikazeEffect");
    if (effect != null) {
      start(effect, entity, entity, death.x(), death.y(), 0, 0, Options.NONE);
    }
  }

  /**
   * A strike the battle told: the attacker's damage effect, or its special one for a special hit
   * where the row has one, at the victim and kept to it, along the hit (W-05's G6: the damage
   * packet).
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
      start(
          effect, attacker, victim, victim.x(), victim.y(), victim.x() - attacker.x(), victim.y() - attacker.y(),
          Options.NONE);
    }
    // The victim's hit nudge, pushed away from its attacker (docs/parity/effects.md, hit-nudge).
    Row hurt = entityRow(victim);
    if (hurt != null && hurt.hitFilter() != null) {
      looks.hit(victim.id(), hurt.hitFilter(), victim.x() - attacker.x(), victim.y() - attacker.y());
    }
    // A beam from the attacker to its victim (docs/parity/effects.md, beams).
    String beam = strike.special() ? row.columns().get("TargetedHitEffectSpecial") : null;
    if (beam == null) {
      beam = row.columns().get("TargetedHitEffect");
    }
    if (beam != null) {
      EffectRun run = start(beam, attacker, attacker, attacker.x(), attacker.y(), 0, 0, Options.NONE);
      if (run != null) {
        run.aimAt(victim, victim.x(), victim.y(), lifts.applyAsInt(victim));
      }
    }
    if (row.columns().containsKey("TargettedDamageEffect1")) {
      Beam held = beams.get(attacker.id());
      if (held == null || held.victimId != victim.id()) {
        if (held != null && held.run != null) {
          held.run.stop();
        }
        beams.put(attacker.id(), new Beam(victim.id()));
      }
    }
  }

  /**
   * The tick a unit was first told attacking, kept while it goes on attacking: whether the inferno's
   * beam holds, and its attack timer derived for a frame that tells none ({@link #attackTimerMs}).
   */
  private void attacking(EntityFrame entity) {
    if (entity.state() == EntityState.ATTACKING) {
      attackingSince.putIfAbsent(entity.id(), tick);
    } else {
      attackingSince.remove(entity.id());
    }
  }

  /**
   * Each lasting beam: it plays its attacker's TargettedDamageEffect of the stage its attack has
   * reached, and switches as the stage does. It stops as either leaves, the attacker stops attacking,
   * or it strikes another (docs/parity/effects.md, beams).
   */
  private void beams(Map<Integer, EntityFrame> now) {
    for (Iterator<Map.Entry<Integer, Beam>> each = beams.entrySet().iterator(); each.hasNext(); ) {
      Map.Entry<Integer, Beam> held = each.next();
      Beam beam = held.getValue();
      EntityFrame attacker = now.get(held.getKey());
      EntityFrame victim = now.get(beam.victimId);
      Row row = attacker == null ? null : entityRow(attacker);
      if (attacker == null || victim == null || row == null || !attackingSince.containsKey(attacker.id())) {
        if (beam.run != null) {
          beam.run.stop();
        }
        each.remove();
        continue;
      }
      int stage = stage(row, attackTimerMs(attacker, row));
      if (stage != beam.stage) {
        if (beam.run != null) {
          beam.run.stop();
        }
        beam.stage = stage;
        String effect = row.columns().get("TargettedDamageEffect" + stage);
        beam.run =
            effect == null ? null : start(effect, attacker, attacker, attacker.x(), attacker.y(), 0, 0, Options.ATTACHED);
        if (beam.run != null) {
          beam.run.aimAt(victim, victim.x(), victim.y(), lifts.applyAsInt(victim));
        }
      }
    }
  }

  /**
   * An attacker's attack timer: the battle's own, told on its frame, so a retarget and a speed buff
   * move it as the battle does; else, for a frame built without attack timing, derived from the tick
   * it began attacking with the load time credited, as {@code crforgerender.AttackTime#derived}
   * (docs/parity/README.md, attack-timer).
   */
  private int attackTimerMs(EntityFrame attacker, Row row) {
    if (attacker.attack().hitSpeedMs() > 0) {
      return attacker.attack().timerMs();
    }
    return row.number("LoadTime") + (tick - attackingSince.get(attacker.id()) + 1) * TICK_MS;
  }

  /**
   * The stage an attack timer has reached: the battle's window walk, each stage's VariableDamageTime
   * taken off the timer in turn, the third holding (crforge AttackSequence.windowAt).
   */
  static int stage(Row row, int timerMs) {
    if (row.number("VariableDamageTime1") <= 0) {
      return 1;
    }
    int left = timerMs - row.number("VariableDamageTime1");
    if (left < 0) {
      return 1;
    }
    left -= row.number("VariableDamageTime2");
    return left < 0 ? 2 : 3;
  }

  /**
   * A clone's look (16.402.20's character graphics): the row's CustomCloneFilter, else the hologram,
   * looping on it from the first tick it is told a clone.
   */
  private void cloneLook(EntityFrame entity) {
    if (!entity.isClone() || cloned.contains(entity.id())) {
      return;
    }
    cloned.add(entity.id());
    Row row = entityRow(entity);
    String export = row != null && row.cloneFilter() != null ? row.cloneFilter() : table.cloneFilter();
    looks.start(entity.id(), table.ownFilter(export), true);
  }

  /**
   * The drop in (16.402.20's character graphics; docs/findings/deploy.md): on the tick a unit is first
   * told deploying, its row's deploy clip plays from its start in the hit's slot, its matrix alone. A
   * unit with directional clips drops in only if its row has UseAnimator, and the client then starts the
   * clip, and its SpawnEffect, once the deploy time run reaches a mark its play hands over ({@link
   * #marks}). A unit that waited its turn has a mark of 0: the client's state routine hands it 0 as it
   * leaves waiting. At a battle's first tick told nothing has just started, so a unit already deploying
   * shows none.
   */
  private void deployLook(EntityFrame entity, EntityFrame last) {
    if (first
        || entity.state() != EntityState.DEPLOYING
        || last != null && last.state() == EntityState.DEPLOYING) {
      return;
    }
    if (drops.started().contains(entity.id())) {
      return;
    }
    Row row = entityRow(entity);
    String named = MakerClips.named(table, entity);
    String filter = named != null ? named : row == null ? null : row.deployFilter();
    boolean animator = row != null && row.useAnimator();
    if (filter != null && (animator || !clips.directional(entity))) {
      looks.deploy(entity.id(), table.ownFilter(filter));
    }
  }


  /**
   * The held drops whose unit's deploy time run, on the tick clock since it began deploying, has
   * reached its mark: the drop clip starts and SpawnEffect fires. A unit gone or out of deploying first
   * drops its hold.
   */
  private void releaseDrops(Map<Integer, EntityFrame> now) {
    for (DropHolds.Release release : drops.released()) {
      EntityFrame entity = now.get(release.id());
      if (!release.filter().isEmpty()) {
        looks.deploy(entity.id(), table.ownFilter(release.filter()));
      }
      fire("SpawnEffect", entity);
    }
  }

  /** The drops held to a mark, as of the last tick taken: for the units' alpha and the sound. */
  public DropHolds drops() {
    return drops;
  }

  /**
   * The marks the plays of the next tick taken hand their units, by unit id, in milliseconds of deploy
   * time run (16.402.20's card play construction; docs/findings/deploy.md): a unit with none, or 0,
   * drops as it begins deploying.
   */
  public void marks(Map<Integer, Integer> unitMarks) {
    marks.clear();
    marks.putAll(unitMarks);
  }

  /**
   * The card plays the next tick taken tells, in the API's order. Each spawns its rows' {@code SPELL}
   * {@code Effect} as that tick is taken, before what appears in it: 16.402.20's play routine spawns the
   * played row's at the placed point with no owner as the play runs, and its caller then a Mirror's own
   * (docs/findings/effects.md, "A card play"). At a battle's first tick taken nothing fires.
   */
  public void plays(List<Play> tickPlays) {
    plays.clear();
    plays.addAll(tickPlays);
  }

  /**
   * A play's effects at its placed point, at no angle and following nothing, each in its side's
   * version (Believed: the spawn's side argument was not traced to the version chosen).
   */
  private void played(Play play) {
    for (String name : play.rows()) {
      Row row = name == null ? null : table.row(name, "SPELL");
      String effect = row == null ? null : row.columns().get("Effect");
      Effect value = effect == null ? null : table.effect(effect);
      if (value != null) {
        runs.add(
            new EffectRun(
                table, clips, looks, seed(effect, NO_OWNER, play.x(), play.y()), value, play.side() == bottomSide,
                1f, 0, 0, bottomSide, Options.NONE, NO_OWNER, play.side(), null, play.x(), play.y(), 0));
        firedThisTick++;
      }
    }
  }

  /**
   * What recolours and nudges a unit at this tick, or null for nothing.
   *
   * @param id the entity's id
   * @param viewBottomSide the side at the bottom of the view: a hit's push is on screen
   * @return its look
   */
  public Look look(int id, int viewBottomSide) {
    return looks.look(id, viewBottomSide);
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
      // Its colour on the unit, looping while it holds (16.402.20's buff graphics object).
      buff.filter = looks.start(entity.id(), table.filter(row.filter()), true);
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

  /**
   * A buff's moments (16.402.20's logic buff, docs/findings/effects.md "A buff's moments"): its
   * HitEffect at the carrier on each hit of its damage over time, and its RemoveEffect at the carrier,
   * by RemoveEffectScale, as an instance goes, unless the carrier died. Instances are told one by one,
   * so each counts. The API tells neither moment: a hit is derived from the instance's time, and a
   * removal is an instance told last tick and not now. At a battle's first tick told, neither fires.
   */
  private void buffMoments(EntityFrame entity, boolean dying) {
    List<StatusFrame> before = toldStatuses.getOrDefault(entity.id(), List.of());
    toldStatuses.put(entity.id(), entity.statuses());
    if (first) {
      return;
    }
    Map<String, Integer> gone = new TreeMap<>();
    for (StatusFrame status : before) {
      gone.merge(status.name(), 1, Integer::sum);
    }
    for (StatusFrame status : entity.statuses()) {
      gone.merge(status.name(), -1, Integer::sum);
      Row row = table.row(status.name(), "BUFF");
      if (row != null && hitDue(row, entity.kind(), status, 0)) {
        start(row.columns().get("HitEffect"), entity, entity, entity.x(), entity.y(), 0, 0, Options.NONE);
      }
    }
    if (dying) {
      return;
    }
    for (Map.Entry<String, Integer> name : gone.entrySet()) {
      Row row = table.row(name.getKey(), "BUFF");
      if (name.getValue() <= 0 || row == null) {
        continue;
      }
      // The visit that spends an instance's time still hits before the instance goes.
      int spent = 0;
      for (StatusFrame last : before) {
        if (last.name().equals(name.getKey())
            && last.remainingMs() > 0
            && last.remainingMs() <= TICK_MS
            && hitDue(row, entity.kind(), last, 1)) {
          spent++;
        }
      }
      for (int i = 0; i < Math.min(spent, name.getValue()); i++) {
        start(row.columns().get("HitEffect"), entity, entity, entity.x(), entity.y(), 0, 0, Options.NONE);
      }
      String remove = row.columns().get("RemoveEffect");
      for (int i = 0; remove != null && i < name.getValue(); i++) {
        start(remove, entity, entity, entity.x(), entity.y(), 0, 0, percent(row, "RemoveEffectScale"), Options.NONE);
      }
    }
  }

  /**
   * Whether a buff instance hits on the visit {@code ahead} visits after the one told, by 16.402.20's
   * buff tick: each visit steps its time by 50 ms then counts toward a hit, and a hit comes as the
   * count reaches HitFrequency over 50, the count starting again; a negative HitFrequency hits once,
   * on the first visit. The visits are the time it has run, which a refresh keeps. Only a row with a
   * HitEffect and damage plays one. A row whose hits follow their source (HitTickFromSource) counts
   * from the source's age, which is not told, and one that never runs out tells no time: neither
   * plays.
   *
   * @param row the buff's row
   * @param kind the carrier's kind: a crown tower's damage is its per-hit column
   * @param status the instance as told
   * @param ahead visits after the one told
   * @return whether it hits then
   */
  static boolean hitDue(Row row, EntityKind kind, StatusFrame status, int ahead) {
    if (row.columns().get("HitEffect") == null || row.number("HitTickFromSource") != 0 || status.totalMs() < 0) {
      return false;
    }
    boolean damage =
        row.number("DamagePerSecond") > 0 || (kind == EntityKind.TOWER && row.number("CrownTowerDamagePerHit") > 0);
    int visit = (status.totalMs() - status.remainingMs()) / TICK_MS + ahead;
    int frequency = row.number("HitFrequency");
    if (!damage || visit < 1 || frequency == 0) {
      return false;
    }
    if (frequency < 0) {
      return visit == 1;
    }
    return visit % Math.max(frequency / TICK_MS, 1) == 0;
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
   * Fires a column of an entity's row at the entity, at no angle: a graphics-side spawn, whose angle
   * was not read (docs/parity/effects.md, spawn-angle).
   *
   * @param column the effect's column
   * @param entity the entity
   */
  public void fire(String column, EntityFrame entity) {
    Row row = entityRow(entity);
    String effect = row == null ? null : row.columns().get(column);
    if (effect != null) {
      EffectRun run = start(effect, entity, entity, entity.x(), entity.y(), 0, 0, Options.NONE);
      if (run != null && column.equals("AttackStartEffect") && entity.hasTarget()) {
        aimAtTarget(run, entity);
      }
    }
  }

  /**
   * Aims a wind-up at what its unit targets: the entity told at the target's place, of the other side,
   * else the place (**Believed**: docs/parity/effects.md, beams).
   */
  private void aimAtTarget(EffectRun run, EntityFrame entity) {
    for (EntityFrame other : known.values()) {
      if (other.side() != entity.side() && other.x() == entity.targetX() && other.y() == entity.targetY()) {
        run.aimAt(other, other.x(), other.y(), lifts.applyAsInt(other));
        return;
      }
    }
    run.aimAt(null, entity.targetX(), entity.targetY(), 0);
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

  private EffectRun start(
      String name, EntityFrame owner, EntityFrame at, float x, float y, float dx, float dy, Options options) {
    return start(name, owner, at, x, y, dx, dy, 1f, options);
  }

  /**
   * Starts an effect: its side's version is its owner's, and it is placed at, and kept to, another
   * entity. Its spawn's angle is the field direction given, (0, 0) for none, on this view's screen.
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
    EffectRun run =
        new EffectRun(
            table, clips, looks, seed(name, owner.id(), x, y), row, blue, scale, dx, dy, bottomSide, options, owner.id(),
            owner.side(), at, x, y, lifts.applyAsInt(at));
    runs.add(run);
    firedThisTick++;
    return run;
  }

  /** Apart from the battle's source, from which nothing here ever draws: W-13's trace-seeded stream. */
  private SplittableRandom seed(String name, int ownerId, float x, float y) {
    long seed = 17L;
    seed = 31 * seed + name.hashCode();
    seed = 31 * seed + ownerId;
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
