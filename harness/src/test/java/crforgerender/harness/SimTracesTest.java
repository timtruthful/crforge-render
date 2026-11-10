package crforgerender.harness;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.crforge.core.battle.data.GameTables;
import org.crforge.desktop.presentation.HostTicks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * W-20's gates on the simulation for every committed trace, with no window, no bake and no sound.
 * They need the built game tables; with none at {@code crforge.gameTables} they are skipped.
 */
class SimTracesTest {

  private static final Path TRACES = Path.of(System.getProperty("crforgerender.traces", "../traces"));

  private static GameTables tables;

  @BeforeAll
  static void tables() {
    assumeTrue(
        GameTables.configuredDirectory().map(Files::isDirectory).orElse(false),
        "no game tables at crforge.gameTables: the battle gates need them");
    tables = GameTables.loadConfigured();
  }

  static List<Path> committed() throws IOException {
    return SimTraces.committed(TRACES);
  }

  @Test
  void theCommittedTracesAreFound() throws IOException {
    // The duel, the multi-unit battle and the sweep: a run over none would prove nothing.
    assertThat(committed()).hasSizeGreaterThanOrEqualTo(3);
  }

  /**
   * Gate 1 on the host's tick path, then gate 2 on the simulation: the battle told each tick as a
   * plugin is told equals the battle alone on every tick, and a second play gives the same trace.
   */
  @ParameterizedTest
  @MethodSource("committed")
  void theHostsTickPathLeavesTheBattleAloneAndTheTraceRepeats(Path trace) throws IOException {
    SimTraces.Played first = SimTraces.play(trace, tables);
    SimTraces.Played second = SimTraces.play(trace, tables);

    assertThat(first.lastTick()).isPositive();
    assertThat(first.framesTold()).isEqualTo(first.lastTick() + 1);
    assertThat(second).isEqualTo(first);
  }

  @Test
  void aListenerThatDrawsFromTheBattlesRandomSourceIsCaught() throws IOException {
    Path trace = committed().getFirst();
    Lockstep battles = new Lockstep(trace, tables);
    var session = battles.shown().getSession();
    HostTicks.follow(session, frame -> {});
    battles.start();
    battles.step();
    session.setStepListener(() -> session.getBattle().getWorld().getRandom().next(2));

    assertThatThrownBy(battles::step)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("presentation changed the battle at tick");
  }

  @Test
  void aShownBattleThatRunsAheadIsCaught() throws IOException {
    Lockstep battles = new Lockstep(committed().getFirst(), tables);
    battles.shown().stepOnce();

    assertThatThrownBy(battles::start)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("presentation changed the battle at tick 1");
  }

  /** Every committed trace is also played with the plugin attached and painted, on staging. */
  @Test
  void everyCommittedTraceIsInAStagingSceneGate() throws IOException {
    Path script = Path.of(System.getProperty("crforgerender.stagingValidation", "../tools/staging/validate.sh"));
    String validate = Files.readString(script);
    try (var entries = Files.list(TRACES)) {
      for (Path entry : entries.sorted().toList()) {
        String name = entry.getFileName().toString();
        if (Files.isDirectory(entry) || name.endsWith(".json")) {
          assertThat(validate)
              .as("tools/staging/validate.sh plays traces/%s with the plugin attached", name)
              .containsPattern(":traces/" + java.util.regex.Pattern.quote(name) + "[ ;]");
        }
      }
    }
  }
}
