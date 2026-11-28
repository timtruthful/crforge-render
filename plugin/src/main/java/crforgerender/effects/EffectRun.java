package crforgerender.effects;

import crforgerender.effects.EffectTable.Effect;
import crforgerender.effects.EffectTable.Emitter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.SplittableRandom;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;

/**
 * One effect playing, by the client's playback (W-16): an integer clock, components started once it
 * reaches their time, in list order, and an end that depends on Loop and ForcedLength.
 */
final class EffectRun {

  /** A clip playing as one component: its place in its effect's list, and the part it started as. */
  private static final class Clip {
    final int index;

    final EffectTable.Part own;

    final float scale;

    int age;

    Clip(int index, EffectTable.Part own, float scale) {
      this.index = index;
      this.own = own;
      this.scale = scale;
    }
  }

  /** An emitter playing as one component: its place in its effect's list, and the part it started as. */
  private record Emitting(EmitterRun run, int index, EffectTable.Part own) {}

  /** A nested effect playing as one component: its place in its effect's list, and the part it started as. */
  private record Nesting(EffectRun run, int index, EffectTable.Part own) {}

  private final EffectTable table;

  private final ClipFacts clips;

  /** Where its filter components play: on the unit it is placed at. */
  private final Looks looks;

  private final SplittableRandom random;

  /** The effect as named: its side's version for the view is what plays. */
  private Effect named;

  private boolean blue;

  private Effect effect;

  private final float scale;

  /** The direction on the field its spawn gave, (0, 0) for none. */
  private final float towardX;

  private final float towardY;

  /**
   * The view it started in: its angles are taken on that view's screen, and particles sent along a
   * direction on the field keep to it, so that after a flip they turn with the field.
   */
  private final int view;

  /** Its spawn's angle on that screen. */
  private final float angle;

  private final Options options;

  final int ownerId;

  private final int side;

  /**
   * The entity it is placed at, as last told: it keeps to it if it follows. A hit's victim, not its
   * attacker. Null for one placed at a point with no entity: a card play's spell effect.
   */
  private EntityFrame at;

  private final List<Clip> playing = new ArrayList<>();

  private final List<Emitting> emitting = new ArrayList<>();

  private final List<Nesting> nested = new ArrayList<>();

  /** Its filter components playing on the unit it is placed at. */
  private final List<Looks.Running> filtering = new ArrayList<>();

  /**
   * What its beams reach to (docs/findings/effects-colour.md): an entity, as last told, or a point if
   * none; null for neither.
   */
  private EntityFrame target;

  private float targetX;

  private float targetY;

  private int targetLift;

  private boolean aimed;

  private int elapsed;

  private int next;

  private boolean stopped;

  private float x;

  private float y;

  private float lastX;

  private float lastY;

  /** How far above the ground what it keeps to shows, in game units. */
  private int lift;

  /**
   * What differs by how an effect was started.
   *
   * @param emittersOnly whether its clips are drawn elsewhere: an area effect's by its row
   * @param skipRuins whether its lasting particles are drawn elsewhere: a tower's by the arena
   * @param attached whether it keeps to its owner whatever its row says: the client spawns trails,
   *     units' and buffs' lasting effects attached
   * @param loop whether it loops whatever its row says: a buff's LoopContinuousEffect
   * @param lift how far above its owner it shows, in game units
   */
  record Options(boolean emittersOnly, boolean skipRuins, boolean attached, boolean loop, int lift) {
    static final Options NONE = new Options(false, false, false, false, 0);

    static final Options ATTACHED = new Options(false, false, true, false, 0);

    /** What a nested effect takes: all but the loop, as it inherits only position and scale (W-16). */
    Options nested() {
      return new Options(emittersOnly, skipRuins, attached, false, lift);
    }
  }

  EffectRun(
      EffectTable table,
      ClipFacts clips,
      Looks looks,
      SplittableRandom random,
      Effect named,
      boolean blue,
      float scale,
      float towardX,
      float towardY,
      int view,
      Options options,
      int ownerId,
      int side,
      EntityFrame at,
      float x,
      float y,
      int lift) {
    this.table = table;
    this.clips = clips;
    this.looks = looks;
    this.random = random;
    this.named = named;
    this.blue = blue;
    effect = side(named);
    this.scale = scale * effect.scalePercent() / 100f;
    this.towardX = towardX;
    this.towardY = towardY;
    this.view = view;
    angle = screenAngle(towardX, towardY, view);
    this.options = options;
    this.ownerId = ownerId;
    this.side = side;
    this.at = at;
    this.x = x;
    this.y = y;
    lastX = x;
    lastY = y;
    this.lift = lift;
    start();
  }

