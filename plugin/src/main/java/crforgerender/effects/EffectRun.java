package crforgerender.effects;

import crforgerender.effects.EffectTable.Effect;
import crforgerender.effects.EffectTable.Emitter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.SplittableRandom;
import org.crforge.presentation.EntityFrame;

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

  private final EffectTable table;

  private final ClipFacts clips;

  private final SplittableRandom random;

  /** The effect as named: its side's version for the view is what plays. */
  private final Effect named;

  private boolean blue;

  private Effect effect;

  private final float scale;

  private final float angle;

  /**
   * The view whose screen its angle was taken on, or -1 for an angle that is no direction on the
   * field. Its particles keep to that screen, so that after a flip they turn with the field.
   */
  private final int angleView;

  private final Options options;

  final int ownerId;

  private final int side;

  /** The entity it is placed at, and keeps to if it follows: a hit's victim, not its attacker. */
  final int followId;

  private final List<Clip> playing = new ArrayList<>();

  private final List<Emitting> emitting = new ArrayList<>();

  private final List<EffectRun> nested = new ArrayList<>();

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
   * @param attached whether it keeps to its owner whatever its row says: the client spawns trails
   *     and buffs' lasting effects attached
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
      SplittableRandom random,
      Effect named,
      boolean blue,
      float scale,
      float angle,
      int angleView,
      Options options,
      int ownerId,
      int side,
      int followId,
      float x,
      float y,
      int lift) {
    this.table = table;
    this.clips = clips;
    this.random = random;
    this.named = named;
    this.blue = blue;
    effect = side(named);
    this.scale = scale * effect.scalePercent() / 100f;
    this.angle = angle;
    this.angleView = angleView;
    this.options = options;
    this.ownerId = ownerId;
    this.side = side;
    this.followId = followId;
    this.x = x;
    this.y = y;
    lastX = x;
    lastY = y;
    this.lift = lift;
    start();
  }

  /** Its own clock, in milliseconds. */
  int elapsedMs() {
    return elapsed;
  }

  /** Stops it: no more starts, its clips go, and its particles live out their lives. */
  void stop() {
    stopped = true;
    playing.clear();
    emitting.forEach(one -> one.run().stop());
    nested.forEach(EffectRun::stop);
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
    if (at != null && (effect.follow() || options.attached())) {
      x = at.x();
      y = at.y();
      lift = atLift;
    }
    nested.forEach(one -> one.follow(at, atLift));
  }

  /**
   * Takes a change of view: it goes on in its side's version for the new view, its clocks held. A
   * component takes the part at its place in that version's list, or keeps its own where the part
   * there is of another kind.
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
    nested.forEach(one -> one.flipView(bottomSide));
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
      run.step(ms, x, y);
      if (run.finished()) {
        each.remove();
      }
    }
    for (Iterator<EffectRun> each = nested.iterator(); each.hasNext(); ) {
      EffectRun run = each.next();
      run.step(ms);
      if (run.finished()) {
        each.remove();
      }
    }
    if (effect.forcedMs() > 0 && elapsed >= effect.forcedMs()) {
      playing.clear();
      if (loops() && !stopped) {
        elapsed = 0;
        next = 0;
        emitting.forEach(one -> one.run().stop());
        nested.forEach(EffectRun::stop);
      } else {
        stopped = true;
        emitting.clear();
        nested.clear();
      }
    }
    start();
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
      if (own.export() != null ? there.export() != null : there.emitter() != null) {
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
        EmitterRun run = new EmitterRun(emitter, random.split(), partScale, angle);
        run.step(0, x, y);
        emitting.add(new Emitting(run, index, part));
      }
    } else if (part.effect() != null) {
      Effect child = table.effect(part.effect());
      if (child != null) {
        EffectRun run =
            new EffectRun(
                table, clips, random.split(), child, blue, partScale, angle, angleView, options.nested(), ownerId, side,
                followId, x, y, lift);
        run.lastX = lastX;
        run.lastY = lastY;
        nested.add(run);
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

  /** Whether nothing is left: a loop not stopped never is. */
  boolean finished() {
    if (loops() && !stopped) {
      return false;
    }
    boolean started = stopped || next >= effect.parts().size();
    return started && playing.isEmpty() && emitting.isEmpty() && nested.isEmpty();
  }

  /** What it shows between the last two ticks, in the order it started them. */
  void parts(float share, int bottomSide, List<Part> out) {
    float atX = lastX + (x - lastX) * share;
    float atY = lastY + (y - lastY) * share;
    for (Clip clip : playing) {
      out.add(clipPart(clip, atX, atY));
    }
    // Scene units have y down the screen, and the arena's y runs up in side 0's view.
    int screen = angleView < 0 ? bottomSide : angleView;
    boolean turned = screen != bottomSide;
    float across = screen == 0 ? Particle.GAME_UNITS : -Particle.GAME_UNITS;
    for (Emitting one : emitting) {
      EmitterRun run = one.run();
      boolean follows = run.emitter.is("ParticlesFollowParent");
      String layer = part(one.index(), one.own()).layer();
      for (Particle particle : run.particles) {
        float px = particle.lastX + (particle.x - particle.lastX) * share;
        float py = particle.lastY + (particle.y - particle.lastY) * share;
        float pz = particle.lastZ + (particle.z - particle.lastZ) * share;
        float baseX = follows ? atX : particle.baseX;
        float baseY = follows ? atY : particle.baseY;
        int raised = lift + (int) (pz * Particle.GAME_UNITS / 2f) + options.lift();
        EffectTable.Clip art = particle.art(run.emitter);
        out.add(
            new Part(
                ownerId, side, effect.name(), art.sc(), art.export(), particle.frame(clips, art),
                baseX + px * across, baseY - py * across, raised, particle.scale(run.scale()), particle.angle(turned),
                particle.ageMs(), particle.alpha(), layer));
      }
    }
    for (EffectRun run : nested) {
      run.parts(share, bottomSide, out);
    }
  }

  private Part clipPart(Clip clip, float atX, float atY) {
    EffectTable.Part part = part(clip.index, clip.own);
    int frames = clips.frames(part.sc(), part.export());
    int fps = clips.fps(part.sc(), part.export());
    int frame = (int) ((long) clip.age * fps / 1000);
    frame = loops() ? frame % frames : Math.min(frame, frames - 1);
    return new Part(
        ownerId, side, effect.name(), part.sc(), part.export(), frame, atX, atY, lift + options.lift(), clip.scale, 0,
        clip.age, 1f, part.layer());
  }
}
