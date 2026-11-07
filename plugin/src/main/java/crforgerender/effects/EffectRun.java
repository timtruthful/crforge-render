package crforgerender.effects;

import crforgerender.effects.EffectTable.Effect;
import crforgerender.effects.EffectTable.Emitter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.SplittableRandom;

/**
 * One effect playing, by the client's playback (W-16): an integer clock, components started once it
 * reaches their time, in list order, and an end that depends on Loop and ForcedLength.
 */
final class EffectRun {

  /** A clip playing as one component. */
  private static final class Clip {
    final EffectTable.Part part;

    final float scale;

    int age;

    Clip(EffectTable.Part part, float scale) {
      this.part = part;
      this.scale = scale;
    }
  }

  /** An emitter playing as one component. */
  private record Emitting(EmitterRun run, EffectTable.Part part) {}

  private final EffectTable table;

  private final ClipFacts clips;

  private final SplittableRandom random;

  final Effect effect;

  private final boolean blue;

  private final float scale;

  private final float angle;

  private final Options options;

  final int ownerId;

  private final int side;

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

  private int height;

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
  }

  EffectRun(
      EffectTable table,
      ClipFacts clips,
      SplittableRandom random,
      Effect effect,
      boolean blue,
      float scale,
      float angle,
      Options options,
      int ownerId,
      int side,
      float x,
      float y,
      int height) {
    this.table = table;
    this.clips = clips;
    this.random = random;
    this.effect = effect;
    this.blue = blue;
    this.scale = scale * effect.scalePercent() / 100f;
    this.angle = angle;
    this.options = options;
    this.ownerId = ownerId;
    this.side = side;
    this.x = x;
    this.y = y;
    lastX = x;
    lastY = y;
    this.height = height;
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

  /** Takes its owner's position this tick, if it follows it. */
  void follow(float ownerX, float ownerY, int ownerHeight) {
    if (effect.follow() || options.attached()) {
      x = ownerX;
      y = ownerY;
      height = ownerHeight;
    }
    nested.forEach(one -> one.follow(ownerX, ownerY, ownerHeight));
  }

  /** Advances by a tick's time. */
  void step(int ms) {
    lastX = x;
    lastY = y;
    elapsed += ms;
    for (Iterator<Clip> each = playing.iterator(); each.hasNext(); ) {
      Clip clip = each.next();
      clip.age += ms;
      if (!loops() && clip.age >= duration(clip)) {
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
      if (loops() && !stopped) {
        elapsed = 0;
        next = 0;
        playing.clear();
      } else {
        stopped = true;
        playing.clear();
        emitting.clear();
        nested.clear();
      }
    }
    start();
  }

  private int duration(Clip clip) {
    int fps = clips.fps(clip.part.sc(), clip.part.export());
    int frames = clips.frames(clip.part.sc(), clip.part.export());
    return fps == 0 ? 1 : frames * 1000 / fps;
  }

  private void start() {
    if (stopped) {
      return;
    }
    List<EffectTable.Part> parts = effect.parts();
    while (next < parts.size() && elapsed >= parts.get(next).timeMs()) {
      startPart(parts.get(next));
      next++;
    }
  }

  private void startPart(EffectTable.Part part) {
    float partScale = scale * part.scalePercent() / 100f;
    if (part.export() != null) {
      if (!options.emittersOnly()) {
        playing.add(new Clip(part, partScale));
      }
    } else if (part.emitter() != null) {
      Emitter emitter = side(table.emitter(part.emitter()));
      if (emitter != null && !(options.skipRuins() && emitter.ruin())) {
        EmitterRun run = new EmitterRun(emitter, random.split(), partScale, angle);
        run.step(0, x, y);
        emitting.add(new Emitting(run, part));
      }
    } else if (part.effect() != null) {
      Effect child = table.effect(part.effect());
      if (child != null) {
        nested.add(
            new EffectRun(
                table, clips, random.split(), side(child), blue, partScale, angle, options, ownerId, side, x, y, height));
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
    for (Emitting one : emitting) {
      EmitterRun run = one.run();
      boolean follows = run.emitter.is("ParticlesFollowParent");
      // Scene units have y down the screen, and the arena's y runs up in side 0's view.
      float across = bottomSide == 0 ? Particle.GAME_UNITS : -Particle.GAME_UNITS;
      for (Particle particle : run.particles) {
        float px = particle.lastX + (particle.x - particle.lastX) * share;
        float py = particle.lastY + (particle.y - particle.lastY) * share;
        float pz = particle.lastZ + (particle.z - particle.lastZ) * share;
        float baseX = follows ? atX : particle.baseX;
        float baseY = follows ? atY : particle.baseY;
        int lift = (int) ((height + pz * Particle.GAME_UNITS) / 2f) + options.lift();
        out.add(
            new Part(
                ownerId, side, effect.name(), particle.clip.sc(), particle.clip.export(), particle.frame(clips),
                baseX + px * across, baseY - py * across, lift, particle.scale(run.scale()), particle.angle(),
                particle.ageMs(), particle.alpha(), one.part().layer()));
      }
    }
    for (EffectRun run : nested) {
      run.parts(share, bottomSide, out);
    }
  }

  private Part clipPart(Clip clip, float atX, float atY) {
    int frames = clips.frames(clip.part.sc(), clip.part.export());
    int fps = clips.fps(clip.part.sc(), clip.part.export());
    int frame = (int) ((long) clip.age * fps / 1000);
    frame = loops() ? frame % frames : Math.min(frame, frames - 1);
    return new Part(
        ownerId, side, effect.name(), clip.part.sc(), clip.part.export(), frame, atX, atY, height / 2 + options.lift(),
        clip.scale, 0, clip.age, 1f, clip.part.layer());
  }
}