  /**
   * Gives it a target: its beams turn to it, and stretch to reach it. It is kept to the entity as it is
   * told; a nested effect takes its parent's.
   *
   * @param entity the entity, or null for a point alone
   * @param x where along the arena's width
   * @param y where along its length
   * @param lift how far above the ground it shows
   */
  void aimAt(EntityFrame entity, float x, float y, int lift) {
    target = entity;
    targetX = x;
    targetY = y;
    targetLift = lift;
    aimed = true;
    nested.forEach(one -> one.run().aimAt(entity, x, y, lift));
  }

  /** The id of the entity its beams reach to, or -1 for none. */
  int targetId() {
    return target == null ? -1 : target.id();
  }

  /**
   * Keeps its target to the entity as told this tick.
   *
   * @param entity the target this tick, or null for not told: it keeps where it was last
   * @param lift how far above the ground that shows
   */
  void followTarget(EntityFrame entity, int lift) {
    if (entity != null && aimed) {
      target = entity;
      targetX = entity.x();
      targetY = entity.y();
      targetLift = lift;
    }
    nested.forEach(one -> one.run().followTarget(entity, lift));
  }

  /** Its own clock, in milliseconds. */
  int elapsedMs() {
    return elapsed;
  }

  /** The id of the entity it is placed at, or {@link Effects#NO_OWNER} for a point. */
  int followId() {
    return at == null ? Effects.NO_OWNER : at.id();
  }

  /** A direction on the field as an angle on a view's screen, in degrees clockwise from +x: 0 for none. */
  static float screenAngle(float dx, float dy, int view) {
    if (dx == 0 && dy == 0) {
      return 0;
    }
    double screenX = view == 0 ? dx : -dx;
    double screenY = view == 0 ? -dy : dy;
    return (float) StrictMath.toDegrees(StrictMath.atan2(screenY, screenX));
  }

  /** Stops it: no more starts, its clips go, and its particles live out their lives. */
  void stop() {
    stopped = true;
    playing.clear();
    emitting.forEach(one -> one.run().stop());
    nested.forEach(one -> one.run().stop());
    filtering.forEach(Looks.Running::stop);
    filtering.clear();
  }

  /**
   * Starts a tick: where it is becomes where it was, and it takes the place of what it keeps to, if
   * it follows it and that is still told.
   *
   * @param at what it keeps to this tick, or null for nothing told
   * @param atLift how far above the ground that shows
   */
  void follow(EntityFrame at, int atLift) {
    lastX = x;
    lastY = y;
    if (at != null) {
      this.at = at;
      if (effect.follow() || options.attached()) {
        x = at.x();
        y = at.y();
        lift = atLift;
      }
    }
    nested.forEach(one -> one.run().follow(at, atLift));
  }

  /**
   * Takes a change of view: it goes on in its side's version for the new view, its clocks held. A
   * component takes the part at its place in that version's list, a nested effect the effect named
   * there, or keeps its own where the part there is of another kind.
   */
  void flipView(int bottomSide) {
    blue = side == bottomSide;
    effect = side(named);
    for (Emitting one : emitting) {
      Emitter playing = side(table.emitter(part(one.index(), one.own()).emitter()));
      if (playing != null) {
        one.run().emitter = playing;
      }
    }
    for (Nesting one : nested) {
      Effect child = table.effect(part(one.index(), one.own()).effect());
      if (child != null) {
        one.run().named = child;
      }
      one.run().flipView(bottomSide);
    }
  }

