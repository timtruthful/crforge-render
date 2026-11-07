package crforgerender.effects;

import crforgerender.effects.EffectTable.Emitter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.SplittableRandom;

/** One emitter of a running effect: spawns particles while it lives, and ends when none remain. */
final class EmitterRun {

  private static final int MOST_LIVE = 100;

  /** The emitter it plays: the other side's version after a flip of the view. */
  Emitter emitter;

  private final SplittableRandom random;

  private final float scale;

  private final int life;

  private final int limit;

  private int age;

  private int waitMs;

  private int spawned;

  private boolean stopped;

  final List<Particle> particles = new ArrayList<>();

  EmitterRun(Emitter emitter, SplittableRandom random, float scale) {
    this.emitter = emitter;
    this.random = random;
    this.scale = scale;
    int minLife = Math.max(emitter.get("MinLife"), 1);
    life = minLife + Particle.draw(random, emitter.get("MaxLife") - minLife);
    limit = Math.min(emitter.get("ParticleCount"), MOST_LIVE);
  }

  float scale() {
    return scale;
  }

  /** Stops spawning: what lives lives out its life. */
  void stop() {
    stopped = true;
  }

  /**
   * Advances by a tick's time, spawning at the position and height it now has, in game units.
   *
   * @param parentAngle the angle on screen added to each new particle's own
   * @param field whether that angle is a direction on the field
   */
  void step(int ms, float x, float y, int lift, float parentAngle, boolean field) {
    for (Iterator<Particle> each = particles.iterator(); each.hasNext(); ) {
      if (each.next().step(ms)) {
        each.remove();
      }
    }
    spawn(x, y, lift, parentAngle, field);
    age += ms;
    waitMs -= ms;
  }

  private void spawn(float x, float y, int lift, float parentAngle, boolean field) {
    if (stopped || age >= life || emitter.clips().isEmpty()) {
      return;
    }
    int minInterval = emitter.get("ParticleMinInterval");
    int range = emitter.get("ParticleMaxInterval") - minInterval;
    while (waitMs <= 0 && particles.size() < limit) {
      particles.add(new Particle(emitter, random, spawned, scale, parentAngle, field, x, y, lift));
      spawned++;
      waitMs += minInterval + Particle.draw(random, range);
    }
  }

  boolean finished() {
    return particles.isEmpty() && (stopped || age >= life);
  }
}
