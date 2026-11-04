package crforgerender;

/**
 * Which of a unit's directional clips it shows, and whether mirrored, by the client's rule (W-05,
 * docs/findings/event-emission.md, "Direction selection"). It keeps the history the rule needs: the
 * mirror at straight up and down, and the limit on how often a direction changes.
 */
final class Facing {

  /** A changed direction waits this long after the last change: the client's 0.5 s, in ticks. */
  static final int CHANGE_LIMIT_TICKS = 10;

  private final int directions;

  /** The clip index shown, or -1 until a first heading. */
  private int clip = -1;

  private boolean mirrored;

  private int lastChangeTick;

  Facing(int directions) {
    this.directions = directions;
  }

  /** Starts on a clip before any heading: the side's forward view. */
  void start(int startClip, int tick) {
    clip = startClip;
    lastChangeTick = tick - CHANGE_LIMIT_TICKS;
  }

  /**
   * Takes a tick's heading.
   *
   * @param headingX the heading along the arena's width
   * @param headingY the heading along the arena's length
   * @param bottomSide the side at the bottom of the view
   * @param tick the tick
   */
  void update(int headingX, int headingY, int bottomSide, int tick) {
    if (headingX == 0 && headingY == 0) {
      return;
    }
    if (clip >= 0 && tick - lastChangeTick < CHANGE_LIMIT_TICKS) {
      return;
    }
    int bucket = bucket(angle(headingX, headingY, bottomSide), directions);
    int wanted;
    boolean wantedMirror = mirrored;
    if (bucket == directions || bucket == directions - 1) {
      wanted = directions - 1;
    } else if (bucket == 0 || bucket == 2 * directions - 1) {
      wanted = 0;
    } else if (bucket < directions) {
      wanted = bucket;
      wantedMirror = false;
    } else {
      wanted = directions - 1 - bucket % directions;
      wantedMirror = true;
    }
    if (wanted != clip || wantedMirror != mirrored) {
      clip = wanted;
      mirrored = wantedMirror;
      lastChangeTick = tick;
    }
  }

  /** The clip index, from 0: the export's digit less one. */
  int clip() {
    return clip;
  }

  boolean mirrored() {
    return mirrored;
  }

  /**
   * The rule's angle: 0 straight up on screen, 90 right, 180 straight down, 270 left. The rule's
   * unmirrored half is the half the art faces, and the Archer's art faces right, so the angle runs
   * clockwise on screen. The client adds 270 or 450 degrees by a test not read; which goes with
   * which view is inferred (Believed) from the one assignment that gives this in both views.
   */
  static double angle(int headingX, int headingY, int bottomSide) {
    // StrictMath: the same bits on any machine, as the same trace must show the same thing.
    double logic = StrictMath.toDegrees(StrictMath.atan2(headingY, headingX));
    return (bottomSide == 0 ? 450 : 270) - logic;
  }

  /** The rule's bucket: {@code (2N * (a mod 360) / 360) mod 2N}. */
  static int bucket(double angle, int directions) {
    double wrapped = angle % 360;
    if (wrapped < 0) {
      wrapped += 360;
    }
    return (int) (2 * directions * wrapped / 360) % (2 * directions);
  }
}
