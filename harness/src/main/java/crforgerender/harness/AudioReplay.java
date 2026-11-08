package crforgerender.harness;

import crforgerender.audio.AudioManifest;
import crforgerender.audio.BattleAudio;
import crforgerender.audio.Cue;
import crforgerender.audio.CueLog;
import crforgerender.audio.Mixdown;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.crforge.core.battle.data.GameTables;
import org.crforge.desktop.battle.BattleAdapter;
import org.crforge.desktop.battle.BattleSession;
import org.crforge.desktop.battle.EntityView;
import org.crforge.desktop.presentation.HostTicks;
import org.crforge.desktop.replay.ReplayFile;
import org.crforge.desktop.replay.ReplayPlayer;
import org.crforge.presentation.BattleStart;

/**
 * The sound's gates, with no window and no audio device. Plays each replay of a folder on the battle
 * core, told through the same tick path as the host's, and stops when:
 *
 * <ul>
 *   <li>the battle with the audio attached differs from the same battle alone, on any tick;
 *   <li>the cues differ from the committed {@code <trace>.cues.txt}.
 * </ul>
 *
 * <p>A sub-folder of replays is a sweep: its cues are held to one hash, {@code <folder>.cues.sha256},
 * and no log, since the sweep's logs are long and each is a plain function of its trace.
 *
 * <p>With the property {@code crforgerender.mixdown} naming a folder, each single trace's offline mix
 * is also written there, and its hash printed: reported, not held to a value.
 */
public final class AudioReplay {

  private AudioReplay() {}

  /** Args: the folder of traces. */
  public static void main(String[] args) throws Exception {
    Path traces = Path.of(args[0]);
    AudioManifest manifest = AudioManifest.baked();
    if (manifest == null) {
      throw new IllegalStateException("no baked audio on the classpath: run :audio:bake");
    }
    GameTables tables = GameTables.loadConfigured();
    boolean update = Boolean.getBoolean("crforgerender.updateGolden");
    String mixdown = System.getProperty("crforgerender.mixdown");
    System.out.println("audio data " + manifest.version());
    for (Path trace : list(traces, ".json")) {
      List<Cue> cues = new ArrayList<>();
      int[] last = {0};
      play(trace, tables, manifest, cues, last);
      CueLog log = new CueLog();
      cues.forEach(log::add);
      String stem = trace.getFileName().toString().replaceFirst("\\.json$", "");
      System.out.println(stem + ": ticks 0.." + last[0] + ", " + cues.size() + " cues, sha256 " + log.sha256());
      hold(traces.resolve(stem + ".cues.txt"), log, update);
      if (mixdown != null) {
        writeMix(Path.of(mixdown).resolve(stem + ".wav"), cues, last[0]);
      }
    }
    try (var folders = Files.list(traces)) {
      for (Path folder : folders.filter(Files::isDirectory).sorted().toList()) {
        sweep(folder, traces.resolve(folder.getFileName() + ".cues.sha256"), tables, manifest, update);
      }
    }
    System.out.println("battle with the audio = battle alone, every tick of every trace");
  }

  private static void sweep(
      Path folder, Path golden, GameTables tables, AudioManifest manifest, boolean update)
      throws IOException, NoSuchAlgorithmException {
    MessageDigest digest = MessageDigest.getInstance("SHA-256");
    int count = 0;
    for (Path trace : list(folder, ".json")) {
      List<Cue> cues = new ArrayList<>();
      play(trace, tables, manifest, cues, new int[1]);
      CueLog log = new CueLog();
      cues.forEach(log::add);
      digest.update(log.text().getBytes(java.nio.charset.StandardCharsets.UTF_8));
      count += cues.size();
    }
    String sha = HexFormat.of().formatHex(digest.digest());
    System.out.println(folder.getFileName() + ": " + count + " cues, sha256 " + sha);
    holdHash(golden, sha, update);
  }

  private static List<Path> list(Path folder, String suffix) throws IOException {
    try (var files = Files.list(folder)) {
      return files
          .filter(Files::isRegularFile)
          .filter(file -> file.toString().endsWith(suffix))
          .sorted()
          .toList();
    }
  }

  /** Plays one replay with the audio attached, checking it against the same battle alone. */
  private static void play(
      Path file, GameTables tables, AudioManifest manifest, List<Cue> cues, int[] last)
      throws IOException {
    ReplayFile replay = ReplayFile.read(file, tables);
    if (!replay.playable()) {
      throw new IllegalStateException(file + " is refused: " + replay.refusals());
    }
    ReplayPlayer shown = new ReplayPlayer(replay, tables);
    ReplayPlayer alone = new ReplayPlayer(replay, tables);
    BattleSession session = shown.getSession();
    BattleAudio audio = new BattleAudio(manifest, cues::add);
    audio.battleStarted(new BattleStart(0, 0, session.tick()));
    HostTicks.follow(session, audio::tick);
    while (shown.stepOnce()) {
      if (!alone.stepOnce()) {
        throw new IllegalStateException(file + ": the battle alone stopped before the shown one");
      }
      if (!simState(shown).equals(simState(alone))) {
        throw new IllegalStateException(
            file + ": the audio changed the battle at tick " + shown.getSession().tick());
      }
    }
    if (alone.stepOnce()) {
      throw new IllegalStateException(file + ": the shown battle stopped before the one alone");
    }
    session.setStepListener(null);
    audio.close();
    last[0] = session.tick();
  }

  private static void hold(Path logFile, CueLog log, boolean update) throws IOException {
    if (update) {
      Files.writeString(logFile, log.text());
    } else if (!Files.exists(logFile) || !Files.readString(logFile).equals(log.text())) {
      throw new IllegalStateException(
          "the cues differ from " + logFile + ". Review, then -Pcrforge.updateGolden");
    }
  }

  private static void holdHash(Path hashFile, String sha, boolean update) throws IOException {
    if (update) {
      Files.writeString(hashFile, sha + "\n");
      return;
    }
    if (!Files.exists(hashFile)) {
      throw new IllegalStateException("no committed cue hash at " + hashFile + ": -Pcrforge.updateGolden");
    }
    String expected = Files.readString(hashFile).strip();
    if (!expected.equals(sha)) {
      throw new IllegalStateException("the cue hash is " + sha + ", committed " + expected);
    }
  }

  private static void writeMix(Path out, List<Cue> cues, int lastTick)
      throws IOException, NoSuchAlgorithmException {
    Files.createDirectories(out.getParent());
    short[] mix = Mixdown.mix(cues, 0, lastTick + 40, Mixdown.baked());
    try (OutputStream file = Files.newOutputStream(out)) {
      Mixdown.writeWav(mix, file);
    }
    ByteBuffer bytes = ByteBuffer.allocate(mix.length * 2).order(ByteOrder.LITTLE_ENDIAN);
    bytes.asShortBuffer().put(mix);
    String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes.array()));
    System.out.println(out.getFileName() + ": PCM sha256 " + sha);
  }

  /** The battle's visible state, without the view's live handle into it. */
  private static String simState(ReplayPlayer player) {
    StringBuilder state = new StringBuilder();
    for (EntityView view : BattleAdapter.frame(player.getSession()).entities()) {
      state
          .append(view.id())
          .append(' ')
          .append(view.name())
          .append(' ')
          .append(view.x())
          .append(' ')
          .append(view.y())
          .append(' ')
          .append(view.hitPoints())
          .append(' ')
          .append(view.state())
          .append('\n');
    }
    return state.toString();
  }
}
