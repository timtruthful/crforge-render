package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import org.crforge.presentation.ArenaProjection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ArenaCameraTest {

  private static final int WIDTH = 18000;

  private static final int LENGTH = 32000;

  /** client_globals' REPLAY_BACKGROUND_Y_SIZE and _OFFSET on 16.635.3. */
  private static final HudData.ReplayFraming REPLAY = new HudData.ReplayFraming(1200, 250);

  /** Battle positions across the arena and past its edges, where the location's margins show. */
  private static final int[][] POINTS = {
    {0, 0}, {WIDTH, LENGTH}, {9000, 16000}, {3500, 15000}, {14500, 31000}, {-800, 34000}, {12345, -2000}
  };

  /** The pixel the painter's orthographic matrix puts a battle position at, rows from the bottom. */
  private static float[] painted(ArenaCamera camera, float x, float y) {
    Matrix4 matrix = new Matrix4();
    if (camera.bottomSide() == 0) {
      matrix.setToOrtho(camera.left(), camera.right(), camera.near(), camera.far(), -1, 1);
    } else {
      matrix.setToOrtho(camera.right(), camera.left(), camera.far(), camera.near(), -1, 1);
    }
    Vector3 clip = new Vector3(x, y, 0).prj(matrix);
    return new float[] {(clip.x + 1) / 2 * camera.viewWidth(), (clip.y + 1) / 2 * camera.viewHeight()};
  }

  @ParameterizedTest(name = "location {0}, {1} by {2}, side {3} at the bottom")
  @CsvSource({
    "true, 720, 1280, 0",
    "true, 720, 1280, 1",
    "true, 1280, 720, 0",
    "true, 1080, 1920, 1",
    "false, 720, 1280, 0",
    "false, 600, 900, 1"
  })
  @DisplayName("the reported projection puts each battle position on the pixel the painter draws it at")
  void reportsWhatIsPainted(boolean location, int viewWidth, int viewHeight, int bottomSide) {
    ArenaCamera camera =
        ArenaCamera.of(location ? REPLAY : null, WIDTH, LENGTH, viewWidth, viewHeight, bottomSide);
    ArenaProjection projection = camera.projection();
    for (int[] point : POINTS) {
      float[] pixel = painted(camera, point[0], point[1]);
      assertThat(projection.pixelX(point[0])).isCloseTo(pixel[0], within(0.01f));
      assertThat(projection.pixelY(point[1])).isCloseTo(pixel[1], within(0.01f));
    }
  }

  @ParameterizedTest(name = "side {0} at the bottom")
  @CsvSource({"0", "1"})
  @DisplayName("a pixel the painter drew a battle position at maps back to that position")
  void mapsAPixelBack(int bottomSide) {
    ArenaCamera camera = ArenaCamera.of(REPLAY, WIDTH, LENGTH, 720, 1280, bottomSide);
    ArenaProjection projection = camera.projection();
    for (int[] point : POINTS) {
      float[] pixel = painted(camera, point[0], point[1]);
      // A pixel here is about 28 game units across and 34 along; float rounding stays well under one.
      assertThat(projection.x(pixel[0])).isCloseTo(point[0], within(1f));
      assertThat(projection.y(pixel[1])).isCloseTo(point[1], within(1f));
    }
  }

  @Test
  @DisplayName("at 720 by 1280 the replay framing draws the arena inside the view, 250 art units below the top")
  void arenaInsideTheView() {
    ArenaProjection bottom = ArenaCamera.of(REPLAY, WIDTH, LENGTH, 720, 1280, 0).projection();
    // 1280 pixels show 1200 art units: the arena's 540 across at 0.03 an art unit are 576 pixels,
    // centred; its far edge is 250 art units (266.7 pixels) below the top, and its 768 along at
    // 0.024 are 819.2 pixels, leaving the client's 182 below. docs/parity/README.md, hud-layout:
    // x 72 to 648, y 194 to 1013 from the bottom.
    assertThat(bottom.pixelX(0)).isCloseTo(72f, within(0.05f));
    assertThat(bottom.pixelX(WIDTH)).isCloseTo(648f, within(0.05f));
    assertThat(bottom.pixelY(LENGTH)).isCloseTo(1280 - 250 * 1280 / 1200f, within(0.05f));
    assertThat(bottom.pixelY(0)).isCloseTo(182 * 1280 / 1200f, within(0.05f));
    assertThat(bottom.x(360)).isCloseTo(9000f, within(1f));

    ArenaProjection top = ArenaCamera.of(REPLAY, WIDTH, LENGTH, 720, 1280, 1).projection();
    // Side 1's view is half a turn round: its own corner is at the bottom left, the far edge y 0.
    assertThat(top.pixelX(WIDTH)).isCloseTo(72f, within(0.05f));
    assertThat(top.pixelY(LENGTH)).isCloseTo(182 * 1280 / 1200f, within(0.05f));
    assertThat(top.pixelY(0)).isCloseTo(1280 - 250 * 1280 / 1200f, within(0.05f));
    assertThat(top.scaleX()).isNegative();
    assertThat(top.scaleY()).isNegative();
  }

  @Test
  @DisplayName("with no location the arena fills the view, as the host would map it without a report")
  void standInFillsTheView() {
    ArenaProjection projection = ArenaCamera.of(null, WIDTH, LENGTH, 720, 1280, 0).projection();
    assertThat(projection.pixelX(0)).isCloseTo(0f, within(0.01f));
    assertThat(projection.pixelX(WIDTH)).isCloseTo(720f, within(0.01f));
    assertThat(projection.pixelY(0)).isCloseTo(0f, within(0.01f));
    assertThat(projection.pixelY(LENGTH)).isCloseTo(1280f, within(0.01f));
  }

  @Test
  @DisplayName("a replay's view shows its framing's height along whatever its shape, and its width across")
  void wideViewShowsMoreAcross() {
    ArenaCamera tall = ArenaCamera.of(REPLAY, WIDTH, LENGTH, 720, 1280, 0);
    ArenaCamera wide = ArenaCamera.of(REPLAY, WIDTH, LENGTH, 1280, 720, 0);
    for (ArenaCamera camera : new ArenaCamera[] {tall, wide}) {
      assertThat(2 * camera.halfLength() * ArenaCamera.ART_PER_UNIT_Y).isCloseTo(1200f, within(0.01f));
      assertThat((camera.far() - LENGTH) * ArenaCamera.ART_PER_UNIT_Y).isCloseTo(250f, within(0.01f));
      float artPerPixel = 1200f / camera.viewHeight();
      assertThat(2 * camera.halfWidth() * ArenaCamera.ART_PER_UNIT_X)
          .isCloseTo(camera.viewWidth() * artPerPixel, within(0.01f));
    }
    assertThat(wide.halfWidth()).isGreaterThan(tall.halfWidth());
  }
}
