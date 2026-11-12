package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.SplittableRandom;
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
  @DisplayName("the angle is the heading's in game units, as the client's, not the one it runs at on screen")
  void angleInGameUnits() {
    // The client takes the logic object's own angle (FUN_00944f78, docs/findings/aim-angles.md),
    // with no screen mapping, so a game unit counts the same both ways.
    assertThat(Facing.angle(100, 100, 0) % 360).isCloseTo(45.0, within(1e-9));
    assertThat(Facing.angle(100, -100, 0) % 360).isCloseTo(135.0, within(1e-9));
    // 1000 across and 1280 along is 52 degrees off the arena's width: angle 38, bucket 1 of 18 at 9
    // directions. Taken on screen (0.03 across, 0.024 along) it would run 45.7 degrees off the
    // width, angle 44.3, bucket 2.
    assertThat(Facing.bucket(Facing.angle(1000, 1280, 0), 9)).isEqualTo(1);
  }

  @Test
  @DisplayName("no heading keeps the direction shown")
  void noHeading() {
    Facing facing = facing(100, 0, 0);
    facing.update(0, 0, 0, 100);
    assertThat(facing.clip()).isEqualTo(4);
  }

  @Test
  @DisplayName("a half turn is what the rule reaches in the other view, for any count and history")
  void halfTurnMatchesTheRule() {
    for (int directions : new int[] {1, 2, 3, 5, 9, 18}) {
      SplittableRandom random = new SplittableRandom(directions);
      Facing here = new Facing(directions);
      Facing there = new Facing(directions);
      here.start(0, 0);
      there.start(directions - 1, 0);
      int tick = 0;
      for (int step = 0; step < 2000; step++) {
        tick += random.nextInt(1, 2 * Facing.CHANGE_LIMIT_TICKS);
        // Small headings land on straight up and down often, large ones between them.
        int range = step % 2 == 0 ? 3 : 100;
        int headingX = random.nextInt(-range, range + 1);
        int headingY = random.nextInt(-range, range + 1);
        here.update(headingX, headingY, 0, tick);
        there.update(headingX, headingY, 1, tick);
        int clip = here.clip();
        boolean mirrored = here.mirrored();
        here.halfTurn();
        assertThat(here.clip()).isEqualTo(there.clip());
        assertThat(here.mirrored()).isEqualTo(there.mirrored());
        here.halfTurn();
        assertThat(here.clip()).isEqualTo(clip);
        assertThat(here.mirrored()).isEqualTo(mirrored);
      }
    }
  }

  @Test
  @DisplayName("a half turn takes an interior direction across, and inverts its mirror")
  void halfTurnInterior() {
    Facing facing = new Facing(18);
    facing.start(0, 0);
    facing.update(100, 0, 0, 0);
    assertThat(facing.clip()).isEqualTo(9);
    assertThat(facing.mirrored()).isFalse();
    facing.halfTurn();
    assertThat(facing.clip()).isEqualTo(8);
    assertThat(facing.mirrored()).isTrue();
  }

  @Test
  @DisplayName("a half turn inverts a mirror kept from before straight up or down")
  void halfTurnKeptMirror() {
    Facing facing = facing(-100, 0, 0);
    facing.update(0, 100, 0, Facing.CHANGE_LIMIT_TICKS);
    assertThat(facing.mirrored()).isTrue();
    facing.halfTurn();
    assertThat(facing.clip()).isEqualTo(8);
    assertThat(facing.mirrored()).isFalse();
  }

  @Test
  @DisplayName("a half turn leaves a mirror the rule never chose: a new unit, or a row of 1 or 2 directions")
  void halfTurnWithNoMirrorChosen() {
    for (int directions : new int[] {1, 2, 9}) {
      Facing facing = new Facing(directions);
      facing.start(0, 0);
      facing.halfTurn();
      assertThat(facing.clip()).isEqualTo(directions - 1);
      assertThat(facing.mirrored()).isFalse();
    }
    Facing sides = new Facing(2);
    sides.start(0, 0);
    sides.update(100, 0, 0, 0);
    sides.halfTurn();
    assertThat(sides.mirrored()).isFalse();
    Facing one = new Facing(1);
    one.start(0, 0);
    one.update(100, 0, 0, 0);
    one.halfTurn();
    assertThat(one.clip()).isZero();
    assertThat(one.mirrored()).isFalse();
  }

  @Test
  @DisplayName("a half turn is not a change: the limit runs on from the last real one")
  void halfTurnLeavesTheLimit() {
    Facing facing = facing(0, 100, 0);
    facing.halfTurn();
    assertThat(facing.clip()).isEqualTo(8);
    facing.update(100, 0, 1, Facing.CHANGE_LIMIT_TICKS - 1);
    assertThat(facing.clip()).isEqualTo(8);
    facing.update(100, 0, 1, Facing.CHANGE_LIMIT_TICKS);
    assertThat(facing.clip()).isEqualTo(4);
    assertThat(facing.mirrored()).isTrue();
  }
}