  /** Advances by a tick's time. */
  void step(int ms) {
    elapsed += ms;
    for (Iterator<Clip> each = playing.iterator(); each.hasNext(); ) {
      Clip clip = each.next();
      clip.age += ms;
      if (!loops() && clip.age >= duration(part(clip.index, clip.own))) {
        each.remove();
      }
    }
    for (Iterator<Emitting> each = emitting.iterator(); each.hasNext(); ) {
      EmitterRun run = each.next().run();
      emit(run, ms);
      if (run.finished()) {
        each.remove();
      }
    }
    for (Iterator<Nesting> each = nested.iterator(); each.hasNext(); ) {
      EffectRun run = each.next().run();
      run.step(ms);
      if (run.finished()) {
        each.remove();
      }
    }
    // A filter steps with the unit's looks; it is gone here once it ended there.
    filtering.removeIf(running -> running.done);
    if (effect.forcedMs() > 0 && elapsed >= effect.forcedMs()) {
      playing.clear();
      filtering.forEach(Looks.Running::stop);
      filtering.clear();
      if (loops() && !stopped) {
        elapsed = 0;
        next = 0;
        emitting.forEach(one -> one.run().stop());
        nested.forEach(one -> one.run().stop());
      } else {
        stopped = true;
        emitting.clear();
        nested.clear();
      }
    }
    start();
  }

  /**
   * Steps an emitter. Its new particles are sent at their own angle plus the spawn's, and plus the
   * facing of what it is placed at only for a row with ParticleAngleRelativeToParent: a
   * projectile's flight, or a unit's heading (16.402.20's particle spawn).
   */
  private void emit(EmitterRun run, int ms) {
    boolean relative = run.emitter.is("ParticleAngleRelativeToParent");
    // At a point with no entity there is no facing to add.
    boolean faces = relative && at != null;
    boolean flies = at != null && at.kind() == EntityKind.PROJECTILE;
    float facingX = !faces ? 0 : flies ? at.aimX() - at.x() : at.headingX();
    float facingY = !faces ? 0 : flies ? at.aimY() - at.y() : at.headingY();
    boolean field = towardX != 0 || towardY != 0 || facingX != 0 || facingY != 0;
    run.step(ms, x, y, lift, angle + screenAngle(facingX, facingY, view), field);
  }

  private int duration(EffectTable.Part part) {
    int fps = clips.fps(part.sc(), part.export());
    int frames = clips.frames(part.sc(), part.export());
    return fps == 0 ? 1 : frames * 1000 / fps;
  }

  /** A component's part in the version playing: the one at its place, if of its kind, or its own. */
  private EffectTable.Part part(int index, EffectTable.Part own) {
    List<EffectTable.Part> parts = effect.parts();
    if (index < parts.size()) {
      EffectTable.Part there = parts.get(index);
      if ((there.export() == null) == (own.export() == null) && (there.emitter() == null) == (own.emitter() == null)) {
        return there;
      }
    }
    return own;
  }

  private void start() {
    if (stopped) {
      return;
    }
    List<EffectTable.Part> parts = effect.parts();
    while (next < parts.size() && elapsed >= parts.get(next).timeMs()) {
      startPart(next, parts.get(next));
      next++;
    }
  }

  private void startPart(int index, EffectTable.Part part) {
    float partScale = scale * part.scalePercent() / 100f;
    if (part.export() != null) {
      if (!options.emittersOnly()) {
        playing.add(new Clip(index, part, partScale));
      }
    } else if (part.emitter() != null) {
      Emitter emitter = side(table.emitter(part.emitter()));
      if (emitter != null && !(options.skipRuins() && emitter.ruin())) {
        EmitterRun run = new EmitterRun(emitter, random.split(), partScale);
        emit(run, 0);
        emitting.add(new Emitting(run, index, part));
      }
    } else if (part.effect() != null) {
      Effect child = table.effect(part.effect());
      if (child != null) {
        EffectRun run =
            new EffectRun(
                table, clips, looks, random.split(), child, blue, partScale, towardX, towardY, view, options.nested(),
                ownerId, side, at, x, y, lift);
        run.lastX = lastX;
        run.lastY = lastY;
        if (aimed) {
          run.aimAt(target, targetX, targetY, targetLift);
        }
        nested.add(new Nesting(run, index, part));
      }
    } else if (part.filter() != null && looks != null && at != null) {
      // A filter recolours the unit the effect is on, looping as its effect does (16.402.20's
      // component start). An effect at no unit has nothing to recolour.
      Looks.Running running = looks.start(at.id(), table.filter(part.filter()), loops());
      if (running != null) {
        filtering.add(running);
      }
    }
  }

  private Effect side(Effect row) {
    if (blue || row.enemy() == null) {
      return row;
    }
    Effect enemy = table.effect(row.enemy());
    return enemy == null ? row : enemy;
  }

