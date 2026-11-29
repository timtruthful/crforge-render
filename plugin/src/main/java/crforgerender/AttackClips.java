package crforgerender;

import java.util.List;

/**
 * Which attack clip slot an attacking character shows, by the attacking branch of client
 * 16.402.20's character graphics update ({@code FUN_00940d44}), so approximated for 16.635
 * (docs/findings/attack-clips.md). The slots are W-05's: 2 {@code attack1}, 6, 7 and 8
 * {@code attack2} to {@code attack4}.
 *
 * <p>A row's clips at slots 2, 6 and 7 are counted (slot 2 always). With two or more:
 *
 * <ul>
 *   <li>a row with {@code AttackStateCount} 2 or more shows them in turn, one a hit, each from
 *       {@code AttackFinishTime} past the hit before ({@link #cycleSlot});
 *   <li>otherwise a row whose attack sequence has more than one step shows the step it holds,
 *       taking the battle's step once that step's clip starts its wind-up ({@link #stepSlot}); a
 *       row with {@code ResetHitTimerWhenNoTarget} also takes it once the held step's clip has
 *       played to its end ({@link #switchSlot} names the clip it takes);
 * </ul>
 *
 * and any other attack shows slot 2.
 */
final class AttackClips {

  /** The step held when none is: the client's -1, set by any update outside an attack. */
  static final int NO_STEP = -1;

  private AttackClips() {
    // Utility class
  }

  /** How a row's attack clip is picked. */
  enum Rule {
    /** Always slot 2. */
    ONE,
    /** By the count of hits past {@code AttackFinishTime}: {@link #cycleSlot}. */
    CYCLE,
    /** By the attack sequence step held: {@link #stepSlot}. */
    SEQUENCE,
    /** As {@link #SEQUENCE}, with {@code ResetHitTimerWhenNoTarget}'s own switch. */
    SEQUENCE_RESET
  }

  /**
   * The rule of a row with these columns and clips.
   *
   * @param clips how many attack clips the row has of {@code attack1}, {@code attack2} and {@code
   *     attack3} ({@link #count})
   */
  static Rule rule(Roster.Attack attack, int clips) {
    if (clips < 2) {
      return Rule.ONE;
    }
    if (attack.stateCount() >= 2) {
      return Rule.CYCLE;
    }
    if (attack.sequence().size() > 1) {
      return attack.resetHitTimerWhenNoTarget() ? Rule.SEQUENCE_RESET : Rule.SEQUENCE;
    }
    return Rule.ONE;
  }

  /** The attack clips the client counts: slot 2's, and slot 6's and 7's where the row has them. */
  static int count(Roster.ClipSet clips) {
    return 1 + (clips.has("attack2") ? 1 : 0) + (clips.has("attack3") ? 1 : 0);
  }

  /**
   * The slot of an {@code AttackStateCount} row: the hits past {@code AttackFinishTime} on the
   * attack timer, counted from none, modulo the clips, the first being slot 2, then 6, then 7.
   */
  static int cycleSlot(int timerMs, int hitSpeedMs, int finishTimeMs, int clips) {
    int cycles = hitSpeedMs <= 0 ? 0 : Math.max(0, timerMs - finishTimeMs) / hitSpeedMs;
    return switch (cycles % clips) {
      case 1 -> 6;
      case 2 -> 7;
      default -> 2;
    };
  }

  /** The slot of an attack sequence entry: 5 + the entry for 1 to 3, else slot 2. */
  static int stepSlot(int entry) {
    return entry >= 1 && entry <= 3 ? entry + 5 : 2;
  }

  /**
   * The slot {@code ResetHitTimerWhenNoTarget}'s switch shows on the update it takes a step: 6 for
   * entry 1, 7 for entry 2, else slot 2 (entry 3 too, unlike {@link #stepSlot}).
   */
  static int switchSlot(int entry) {
    return switch (entry) {
      case 1 -> 6;
      case 2 -> 7;
      default -> 2;
    };
  }

  /** The 2D token of a slot. */
  static String token(int slot) {
    return switch (slot) {
      case 6 -> "attack2";
      case 7 -> "attack3";
      case 8 -> "attack4";
      default -> "attack1";
    };
  }

  /** Whether a step is one of the sequence's. */
  static boolean inSequence(List<Integer> sequence, int step) {
    return step >= 0 && step < sequence.size();
  }

  /**
   * The step to draw: the step held, or, while none is, the battle's (the client then reads the
   * entry before the list, out of its bounds, for a clip at its rest frame; not established).
   */
  static int drawnStep(List<Integer> sequence, int held, int battle) {
    if (held != NO_STEP) {
      return held;
    }
    return inSequence(sequence, battle) ? battle : 0;
  }

  /**
   * Whether a held clip has played to its end and gone back: its frame now is below the frame it
   * showed last, which was its last.
   *
   * @param last the frame it showed last, or -1 where that is not known
   */
  static boolean playedOut(int now, int last, int frames) {
    return last >= 0 && now < last && frames - 1 <= last;
  }

  /**
   * How an attack clip's frame follows the attack timer, by client 16.402.20's frame routine ({@code
   * FUN_00945244}; docs/findings/attack-clips.md, "VisualHitSpeed", {@code attack-clips-009}).
   */
  enum Timing {
    /** W-05's schedule, wrapped each cycle: a row with no first-step VisualHitSpeed. */
    SCHEDULE,
    /**
     * W-05's schedule past its first cycle without the wrap: the row named {@code InfernoDragon_EV1},
     * whose mode is not {@code None}. Only its first cycle's wind-up raises the wind-up flag.
     */
    SCHEDULE_UNWRAPPED,
    /**
     * {@code (timer mod P) * frames / P}, with no label and no wind-up flag: a row with a first-step
     * VisualHitSpeed whose mode is not {@code None}, other than {@code InfernoDragon_EV1}.
     */
    LINEAR
  }

  /** The row the client's frame routine names: it keeps the schedule with a VisualHitSpeed. */
  static final String SCHEDULED_BY_NAME = "InfernoDragon_EV1";

  /**
   * A row's attack clip timing. A first-step VisualHitSpeed with the mode {@code None} keeps the
   * schedule, on the VisualHitSpeed.
   */
  static Timing timing(Roster.Row row) {
    Roster.Attack attack = row.attack();
    if (attack.visualHitSpeedMs() <= 0) {
      return Timing.SCHEDULE;
    }
    if (row.name().equals(SCHEDULED_BY_NAME)) {
      return attack.sequenceMode() != 0 ? Timing.SCHEDULE_UNWRAPPED : Timing.SCHEDULE;
    }
    return attack.sequenceMode() != 0 ? Timing.LINEAR : Timing.SCHEDULE;
  }

  /**
   * The period an attack clip is timed on: the VisualHitSpeed where the row's first step has one,
   * else the hit speed. The client reads the step held's, or the first's; every step of the rows
   * this reaches has the first's (both Inferno Dragons, 1200).
   */
  static int periodMs(Roster.Row row, int hitSpeedMs) {
    int visual = row.attack().visualHitSpeedMs();
    return visual > 0 ? visual : hitSpeedMs;
  }
}
