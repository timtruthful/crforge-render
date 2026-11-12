package crforgerender;

import java.util.List;
import org.crforge.presentation.ArenaProjection;
import org.crforge.presentation.CardCommand;
import org.crforge.presentation.PresentContext;

/**
 * What a press or a release of the viewer's main button on the drawn HUD and arena asks of the
 * host's hand ({@link org.crforge.presentation.PresentationPlugin#cardCommandAt}), so the hand the
 * renderer draws plays cards (docs/parity/README.md, {@code hand-input}). The host carries out every
 * command under its own rules and refuses what they refuse: the plugin only asks.
 *
 * <ul>
 *   <li>A press on a hand card selects it.
 *   <li>A release away from the hand after a press on a card plays it there: a drag from the card
 *       onto the arena. A release back on the hand leaves it selected.
 *   <li>A press and release on the card that was already selected lets it go.
 *   <li>A press away from the hand, with a card selected, plays it at the battle position drawn
 *       under the pixel: a tap on the arena. With none selected, the press is the host's (a hover's
 *       inspect click, or nothing).
 * </ul>
 *
 * The client's own input rules were read only in part: its card item selects on a press, and starts
 * a drag 15 of its touch's units from the press, units not identified, so a release here counts as a
 * drag when it is off the hand. The other moves are the usual touch hand's, chosen; the host's rules
 * decide what plays.
 */
final class HandInput {

  /**
   * A hand card's cell as last painted, in pixels of the plugin's rectangle: columns from its left
   * edge, rows from its bottom edge, as the host counts the pixels it asks about.
   *
   * @param side the side whose hand it is
   * @param slot the hand slot, counted from 0
   */
  record Cell(int side, int slot, float left, float bottom, float right, float top) {

    boolean holds(float x, float y) {
      return x >= left && x <= right && y >= bottom && y <= top;
    }
  }

  /** The card the button went down on, until it comes up, or null. */
  private Cell pressed;

  /** Whether that card was the selected one when the button went down on it. */
  private boolean pressedSelected;

  /** The hand card drawn at a pixel, the last such cell painted, or null. */
  static Cell cellAt(List<Cell> cells, float x, float y) {
    for (int i = cells.size() - 1; i >= 0; i--) {
      if (cells.get(i).holds(x, y)) {
        return cells.get(i);
      }
    }
    return null;
  }

  /**
   * The command for a press or a release.
   *
   * @param cells the hand cards the last paint drew
   * @param projection the camera the last refresh drew the arena with, or null for none yet
   * @param selectedSide the side whose card the host has selected, or {@link
   *     PresentContext#NO_SELECTION}
   * @param selectedSlot its slot, or {@link PresentContext#NO_SELECTION}
   * @param x the pixel column, from the rectangle's left edge
   * @param y the pixel row, from the rectangle's bottom edge
   * @param released false for a press, true for a release
   * @return the command, or null to leave the press or release to the host
   */
  CardCommand command(
      List<Cell> cells,
      ArenaProjection projection,
      int selectedSide,
      int selectedSlot,
      float x,
      float y,
      boolean released) {
    Cell at = cellAt(cells, x, y);
    boolean selection = selectedSide != PresentContext.NO_SELECTION && selectedSlot != PresentContext.NO_SELECTION;
    if (!released) {
      pressed = at;
      if (at != null) {
        pressedSelected = selection && at.side() == selectedSide && at.slot() == selectedSlot;
        return new CardCommand.Select(at.side(), at.slot());
      }
      return selection ? play(projection, x, y) : null;
    }
    Cell from = pressed;
    boolean wasSelected = pressedSelected;
    pressed = null;
    pressedSelected = false;
    if (from == null) {
      return null;
    }
    if (at != null) {
      // Back on the hand: a tap on the card already selected lets it go; otherwise it stays selected.
      return wasSelected && at.side() == from.side() && at.slot() == from.slot()
          ? new CardCommand.Deselect()
          : null;
    }
    return play(projection, x, y);
  }

  /** A play at the battle position drawn under a pixel, or null with no camera reported yet. */
  private static CardCommand play(ArenaProjection projection, float x, float y) {
    return projection == null ? null : new CardCommand.Play(projection.x(x), projection.y(y));
  }
}
