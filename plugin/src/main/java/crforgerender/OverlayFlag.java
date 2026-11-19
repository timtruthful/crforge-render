package crforgerender;

/**
 * The client's show flag for the deploy-area overlay and the hold that keeps it set (a code read of
 * 16.402.20, docs/findings/hud.md, "The show flag" and "The hold").
 *
 * <p>Each frame the battle HUD sets the flag from the card selected or dragged ({@link
 * DeployOverlay#show}), and clears it with none, but only while its hold timer is not running. An
 * object whose row has both no-deploy sizes, on a side other than the viewer's, sets the flag and a
 * hold of 3 s as it dies: a tower falling shows the deploy area for 3 s, card or none. The hold runs
 * down by the frame's time while the overlay fades in, and clears the flag as it runs out.
 */
final class OverlayFlag {

  /** The hold a death sets, in seconds (16.402.20, {@code FUN_00940c4c}: 3.0). */
  static final float HOLD_SECONDS = 3;

  /** The row whose death holds the overlay whatever its side (the client's name test). */
  static final String CAPTURE_TOWER = "CaptureTower";

  private boolean shown;

  private float hold;

  /**
   * An object's death, as the object gfx's death virtual sees it (16.402.20, {@code FUN_00940c4c}): the
   * flag is set and held for {@link #HOLD_SECONDS} when its row has both no-deploy sizes and it is not on
   * the viewer's side, or its row is {@link #CAPTURE_TOWER}.
   *
   * @param row the row of what died
   * @param holdsOverlay whether that row has both no-deploy sizes above 0
   * @param viewersSide whether it was on the viewer's side
   */
  void died(String row, boolean holdsOverlay, boolean viewersSide) {
    if (holdsOverlay && (!viewersSide || CAPTURE_TOWER.equals(row))) {
      shown = true;
      hold = HOLD_SECONDS;
    }
  }

  /**
   * A refresh: the flag from the selected card's row unless the hold runs ({@code FUN_009cb0f4}), then the
   * hold run down by the time since the last refresh while the flag is set ({@code FUN_009caf60}).
   *
   * @param card the selected card's row, or null for no card selected
   * @param seconds the time since the last refresh
   * @return whether the overlay fades in this refresh
   */
  boolean update(HudData.CardDeploy card, float seconds) {
    if (hold <= 0) {
      shown = shown(shown, card);
      hold = 0;
    }
    boolean fadesIn = shown;
    if (shown && hold > 0) {
      hold -= seconds;
      if (hold <= 0) {
        shown = false;
      }
    }
    return fadesIn;
  }

  /** Whether a hold runs: the flag stays as a death set it. */
  boolean held() {
    return hold > 0;
  }

  /** A new battle: no flag, no hold. */
  void reset() {
    shown = false;
    hold = 0;
  }

  /**
   * The client's show flag after a refresh with no hold: cleared with no card selected, and else as
   * {@link DeployOverlay#show} has it for the card's row, kept as it was where that keeps it.
   *
   * @param shown the flag before
   * @param card the selected card's row, or null for no card selected
   */
  static boolean shown(boolean shown, HudData.CardDeploy card) {
    if (card == null) {
      return false;
    }
    return switch (DeployOverlay.show(card)) {
      case SHOWN -> true;
      case HIDDEN -> false;
      case KEPT -> shown;
    };
  }
}
