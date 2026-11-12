package crforgerender.effects;

import crforgerender.effects.EffectTable.Clip;
import crforgerender.effects.EffectTable.Emitter;
import java.util.SplittableRandom;

/**
 * One particle, stepped by the client's rule (16.402.20 libg, docs/findings/effects.md, "Particles").
 * Its position is in the client's scene units, 500 game units each, relative to where its emitter
 * stood when it spawned, with y running down the screen.
 */
final class Particle {

  /** Game units a scene unit covers: the client's placement scales logic by 0.002. */
  static final float GAME_UNITS = 500f;

  private static final int INERTIA_STEP_MS = 16;

  /**
   * The client's floor for a NoBounce row, which so never lands: every other row lands at 0. The
   * client's NoBounce accessor returns the flag negated, and the constructor sets this floor when that
   * is false (16.402.20).
   */
  private static final float NO_FLOOR = -1_000_000f;

  private static final float BOUNCE = 0.65f;

  /** The client's pixels a scene unit covers, in which ParticleStartXYAreaRadius is scaled. */
  private static final float AREA_X = 15f;

  private static final float AREA_Y = 12f;

  private final Emitter emitter;

  /** Its clip's place in its emitter's list, and the clip there. */
  private final int clipIndex;

  private final Clip clip;

  private final int life;

  private final float baseScale;

  private final float rotateSpeed;

  private final float gravity;

  private final float floor;

  private final float turn;

  /** Whether its direction is one on the field, so that it keeps to the field over a flip of the view. */
  final boolean field;

  private float dirX;

  private float dirY;

  private float speed;

  private float velocityZ;

  float x;

  float y;

  float z;

  private float startZ;

  float lastX;

  float lastY;

  float lastZ;

  private int flightMs;

  private int age;

  private int carry;

  private float rotated;

  /** Where its emitter stood at its spawn, and how far above the ground, in game units. */
  final float baseX;

  final float baseY;

  final int baseLift;

  Particle(
      Emitter emitter,
      SplittableRandom random,
      int index,
      int count,
      float scale,
      float parentAngle,
      boolean field,
      float baseX,
      float baseY,
      int baseLift) {
    this.emitter = emitter;
    this.field = field;
    this.baseX = baseX;
    this.baseY = baseY;
    this.baseLift = baseLift;
    clipIndex = draw(random, emitter.clips().size());
    clip = emitter.clips().get(clipIndex);
    float angle = angle(emitter, random, index, count) + parentAngle;
    turn = emitter.is("RotateToDirection") ? angle : 0;
    double radians = StrictMath.toRadians(angle);
    float cos = (float) StrictMath.cos(radians);
    float sin = (float) StrictMath.sin(radians);
    int minSpeed = emitter.get("ParticleMinSpeed");
    speed = (int) (minSpeed + draw(random, emitter.get("ParticleMaxSpeed") - minSpeed) * scale);
    int minZ = emitter.get("ParticleMinVelocityZ");
    velocityZ = (minZ + draw(random, emitter.get("ParticleMaxVelocityZ") - minZ)) * 0.1f;
    gravity = emitter.get("ParticleGravity") * 0.0001f;
    int minRadius = emitter.get("ParticleMinRadius");
    float radius = (minRadius + draw(random, emitter.get("ParticleMaxRadius") - minRadius)) / 2f;
    float startX = emitter.get("ParticleStartX") * 0.1f;
    float startY = 0;
    int area = emitter.get("ParticleStartXYAreaRadius");
    if (area > 0 && emitter.get("AngularSpeed") < 1) {
      double around = StrictMath.toRadians(draw(random, 360));
      float reach = draw(random, area) * 0.002f;
      startX += (float) StrictMath.sin(around) * AREA_X * reach;
      startY -= (float) StrictMath.cos(around) * AREA_Y * reach;
    }
    x = startX + radius * cos;
    y = startY + radius * sin;
    z = emitter.get("ParticleStartZ") * 0.1f;
    startZ = z;
    dirX = emitter.is("InverseSpeed") ? -cos : cos;
    dirY = emitter.is("InverseSpeed") ? -sin : sin;
    floor = emitter.is("NoBounce") ? NO_FLOOR : 0;
    int random_scale = emitter.get("RandomScale");
    baseScale = 1f + (random_scale > 0 ? (draw(random, 2 * random_scale) - random_scale) * 0.01f : 0);
    int rotateMin = emitter.get("RotateMinSpeed");
    rotateSpeed = (rotateMin + (emitter.get("RotateMaxSpeed") - rotateMin) * draw(random, 100) / 100) * 0.01f;
    int minLife = emitter.get("ParticleMinLife");
    life = minLife + draw(random, emitter.get("ParticleMaxLife") - minLife);
    lastX = x;
    lastY = y;
    lastZ = z;
  }

