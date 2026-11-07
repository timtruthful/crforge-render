package crforgerender;

import java.util.ArrayList;
import java.util.List;
import org.crforge.presentation.CardFrame;
import org.crforge.presentation.SideFrame;
import org.crforge.presentation.TickFrame;

/**
 * What the HUD shows at a tick, from the frame's read-only values and nothing else: no graphics
 * object, so it can be tested without a display (docs/findings/hud.md).
 *
 * @param tick the frame's tick
 * @param secondsLeft the clock, in whole seconds rounded up
 * @param overtime whether the match is in overtime
 * @param elixirRate the elixir rate, a multiple of the opening rate
 * @param rateAgeTicks how many ticks ago the rate last changed, from which its clip's frame follows
 * @param panels the side at the bottom of the view, then the other
 */
record Hud(
    int tick, int secondsLeft, boolean overtime, int elixirRate, int rateAgeTicks, List<Panel> panels) {

  /** The most elixir a bar holds, in the frame's ten-thousandths. */
  static final int FULL_ELIXIR = 100_000;

  /**
   * One side's panel.
   *
   * @param side the battle's side
   * @param elixir the elixir in ten-thousandths
   * @param wholeElixir the whole elixir
   * @param crowns the crowns the side has taken
   * @param hand the hand's slots, {@link CardFrame#NONE} for an empty one
   * @param next the card that refills the hand next
   */
  record Panel(int side, int elixir, int wholeElixir, int crowns, List<CardFrame> hand, CardFrame next) {

    /** The share of the bar that is full, 0 to 1. */
    float fill() {
      return Math.clamp((float) elixir / FULL_ELIXIR, 0f, 1f);
    }
  }

  /** A clock as the client prints it: minutes, then seconds in two digits. */
  String clock() {
    return secondsLeft / 60 + ":" + (secondsLeft % 60 < 10 ? "0" : "") + secondsLeft % 60;
  }

  /** The multiplier's text, or null at the opening rate, where the client hides its clip. */
  String multiplier() {
    return elixirRate > 1 ? "x" + elixirRate : null;
  }

  /** The state, for the determinism gate. */
  String text() {
    StringBuilder out =
        new StringBuilder("hud ")
            .append(clock())
            .append(overtime ? " overtime" : "")
            .append(" rate ")
            .append(elixirRate)
            .append(" age ")
            .append(rateAgeTicks);
    for (Panel panel : panels) {
      out.append(" | ")
          .append(panel.side)
          .append(' ')
          .append(panel.elixir)
          .append(' ')
          .append(panel.wholeElixir)
          .append(' ')
          .append(panel.crowns)
          .append(' ')
          .append(panel.next.name());
      for (CardFrame card : panel.hand) {
        out.append(',').append(card.name());
      }
    }
    return out.append('\n').toString();
  }

  /** Follows a battle's frames, for what a single frame does not tell: when the rate changed. */
  static final class Tracker {

    private int rate = -1;

    private int changedAt;

    /**
     * The HUD of a frame, or null outside a match.
     *
     * @param frame the frame
     * @param bottomSide the side at the bottom of the view
     */
    Hud of(TickFrame frame, int bottomSide) {
      if (frame.sides().isEmpty()) {
        return null;
      }
      if (frame.elixirRate() != rate) {
        // The first frame is no change: the clip shows settled, not arriving.
        changedAt = rate < 0 ? Integer.MIN_VALUE / 2 : frame.tick();
        rate = frame.elixirRate();
      }
      List<Panel> panels = new ArrayList<>(frame.sides().size());
      for (int want : new int[] {bottomSide, 1 - bottomSide}) {
        for (SideFrame side : frame.sides()) {
          if (side.side() == want) {
            panels.add(
                new Panel(
                    side.side(),
                    side.elixir(),
                    side.wholeElixir(),
                    side.crowns(),
                    side.hand(),
                    side.next()));
          }
        }
      }
      return new Hud(
          frame.tick(),
          Math.ceilDiv(frame.sectionLeftMs(), 1000),
          frame.overtime(),
          frame.elixirRate(),
          frame.tick() - changedAt,
          List.copyOf(panels));
    }
  }
}
