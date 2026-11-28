package crforgerender;

/**
 * A dashing unit's clip, by client 16.402.20's character graphics update (docs/findings/dash-leap.md;
 * approximated: code 16.402.20, art 16.635).
 *
 * <p>Which clip: in logic state 1 (MOVING), while the targeting component's dash wind-up timer runs, the
 * update takes slot 4, the first run variant, for a row with {@code JumpHeight} (row {@code +0x44c}),
 * else slot 1, idle, over the charge's slot. In logic state 3 (DASHING) it takes a run variant. On
 * 16.635 the variant is named {@code dash1} where a row has one, else {@code jump1}: the Mega Knight's
 * and its evolution's {@code jump1} is the only clip that carries the labels the variant's frame rule
 * reads.
 *
 * <p>Which frame, for a variant clip that carries the labels: while the wind-up runs, from {@code
 * charge_start} to {@code charge_end} over {@code DashCooldown}; in DASHING, from {@code jump_start} to
 * {@code jump_end} over {@code DashConstantTime} while the dash flies, then from {@code recover_start} to
 * {@code recover_end} over {@code DashLandingTime} while it holds after landing.
 *
 * <p>The battle tells the wind-up's start, the dash's start and its landing (fork PR #14), not the
 * timers: each is counted from its told tick at an unscaled 50 ms a tick. The wind-up timer is loaded
 * and stepped on its start's tick; the flight's time is whole at the dash's start's tick; the landing
 * hold reads 100 on its landing's tick (the fork seeds it at 50 and its state visit adds 50 the same
 * tick, which the hold's told length bears out).
 */
final class DashClips {

  /** A tick, in the timers' milliseconds. */
  static final int TICK_MS = ClipClock.TICK_MS;

  /** No tick told. */
  static final int NONE = -1;

  private DashClips() {}

  /**
   * Whether a told wind-up still runs at a tick: from its start until its timer, loaded with {@code
   * DashCooldown} and stepped by 50 on its start's tick, reaches 0, where the dash starts.
   *
   * @param windUpTick the tick the wind-up was told to start, {@link #NONE} for none since the last
   *     dash start
   * @param cooldownMs the row's DashCooldown
   * @param tick the tick shown
   */
  static boolean windingUp(int windUpTick, int cooldownMs, int tick) {
    return windUpTick != NONE && cooldownMs > 0 && timer(windUpTick, cooldownMs, tick) > 0;
  }

  /** The wind-up timer at a tick: loaded and stepped once on its start's tick. */
  static int timer(int windUpTick, int cooldownMs, int tick) {
    return cooldownMs - TICK_MS * (tick - windUpTick + 1);
  }

  /**
   * The token a MOVING unit shows while its wind-up runs: the run variant for a row with JumpHeight,
   * else idle; null where the row lacks the clip, and the token the state asked for is kept.
   */
  static String windUpToken(Roster.Row row, Roster.ClipSet clips) {
    if (row.dash().jumpHeight() > 0) {
      return variant(clips);
    }
    return clips.has("idle1") ? "idle1" : null;
  }

  /** The run variant's token on 16.635: {@code dash1}, else {@code jump1}; null for none. */
  static String variant(Roster.ClipSet clips) {
    if (clips.has("dash1")) {
      return "dash1";
    }
    return clips.has("jump1") ? "jump1" : null;
  }

  /**
   * The frame of a variant clip by its labels, or -1 where the client's label rule does not time it
   * (a label pair missing, or no told moment to count from).
   *
   * @param clip the clip shown
   * @param dash the row's dash columns
   * @param dashing whether the unit is told DASHING; else it is told MOVING in a wind-up
   * @param windUpTick the told wind-up's start, {@link #NONE} for none
   * @param startTick the told dash start of this dash, {@link #NONE} for none
   * @param landTick the told landing of this dash, {@link #NONE} for none
   * @param tick the tick shown
   */
  static int frame(
      ScArt.Clip clip, Roster.Dash dash, boolean dashing, int windUpTick, int startTick, int landTick, int tick) {
    if (!dashing || windingUp(windUpTick, dash.cooldownMs(), tick)) {
      if (!windingUp(windUpTick, dash.cooldownMs(), tick)) {
        return -1;
      }
      int start = clip.label("charge_start");
      int end = clip.label("charge_end");
      if (start < 0 || end < 0) {
        return -1;
      }
      int elapsed = dash.cooldownMs() - timer(windUpTick, dash.cooldownMs(), tick);
      return clamp(clip, start + (end - start) * elapsed / dash.cooldownMs());
    }
    if (landTick != NONE && dash.landingTimeMs() > 0) {
      int start = clip.label("recover_start");
      int end = clip.label("recover_end");
      if (start < 0 || end < 0) {
        return -1;
      }
      int held = 2 * TICK_MS + TICK_MS * (tick - landTick);
      return clamp(clip, Math.min(start + (end - start) * held / dash.landingTimeMs(), end));
    }
    if (startTick != NONE && dash.constantTimeMs() > 0) {
      int remaining = dash.constantTimeMs() - TICK_MS * (tick - startTick);
      int start = clip.label("jump_start");
      int end = clip.label("jump_end");
      if (remaining <= 0 || start < 0 || end < 0) {
        return -1;
      }
      int flown = dash.constantTimeMs() - remaining;
      return clamp(clip, Math.min(start + flown * (end - start) / dash.constantTimeMs(), end));
    }
    return -1;
  }

  private static int clamp(ScArt.Clip clip, int frame) {
    return Math.max(0, Math.min(frame, clip.frameCount() - 1));
  }
}
