package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;

import org.crforge.presentation.ArenaProjection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DrawnArtTest {

  private static final HudData.ReplayFraming REPLAY = new HudData.ReplayFraming(1200, 250);

  /** A box of a character's art over the points from (x0, y0) to (x1, y1). */
  private static void box(DrawnArt drawn, int id, float x0, float y0, float x1, float y1) {
    drawn.open(id);
    drawn.extend(x0, y0);
    drawn.extend(x1, y1);
  }

  @Test
  @DisplayName("a pick takes the art painted last at a point, and none where no art was painted")
  void lastPaintedWins() {
    DrawnArt drawn = new DrawnArt();
    drawn.clear();
    box(drawn, 1, 0, 0, 1000, 1000);
    box(drawn, 2, 500, 500, 1500, 1500);
    drawn.close();
    assertThat(drawn.at(750, 750)).isEqualTo(2);
    assertThat(drawn.at(250, 250)).isEqualTo(1);
    assertThat(drawn.at(1250, 1250)).isEqualTo(2);
    assertThat(drawn.at(1250, 250)).isEqualTo(DrawnArt.NO_ENTITY);
  }

  @Test
  @DisplayName("an item that drew nothing takes no point, and a new paint forgets the last one's art")
  void emptyAndCleared() {
    DrawnArt drawn = new DrawnArt();
    box(drawn, 1, 0, 0, 1000, 1000);
    drawn.open(2);
    drawn.close();
    // A point drawn while nothing is open is not a character's.
    drawn.extend(5000, 5000);
    assertThat(drawn.at(500, 500)).isEqualTo(1);
    assertThat(drawn.at(5000, 5000)).isEqualTo(DrawnArt.NO_ENTITY);
    drawn.clear();
    assertThat(drawn.at(500, 500)).isEqualTo(DrawnArt.NO_ENTITY);
  }

  @ParameterizedTest(name = "side {0} at the bottom")
  @ValueSource(ints = {0, 1})
  @DisplayName("a pixel on a flyer's lifted body picks it, through the projection reported to the host")
  void pixelOnLiftedArt(int bottomSide) {
    ArenaCamera camera = ArenaCamera.of(REPLAY, 18000, 32000, 720, 1280, bottomSide);
    ArenaProjection projection = camera.projection();
    // A flyer at (9000, 16000), its body drawn 1500 up the screen, 600 across and 800 along.
    float up = bottomSide == 0 ? 1500 : -1500;
    DrawnArt drawn = new DrawnArt();
    box(drawn, 7, 8700, 16000 + up - 400, 9300, 16000 + up + 400);
    drawn.close();
    float bodyX = projection.pixelX(9000);
    float bodyY = projection.pixelY(16000 + up);
    assertThat(CrForgeRenderPlugin.entityAt(projection, drawn, bodyX, bodyY)).isEqualTo(7);
    // Its ground point, under the body, is not its art.
    float groundY = projection.pixelY(16000);
    assertThat(CrForgeRenderPlugin.entityAt(projection, drawn, bodyX, groundY)).isEqualTo(DrawnArt.NO_ENTITY);
  }

  @Test
  @DisplayName("before a paint the plugin answers no character, so the host keeps its own pick")
  void noPaintNoPick() {
    ArenaProjection projection = ArenaCamera.of(null, 18000, 32000, 720, 1280, 0).projection();
    assertThat(CrForgeRenderPlugin.entityAt(null, new DrawnArt(), 10, 10)).isEqualTo(DrawnArt.NO_ENTITY);
    assertThat(CrForgeRenderPlugin.entityAt(projection, null, 10, 10)).isEqualTo(DrawnArt.NO_ENTITY);
  }
}