  private Emitter side(Emitter row) {
    if (row == null || blue || row.enemy() == null) {
      return row;
    }
    Emitter enemy = table.emitter(row.enemy());
    return enemy == null ? row : enemy;
  }

  private boolean loops() {
    return effect.loop() || options.loop();
  }

  /**
   * Whether nothing is left: a loop not stopped that restarts never is, and another loop is once
   * nothing it started shows, as a looping clip never ends.
   */
  boolean finished() {
    if (loops() && !stopped && effect.forcedMs() > 0) {
      return false;
    }
    boolean started = stopped || next >= effect.parts().size();
    return started && playing.isEmpty() && emitting.isEmpty() && nested.isEmpty() && filtering.isEmpty();
  }

  /** What it shows between the last two ticks, in the order it started them. */
  void parts(float share, int bottomSide, List<Part> out) {
    float atX = lastX + (x - lastX) * share;
    float atY = lastY + (y - lastY) * share;
    for (Clip clip : playing) {
      out.add(clipPart(clip, atX, atY, bottomSide));
    }
    for (Emitting one : emitting) {
      EmitterRun run = one.run();
      boolean follows = run.emitter.is("ParticlesFollowParent");
      String layer = part(one.index(), one.own()).layer();
      for (Particle particle : run.particles) {
        // Scene units have y down the screen, and the arena's y runs up in side 0's view.
        int screen = particle.field ? view : bottomSide;
        boolean turned = screen != bottomSide;
        float across = screen == 0 ? Particle.GAME_UNITS : -Particle.GAME_UNITS;
        float px = particle.lastX + (particle.x - particle.lastX) * share;
        float py = particle.lastY + (particle.y - particle.lastY) * share;
        float pz = particle.lastZ + (particle.z - particle.lastZ) * share;
        float baseX = follows ? atX : particle.baseX;
        float baseY = follows ? atY : particle.baseY;
        int baseLift = follows ? lift : particle.baseLift;
        int raised = baseLift + (int) (pz * Particle.GAME_UNITS / 2f) + options.lift();
        EffectTable.Clip art = particle.art(run.emitter);
        out.add(
            new Part(
                ownerId, side, effect.name(), art.sc(), art.export(), particle.frame(clips, art),
                baseX + px * across, baseY - py * across, raised, particle.scale(run.scale()), particle.angle(turned),
                particle.ageMs(), particle.alpha(), layer, null));
      }
    }
    for (Nesting one : nested) {
      one.run().parts(share, bottomSide, out);
    }
  }

  private Part clipPart(Clip clip, float atX, float atY, int bottomSide) {
    EffectTable.Part part = part(clip.index, clip.own);
    int frames = clips.frames(part.sc(), part.export());
    int fps = clips.fps(part.sc(), part.export());
    int frame = (int) ((long) clip.age * fps / 1000);
    frame = loops() ? frame % frames : Math.min(frame, frames - 1);
    int raised = lift + options.lift();
    if (part.flashWidth() != 0 && aimed) {
      return beam(part, frame, atX, atY, raised, clip.age, bottomSide);
    }
    return new Part(
        ownerId, side, effect.name(), part.sc(), part.export(), frame, atX, atY, raised, clip.scale, 0,
        clip.age, 1f, part.layer(), null);
  }

  /**
   * A beam (16.402.20's clip component with a FlashWidth and a target): its matrix is replaced by a
   * turn to the target and, for a positive width, a stretch along its x of the distance over the width,
   * both on screen. Its own scales are not kept, as the client's matrix replaces them. The way to the
   * target is handed to the painter, which knows how many game units a clip unit covers each way.
   */
  private Part beam(EffectTable.Part part, int frame, float atX, float atY, int raised, int age, int bottomSide) {
    float across = bottomSide == 0 ? 1 : -1;
    // Adding 0 makes a negative zero positive, so that a scene's text does not hang on its sign.
    float screenX = (targetX - atX) * across + 0f;
    // Scene y runs down the screen; lift raises a point up it.
    float screenY = -(targetY - atY) * across - (targetLift - raised) + 0f;
    return new Part(
        ownerId, side, effect.name(), part.sc(), part.export(), frame, atX, atY, raised, 1f, 0, age, 1f,
        part.layer(), new Reach(screenX, screenY, part.flashWidth()));
  }
}
