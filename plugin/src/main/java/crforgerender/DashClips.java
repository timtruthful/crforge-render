package crforgerender;

import org.crforge.presentation.DashTimerFrame;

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
 * <p>The battle tells the three timers the rule reads after each tick (fork PR #23, {@link
 * DashTimerFrame}): the targeting component's wind-up timer ({@code +0x48}), the movement component's
 * flight time left ({@code +0x218}) and the entity's landing hold ({@code +0x1f0}).
 */
final class DashClips {

  private DashClips() {}

  /** Whether the dash wind-up timer runs: above 0, where the client shows the wind-up. */
  static boolean windingUp(DashTimerFrame timers) {
    return timers.windupMs() > 0;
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
   * (a label pair missing, or no timer running). In DASHING: with the wind-up timer above 0, from
   * {@code charge_start} to {@code charge_end} by it; else with no landing hold and flight time left,
   * from {@code jump_start} to {@code jump_end} by the time flown, at most {@code jump_end}; else with a
   * landing hold, from {@code recover_start} to {@code recover_end} by it, at most {@code recover_end}.
   * Outside DASHING, the charge's while the wind-up timer runs, for a row with JumpHeight.
   *
   * @param clip the clip shown
   * @param dash the row's dash columns
   * @param dashing whether the unit is told DASHING; else it is told MOVING
   * @param timers the unit's dash timers as told this tick
   */
  static int frame(ScArt.Clip clip, Roster.Dash dash, boolean dashing, DashTimerFrame timers) {
    if (windingUp(timers) && (dashing || dash.jumpHeight() > 0)) {
      return labelled(clip, "charge", dash.cooldownMs() - timers.windupMs(), dash.cooldownMs(), false);
    }
    if (!dashing) {
      return -1;
    }
    if (timers.landingHoldMs() < 1 && timers.flightTimeLeftMs() > 0) {
      int flown = dash.constantTimeMs() - timers.flightTimeLeftMs();
      return labelled(clip, "jump", flown, dash.constantTimeMs(), true);
    }
    if (timers.landingHoldMs() >= 1) {
      return labelled(clip, "recover", timers.landingHoldMs(), dash.landingTimeMs(), true);
    }
    return -1;
  }

  /**
   * A frame between a label pair's start and end, {@code part / whole} of the way; -1 where a label is
   * missing or the whole is not above 0.
   */
  private static int labelled(ScArt.Clip clip, String pair, int part, int whole, boolean capped) {
    int start = clip.label(pair + "_start");
    int end = clip.label(pair + "_end");
    if (start < 0 || end < 0 || whole <= 0) {
      return -1;
    }
    int frame = start + (end - start) * part / whole;
    return clamp(clip, capped ? Math.min(frame, end) : frame);
  }

  private static int clamp(ScArt.Clip clip, int frame) {
    return Math.max(0, Math.min(frame, clip.frameCount() - 1));
  }
}
