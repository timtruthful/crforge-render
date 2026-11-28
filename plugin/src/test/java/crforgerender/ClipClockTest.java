package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ClipClockTest {

  /** The Archer's row and clip: HitSpeed 900, 24 frames at 24 fps, action_frame 14. */
  private static int archer(int timerMs) {
    return ClipClock.attackFrame(timerMs, 900, 1000, 24, 14);
  }

  @Test
  @DisplayName("the label falls exactly when the timer reaches the period, on every cycle")
  void labelOnTheHit() {
    assertThat(archer(900)).isEqualTo(14);
    assertThat(archer(1800)).isEqualTo(14);
    assertThat(archer(2700)).isEqualTo(14);
  }

  @Test
  @DisplayName("the wind-up starts 525 ms before the hit, W-05's value for the Archer")
  void windUp() {
    assertThat(archer(374)).isZero();
    assertThat(archer(375)).isZero();
    assertThat(archer(412)).isZero();
    assertThat(archer(413)).isEqualTo(1);
    assertThat(archer(899)).isEqualTo(13);
  }

  @Test
  @DisplayName("after the hit the clip runs on to its last frame, and the next wind-up follows")
  void afterTheHit() {
    assertThat(archer(900 + 374)).isEqualTo(23);
    assertThat(archer(900 + 375)).isZero();
  }

  @Test
  @DisplayName("a clip that fits its period waits on frame 0 between its end and the next wind-up")
  void waitsWhenShorterThanThePeriod() {
    assertThat(ClipClock.attackFrame(1000 + 500, 1000, 800, 16, 8)).isZero();
    assertThat(ClipClock.attackFrame(1000 + 700, 1000, 800, 16, 8)).isEqualTo(2);
  }

  @Test
  @DisplayName("a 24 fps clip takes 1.2 frames a tick, rounded down, and loops")
  void loop() {
    assertThat(ClipClock.loopFrame(0, 24, 16)).isZero();
    assertThat(ClipClock.loopFrame(1, 24, 16)).isEqualTo(1);
    assertThat(ClipClock.loopFrame(5, 24, 16)).isEqualTo(6);
    assertThat(ClipClock.loopFrame(14, 24, 16)).isEqualTo(0);
  }

  @Test
  @DisplayName("a fresh attack's derived timer reaches the period on the tick the battle fires")
  void derivedTimerMeetsTheShot() {
    // Measured on the committed trace: an Archer's arrow is told 9 ticks after ATTACKING is.
    assertThat(AttackTime.derived(400, 900, 9).timerMs()).isEqualTo(900);
  }

  @Test
  @DisplayName("a VisualHitSpeed row in a mode runs its clip linearly over the period")
  void linearOverTheVisualHitSpeed() {
    assertThat(ClipClock.linearAttackFrame(0, 1200, 36)).isZero();
    assertThat(ClipClock.linearAttackFrame(600, 1200, 36)).isEqualTo(18);
    assertThat(ClipClock.linearAttackFrame(1250, 1200, 36)).isEqualTo(1);
  }

  @Test
  @DisplayName("the unwrapped schedule matches the schedule in the first cycle and holds past the clip after")
  void unwrappedSchedule() {
    assertThat(ClipClock.unwrappedAttackFrame(899, 900, 1000, 24, 14)).isEqualTo(archer(899));
    assertThat(ClipClock.unwrappedAttackFrame(900, 900, 1000, 24, 14)).isEqualTo(14);
    assertThat(ClipClock.unwrappedAttackFrame(5000, 900, 1000, 24, 14)).isEqualTo(23);
  }
}
