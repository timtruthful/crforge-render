package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TurretTest {

  /** The King's turret clip: 36 frames, so 4n − 4 = 140 steps a turn. */
  private static final int KING = 36;

  @Test
  @DisplayName("up is frame 0, right halfway and down the last frame, unmirrored")
  void halfTurn() {
    assertThat(Turret.frame(0, KING)).isZero();
    assertThat(Turret.frame(90, KING)).isEqualTo(18);
    assertThat(Turret.frame(180, KING)).isEqualTo(35);
    assertThat(Turret.mirrored(0, KING)).isFalse();
    assertThat(Turret.mirrored(90, KING)).isFalse();
    assertThat(Turret.mirrored(180, KING)).isFalse();
  }

  @Test
  @DisplayName("past half a turn by a step it mirrors, counting back from 4n − 5")
  void otherHalf() {
    // 182 degrees is step 70, half of 140: still unmirrored. 183 is step 71: mirrored, as 139 − 71 = 68.
    assertThat(Turret.mirrored(182, KING)).isFalse();
    assertThat(Turret.mirrored(183, KING)).isTrue();
    assertThat(Turret.frame(183, KING)).isEqualTo(34);
    // Left: step 105, mirrored to 34, frame 17.
    assertThat(Turret.mirrored(270, KING)).isTrue();
    assertThat(Turret.frame(270, KING)).isEqualTo(17);
  }

  @Test
  @DisplayName("the last steps before a full turn are unmirrored, and their frame past the clip is 0")
  void nearlyUp() {
    // 358 degrees is step 139 = 4n − 5: unmirrored, frame 70, past the clip, so 0.
    assertThat(Turret.mirrored(358, KING)).isFalse();
    assertThat(Turret.frame(358, KING)).isZero();
    // 357 is step 138: mirrored to 1, frame 1.
    assertThat(Turret.mirrored(357, KING)).isTrue();
    assertThat(Turret.frame(357, KING)).isEqualTo(1);
  }

  @Test
  @DisplayName("the facing angle is whole degrees from 0 to 359, as Facing turns a heading")
  void angle() {
    assertThat(Turret.angle(0, 1000, 0)).isZero();
    assertThat(Turret.angle(1000, 0, 0)).isEqualTo(90);
    assertThat(Turret.angle(0, -1000, 0)).isEqualTo(180);
    assertThat(Turret.angle(-1000, 0, 0)).isEqualTo(270);
    assertThat(Turret.angle(0, 1000, 1)).isEqualTo(180);
  }

  @Test
  @DisplayName("a shot pushes it TurretMovement units away from its aim, easing back as 1 over time")
  void push() {
    assertThat(Turret.push(5, 0)).isEqualTo(5f);
    assertThat(Turret.push(5, 0.2f)).isEqualTo(2.5f);
    assertThat(Turret.push(5, 1)).isCloseTo(5f / 6, within(1e-6f));
    // Aimed up, it goes down the clip; aimed right, it goes left.
    assertThat(Turret.pushX(0, 5)).isCloseTo(0f, within(1e-6f));
    assertThat(Turret.pushY(0, 5)).isCloseTo(5f, within(1e-6f));
    assertThat(Turret.pushX(90, 5)).isCloseTo(-5f, within(1e-5f));
    assertThat(Turret.pushY(90, 5)).isCloseTo(0f, within(1e-5f));
  }
}
