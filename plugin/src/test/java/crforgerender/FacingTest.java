package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class FacingTest {

  private static Facing facing(int headingX, int headingY, int bottomSide) {
    Facing facing = new Facing(9);
    facing.update(headingX, headingY, bottomSide, 0);
    return facing;
  }

  @Test
  @DisplayName("up shows the back view, down the front, each with side 0 at the bottom")
  void upAndDown() {
    assertThat(facing(0, 100, 0).clip()).isEqualTo(0);
    assertThat(facing(0, -100, 0).clip()).isEqualTo(8);
  }

  @Test
  @DisplayName("right is the art as drawn, left the same clip mirrored")
  void rightAndLeft() {
    Facing right = facing(100, 0, 0);
    assertThat(right.clip()).isEqualTo(4);
    assertThat(right.mirrored()).isFalse();
    Facing left = facing(-100, 0, 0);
    assertThat(left.clip()).isEqualTo(4);
    assertThat(left.mirrored()).isTrue();
  }

  @Test
  @DisplayName("the view half a turn round shows the same heading the other way")
  void otherView() {
    assertThat(facing(0, 100, 1).clip()).isEqualTo(8);
    assertThat(facing(0, -100, 1).clip()).isEqualTo(0);
    assertThat(facing(100, 0, 1).mirrored()).isTrue();
    assertThat(facing(-100, 0, 1).mirrored()).isFalse();
  }

  @Test
  @DisplayName("straight up and down keep the mirror from before")
  void mirrorHistory() {
    Facing facing = facing(-100, 0, 0);
    facing.update(0, 100, 0, Facing.CHANGE_LIMIT_TICKS);
    assertThat(facing.clip()).isEqualTo(0);
    assertThat(facing.mirrored()).isTrue();
  }

  @Test
  @DisplayName("a change within half a second of the last waits")
  void changeLimit() {
    Facing facing = facing(0, 100, 0);
    facing.update(100, 0, 0, Facing.CHANGE_LIMIT_TICKS - 1);
    assertThat(facing.clip()).isEqualTo(0);
    facing.update(100, 0, 0, Facing.CHANGE_LIMIT_TICKS);
    assertThat(facing.clip()).isEqualTo(4);
  }

  @Test
  @DisplayName("no heading keeps the direction shown")
  void noHeading() {
    Facing facing = facing(100, 0, 0);
    facing.update(0, 0, 0, 100);
    assertThat(facing.clip()).isEqualTo(4);
  }
}
