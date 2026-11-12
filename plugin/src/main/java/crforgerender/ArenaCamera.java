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
 * @param middle the battle's {@code y} at the middle of the view
 * @param viewWidth the view's width in pixels
 * @param viewHeight the view's height in pixels
 * @param bottomSide the side at the view's bottom; side 1's view is half a turn from side 0's
 */
record ArenaCamera(
    int arenaWidth,
    int arenaHeight,
    float halfWidth,
    float halfLength,
    float middle,
    int viewWidth,
    int viewHeight,
    int bottomSide) {

  /**
   * Art units per game unit, across and along the arena: the client's battle layer, 15 and 12 of its
   * units for every 500 game units (16.402.20, read; docs/findings/hud.md, replay framing). The
   * ground's clip sits in that layer at scale 1 and a unit's at its row's {@code Scale}, so a clip
   * unit is an art unit (docs/findings/arena-towers.md, unit art scale). The ground's 18 by 32 grid,
   * fitted by eye on {@code goblin_bgr}, gave 0.0298 and 0.024125, within 1 percent of these.
   */
  static final float ART_PER_UNIT_X = 15f / 500;

  static final float ART_PER_UNIT_Y = 12f / 500;

  /**
   * The camera for a view. With no location the arena fills the view. A location's is framed as the
   * client frames a replay (16.402.20, read): the view's height shows {@code framing.height()} art
   * units, starting {@code framing.offset()} of them above the arena's far edge, and across the
   * arena stays centred with as many art units a pixel as along (docs/findings/hud.md, replay
   * framing).
   *
   * @param framing the replay's framing when a location's art is drawn, or null for none
   */
  static ArenaCamera of(
      HudData.ReplayFraming framing, int arenaWidth, int arenaHeight, int viewWidth, int viewHeight, int bottomSide) {
    if (framing == null) {
      float half = arenaHeight / 2f;
      return new ArenaCamera(
          arenaWidth, arenaHeight, arenaWidth / 2f, half, half, viewWidth, viewHeight, bottomSide);
    }
    float artPerPixel = (float) framing.height() / viewHeight;
    float halfWidth = viewWidth * artPerPixel / ART_PER_UNIT_X / 2;
    float halfLength = framing.height() / ART_PER_UNIT_Y / 2;
    float beyond = framing.offset() / ART_PER_UNIT_Y;
    // The far edge is at the top of the view: y = arenaHeight for side 0, y = 0 for side 1.
    float middle = bottomSide == 0 ? arenaHeight + beyond - halfLength : halfLength - beyond;
    return new ArenaCamera(
        arenaWidth, arenaHeight, halfWidth, halfLength, middle, viewWidth, viewHeight, bottomSide);
  }

  /** The battle's {@code x} at the view's left edge with side 0 at the bottom. */
  float left() {
    return arenaWidth / 2f - halfWidth;
  }

  /** The battle's {@code x} at the view's right edge with side 0 at the bottom. */
  float right() {
    return arenaWidth / 2f + halfWidth;
  }

  /**
   * The least {@code y} the view shows: at its bottom edge with side 0 at the bottom, at its top
   * with side 1.
   */
  float near() {
    return middle - halfLength;
  }

  /** The greatest {@code y} the view shows. */
  float far() {
    return middle + halfLength;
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
