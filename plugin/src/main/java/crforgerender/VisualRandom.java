package crforgerender;

import java.util.SplittableRandom;

/**
 * The trace-seeded stream for what the client chooses at random (W-13): each entity has its own,
 * seeded from what the trace says about it when it first appears. It is apart from the battle's
 * random source, from which nothing here ever draws, so the same trace shows the same variety and
 * the battle cannot notice. It does not reproduce the client's own choices, which come from a
 * generator shared by all it does (docs/parity/README.md, visual-random).
 */
final class VisualRandom {

  private VisualRandom() {
    // Utility class
  }

  static SplittableRandom of(int id, String name, int firstTick, int x, int y) {
    long seed = 17L;
    seed = 31 * seed + id;
    seed = 31 * seed + name.hashCode();
    seed = 31 * seed + firstTick;
    seed = 31 * seed + x;
    seed = 31 * seed + y;
    return new SplittableRandom(seed);
  }
}
