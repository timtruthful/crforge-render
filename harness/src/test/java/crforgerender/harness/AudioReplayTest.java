package crforgerender.harness;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The cue gate's trace filter, {@code crforgerender.only} (docs/validation.md). */
class AudioReplayTest {

  @Test
  void unsetOrBlankHoldsEveryTrace() {
    assertThat(AudioReplay.only(null)).isNull();
    assertThat(AudioReplay.only("")).isNull();
    assertThat(AudioReplay.only(" , ")).isNull();
  }

  @Test
  void namesAreTrimmedAndBlankEntriesDropped() {
    assertThat(AudioReplay.only(" archer-duel, ,sweep ")).containsExactly("archer-duel", "sweep");
  }
}
