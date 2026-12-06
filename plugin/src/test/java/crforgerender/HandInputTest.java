package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import org.crforge.presentation.ArenaProjection;
import org.crforge.presentation.CardCommand;
import org.crforge.presentation.CardFrame;
import org.crforge.presentation.DeployArea;
import org.crforge.presentation.PlacementPreview;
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

  /** The drag's start in the view's pixels: 15 stage units on a 720x1280 view, 1.77 * 720 / 1024 pixels a unit. */
  private static final float START = HandInput.DRAG_START * 1.77f * 720 / 1024;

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
    float pixelX = projection.pixelX(x);
    float pixelY = projection.pixelY(y);
    // The pointer, held, leaves the card and crosses onto the arena, where the card fades out and
    // its ghost shows.
    input.pointerMoved(pixelX, pixelY, true, START);
    input.faded(0);
    CardCommand release = input.command(CELLS, projection, 0, 3, pixelX, pixelY, true);
    assertThat(release).isInstanceOf(CardCommand.Play.class);
    assertThat(((CardCommand.Play) release).x()).isCloseTo(x, within(1f));
    assertThat(((CardCommand.Play) release).y()).isCloseTo(y, within(1f));
  }

  @Test
  @DisplayName("a drag released on the arena before the card has faded out plays nothing, as the client's")
  void releaseBeforeGhost() {
    HandInput input = new HandInput();
    input.command(CELLS, PROJECTION, NONE, NONE, 150, 100, false);
    input.pointerMoved(ARENA_X, ARENA_Y, true, START);
    input.faded(0.3f);
    assertThat(input.drag().ghost()).isFalse();
    assertThat(input.command(CELLS, PROJECTION, 0, 0, ARENA_X, ARENA_Y, true)).isNull();
    assertThat(input.drag()).isNull();
  }

  @Test
  @DisplayName("a drag starts once the held pointer is more than 15 stage units from the press, keeping the card's offset")
  void dragStarts() {
    HandInput input = new HandInput();
    input.command(CELLS, PROJECTION, NONE, NONE, 150, 100, false);
    input.pointerMoved(150 + START, 100, true, START);
    assertThat(input.drag()).isNull();
    input.pointerMoved(150, 100 + START + 1, true, START);
    HandInput.Drag drag = input.drag();
    assertThat(drag).isNotNull();
    assertThat(drag.cell().slot()).isZero();
    // The cell's centre is (165, 100): the offset is the centre less the pointer where it started.
    assertThat(drag.offsetX()).isCloseTo(15, within(0.01f));
    assertThat(drag.offsetY()).isCloseTo(-START - 1, within(0.01f));
    input.pointerMoved(300, 600, true, START);
    assertThat(input.drag().x()).isEqualTo(300);
    assertThat(input.drag().offsetX()).isCloseTo(15, within(0.01f));
    // Once faded out its ghost shows, and stays shown though the card comes back.
    input.faded(0);
    input.faded(0.5f);
    assertThat(input.drag().ghost()).isTrue();
    // A move with the button up ends it.
    input.pointerMoved(300, 600, false, START);
    assertThat(input.drag()).isNull();
  }

  @Test
  @DisplayName("no drag starts from a press off the hand, or with no press")
  void noDragOffHand() {
    HandInput input = new HandInput();
    input.pointerMoved(ARENA_X, ARENA_Y, true, START);
    assertThat(input.drag()).isNull();
    input.command(CELLS, PROJECTION, 0, 0, ARENA_X, ARENA_Y, false);
    input.pointerMoved(ARENA_X, ARENA_Y + 200, true, START);
    assertThat(input.drag()).isNull();
  }

  @Test
  @DisplayName("the card's fade is 1 short of its place, 1 - (d / range)^4 past it, and 0 at the line")
  void fade() {
    // A bottom hand at 100, the line at 300: towards greater values.
    assertThat(HandInput.fade(100, 300, 90, 1)).isEqualTo(1);
    assertThat(HandInput.fade(100, 300, 100, 1)).isEqualTo(1);
    assertThat(HandInput.fade(100, 300, 200, 1)).isCloseTo(1 - 0.0625f, within(1e-6f));
    assertThat(HandInput.fade(100, 300, 300, 1)).isZero();
    assertThat(HandInput.fade(100, 300, 500, 1)).isZero();
    // A top hand at 900, the line at 700: towards smaller values.
    assertThat(HandInput.fade(900, 700, 800, -1)).isCloseTo(1 - 0.0625f, within(1e-6f));
    // A line behind the place gives a range of 1: the card hides one unit past its place.
    assertThat(HandInput.fade(100, 50, 100.5f, 1)).isCloseTo(1 - 0.0625f, within(1e-6f));
    assertThat(HandInput.fade(100, 50, 101, 1)).isZero();
    // The ghost's alpha is 1 less the fade, the hidden card's taken as 0.01.
    assertThat(HandInput.ghostAlpha(0)).isCloseTo(0.99f, within(1e-6f));
    assertThat(HandInput.ghostAlpha(0.25f)).isCloseTo(0.75f, within(1e-6f));
  }

  @ParameterizedTest(name = "side {0} at the bottom")
  @ValueSource(ints = {0, 1})
  @DisplayName("a dragged card fades towards the arena's edge on its hand's side")
  void dragFade(int bottomSide) {
    ArenaProjection projection = ArenaCamera.of(null, 18000, 32000, 720, 1280, bottomSide).projection();
    float lower = Math.min(projection.pixelY(0), projection.pixelY(32000));
    float upper = Math.max(projection.pixelY(0), projection.pixelY(32000));
    // A bottom hand's card 200 pixels under the lower edge: half way there, (1/2)^4 is gone.
    HandInput.Cell bottom = new HandInput.Cell(0, 0, 100, lower - 260, 230, lower - 140);
    assertThat(CrForgeRenderPlugin.dragFade(new HandInput.Drag(bottom, 160, lower - 250, 0, 0, false), projection, 32000, 720, 1280))
        .isEqualTo(1);
    assertThat(CrForgeRenderPlugin.dragFade(new HandInput.Drag(bottom, 160, lower - 100, 0, 0, false), projection, 32000, 720, 1280))
        .isCloseTo(1 - 0.0625f, within(1e-4f));
    assertThat(CrForgeRenderPlugin.dragFade(new HandInput.Drag(bottom, 160, lower, 0, 0, false), projection, 32000, 720, 1280))
        .isZero();
    // A top hand's card 200 pixels over the upper edge fades downwards.
    HandInput.Cell top = new HandInput.Cell(1, 0, 100, upper + 140, 230, upper + 260);
    assertThat(CrForgeRenderPlugin.dragFade(new HandInput.Drag(top, 160, upper + 100, 0, 0, false), projection, 32000, 720, 1280))
        .isCloseTo(1 - 0.0625f, within(1e-4f));
    assertThat(CrForgeRenderPlugin.dragFade(new HandInput.Drag(top, 160, upper - 10, 0, 0, false), projection, 32000, 720, 1280))
        .isZero();
  }

  @Test
  @DisplayName("a dragged card is drawn at the pointer plus its offset times its fade, scaled by the fade about its centre")
  void dragMatrix() {
    // A marker at (320, 1100) unscaled; a 1024 by 1024 view is 1024 units high, so a pixel is a unit.
    float[] m = {1, 0, 0, 1, 320, 1100};
    HandInput.Drag drag = new HandInput.Drag(CELLS.get(0), 200, 600, 10, -20, false);
    float[] placed = HudPainter.dragMatrix(m, -50, 0, drag, 0.5f, 1024, 1024);
    // The card's centre lands on the pointer plus half the offset: (205, 1024 - 590).
    float centreX = placed[0] * -50 + placed[2] * 0 + placed[4];
    float centreY = placed[1] * -50 + placed[3] * 0 + placed[5];
    assertThat(centreX).isCloseTo(205, within(0.01f));
    assertThat(centreY).isCloseTo(434, within(0.01f));
    assertThat(placed[0]).isEqualTo(0.5f);
    assertThat(placed[3]).isEqualTo(0.5f);
    // A point 40 units right of the centre is 20 right of it drawn.
    assertThat(placed[0] * -10 + placed[4]).isCloseTo(225, within(0.01f));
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
    input.pointerMoved(ARENA_X, ARENA_Y, true, START);
    input.faded(0);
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
    input.pointerMoved(ARENA_X, ARENA_Y, true, START);
    input.faded(0);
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
    CardFrame knight = new CardFrame("Knight", 3, 11, false, true, 0, 0, false, false);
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

  @Test
  @DisplayName("a tap on the arena with no card selected comes up as one, once, and no other press does")
  void aTapWithNoCardSelected() {
    HandInput input = new HandInput();
    List<HandInput.Cell> cells = List.of(new HandInput.Cell(0, 0, 0, 0, 100, 100));
    int none = PresentContext.NO_SELECTION;
    assertThat(input.command(cells, null, none, none, 300, 500, false)).isNull();
    assertThat(input.command(cells, null, none, none, 302, 498, true)).isNull();
    assertThat(input.noCardTap()).containsExactly(302f, 498f);
    assertThat(input.noCardTap()).isNull();
    // Coming up on the hand, pressing a card, or with a card selected, it is not one.
    input.command(cells, null, none, none, 300, 500, false);
    input.command(cells, null, none, none, 50, 50, true);
    assertThat(input.noCardTap()).isNull();
    input.command(cells, null, none, none, 50, 50, false);
    input.command(cells, null, none, none, 300, 500, true);
    assertThat(input.noCardTap()).isNull();
    input.command(cells, null, 0, 1, 300, 500, false);
    input.command(cells, null, 0, 1, 300, 500, true);
    assertThat(input.noCardTap()).isNull();
  }

  @Test
  @DisplayName("a new selection sounds its rarity's select sound and then the client's; the same one or none, nothing")
  void aNewSelectionSounds() {
    HudData cards =
        HudData.parse(
            "{\"bars\":{},\"units\":{},\"cards\":{\"Knight\":{\"sc\":\"a\",\"export\":\"k\","
                + "\"rarity\":\"Common\"},\"Princess\":{\"sc\":\"a\",\"export\":\"p\",\"rarity\":\"Legendary\"},"
                + "\"Unrated\":{\"sc\":\"a\",\"export\":\"u\"}},\"labels\":{},\"fonts\":{},"
                + "\"holdsOverlay\":[],\"dragObjectAlpha\":50,\"replayFraming\":{\"height\":1200,\"offset\":250}}");
    CardFrame knight = new CardFrame("Knight", 3, 11, false, true, 0, 0, false, false);
    CardFrame princess = new CardFrame("Princess", 3, 11, false, true, 0, 0, false, false);
    CardFrame unrated = new CardFrame("Unrated", 3, 11, false, true, 0, 0, false, false);
    org.crforge.presentation.TickFrame frame =
        new org.crforge.presentation.TickFrame(
            5, 250, false, -1, List.of(), false, 1,
            List.of(
                new org.crforge.presentation.SideFrame(
                    0, 0, 0, 0, List.of(knight, princess, unrated, CardFrame.NONE), knight, List.of(), 0,
                    DeployArea.NONE)),
            0, 100_000, 0, 0, 0, List.of(), List.of(), List.of(), List.of(), List.of());
    int none = PresentContext.NO_SELECTION;
    assertThat(CrForgeRenderPlugin.selectSounds(none, none, new PresentContext(0, 0, 720, 1280, 0, 0, 1,
        DeployArea.NONE, PlacementPreview.NONE), frame, cards))
        .extracting(crforgerender.audio.UiSound::name)
        .containsExactly("select_spell:Legendary", "select_spell");
    assertThat(CrForgeRenderPlugin.selectSounds(0, 1, new PresentContext(0, 0, 720, 1280, 0, 0, 0,
        DeployArea.NONE, PlacementPreview.NONE), frame, cards))
        .extracting(crforgerender.audio.UiSound::name)
        .containsExactly("select_spell:Common", "select_spell");
    assertThat(CrForgeRenderPlugin.selectSounds(0, 1, new PresentContext(0, 0, 720, 1280, 0, 0, 2,
        DeployArea.NONE, PlacementPreview.NONE), frame, cards))
        .extracting(crforgerender.audio.UiSound::name)
        .containsExactly("select_spell");
    assertThat(CrForgeRenderPlugin.selectSounds(0, 1, new PresentContext(0, 0, 720, 1280, 0, 0, 1,
        DeployArea.NONE, PlacementPreview.NONE), frame, cards)).isEmpty();
    assertThat(CrForgeRenderPlugin.selectSounds(0, 1, new PresentContext(0, 0, 720, 1280, 0,
        PresentContext.NO_SELECTION, PresentContext.NO_SELECTION, DeployArea.NONE,
        PlacementPreview.NONE), frame, cards)).isEmpty();
    assertThat(CrForgeRenderPlugin.selectSounds(none, none, new PresentContext(0, 0, 720, 1280, 0, 0, 3,
        DeployArea.NONE, PlacementPreview.NONE), frame, cards)).isEmpty();
  }
}
