package crforgerender.harness;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** Which refreshes a scene gate writes as PNG ({@link RenderReplay#frames}): no GL context needed. */
class RenderReplayFramesTest {

  private static final int LAST = RenderReplay.REFRESHES_A_TICK;

  @Test
  void nothingGivenOrAllWritesEveryRefresh() {
    for (String spec : new String[] {null, "", " ", "all"}) {
      RenderReplay.Frames frames = RenderReplay.frames(spec);
      assertThat(frames.writes(0, 1)).isTrue();
      assertThat(frames.writes(7, 2)).isTrue();
      assertThat(frames.writes(641, LAST)).isTrue();
    }
  }

  @Test
  void everyNWritesTheMultiplesAtTheirLastRefresh() {
    RenderReplay.Frames frames = RenderReplay.frames("every:10");
    assertThat(frames.writes(0, LAST)).isTrue();
    assertThat(frames.writes(20, LAST)).isTrue();
    assertThat(frames.writes(20, 1)).isFalse();
    assertThat(frames.writes(21, LAST)).isFalse();
  }

  @Test
  void namedTicksAreWrittenBesides() {
    RenderReplay.Frames frames = RenderReplay.frames("every:10, 215,216");
    assertThat(frames.writes(215, LAST)).isTrue();
    assertThat(frames.writes(216, LAST)).isTrue();
    assertThat(frames.writes(217, LAST)).isFalse();
    assertThat(frames.writes(30, LAST)).isTrue();
    assertThat(RenderReplay.frames("5").writes(10, LAST)).isFalse();
  }

  @Test
  void noneWritesNothing() {
    RenderReplay.Frames frames = RenderReplay.frames("none");
    assertThat(frames.writes(0, LAST)).isFalse();
    assertThat(frames.writes(0, 1)).isFalse();
  }

  @Test
  void aBadSpecIsRefused() {
    assertThatThrownBy(() -> RenderReplay.frames("every:0")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> RenderReplay.frames("ten")).isInstanceOf(NumberFormatException.class);
  }
}