  /** @param count its emitter's cap on live particles, over which the client spreads even angles */
  private static float angle(Emitter emitter, SplittableRandom random, int index, int count) {
    int min = emitter.get("ParticleMinAngle");
    int range = emitter.get("ParticleMaxAngle") - min;
    if (emitter.is("ParticleRandomAngle")) {
      return min + draw(random, range);
    }
    int even = Math.max(1, range);
    return min + (count == 0 ? 0 : index * even / count) % even;
  }

  /** The client's draw from a range: 0 for an empty one. */
  static int draw(SplittableRandom random, int range) {
    return range > 0 ? random.nextInt(range) : 0;
  }

  /** Advances by a tick's time. @return whether it has lived out its life */
  boolean step(int ms) {
    lastX = x;
    lastY = y;
    lastZ = z;
    return advance(ms, true);
  }

  /**
   * The client's step of a new particle by the time its emitter's wait ran over, made without its
   * emitter, so a landing in it does not bounce. It shows from where this leaves it.
   */
  void catchUp(int ms) {
    advance(ms, false);
    lastX = x;
    lastY = y;
    lastZ = z;
  }

  private boolean advance(int ms, boolean bounce) {
    if (emitter.get("Inertia") == 0) {
      return fixedStep(ms, bounce);
    }
    // The client's fixed steps for an Inertia row, with the remainder carried.
    carry += ms;
    while (carry >= INERTIA_STEP_MS) {
      if (fixedStep(INERTIA_STEP_MS, bounce)) {
        return true;
      }
      carry -= INERTIA_STEP_MS;
    }
    return false;
  }

  private boolean fixedStep(int ms, boolean bounce) {
    flightMs += ms;
    float t = Math.max(flightMs, 0);
    speed -= emitter.get("Inertia") * ms * 0.001f;
    if (speed >= 0) {
      x += speed * dirX * ms * 0.0001f;
      y += speed * dirY * ms * 0.0001f;
    } else {
      speed = 0;
    }
    float before = z;
    z = startZ + (velocityZ + gravity * (t / 2f)) * t * 0.001f;
    if (z < floor) {
      z = floor;
    }
    if (z <= floor && floor < before) {
      startZ = floor;
    }
    if (bounce && z <= floor && floor < before) {
      // The client scales the direction, not the speed: under Inertia the speed still falls from its
      // own value, so the two differ.
      flightMs = 0;
      if (emitter.is("StopOnBounce")) {
        dirX = 0;
        dirY = 0;
        velocityZ = 0;
        speed = 0;
      } else {
        dirX *= BOUNCE;
        dirY *= BOUNCE;
        velocityZ *= BOUNCE;
      }
    }
    if (Math.abs(rotateSpeed) > 0.05f) {
      rotated += rotateSpeed;
    }
    age += ms;
    return life <= age;
  }

  /** Its size at this age, as a share of the art's: emitterScale is the effect's and component's. */
  float scale(float emitterScale) {
    int start = emitter.get("StartScale");
    int end = emitter.get("EndScale");
    if (start == 0 && end == 0) {
      return baseScale * emitterScale;
    }
    float share = life == 0 ? 0 : (float) age * (end - start) / life;
    return baseScale * 0.01f * emitterScale * (share + start);
  }

  /** How opaque it is at this age. */
  float alpha() {
    int fadeIn = emitter.get("FadeInDuration");
    float alpha = age < fadeIn ? (float) age / fadeIn : 1f;
    int fadeOut = emitter.get("FadeOutDuration");
    if (fadeOut > 0) {
      int from = life - fadeOut;
      int into = age - from;
      if (into != 0 && from <= age) {
        alpha *= 1f - (float) into / fadeOut;
      }
    }
    return Math.clamp(alpha, 0f, 1f);
  }

  /** Its turn on screen: one that faces its direction turns with the field when its run's does. */
  float angle(boolean turned) {
    return turned && emitter.is("RotateToDirection") ? turn + rotated + 180 : turn + rotated;
  }

  /**
   * The clip it shows while its run plays an emitter: the one at its place in that emitter's list,
   * the other side's version after a flip of the view, or its own where that list is shorter.
   */
  Clip art(Emitter playing) {
    return clipIndex < playing.clips().size() ? playing.clips().get(clipIndex) : clip;
  }

  int ageMs() {
    return age;
  }

  /**
   * Its clip's frame: a playing clip at its own rate, and any other spread over the particle's life,
   * so that its last frame comes as it dies.
   */
  int frame(ClipFacts clips, Clip art) {
    int frames = clips.frames(art.sc(), art.export());
    int fps = clips.fps(art.sc(), art.export());
    if (emitter.is("LoopParticleClip")) {
      return (int) ((long) age * fps / 1000 % frames);
    }
    if (emitter.is("PlayParticleClipOnce")) {
      return (int) Math.min(frames - 1L, (long) age * fps / 1000);
    }
    return life == 0 ? 0 : (int) Math.min(frames - 1L, (long) age * frames / life);
  }
}
