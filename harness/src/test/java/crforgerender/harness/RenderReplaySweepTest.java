package crforgerender.harness;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
    assertThat(SweepHashes.lines(a + "  sweep-01.json\n" + b + "  sweep-02.json\n"))
        .isEqualTo(Map.of("sweep-01.json", a, "sweep-02.json", b));
  }

  @Test
  void theOldSingleHashIsRefused() {
    assertThatThrownBy(() -> SweepHashes.lines("c".repeat(64) + "\n"))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void eachBattleIsWrittenToAFileOfItsOwn(@TempDir Path folder) throws IOException {
    String a = "a".repeat(64);
    String b = "b".repeat(64);
    SweepHashes.write(folder, Map.of("sweep-01.json", a, "sweep-02.json", b), true);
    assertThat(Files.readString(folder.resolve("sweep-01.sha256"))).isEqualTo(a + "  sweep-01.json\n");
    assertThat(Files.readString(folder.resolve("sweep-02.sha256"))).isEqualTo(b + "  sweep-02.json\n");
    assertThat(SweepHashes.read(folder)).isEqualTo(Map.of("sweep-01.json", a, "sweep-02.json", b));
  }

  @Test
  void writingSomeBattlesLeavesTheOthersFiles(@TempDir Path folder) throws IOException {
    String a = "a".repeat(64);
    String b = "b".repeat(64);
    SweepHashes.write(folder, Map.of("sweep-01.json", a, "sweep-02.json", a), true);
    SweepHashes.write(folder, Map.of("sweep-02.json", b), false);
    assertThat(SweepHashes.read(folder)).isEqualTo(Map.of("sweep-01.json", a, "sweep-02.json", b));
  }

  @Test
  void writingEveryBattleRemovesABattleNoLongerInTheSweep(@TempDir Path folder) throws IOException {
    String a = "a".repeat(64);
    SweepHashes.write(folder, Map.of("sweep-01.json", a, "sweep-02.json", a), true);
    SweepHashes.write(folder, Map.of("sweep-01.json", a), true);
    assertThat(SweepHashes.read(folder)).isEqualTo(Map.of("sweep-01.json", a));
    assertThat(folder.resolve("sweep-02.sha256")).doesNotExist();
  }

  @Test
  void aFileNamingAnotherBattleIsRefused(@TempDir Path folder) throws IOException {
    Files.writeString(folder.resolve("sweep-01.sha256"), "a".repeat(64) + "  sweep-02.json\n");
    assertThatThrownBy(() -> SweepHashes.read(folder))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("sweep-01.json");
  }

  @Test
  void aStrayFileIsRefused(@TempDir Path folder) throws IOException {
    Files.writeString(folder.resolve("notes.txt"), "x\n");
    assertThatThrownBy(() -> SweepHashes.read(folder)).isInstanceOf(IllegalStateException.class);
  }

  @Test
  void aChangedOrMissingBattleIsADifference() {
    String a = "a".repeat(64);
    String b = "b".repeat(64);
    Map<String, String> committed = Map.of("sweep-01.json", a, "sweep-02.json", a);
    assertThat(SweepHashes.differences(Map.of("sweep-01.json", a, "sweep-02.json", a), committed, true)).isEmpty();
    assertThat(SweepHashes.differences(Map.of("sweep-02.json", a), committed, false)).isEmpty();
    assertThat(SweepHashes.differences(Map.of("sweep-02.json", b), committed, false))
        .containsExactly("sweep-02.json " + b + ", committed " + a);
    assertThat(SweepHashes.differences(Map.of("sweep-01.json", a), committed, true))
        .containsExactly("sweep-02.json is committed but is no replay of the sweep");
    assertThat(SweepHashes.differences(Map.of("sweep-03.json", a), Map.of(), false))
        .containsExactly("sweep-03.json " + a + ", committed none");
  }

  @Test
  void theCommittedSweepHasOneFilePerBattle() throws IOException {
    Path traces = Path.of(System.getProperty("crforgerender.traces", "../traces"));
    List<String> battles;
    try (var files = Files.list(traces.resolve("sweep"))) {
      battles = files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(".json")).sorted().toList();
    }
    assertThat(SweepHashes.read(traces.resolve("sweep.scenes")).keySet()).containsExactlyElementsOf(battles);
    assertThat(SweepHashes.read(traces.resolve("sweep.cues")).keySet()).containsExactlyElementsOf(battles);
  }
}
