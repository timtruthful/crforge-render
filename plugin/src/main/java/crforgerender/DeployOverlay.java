package crforgerender;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.crforge.presentation.DeployArea;

/**
 * The client's deploy-area overlay: the tiles of the arena a side may not deploy on, drawn as a
 * base piece on each with a border of side, corner and inner-corner pieces, fading in while it is
 * shown and out after (a code read of 16.402.20, docs/findings/hud.md, "The deploy-area overlay").
 *
 * <p>The client marks the tiles around the other side's buildings that have a no-deploy size
 * (Believed: its standing towers, by their {@code NoDeploySizeW} and {@code NoDeploySizeH} in half
 * tiles). The renderer reads them from the fork's {@link DeployArea} of the side, every tile but
 * those the other side's standing towers keep free, Believed to be the same tiles. A tile that stops
 * being marked, as a tower falls, opens: its base shrinks away over 0.24 s, later the further its
 * row is from the arena's middle. A card whose FullLaneDeploy is set closes every row it marks a tile
 * of across the arena's width. Whether the overlay shows follows the selected card's row ({@link
 * #show}).
 */
final class DeployOverlay {

  /** The pieces, by the client's index into its list of them (16.402.20, {@code FUN_009699d8}). */
  enum Piece {
    SIDE_TOP("deployArea_side_top"),
    SIDE_RIGHT("deployArea_side_right"),
    SIDE_BOTTOM("deployArea_side_bottom"),
    SIDE_LEFT("deployArea_side_left"),
    CORNER_RIGHT_TOP("deployArea_corner_rightTop"),
    CORNER_RIGHT_BOTTOM("deployArea_corner_rightBottom"),
    CORNER_LEFT_BOTTOM("deployArea_corner_leftBottom"),
    CORNER_LEFT_TOP("deployArea_corner_leftTop"),
    INNER_TOP_RIGHT("deployArea_innerCorner_topRight"),
    INNER_BOTTOM_RIGHT("deployArea_innerCorner_bottomRight"),
    INNER_BOTTOM_LEFT("deployArea_innerCorner_bottomLeft"),
    INNER_TOP_LEFT("deployArea_innerCorner_topLeft");

    final String export;

    Piece(String export) {
      this.export = export;
    }
  }

  /** Each tile's base piece. */
  static final String BASE = "deployArea_base";

  /** How long a tile's base takes to shrink away once it opens, in seconds (16.402.20: 0.24). */
  static final float OPEN_SECONDS = 0.24f;

  /** How much later a tile opens for each row it is from the arena's middle, in seconds (0.04). */
  static final float OPEN_STAGGER = 0.04f;

  /** How fast the overlay fades in while shown and out after, in alpha a second (6). */
  static final float FADE_PER_SECOND = 6;

  /** The tiles at each end of the other side's back row the client never marks (6). */
  static final int BACK_ROW_ENDS = 6;

  /** What the client's show flag does for a selected card ({@link #show}). */
  enum Show {
    /** The flag is set: the overlay fades in. */
    SHOWN,
    /** The flag is cleared: it fades out. */
    HIDDEN,
    /** The flag keeps what it was. */
    KEPT
  }

  /**
   * What the client's show flag does for the card selected or dragged, by its row (16.402.20, {@code
   * FUN_009cb0f4}, in a battle whose game mode has no TargetTouchdowns, as every battle the battle core
   * runs): a card that summons shows the overlay unless it may deploy on the other side, and keeps the
   * flag as it was when it may and its Radius is above 0; a card that does not shows it when it is
   * SpellAsDeploy with a Projectile, hides it when it is OnlyOwnTroops, and else shows it when it is
   * SpellAsDeploy and may not deploy on the other side. With no card selected the flag is cleared.
   */
  static Show show(HudData.CardDeploy card) {
    if (card.summons()) {
      if (card.enemySide()) {
        return card.radius() ? Show.KEPT : Show.HIDDEN;
      }
      return Show.SHOWN;
    }
    if (card.projectile() && card.spellAsDeploy()) {
      return Show.SHOWN;
    }
    if (card.ownTroops()) {
      return Show.HIDDEN;
    }
    return card.spellAsDeploy() && !card.enemySide() ? Show.SHOWN : Show.HIDDEN;
  }

  /** The side whose overlay this is, or -1 before one. */
  private int side = -1;

  private int width;

  private int height;

  /** Whether each tile is marked, row after row from row 0. */
  private boolean[] closed = new boolean[0];

  /** Each opening tile's time left, in seconds. */
  private float[] opening = new float[0];

  private float alpha;

