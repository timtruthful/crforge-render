package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import org.crforge.presentation.ArenaProjection;
import org.crforge.presentation.CardCommand;
import org.crforge.presentation.CardFrame;
import org.crforge.presentation.PresentContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HandInputTest {

  private static final int NONE = PresentContext.NO_SELECTION;

  private static final HudData.ReplayFraming REPLAY = new HudData.ReplayFraming(1200, 250);

  /** Side 0's four cards along the bottom of a 720 by 1280 view, side 1's along its top. */
  private static final List<HandInput.Cell> CELLS =
      List.of(
          new HandInput.Cell(0, 0, 100, 20, 230, 180),
          new HandInput.Cell(0, 1, 230, 20, 360, 180),
          new HandInput.Cell(0, 2, 360, 20, 490, 180),
          new HandInput.Cell(0, 3, 490, 20, 620, 180),
          new HandInput.Cell(1, 0, 490, 1100, 620, 1260),
          new HandInput.Cell(1, 1, 360, 1100, 490, 1260));

  private static final ArenaProjection PROJECTION = ArenaCamera.of(REPLAY, 18000, 32000, 720, 1280, 0).projection();

  /** A pixel in the arena's middle, away from the hand. */
  private static final float ARENA_X = 360;

  private static final float ARENA_Y = 640;

  @Test
  @DisplayName("a press on a hand card selects that side's slot")
  void pressOnCardSelects() {
    HandInput input = new HandInput();
    assertThat(input.command(CELLS, PROJECTION, NONE, NONE, 300, 100, false))
        .isEqualTo(new CardCommand.Select(0, 1));
    assertThat(input.command(CELLS, PROJECTION, NONE, NONE, 400, 1200, true)).isNull();
    assertThat(new HandInput().command(CELLS, PROJECTION, NONE, NONE, 400, 1200, false))
        .isEqualTo(new CardCommand.Select(1, 1));
  }

  @Test
  @DisplayName("a click on a card leaves it selected, and a tap on the arena then plays it there")
  void clickThenTap() {
    HandInput input = new HandInput();
    assertThat(input.command(CELLS, PROJECTION, NONE, NONE, 150, 100, false))
        .isEqualTo(new CardCommand.Select(0, 0));
    assertThat(input.command(CELLS, PROJECTION, NONE, NONE, 150, 100, true)).isNull();
    CardCommand tap = input.command(CELLS, PROJECTION, 0, 0, ARENA_X, ARENA_Y, false);
    assertThat(tap).isInstanceOf(CardCommand.Play.class);
    CardCommand.Play play = (CardCommand.Play) tap;
    assertThat(play.x()).isCloseTo(PROJECTION.x(ARENA_X), within(0.01f));
    assertThat(play.y()).isCloseTo(PROJECTION.y(ARENA_Y), within(0.01f));
    // The tap's release asks nothing more.
    assertThat(input.command(CELLS, PROJECTION, 0, 0, ARENA_X, ARENA_Y, true)).isNull();
  }

  @ParameterizedTest(name = "side {0} at the bottom")
  @ValueSource(ints = {0, 1})
  @DisplayName("a drag from a card onto the arena plays it at the battle position drawn under the release")
  void dragPlays(int bottomSide) {
    ArenaProjection projection = ArenaCamera.of(REPLAY, 18000, 32000, 720, 1280, bottomSide).projection();
    HandInput input = new HandInput();
    assertThat(input.command(CELLS, projection, NONE, NONE, 550, 100, false))
        .isEqualTo(new CardCommand.Select(0, 3));
    // A position on the arena, drawn where the projection puts it.
    float x = 4250;
    float y = 12750;
    CardCommand release =
        input.command(CELLS, projection, 0, 3, projection.pixelX(x), projection.pixelY(y), true);
    assertThat(release).isInstanceOf(CardCommand.Play.class);
    assertThat(((CardCommand.Play) release).x()).isCloseTo(x, within(1f));
    assertThat(((CardCommand.Play) release).y()).isCloseTo(y, within(1f));
  }

  @Test
  @DisplayName("a drag released back on the hand plays nothing and leaves the card selected")
  void dragBackToHand() {
    HandInput input = new HandInput();
    input.command(CELLS, PROJECTION, NONE, NONE, 150, 100, false);
    assertThat(input.command(CELLS, PROJECTION, 0, 0, 400, 100, true)).isNull();
  }

  @Test
  @DisplayName("a tap on the selected card keeps it selected, as the client's; a press on it that drags away plays it")
  void tapSelectedKeepsIt() {
    HandInput input = new HandInput();
    assertThat(input.command(CELLS, PROJECTION, 0, 2, 400, 100, false))
        .isEqualTo(new CardCommand.Select(0, 2));
    assertThat(input.command(CELLS, PROJECTION, 0, 2, 410, 90, true)).isNull();
    input.command(CELLS, PROJECTION, 0, 2, 400, 100, false);
    assertThat(input.command(CELLS, PROJECTION, 0, 2, ARENA_X, ARENA_Y, true))
        .isInstanceOf(CardCommand.Play.class);
  }

  @Test
  @DisplayName("a press on another card while one is selected selects it, and its release keeps it")
  void switchSelection() {
    HandInput input = new HandInput();
    assertThat(input.command(CELLS, PROJECTION, 0, 0, 300, 100, false))
        .isEqualTo(new CardCommand.Select(0, 1));
    assertThat(input.command(CELLS, PROJECTION, 0, 0, 300, 100, true)).isNull();
  }

  @Test
  @DisplayName("away from the hand with nothing selected, a press and its release are the host's")
  void nothingSelectedIsTheHosts() {
    HandInput input = new HandInput();
    assertThat(input.command(CELLS, PROJECTION, NONE, NONE, ARENA_X, ARENA_Y, false)).isNull();
    assertThat(input.command(CELLS, PROJECTION, NONE, NONE, ARENA_X, ARENA_Y, true)).isNull();
    // A release with no press seen, such as one that began off the rectangle, asks nothing.
    assertThat(new HandInput().command(CELLS, PROJECTION, 0, 0, 150, 100, true)).isNull();
  }

  @Test
  @DisplayName("with no camera reported yet, a play is left to the host")
  void noProjection() {
    HandInput input = new HandInput();
    assertThat(input.command(CELLS, null, 0, 0, ARENA_X, ARENA_Y, false)).isNull();
    input.command(CELLS, null, NONE, NONE, 150, 100, false);
    assertThat(input.command(CELLS, null, 0, 0, ARENA_X, ARENA_Y, true)).isNull();
  }

  @Test
  @DisplayName("a pixel on two cells takes the one painted last; on none, none")
  void cellAt() {
    List<HandInput.Cell> overlapping =
        List.of(new HandInput.Cell(0, 0, 0, 0, 100, 100), new HandInput.Cell(0, 1, 50, 0, 150, 100));
    assertThat(HandInput.cellAt(overlapping, 75, 50).slot()).isEqualTo(1);
    assertThat(HandInput.cellAt(overlapping, 25, 50).slot()).isZero();
    assertThat(HandInput.cellAt(overlapping, 200, 50)).isNull();
    assertThat(HandInput.cellAt(List.of(), 0, 0)).isNull();
  }

  @Test
  @DisplayName("a cell of the hand's box maps to the view's pixels, rows counted from the bottom")
  void cellPixels() {
    // A marker placed at (320, 1100) on the stage, unscaled; the view is 720 by 1280, at the client's
    // 1.77 * 720 / 1024 pixels a stage unit.
    float[] m = {1, 0, 0, 1, 320, 1100};
    float[] pixels = HudPainter.cellPixels(m, -100, -40, 0, 40, 720, 1280);
    float perUnit = 1.77f * 720 / 1024;
    assertThat(pixels[0]).isCloseTo(220 * perUnit, within(0.01f));
    assertThat(pixels[2]).isCloseTo(320 * perUnit, within(0.01f));
    assertThat(pixels[1]).isCloseTo(1280 - 1140 * perUnit, within(0.01f));
    assertThat(pixels[3]).isCloseTo(1280 - 1060 * perUnit, within(0.01f));
    // A flipped, scaled marker gives the same bounds for the same corners.
    float[] flipped = HudPainter.cellPixels(new float[] {-2, 0, 0, -2, 320, 1100}, 0, -20, 50, 20, 720, 1280);
    assertThat(flipped).containsExactly(pixels[0], pixels[1], pixels[2], pixels[3]);
  }

  @Test
  @DisplayName("a panel shows its side's selected slot only")
  void selectedIn() {
    CardFrame knight = new CardFrame("Knight", 3, 11, false, true, 0, 0, false);
    Hud.Panel panel = new Hud.Panel(1, 0, 0, 0, List.of(knight, knight, knight, knight), knight, 0, 0);
    assertThat(HudPainter.selectedIn(panel, 1, 2)).isEqualTo(2);
    assertThat(HudPainter.selectedIn(panel, 0, 2)).isEqualTo(NONE);
    assertThat(HudPainter.selectedIn(panel, 1, NONE)).isEqualTo(NONE);
    assertThat(HudPainter.selectedIn(panel, 1, 4)).isEqualTo(NONE);
  }

  @Test
  @DisplayName("the scene's text tells a selection, and nothing without one, so offline hashes hold")
  void selectionText() {
    assertThat(CrForgeRenderPlugin.selectionText(NONE, NONE)).isEmpty();
    assertThat(CrForgeRenderPlugin.selectionText(1, 3)).isEqualTo("selected 1 3\n");
  }
}
