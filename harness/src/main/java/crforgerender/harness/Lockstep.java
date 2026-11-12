package crforgerender.harness;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.crforge.core.battle.data.GameTables;
import org.crforge.desktop.replay.ReplayFile;
import org.crforge.desktop.replay.ReplayPlayer;

/**
 * W-20 gate 1: one replay played twice in step, once with presentation attached ({@link #shown()})
 * and once with nothing attached ({@link #alone()}). On tick 0 and after every step the two battles'
 * simulation-trace lines ({@link SimTrace}) must be the same bytes, and both battles must stop on
 * the same step; a difference stops the run, naming the trace and the tick.
 *
 * <p>The shown battle's lines are also hashed ({@link #sha256()}), so that two plays of one trace can
 * be compared run to run.
 */
final class Lockstep {

  private final Path file;

  private final ReplayPlayer shown;

  private final ReplayPlayer alone;

  private final MessageDigest trace;

  /**
   * Reads the replay and builds both battles at tick 0. Attach presentation to {@link #shown()}, then
   * call {@link #start()}.
   */
  Lockstep(Path file, GameTables tables) throws java.io.IOException {
    this.file = file;
    ReplayFile replay = ReplayFile.read(file, tables);
    if (!replay.playable()) {
      throw new IllegalStateException(file + " is refused: " + replay.refusals());
    }
    shown = new ReplayPlayer(replay, tables);
    alone = new ReplayPlayer(replay, tables);
    try {
      trace = MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  /** The battle presentation is attached to. */
  ReplayPlayer shown() {
    return shown;
  }

  /** The same battle with nothing attached. */
  ReplayPlayer alone() {
    return alone;
  }

  /** Compares tick 0, after presentation is attached and before the first step. */
  void start() {
    compare();
  }

  /**
   * Steps both battles once and compares them.
   *
   * @return false, with both battles stopped on the same step, once the shown battle stops
   */
  boolean step() {
    boolean shownRan = shown.stepOnce();
    boolean aloneRan = alone.stepOnce();
    if (shownRan != aloneRan) {
      throw new IllegalStateException(
          file
              + ": the battle "
              + (shownRan ? "alone" : "with presentation")
              + " stopped first, at tick "
              + (shownRan ? alone : shown).getSession().tick());
    }
    if (shownRan) {
      compare();
    }
    return shownRan;
  }

  /** The SHA-256 of the shown battle's simulation trace so far, one line a tick. */
  String sha256() {
    try {
      MessageDigest copy = (MessageDigest) trace.clone();
      return HexFormat.of().formatHex(copy.digest());
    } catch (CloneNotSupportedException e) {
      throw new IllegalStateException(e);
    }
  }

  private void compare() {
    String withPresentation = SimTrace.line(shown);
    String withNone = SimTrace.line(alone);
    if (!withPresentation.equals(withNone)) {
      throw new IllegalStateException(
          file
              + ": presentation changed the battle at tick "
              + shown.getSession().tick()
              + "\n  with:    "
              + withPresentation
              + "\n  without: "
              + withNone);
    }
    trace.update(withPresentation.getBytes(StandardCharsets.UTF_8));
    trace.update((byte) '\n');
  }
}
