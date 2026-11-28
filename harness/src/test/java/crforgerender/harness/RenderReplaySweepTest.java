package crforgerender.harness;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Which sweep replays a run plays, and the committed lines it holds them to: no GL context needed. */
class RenderReplaySweepTest {

  private static final List<Path> ALL =
      List.of(Path.of("sweep/sweep-01.json"), Path.of("sweep/sweep-02.json"), Path.of("sweep/sweep-03.json"));

  @Test
  void nothingNamedPlaysEveryReplay() {
    assertThat(RenderReplay.battles(ALL, null)).isEqualTo(ALL);
    assertThat(RenderReplay.battles(ALL, " ")).isEqualTo(ALL);
  }

  @Test
  void namedReplaysPlayInTheFoldersOrder() {
    assertThat(RenderReplay.battles(ALL, "sweep-03, sweep-01.json"))
        .containsExactly(ALL.get(0), ALL.get(2));
  }

  @Test
  void aNameWithNoReplayIsRefused() {
    assertThatThrownBy(() -> RenderReplay.battles(ALL, "sweep-01,sweep-09"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("sweep-09.json");
  }

  @Test
  void committedLinesAreSha256sumLines() {
    String a = "a".repeat(64);
    String b = "b".repeat(64);
    assertThat(RenderReplay.sweepGolden(a + "  sweep-01.json\n" + b + "  sweep-02.json\n"))
        .isEqualTo(Map.of("sweep-01.json", a, "sweep-02.json", b));
  }

  @Test
  void theOldSingleHashIsRefused() {
    assertThatThrownBy(() -> RenderReplay.sweepGolden("c".repeat(64) + "\n"))
        .isInstanceOf(IllegalStateException.class);
  }
}
