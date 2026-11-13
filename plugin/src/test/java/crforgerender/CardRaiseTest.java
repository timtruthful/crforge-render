package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CardRaiseTest {

  /** A clock the test sets, in nanoseconds. */
  private long now;

  private final CardRaise raise = new CardRaise(() -> now);

  /** Sets the clock to a share of the move after a start at 0. */
  private void at(float progress) {
    now = (long) (progress * CardRaise.SECONDS * 1e9);
  }

  @Test
  @DisplayName("a card first seen is at rest, raised when selected and not otherwise")
  void firstSeenAtRest() {
    assertThat(raise.raise(0, 0, "Knight", false)).isZero();
    assertThat(raise.raise(0, 1, "Archers", true)).isEqualTo(CardRaise.DISTANCE);
  }

  @Test
  @DisplayName("selecting runs 17 units out, 5 past, then swings back and rests, over 0.24 s")
  void selectMoves() {
    raise.raise(0, 2, "Knight", false);
    at(0);
    assertThat(raise.raise(0, 2, "Knight", true)).isZero();
    at(0.1f);
    assertThat(raise.raise(0, 2, "Knight", true)).isCloseTo(11, within(1e-3f));
    at(0.2f);
    assertThat(raise.raise(0, 2, "Knight", true)).isCloseTo(22, within(1e-3f));
    // A half turn of the swing later it crosses its rest.
    at(0.4f);
    assertThat(raise.raise(0, 2, "Knight", true)).isCloseTo(17, within(1e-3f));
    // Then below it by half the reach left.
    at(0.6f);
    assertThat(raise.raise(0, 2, "Knight", true)).isCloseTo(14.5f, within(1e-3f));
    at(1);
    assertThat(raise.raise(0, 2, "Knight", true)).isEqualTo(17);
    at(5);
    assertThat(raise.raise(0, 2, "Knight", true)).isEqualTo(17);
  }

  @Test
  @DisplayName("letting a card go moves it back the same way, past its rest")
  void deselectMoves() {
    raise.raise(1, 0, "Giant", true);
    at(0);
    raise.raise(1, 0, "Giant", false);
    at(0.2f);
    assertThat(raise.raise(1, 0, "Giant", false)).isCloseTo(-5, within(1e-3f));
    at(1);
    assertThat(raise.raise(1, 0, "Giant", false)).isZero();
  }

  @Test
  @DisplayName("a new card in the slot starts at rest, and the sides' slots are apart")
  void newCardAtRest() {
    raise.raise(0, 3, "Knight", true);
    at(0);
    raise.raise(0, 3, "Knight", false);
    at(0.2f);
    assertThat(raise.raise(0, 3, "Fireball", false)).isZero();
    assertThat(raise.raise(1, 3, "Knight", false)).isZero();
  }
}
