package crforgerender.harness;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * The offline run's clock ({@link RenderReplay.FixedClock}): its time follows the ticks told and the
 * share of the tick, not the wall clock, so the fades the plugin times by it are the same however
 * fast a run goes.
 */
class FixedClockTest {

  private static final long TICK = RenderReplay.FixedClock.TICK_NANOS;

  @Test
  void timeIsTheTicksToldAndTheShareOfTheTick() {
    RenderReplay.FixedClock clock = new RenderReplay.FixedClock();
    clock.ticked();
    clock.alpha = 1f / 3;
    long first = clock.nanos();
    clock.alpha = 2f / 3;
    long second = clock.nanos();
    clock.alpha = 1;
    long third = clock.nanos();
    clock.ticked();
    clock.alpha = 1f / 3;
    long fourth = clock.nanos();
    assertThat(first).isEqualTo(TICK + TICK / 3 + 1);
    assertThat(second - first).isBetween(TICK / 3 - 1, TICK / 3 + 1);
    assertThat(third).isEqualTo(2 * TICK);
    assertThat(fourth - third).isBetween(TICK / 3 - 1, TICK / 3 + 1);
  }

  @Test
  void aSweepsOneRefreshATickIsATickApart() {
    RenderReplay.FixedClock clock = new RenderReplay.FixedClock();
    clock.alpha = 1;
    clock.ticked();
    long before = clock.nanos();
    clock.ticked();
    assertThat(clock.nanos() - before).isEqualTo(TICK);
  }
}
