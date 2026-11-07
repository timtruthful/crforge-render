package crforgerender;

/**
 * How a projectile shows in flight: the client's per-frame update, read on 16.402.20
 * (docs/findings/projectile-pose.md). Heights and speeds are in game units, a height's change per
 * tick. Pure functions of what the battle told, so a scene's text can hold them.
 */
final class ProjectilePose {

  /** The client's world units are 500 game units (x and y are stored that way). */
  private static final double WORLD_PER_GAME_UNIT = 0.002;

  /** A row with a turn the client has not worked out yet, shown as the client's start value. */
  static final float NO_HEADING = -1f;

  private ProjectilePose() {}

  /** The turn of a vector of the arena on screen, in degrees clockwise from the clip's +x. */
  static float screenDegrees(int dx, int dy, int bottomSide) {
    // Screen y runs down, and the arena's y up in side 0's view.
    double screenX = bottomSide == 0 ? dx : -dx;
    double screenY = bottomSide == 0 ? -dy : dy;
    double degrees = StrictMath.toDegrees(StrictMath.atan2(screenY, screenX));
    return (float) (degrees < 0 ? degrees + 360 : degrees);
  }

  /** The frame of an ordinary export: its frames are the flight's slope, level in the middle. */
  static int slopeFrame(int climb, int frames) {
    double slope = StrictMath.atan(climb * WORLD_PER_GAME_UNIT);
    int frame = (int) (frames / 2.0 + slope * frames * 0.3501401);
    return frame < 1 ? 0 : Math.min(frame, frames - 1);
  }

  /**
   * The frame of a {@code use360Frames} export: its frames are a full turn of the art's pitch, one
   * side's running the other way round.
   */
  static int spinFrame(int climb, int speed, int frames, boolean blue) {
    double pitch = StrictMath.toDegrees(StrictMath.atan2(climb, Math.max(speed, 0.1)));
    int frame = (int) (frames / 360.0 * (pitch + 270)) % frames;
    return blue ? frame : frames - 1 - frame;
  }

  /** What a {@code use360Frames} export adds to its heading: its length runs along y. */
  static float spinOffset(boolean blue) {
    return blue ? 90 : 270;
  }

  /** How much bigger the art shows at a height: half as big again at most. */
  static float heightScale(float height) {
    return 1 + Math.max(0f, Math.min(0.5f, (float) (height * WORLD_PER_GAME_UNIT) * 0.02f));
  }

  /** The Bowler's ball bounces, in game units, by the distance it has rolled. */
  static float bounce(float rolled, int speed) {
    double wave = StrictMath.sin(rolled / Math.max(speed, 0.1) * 0.4);
    return (float) (StrictMath.abs(wave) / WORLD_PER_GAME_UNIT);
  }
}
