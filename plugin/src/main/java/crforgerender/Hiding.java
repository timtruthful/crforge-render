package crforgerender;

/**
 * What a row that hides while it does not attack, such as the Tesla, shows: its timeline's frame
 * from its hide counter, by the client's rule (docs/findings/hiding-buildings.md).
 *
 * <p>The counter is the battle's: 0 while the row is up, climbing to the hide time as it goes down,
 * exactly the hide time while it is hidden, on past it as it comes back up, and negative as it comes
 * back up from part-way down. The API tells only whether the row is hidden, not the counter, so
 * {@link #visit} steps it again from the states the battle tells, as the battle steps it, and a tick
 * that says hidden sets it to the hide time (docs/parity/README.md, hiding).
 */
final class Hiding {

  static final String HIDE_START = "hide_start";

  static final String HIDE_END = "hide_end";

  static final String APPEAR_START = "appear_start";

  static final String APPEAR_END = "appear_end";

  /** The counter's step a tick without a speed buff: a tick's milliseconds. */
  static final int STEP_MS = ClipClock.TICK_MS;

  private Hiding() {
    // Utility class
  }

  /** Whether a clip has the four labels the rule reads. */
  static boolean has(ScArt.Clip clip) {
    return clip.label(HIDE_START) >= 0
        && clip.label(HIDE_END) >= 0
        && clip.label(APPEAR_START) >= 0
        && clip.label(APPEAR_END) >= 0;
  }

  /**
   * The frame a counter shows, by the client 16.402.20's character update: the counter's size
   * within the hide time runs {@code hide_start} to {@code hide_end}, and past it, within the up
   * time, {@code appear_start} to {@code appear_end}. Up, attacking or deploying, at 0, it is {@code
   * hide_start}. Rounded down, in single precision, as the client does.
   *
   * @param counter the battle's hide counter
   * @param hideTimeMs the row's {@code HideTimeMs}
   * @param upTimeMs the row's {@code UpTimeMs}
   * @param clip the row's timeline, with the four labels
   * @return the frame, within the clip
   */
  static int frame(int counter, int hideTimeMs, int upTimeMs, ScArt.Clip clip) {
    int size = Math.abs(counter);
    int start;
    int end;
    int along;
    int over;
    if (hideTimeMs < size) {
      start = clip.label(APPEAR_START);
      end = clip.label(APPEAR_END);
      along = size - hideTimeMs;
      over = upTimeMs;
    } else {
      start = clip.label(HIDE_START);
      end = clip.label(HIDE_END);
      along = size;
      over = hideTimeMs;
    }
    int frame = over <= 0 ? start : start + (int) ((float) (end - start) * (float) along / (float) over);
    return Math.max(0, Math.min(clip.frameCount() - 1, frame));
  }

  /**
   * One step of the battle's hide counter, for a row that hides while it does not attack: crforge
   * {@code core/src/main/java/org/crforge/core/pathfinding/state/HideHandler.java} {@code visit} @
   * e7eecc41ca3a1419a5c776d0fefa1aa5e43165ca, without its effects. It hides outside the attacking
   * and deploying states.
   *
   * @param counter the counter before the step
   * @param holds whether the state holds it up: attacking or deploying
   * @param step the step: {@link #STEP_MS} without a speed buff
   * @param hideTimeMs the row's {@code HideTimeMs}
   * @param upTimeMs the row's {@code UpTimeMs}
   * @return the counter after the step
   */
  static int visit(int counter, boolean holds, int step, int hideTimeMs, int upTimeMs) {
    boolean hide = !holds;
    if (step == 0) {
      return counter;
    }
    int start = counter;
    int stored = counter;
    int period = hideTimeMs + upTimeMs;
    int next = start + step;
    // Coming up from part-way down and past 0: counted again from 0, a whole period on.
    if (start < 0 && next >= 0) {
      start = 0;
      next = next + period;
      stored = 0;
    }
    if (next < 0) {
      if (!hide) {
        return next;
      }
      next = -next;
      stored = Math.max(next - step, 0);
      return goingDown(stored, next, period, hideTimeMs);
    }
    int current = stored;
    boolean keepsOn = start < hideTimeMs && current >= 1 ? hide : true;
    if (!keepsOn) {
      // Going down and attacking: turn back up.
      int back = -next;
      current = Math.max(back - step, -hideTimeMs);
      stored = current;
      if (next != 0) {
        return back;
      }
    }
    if (hide) {
      return goingDown(stored, next, period, hideTimeMs);
    }
    if (current == 0) {
      return 0;
    }
    if (next <= period) {
      return wrap(next, period);
    }
    return 0;
  }

  private static int goingDown(int stored, int next, int period, int hideTimeMs) {
    if (next < hideTimeMs) {
      return wrap(next, period);
    }
    if (stored <= hideTimeMs) {
      return hideTimeMs;
    }
    return wrap(next, period);
  }

  private static int wrap(int next, int period) {
    int quotient = period == 0 ? 0 : next / period;
    return next - quotient * period;
  }
}
