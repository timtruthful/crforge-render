package crforgerender.harness;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.crforge.core.battle.data.GameTables;
import org.crforge.desktop.presentation.HostTicks;

/**
 * W-20 gates 1 and 2 on the simulation, with no window, no art and no sound: every committed trace
 * is played in {@link Lockstep}, its shown battle told each tick through the host's own tick path
 * ({@link HostTicks}: the world observer and step listener a plugin is attached by), and its
 * simulation trace hashed.
 *
 * <p>Writes one line a trace, {@code <path under traces/> ticks 0..<n> sim sha256 <hex>}, to the
 * output file. The validation's {@code sim} item (docs/validation.md) runs it twice, in fresh JVMs,
 * and holds the two files equal:
 * the same trace gives the same battle run to run. No hash is committed.
 */
public final class SimTraces {

  private SimTraces() {}

  /** Args: the folder of traces, the file to write. */
  public static void main(String[] args) throws Exception {
    Path traces = Path.of(args[0]);
    GameTables tables = GameTables.loadConfigured();
    StringBuilder lines = new StringBuilder();
    for (Path trace : committed(traces)) {
      Played played = play(trace, tables);
      String line =
          traces.relativize(trace) + " ticks 0.." + played.lastTick() + " sim sha256 " + played.sha256();
      System.out.println(line);
      lines.append(line).append('\n');
    }
    Path out = Path.of(args[1]);
    if (out.getParent() != null) {
      Files.createDirectories(out.getParent());
    }
    Files.writeString(out, lines.toString());
    System.out.println("battle with the host's tick path = battle alone, every tick of every trace");
  }

  /** What one play of a trace gave. */
  record Played(int lastTick, int framesTold, String sha256) {}

  /**
   * Plays one trace with the host's tick path attached to the shown battle, checked against the
   * battle alone on every tick.
   */
  static Played play(Path trace, GameTables tables) throws IOException {
    Lockstep battles = new Lockstep(trace, tables);
    int[] frames = {0};
    HostTicks.follow(battles.shown().getSession(), frame -> frames[0]++);
    battles.start();
    while (battles.step()) {
      // Lockstep compares the battles after each step.
    }
    battles.shown().getSession().setStepListener(null);
    return new Played(battles.shown().getSession().tick(), frames[0], battles.sha256());
  }

  /** Every committed trace: the folder's {@code *.json}, then each sub-folder's, sorted. */
  static List<Path> committed(Path traces) throws IOException {
    List<Path> all = new ArrayList<>(json(traces));
    try (var entries = Files.list(traces)) {
      for (Path folder : entries.filter(Files::isDirectory).sorted().toList()) {
        all.addAll(json(folder));
      }
    }
    return all;
  }

  private static List<Path> json(Path folder) throws IOException {
    try (var files = Files.list(folder)) {
      return files
          .filter(Files::isRegularFile)
          .filter(file -> file.toString().endsWith(".json"))
          .sorted()
          .toList();
    }
  }
}
