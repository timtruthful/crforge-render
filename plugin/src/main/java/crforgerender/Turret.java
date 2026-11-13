package crforgerender;

/**
 * How the client poses a {@code turret} child: its frame, its mirror and how far a shot pushes it back.
 * Read on client 16.402.20 ({@code FUN_009455cc}, docs/findings/aim-angles.md, "The turret's rule"),
 * so approximated against this build's art and tables.
 */
final class Turret {

  /** The client's degrees-to-radians factor, the binary's float. */
  private static final float RADIANS_PER_DEGREE = 0.017453294f;

  /** The timer the client's graphics set-up starts the push from, in seconds. */
  static final float START_SECONDS = 100f;

  private Turret() {}

  /**
   * The facing angle the client poses by: whole degrees from 0 to 359, 0 straight up on screen and
   * 90 right, as {@link Facing#angle} turns a heading in game units for a view. The client's table
   * atan rounds by its own table; this takes the floor (approximated).
   */
  static int angle(int headingX, int headingY, int bottomSide) {
    return Math.floorMod((int) Math.floor(Facing.angle(headingX, headingY, bottomSide)), 360);
  }

  /**
   * The step the client works the frame from: {@code (4n − 4) × angle / 360}, in whole steps, for a
   * turret clip of {@code frames} frames.
   */
  private static int step(int angle, int frames) {
    return (4 * frames - 4) * angle / 360;
  }

  /**
   * Whether the turret is shown mirrored: not where the step is at most half of {@code 4n − 4}, nor
   * where it is {@code 4n − 5} or more; otherwise it is.
   */
  static boolean mirrored(int angle, int frames) {
    int k = step(angle, frames);
    return !(k <= (4 * frames - 4) >> 1 || k >= 4 * frames - 5);
  }

  /**
   * The turret's frame: {@code (k + 1) / 2}, with {@code k} the step, or {@code 4n − 5 − k} where it
   * is mirrored, and 0 where that reaches the clip's frame count.
   */
  static int frame(int angle, int frames) {
    int k = step(angle, frames);
    if (mirrored(angle, frames)) {
      k = 4 * frames - 5 - k;
    }
    int frame = (k + 1) >> 1;
    return frame < frames ? frame : 0;
  }

  /**
   * How far the turret is pushed, in its parent clip's units: {@code r / (r × t + 1)}, with {@code r}
   * the row's TurretMovement and {@code t} the seconds since its last shot.
   */
  static float push(int movement, float seconds) {
    return movement / (movement * seconds + 1f);
  }

  /** The push across the clip, x right: {@code −sin(angle)} times the push. */
  static float pushX(int angle, float push) {
    return -(float) StrictMath.sin(angle * RADIANS_PER_DEGREE) * push;
  }

  /** The push down the clip, y down: {@code cos(angle)} times the push, so away from where it aims. */
  static float pushY(int angle, float push) {
    return (float) StrictMath.cos(angle * RADIANS_PER_DEGREE) * push;
  }
}