  /**
   * Takes a refresh: the side's deploy area now, whether the overlay is shown, and the time since
   * the last refresh.
   *
   * @param area the deploy area of the side whose card is played, or {@link DeployArea#NONE}
   * @param shown whether the overlay is shown: it fades towards it
   * @param fullLane whether the selected card's FullLaneDeploy is set: each row with a marked tile is
   *     marked across its width, before the back row's ends are cleared (16.402.20, {@code
   *     FUN_00969d44})
   * @param seconds the time since the last refresh
   */
  void update(DeployArea area, boolean shown, boolean fullLane, float seconds) {
    alpha = Math.clamp(alpha + (shown ? 1 : -1) * FADE_PER_SECOND * seconds, 0, 1);
    if (area.side() < 0 || area.widthTiles() == 0 || area.heightTiles() == 0) {
      return;
    }
    if (area.side() != side || area.widthTiles() != width || area.heightTiles() != height) {
      // A new grid starts with nothing marked, as the client's does when its mode changes.
      side = area.side();
      width = area.widthTiles();
      height = area.heightTiles();
      closed = new boolean[width * height];
      opening = new float[width * height];
    }
    boolean[] marked = new boolean[width * height];
    for (int row = 0; row < height; row++) {
      for (int column = 0; column < width; column++) {
        marked[row * width + column] = !area.open(column, row);
      }
    }
    for (int i = 0; i < marked.length; i++) {
      if (marked[i]) {
        closed[i] = true;
        opening[i] = 0;
      }
    }
    if (fullLane) {
      for (int row = 0; row < height; row++) {
        boolean any = false;
        for (int column = 0; column < width && !any; column++) {
          any = marked[row * width + column];
        }
        if (any) {
          for (int column = 0; column < width; column++) {
            int i = row * width + column;
            marked[i] = true;
            closed[i] = true;
            opening[i] = 0;
          }
        }
      }
    }
    // The ends of the other side's back row, which the client clears after marking.
    int back = side == 0 ? height - 1 : 0;
    for (int k = 0; k < Math.min(BACK_ROW_ENDS, width); k++) {
      closed[back * width + k] = false;
      opening[back * width + k] = 0;
      closed[back * width + width - 1 - k] = false;
      opening[back * width + width - 1 - k] = 0;
    }
    int middle = height / 2;
    for (int i = 0; i < closed.length; i++) {
      if (!closed[i]) {
        if (opening[i] > 0) {
          opening[i] = Math.max(0, opening[i] - seconds);
        }
      } else if (!marked[i]) {
        closed[i] = false;
        opening[i] = OPEN_SECONDS + Math.abs(middle - i / width) * OPEN_STAGGER;
      }
    }
  }

  /** How opaque the overlay is now, 0 to 1. */
  float alpha() {
    return alpha;
  }

  int width() {
    return width;
  }

  int height() {
    return height;
  }

  /** Whether a tile is drawn: marked, or still opening. False off the grid. */
  boolean drawn(int column, int row) {
    if (column < 0 || row < 0 || column >= width || row >= height) {
      return false;
    }
    int i = row * width + column;
    return closed[i] || opening[i] > 0;
  }

  /** The scale of a drawn tile's base: 1 while marked, shrinking from 1 to 0 as it opens. */
  float baseScale(int column, int row) {
    int i = row * width + column;
    return closed[i] ? 1 : Math.clamp(opening[i] / OPEN_SECONDS, 0, 1);
  }

  /** The side whose overlay this is, or -1. */
  int side() {
    return side;
  }

  /** Whether a tile is marked: for tests. */
  boolean closed(int column, int row) {
    return closed[row * width + column];
  }

  /**
   * The pieces a drawn tile adds at its centre, by the client's rule (16.402.20, {@code
   * FUN_0096a610}), from which of its eight neighbours on screen are drawn.
   *
   * @param up the row step to the tile above on screen: 1 with side 0 at the bottom, -1 with side 1
   * @param right the column step to the tile right of it on screen: the same
   */
  List<Piece> pieces(int column, int row, int up, int right) {
    boolean t = drawn(column, row + up);
    boolean r = drawn(column + right, row);
    boolean b = drawn(column, row - up);
    boolean l = drawn(column - right, row);
    boolean tr = drawn(column + right, row + up);
    boolean br = drawn(column + right, row - up);
    boolean bl = drawn(column - right, row - up);
    boolean tl = drawn(column - right, row + up);
    return pieces(t, r, b, l, tr, br, bl, tl);
  }

  /** The pieces for a tile's neighbours above, right, below, left and on its four diagonals. */
  static List<Piece> pieces(
      boolean t, boolean r, boolean b, boolean l, boolean tr, boolean br, boolean bl, boolean tl) {
    boolean topRight = t || tr || r;
    boolean bottomRight = b || br || r;
    boolean bottomLeft = b || bl || l;
    boolean topLeft = l || tl || t;
    List<Piece> pieces = new ArrayList<>();
    if (!t && topRight && topLeft) {
      pieces.add(Piece.SIDE_TOP);
    }
    if (!r && topRight && bottomRight) {
      pieces.add(Piece.SIDE_RIGHT);
    }
    if (!b && bottomLeft && bottomRight) {
      pieces.add(Piece.SIDE_BOTTOM);
    }
    if (!l && bottomLeft && topLeft) {
      pieces.add(Piece.SIDE_LEFT);
    }
    if (!topRight) {
      pieces.add(Piece.CORNER_RIGHT_TOP);
    }
    if (!bottomRight) {
      pieces.add(Piece.CORNER_RIGHT_BOTTOM);
    }
    if (!bottomLeft) {
      pieces.add(Piece.CORNER_LEFT_BOTTOM);
    }
    if (!topLeft) {
      pieces.add(Piece.CORNER_LEFT_TOP);
    }
    if (t && !tr && r) {
      pieces.add(Piece.INNER_TOP_RIGHT);
    }
    if (b && !br && r) {
      pieces.add(Piece.INNER_BOTTOM_RIGHT);
    }
    if (b && !bl && l) {
      pieces.add(Piece.INNER_BOTTOM_LEFT);
    }
    if (l && !tl && t) {
      pieces.add(Piece.INNER_TOP_LEFT);
    }
    return pieces;
  }

  @Override
  public String toString() {
    return "DeployOverlay[side=" + side + ", alpha=" + alpha + ", closed=" + Arrays.toString(closed) + "]";
  }
}
