package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import crforgerender.DeployOverlay.Piece;
import java.util.ArrayList;
import java.util.List;
import org.crforge.presentation.DeployArea;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DeployOverlayTest {

  private static final int WIDTH = 18;

  private static final int HEIGHT = 32;

  /** A side's area at the start: its own half. */
  private static DeployArea ownHalf(int side) {
    return area(side, (column, row) -> side == 0 ? row < HEIGHT / 2 : row >= HEIGHT / 2);
  }

  private interface Open {
    boolean open(int column, int row);
  }

  private static DeployArea area(int side, Open open) {
    List<Boolean> tiles = new ArrayList<>();
    for (int row = 0; row < HEIGHT; row++) {
      for (int column = 0; column < WIDTH; column++) {
        tiles.add(open.open(column, row));
      }
    }
    return new DeployArea(side, WIDTH, HEIGHT, tiles);
  }

  @Test
  @DisplayName("the tiles a side may not deploy on are marked, but the ends of the other side's back row")
  void marks() {
    DeployOverlay overlay = new DeployOverlay();
    overlay.update(ownHalf(0), true, 0);
    assertThat(overlay.closed(9, 0)).isFalse();
    assertThat(overlay.closed(9, 16)).isTrue();
    assertThat(overlay.closed(0, 30)).isTrue();
    // Row 31, side 1's back row: six tiles at each end are cleared, the middle six stay.
    for (int column = 0; column < 6; column++) {
      assertThat(overlay.drawn(column, 31)).isFalse();
      assertThat(overlay.drawn(WIDTH - 1 - column, 31)).isFalse();
    }
    assertThat(overlay.closed(6, 31)).isTrue();
    assertThat(overlay.closed(11, 31)).isTrue();
    // For side 1 it is side 0's back row, row 0.
    DeployOverlay other = new DeployOverlay();
    other.update(ownHalf(1), true, 0);
    assertThat(other.closed(0, 0)).isFalse();
    assertThat(other.closed(6, 0)).isTrue();
    assertThat(other.closed(0, 1)).isTrue();
    assertThat(other.closed(0, 16)).isFalse();
  }

  @Test
  @DisplayName("it fades in at 6 a second while shown and out after")
  void fades() {
    DeployOverlay overlay = new DeployOverlay();
    overlay.update(ownHalf(0), true, 0.1f);
    assertThat(overlay.alpha()).isCloseTo(0.6f, within(1e-5f));
    overlay.update(ownHalf(0), true, 0.1f);
    assertThat(overlay.alpha()).isEqualTo(1);
    overlay.update(DeployArea.NONE, false, 0.05f);
    assertThat(overlay.alpha()).isCloseTo(0.7f, within(1e-5f));
    overlay.update(DeployArea.NONE, false, 1);
    assertThat(overlay.alpha()).isZero();
  }

  @Test
  @DisplayName("a tile that opens shrinks away over 0.24 s, 0.04 s later for each row from the middle")
  void opens() {
    DeployOverlay overlay = new DeployOverlay();
    overlay.update(ownHalf(0), true, 0);
    // A princess tower falls: its pocket, rows 16 to 19 of columns 0 to 8, opens.
    DeployArea pocket = area(0, (column, row) -> row < 16 || (row < 20 && column < 9));
    overlay.update(pocket, true, 0.016f);
    assertThat(overlay.closed(2, 17)).isFalse();
    assertThat(overlay.drawn(2, 17)).isTrue();
    assertThat(overlay.baseScale(2, 17)).isEqualTo(1);
    assertThat(overlay.closed(12, 17)).isTrue();
    // Row 17 is one from the middle, row 16: 0.28 s in all; row 16 takes 0.24 s.
    overlay.update(pocket, true, 0.16f);
    assertThat(overlay.baseScale(2, 17)).isCloseTo(0.12f / 0.24f, within(1e-4f));
    assertThat(overlay.baseScale(2, 16)).isCloseTo(0.08f / 0.24f, within(1e-4f));
    overlay.update(pocket, true, 0.1f);
    assertThat(overlay.drawn(2, 16)).isFalse();
    assertThat(overlay.drawn(2, 17)).isTrue();
    overlay.update(pocket, true, 0.1f);
    assertThat(overlay.drawn(2, 17)).isFalse();
    assertThat(overlay.baseScale(12, 17)).isEqualTo(1);
  }

  @Test
  @DisplayName("another side starts its grid afresh, with nothing opening")
  void sideChange() {
    DeployOverlay overlay = new DeployOverlay();
    overlay.update(ownHalf(0), true, 0);
    overlay.update(ownHalf(1), true, 0.016f);
    assertThat(overlay.side()).isEqualTo(1);
    assertThat(overlay.drawn(9, 20)).isFalse();
    assertThat(overlay.closed(9, 10)).isTrue();
  }

  @Test
  @DisplayName("a tile inside the area draws no border; its edges and corners draw the client's pieces")
  void pieces() {
    DeployOverlay overlay = new DeployOverlay();
    overlay.update(ownHalf(0), true, 0);
    // Side 0 at the bottom: up is +1 row, right +1 column. Row 16 is the area's lower edge.
    assertThat(overlay.pieces(9, 20, 1, 1)).isEmpty();
    assertThat(overlay.pieces(9, 16, 1, 1)).containsExactly(Piece.SIDE_BOTTOM);
    // At the arena's left edge the corner piece stands for both sides.
    assertThat(overlay.pieces(0, 16, 1, 1)).containsExactly(Piece.CORNER_LEFT_BOTTOM);
    // Turned half a turn, the same tile's edge is at the top of the screen.
    assertThat(overlay.pieces(9, 16, -1, -1)).containsExactly(Piece.SIDE_TOP);
  }

  @Test
  @DisplayName("a lone tile draws its four corners; a notch draws an inner corner")
  void pieceRule() {
    assertThat(DeployOverlay.pieces(false, false, false, false, false, false, false, false))
        .containsExactly(
            Piece.CORNER_RIGHT_TOP, Piece.CORNER_RIGHT_BOTTOM, Piece.CORNER_LEFT_BOTTOM, Piece.CORNER_LEFT_TOP);
    // Drawn above and right, not above right: the inner corner there, and no side.
    assertThat(DeployOverlay.pieces(true, true, true, true, false, true, true, true))
        .containsExactly(Piece.INNER_TOP_RIGHT);
    // The top row of a block: its top side.
    assertThat(DeployOverlay.pieces(false, true, true, true, false, true, true, false))
        .containsExactly(Piece.SIDE_TOP);
    // A block's top right corner.
    assertThat(DeployOverlay.pieces(false, false, true, true, false, false, true, false))
        .containsExactly(Piece.CORNER_RIGHT_TOP);
  }

  @Test
  @DisplayName("each piece names an export the HUD bake carries")
  void exports() {
    assertThat(DeployOverlay.BASE).isEqualTo("deployArea_base");
    assertThat(Piece.INNER_TOP_LEFT.export).isEqualTo("deployArea_innerCorner_topLeft");
    assertThat(Piece.values()).hasSize(12);
  }
}
