package crforgerender;

/**
 * Which frame of a clip a tick shows: a pure function of the tick clock, so that a frame never
 * depends on how fast the display runs. Between ticks the frame holds (W-13: clip phase snaps to
 * the tick clock).
 */
final class ClipClock {

  /** Milliseconds a battle tick covers. */
  static final int TICK_MS = 50;

  private ClipClock() {
    // Utility class
  }

  /**
   * The frame of an attack clip for an attack timer, by the client's rule (W-05,
   * docs/findings/event-emission.md, "Attack clip timing"): the clip is scheduled backwards from
   * the hit, so that its label falls exactly when the timer reaches the period.
   *
   * @param timerMs the attack timer, counting up from the load time on the first attack
   * @param periodMs the attack period, the row's HitSpeed
   * @param durationMs the clip's length at its own rate
   * @param frames the clip's frames
   * @param label the clip's {@code action_frame}
   * @return the frame, within the clip
   */
  static int attackFrame(int timerMs, int periodMs, int durationMs, int frames, int label) {
    int window = Math.min(periodMs, durationMs);
    int lead = Math.max(1, window * label / frames);
    int frame;
    if (timerMs < periodMs) {
      frame = timerMs < periodMs - lead ? 0 : (timerMs - (periodMs - lead)) * label / lead;
    } else {
      int cycle = timerMs % periodMs;
      if (cycle < window - lead) {
        frame = label + cycle * label / lead;
      } else if (cycle < periodMs - lead) {
        frame = 0;
      } else {
        frame = (cycle - (periodMs - lead)) * label / lead;
      }
    }
    return Math.min(frame, frames - 1);
  }

  /**
   * Whether {@link #attackFrame} shows the follow-through of the hit the timer last reached, after
   * its label, rather than the wind-up to the next hit or the rest frame before it: from the first
   * hit on, while the cycle is short of the clip's window less its lead.
   */
  static boolean followsThrough(int timerMs, int periodMs, int durationMs, int frames, int label) {
    int window = Math.min(periodMs, durationMs);
    int lead = Math.max(1, window * label / frames);
    return timerMs >= periodMs && timerMs % periodMs < window - lead;
  }

  /**
   * The frame of a looping clip played at its own rate from the tick a state began: one tick is 1.2
   * frames of a 24 fps clip, rounded down.
   *
   * @param ticksInState the ticks since the state began
   * @param fps the clip's rate
   * @param frames the clip's frames
   * @return the frame, within the clip
   */
  static int loopFrame(int ticksInState, int fps, int frames) {
    return (int) ((long) ticksInState * TICK_MS * fps / 1000 % frames);
  }
}
