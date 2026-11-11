package crforgerender;

import org.crforge.presentation.ArenaProjection;

/**
 * The painter's camera: which part of the battle's ground a view of a given size shows, turned for
 * the side at its bottom. It is a plain orthographic camera, so the host can map a pixel back to the
 * battle position drawn there ({@link #projection()}). docs/parity/README.md, {@code camera} and
 * {@code host-input}, says what it rests on.
 *
 * @param arenaWidth the battle's width in game units; the camera centres on the arena
 * @param arenaHeight the battle's length in game units
 * @param halfWidth half the game units the view shows across
 * @param halfLength half the game units the view shows along
 * @param viewWidth the view's width in pixels
 * @param viewHeight the view's height in pixels
 * @param bottomSide the side at the view's bottom; side 1's view is half a turn from side 0's
 */
record ArenaCamera(
    int arenaWidth,
    int arenaHeight,
    float halfWidth,
    float halfLength,
    int viewWidth,
    int viewHeight,
    int bottomSide) {

  /**
   * Art units per game unit, across and along the arena: the ground's 18 by 32 grid, fitted by eye
   * on {@code goblin_bgr} (docs/parity/README.md, camera). A clip's art shows at one art unit to a
   * clip unit, as the ground's does, so the two stay in proportion.
   */
  static final float ART_PER_UNIT_X = 0.0298f;

  static final float ART_PER_UNIT_Y = 0.024125f;

  /** How much of the location the camera must show at least, in game units around the arena. */
  static final int SHOWN_WIDTH = 20000;

  static final int SHOWN_LENGTH = 36000;

  /**
   * The camera for a view. With no location the arena fills the view; a location's camera shows
   * more of it around the arena, the whole shown part fitting and the longer way of the view showing
   * more.
   *
   * @param location whether a location's art is drawn
   */
  static ArenaCamera of(
      boolean location, int arenaWidth, int arenaHeight, int viewWidth, int viewHeight, int bottomSide) {
    float halfWidth = arenaWidth / 2f;
    float halfLength = arenaHeight / 2f;
    if (location) {
      float pixelsPerArt =
          Math.min(
              viewWidth / (SHOWN_WIDTH * ART_PER_UNIT_X), viewHeight / (SHOWN_LENGTH * ART_PER_UNIT_Y));
      halfWidth = viewWidth / pixelsPerArt / ART_PER_UNIT_X / 2;
      halfLength = viewHeight / pixelsPerArt / ART_PER_UNIT_Y / 2;
    }
    return new ArenaCamera(
        arenaWidth, arenaHeight, halfWidth, halfLength, viewWidth, viewHeight, bottomSide);
  }

  /** The battle's {@code x} at the view's left edge with side 0 at the bottom. */
  float left() {
    return arenaWidth / 2f - halfWidth;
  }

  /** The battle's {@code x} at the view's right edge with side 0 at the bottom. */
  float right() {
    return arenaWidth / 2f + halfWidth;
  }

  /** The battle's {@code y} at the view's bottom edge with side 0 at the bottom. */
  float near() {
    return arenaHeight / 2f - halfLength;
  }

  /** The battle's {@code y} at the view's top edge with side 0 at the bottom. */
  float far() {
    return arenaHeight / 2f + halfLength;
  }

  /**
   * Where the camera draws the battle in its view: pixel columns from the view's left, rows from its
   * bottom, as the orthographic matrix {@link SceneRenderer} paints with places them. Side 1's view
   * runs both axes reversed.
   */
  ArenaProjection projection() {
    // On the edges the orthographic matrix is built from, so a pixel maps as it was drawn.
    float scaleX = viewWidth / (right() - left());
    float scaleY = viewHeight / (far() - near());
    if (bottomSide == 0) {
      return new ArenaProjection(-left() * scaleX, -near() * scaleY, scaleX, scaleY);
    }
    return new ArenaProjection(right() * scaleX, far() * scaleY, -scaleX, -scaleY);
  }
}
