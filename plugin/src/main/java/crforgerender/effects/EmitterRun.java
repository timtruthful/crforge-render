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
    // The client's cap on live particles: none without a ParticleCount. On its lowest device tier it
    // would take a quarter, at least one, unless NoLowEndOptimization: that tier is not drawn here.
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
    if (!stopped && age < life && !emitter.clips().isEmpty()) {
      spawn(ms, x, y, lift, parentAngle, field);
    }
    age += ms;
  }

  /**
   * The client's spawn rule (16.402.20): a tick either counts the wait down or spawns, never both. A
   * spawn whose wait has run over steps its new particle by the time over, and spawns again while the
   * next wait is still over and there is room. With no room, the wait starts again from nothing.
   */
  private void spawn(int ms, float x, float y, int lift, float parentAngle, boolean field) {
    if (waitMs >= 1) {
      waitMs -= ms;
      return;
    }
    if (particles.size() >= limit) {
      waitMs = 0;
      return;
    }
    int minInterval = emitter.get("ParticleMinInterval");
    int range = emitter.get("ParticleMaxInterval") - minInterval;
    do {
      Particle particle = new Particle(emitter, random, spawned, limit, scale, parentAngle, field, x, y, lift);
      particle.catchUp(-waitMs);
      particles.add(particle);
      spawned++;
      waitMs += minInterval + Particle.draw(random, range);
    } while (particles.size() < limit && waitMs <= 0);
  }

  boolean finished() {
    return particles.isEmpty() && (stopped || age >= life);
  }
}
