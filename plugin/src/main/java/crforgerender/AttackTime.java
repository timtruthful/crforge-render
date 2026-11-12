package crforgerender;

import org.crforge.presentation.AttackFrame;
import org.crforge.presentation.EntityFrame;

/**
 * Where an attack stands for what the renderer draws and sounds of it: the battle's attack timer
 * and the period its hits repeat at (docs/parity/README.md, attack-timer).
 *
 * <p>The battle tells both on each character's frame ({@link EntityFrame#attack()}, crforge {@code
 * presentation-api/.../AttackFrame.java} @ 02f70e6e41b0c34f1a777c8cbe2a38a16dda193d), as its
 * targeting holds them after the tick: a hit is due on the tick the timer crosses a multiple of the
 * hit speed, a retarget keeps or rebases the timer as the battle does, and a buff that changes
 * attack speed already scales the timer's step. Only a frame built without attack timing ({@link
 * AttackFrame#NONE}, as tests and harness tools build them) has the timer derived instead, from the
 * tick the state began.
 *
 * @param timerMs the attack timer, counting up from the load time on the first attack
 * @param periodMs the attack period, the hit speed
 */
record AttackTime(int timerMs, int periodMs) {

  /**
   * An entity's attack time: the battle's own when its frame tells one, else derived.
   *
   * @param entity the entity's frame at the tick
   * @param loadTimeMs the row's load time, for a derived timer
   * @param hitSpeedMs the row's hit speed, for a derived timer
   * @param ticksInState the ticks since the attacking state began, for a derived timer
   * @return the attack time
   */
  static AttackTime of(EntityFrame entity, int loadTimeMs, int hitSpeedMs, int ticksInState) {
    return told(entity) ? new AttackTime(entity.attack().timerMs(), entity.attack().hitSpeedMs())
        : derived(loadTimeMs, hitSpeedMs, ticksInState);
  }

  /** Whether an entity's frame tells its attack timing: a character's or crown tower's does. */
  static boolean told(EntityFrame entity) {
    return entity.attack().hitSpeedMs() > 0;
  }

  /**
   * The attack time derived for a frame that tells none: the battle credits the load time and
   * advances the timer in the tick the attack starts (crforge {@code
   * core/.../pathfinding/target/AttackTimerAdvance.java} @
   * 02f70e6e41b0c34f1a777c8cbe2a38a16dda193d), so it agrees with the battle's for a unit that starts
   * attacking afresh at one tick a step, and with nothing after a retarget or under a speed buff.
   */
  static AttackTime derived(int loadTimeMs, int hitSpeedMs, int ticksInState) {
    return new AttackTime(loadTimeMs + (ticksInState + 1) * ClipClock.TICK_MS, hitSpeedMs);
  }

  /**
   * Whether the wind-up starts on this tick (W-05, docs/findings/event-emission.md): the timer is in
   * the stretch {@code lead} short of a hit, and either the attack has no previous tick, or the
   * timer was not in the stretch on it, or it was in another cycle's: a hit was due in between, or
   * the battle set the timer back.
   *
   * @param previousTimerMs the timer on the attack's previous tick, or negative for none
   * @param leadMs the clip's lead, W-05's {@code u}
   */
  boolean windsUp(int previousTimerMs, int leadMs) {
    if (periodMs <= 0) {
      return false;
    }
    int start = periodMs - leadMs;
    if (timerMs % periodMs < start) {
      return false;
    }
    return previousTimerMs < 0
        || previousTimerMs % periodMs < start
        || previousTimerMs / periodMs != timerMs / periodMs;
  }
}
