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
 *   <li>A press on a hand card selects it, the selected one too: as the client's card item, which
 *       selects on every press and lets a card go only when it is played or another is selected.
 *   <li>Once the pointer, held from that press, is more than {@link #DRAG_START} of the HUD stage's
 *       units from the press, the card is dragged: it follows the pointer, keeping its offset from
 *       it, and fades towards the arena ({@link #fade}). Once it has faded out, the deploy ghost
 *       shows ({@link Drag#ghost}).
 *   <li>A release away from the hand after a drag whose ghost has shown plays the card there. A
 *       release back on the hand, or before the ghost has shown, leaves it selected, as the client's
 *       does: its item asks the placement only once the ghost shows.
 *   <li>A press away from the hand, with a card selected, plays it at the battle position drawn
 *       under the pixel: a tap on the arena. With none selected, the press is the host's (a hover's
 *       inspect click, or nothing), and its release away from the hand is a tap with no card
 *       selected ({@link #noCardTap}), at which the client shows {@code TID_NO_SPELL_SELECTED_TAP}.
 * </ul>
 *
 * The client starts a drag 15 of its touch's units from the press, units not identified: here they
 * are the HUD stage's. That a tap on the arena plays the selected card is the client's battle
 * screen's, read only in part. The host's rules decide what plays (docs/findings/hud.md, "Playing
 * from the drawn hand").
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

  /**
   * How far the pointer goes from the press before the card is dragged, in the HUD stage's units
   * (16.402.20: a squared distance over 225 of the touch's units, units not identified).
   */
  static final float DRAG_START = 15;

  /**
   * The fade the client takes once the card has faded out: it hides the card, at this scale, and
   * shows the ghost at 1 less it.
   */
  static final float HIDDEN_FADE = 0.01f;

  /**
   * A drag from a hand card, in pixels of the plugin's rectangle (rows from its bottom).
   *
   * @param cell the card dragged
   * @param x the pointer's column now
   * @param y the pointer's row now
   * @param offsetX the card's centre less the pointer where the drag started, across
   * @param offsetY the same, up
   * @param ghost whether the card has faded out since the drag started, so its deploy ghost shows:
   *     the client keeps it shown until the drag ends
   */
  record Drag(Cell cell, float x, float y, float offsetX, float offsetY, boolean ghost) {}

  /** The card the button went down on, until it comes up, or null. */
  private Cell pressed;

  /** Where the button went down on it. */
  private float pressX;

  private float pressY;

  /** The drag from it, or null before one starts. */
  private Drag drag;

  /** Whether the button went down away from the hand with no card selected. */
  private boolean pressedWithNone;

  /** Where the last tap with no card selected came up, not yet taken, or null. */
  private float[] noCardTap;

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
      pressX = x;
      pressY = y;
      drag = null;
      pressedWithNone = at == null && !selection;
      if (at != null) {
        return new CardCommand.Select(at.side(), at.slot());
      }
      return selection ? play(projection, x, y) : null;
    }
    Cell from = pressed;
    Drag dragged = drag;
    boolean withNone = pressedWithNone;
    pressed = null;
    drag = null;
    pressedWithNone = false;
    // The client's battle screen takes a release on the arena whose press no selected card took and
    // shows its text there (16.402.20, FUN_00ce1120).
    if (withNone && at == null) {
      noCardTap = new float[] {x, y};
    }
    // A release back on the hand leaves the card selected, as does one before the drag's ghost has
    // shown; one away from it once the ghost has shown plays the card there.
    return from == null || at != null || dragged == null || !dragged.ghost() ? null : play(projection, x, y);
  }

  /**
   * A move of the pointer ({@link org.crforge.presentation.PresentationPlugin#pointerMoved}): it
   * starts and moves a drag from the card pressed, once it is more than {@code start} pixels from
   * the press, and a move with the button up ends any drag.
   *
   * @param x the pixel column, from the rectangle's left edge
   * @param y the pixel row, from the rectangle's bottom edge
   * @param held whether the button is held from a press on the rectangle
   * @param start {@link #DRAG_START} in pixels
   */
  void pointerMoved(float x, float y, boolean held, float start) {
    if (!held) {
      pressed = null;
      drag = null;
      pressedWithNone = false;
      return;
    }
    if (pressed == null) {
      return;
    }
    if (drag == null) {
      float dx = x - pressX;
      float dy = y - pressY;
      if (dx * dx + dy * dy <= start * start) {
        return;
      }
      float centreX = (pressed.left() + pressed.right()) / 2;
      float centreY = (pressed.bottom() + pressed.top()) / 2;
      drag = new Drag(pressed, x, y, centreX - x, centreY - y, false);
      return;
    }
    drag = new Drag(drag.cell(), x, y, drag.offsetX(), drag.offsetY(), drag.ghost());
  }

  /**
   * Where the last tap on the arena with no card selected came up, in pixels (rows from the bottom),
   * once: null after it is taken, or with none.
   */
  float[] noCardTap() {
    float[] tap = noCardTap;
    noCardTap = null;
    return tap;
  }

  /** The drag under way, or null. */
  Drag drag() {
    return drag;
  }

  /**
   * Takes the card's fade as last drawn: once it has faded out, the drag's ghost shows, until the
   * drag ends (16.402.20: the item's ghost flag is set when the card hides and cleared only by a new
   * drag).
   */
  void faded(float fade) {
    if (drag != null && fade <= 0 && !drag.ghost()) {
      drag = new Drag(drag.cell(), drag.x(), drag.y(), drag.offsetX(), drag.offsetY(), true);
    }
  }

  /**
   * The client's fade of a dragged card (16.402.20, {@code FUN_009e1fb8}): its alpha and scale, 1
   * while the pointer is not past the card's place towards the arena, then {@code 1 - (d /
   * range)^4}, where {@code d} is how far past it is and {@code range} how far the deploy line is
   * from the place (at least 1), and 0 once that reaches 0, when the card hides (the client then
   * takes {@link #HIDDEN_FADE}).
   * All three are along one axis, in the HUD stage's units.
   *
   * @param place the card's place
   * @param line the deploy line
   * @param pointer the pointer
   * @param toward 1 when the arena lies towards greater values, -1 when towards smaller
   */
  static float fade(float place, float line, float pointer, int toward) {
    float range = Math.max(1, toward * (line - place));
    float past = toward * (pointer - place);
    if (past <= 0) {
      return 1;
    }
    float share = (past / range) * (past / range);
    float fade = Math.min(1, 1 - share * share);
    return Math.max(0, fade);
  }

  /**
   * The deploy ghost's own alpha at a card's fade: 1 less it, the hidden card's taken as {@link
   * #HIDDEN_FADE}. The client sets it on the ghost's placement marker and level text, which the renderer
   * does not draw; the ghost's units keep the drag alpha ({@link HudData#dragObjectAlpha}).
   */
  static float ghostAlpha(float fade) {
    return 1 - (fade <= 0 ? HIDDEN_FADE : fade);
  }

  /** A play at the battle position drawn under a pixel, or null with no camera reported yet. */
  private static CardCommand play(ArenaProjection projection, float x, float y) {
    return projection == null ? null : new CardCommand.Play(projection.x(x), projection.y(y));
  }
}
