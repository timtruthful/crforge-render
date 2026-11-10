package crforgerender;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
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
 * @param overtimeAgeTicks how many ticks ago overtime began, from which the clock's move between its
 *     clips follows
 * @param banner the screen banner playing, or null
 * @param panels the side at the bottom of the view, then the other
 */
record Hud(
    int tick,
    int secondsLeft,
    boolean overtime,
    int elixirRate,
    int rateAgeTicks,
    int overtimeAgeTicks,
    Banner banner,
    List<Panel> panels) {

  /** The most elixir a bar holds, in the frame's ten-thousandths. */
  static final int FULL_ELIXIR = 100_000;

  /** The client's HUD clips run at 30 frames a second, against 50 ms a tick. */
  static final float CLIP_FRAMES_A_TICK = 1.5f;

  /** Settled: as if a change happened long before the first frame this run saw. */
  static final int LONG_AGO = Integer.MAX_VALUE / 4;

  /** The banner at 60 seconds left (a code read of 16.402.20). */
  static final String BANNER_60 = "print_60secondsLeft_overtime";

  /** The banner at 30 seconds left. */
  static final String BANNER_30 = "print_30secondsLeft";

  /** The banner of a new elixir rate. */
  static final String BANNER_RATE = "print_elixir_speed";

  /**
   * A screen banner, played once from its first frame.
   *
   * @param clip its export in sc/ui.sc
   * @param ageTicks how many ticks ago it started
   * @param rate the elixir rate it announces, for the rate's banner; 0 otherwise
   */
  record Banner(String clip, int ageTicks, int rate) {

    /** The clip's frame now. */
    int frame() {
      return (int) (ageTicks * CLIP_FRAMES_A_TICK);
    }
  }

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

  /**
   * How many ticks ago the multiplier's clip started. Moving into overtime, the client hides the
   * clock's old clip and shows the new one's, which plays from its first frame (a code read of
   * 16.402.20).
   */
  int multiplierAgeTicks() {
    return overtime ? Math.min(rateAgeTicks, overtimeAgeTicks) : rateAgeTicks;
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
            .append(rateAgeTicks)
            .append(" overtime-age ")
            .append(overtimeAgeTicks);
    if (banner != null) {
      out.append(" banner ").append(banner.clip).append(' ').append(banner.ageTicks).append(' ').append(banner.rate);
    }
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

  /**
   * Follows a battle's frames, for what a single frame does not tell: when the rate changed, when
   * overtime began, and which banner plays. The banners follow the client's HUD update (a code read
   * of 16.402.20, docs/findings/hud.md): crossing 60 or 30 seconds left within a section starts its
   * banner, and a new rate's banner waits until the banner before it has played out. One banner plays
   * at a time, and a new one replaces the one before.
   */
  static final class Tracker {

    private final ToIntFunction<String> clipFrames;

    private int lastTick = Integer.MIN_VALUE;

    private int rate = -1;

    private int changedAt;

    private boolean overtime;

    private int overtimeAt;

    private int secondsLeft;

    private String banner;

    private int bannerAt;

    private int bannerRate;

    private boolean ratePending;

    /** @param clipFrames a banner clip's frame count, from which it is known to have played out */
    Tracker(ToIntFunction<String> clipFrames) {
      this.clipFrames = clipFrames;
    }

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
      int seconds = Math.ceilDiv(frame.sectionLeftMs(), 1000);
      if (frame.tick() != lastTick) {
        follow(frame, seconds);
        lastTick = frame.tick();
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
      Banner playing =
          banner == null || playedOut(frame.tick()) ? null : new Banner(banner, frame.tick() - bannerAt, bannerRate);
      return new Hud(
          frame.tick(),
          seconds,
          frame.overtime(),
          frame.elixirRate(),
          age(frame.tick(), changedAt),
          age(frame.tick(), overtimeAt),
          playing,
          List.copyOf(panels));
    }

    private void follow(TickFrame frame, int seconds) {
      int tick = frame.tick();
      if (rate < 0) {
        // The first frame is no change: what it shows is settled, not arriving.
        rate = frame.elixirRate();
        changedAt = Integer.MIN_VALUE;
        overtime = frame.overtime();
        overtimeAt = Integer.MIN_VALUE;
        secondsLeft = seconds;
        return;
      }
      boolean sameSection = frame.overtime() == overtime;
      if (frame.overtime() && !overtime) {
        overtimeAt = tick;
      }
      if (sameSection && seconds <= 30 && secondsLeft > 30) {
        start(BANNER_30, tick, 0);
      } else if (sameSection && seconds <= 60 && secondsLeft > 60) {
        start(BANNER_60, tick, 0);
      }
      if (frame.elixirRate() != rate) {
        changedAt = tick;
        ratePending = frame.elixirRate() > 0;
      }
      if (ratePending && (banner == null || playedOut(tick))) {
        start(BANNER_RATE, tick, frame.elixirRate());
        ratePending = false;
      }
      rate = frame.elixirRate();
      overtime = frame.overtime();
      secondsLeft = seconds;
    }

    private void start(String clip, int tick, int announced) {
      banner = clip;
      bannerAt = tick;
      bannerRate = announced;
    }

    private boolean playedOut(int tick) {
      return (int) ((tick - bannerAt) * CLIP_FRAMES_A_TICK) >= clipFrames.applyAsInt(banner);
    }

    private static int age(int tick, int at) {
      return at == Integer.MIN_VALUE ? LONG_AGO : tick - at;
    }
  }
}
