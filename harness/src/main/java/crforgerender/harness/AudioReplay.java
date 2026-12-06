package crforgerender.harness;

import crforgerender.InterfaceSounds;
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
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.crforge.core.battle.data.GameTables;
import org.crforge.desktop.battle.BattleSession;
import org.crforge.desktop.presentation.HostTicks;
import org.crforge.presentation.BattleStart;

/**
 * The sound's gates, with no window and no audio device. Plays each replay of a folder on the battle
 * core, told through the same tick path as the host's, and stops when:
 *
 * <ul>
 *   <li>the battle with the audio attached differs from the same battle alone, on any tick, in
 *       crforge's conformance observation ({@link Lockstep});
 *   <li>the cues differ from the committed {@code <trace>.cues.txt}.
 * </ul>
 *
 * <p>A sub-folder of replays is a sweep: each battle's cues are held to one hash, a file of its own
 * in {@code <folder>.cues/} ({@link SweepHashes}), and no log, since the sweep's logs are long and each
 * is a plain function of its trace. A sub-folder with no replay (a sweep's hash folders) is none.
 *
 * <p>With the property {@code crforgerender.mixdown} naming a folder, each single trace's offline mix
 * is also written there, and its hash printed: reported, not held to a value.
 *
 * <p>With the property {@code crforgerender.only}, a comma-separated list of names (a trace's file
 * name without {@code .json}, or a sweep folder's name), only those are played and held, so a change
 * holds or rewrites the cue logs it touches and no other (docs/validation.md). A name that matches
 * no trace or folder fails the run rather than hold nothing.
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
    Set<String> only = only(System.getProperty("crforgerender.only"));
    List<Path> folders;
    try (var entries = Files.list(traces)) {
      folders = entries.filter(Files::isDirectory).sorted().toList();
    }
    List<Path> sweeps = new ArrayList<>();
    for (Path folder : folders) {
      if (!list(folder, ".json").isEmpty()) {
        sweeps.add(folder);
      }
    }
    if (only != null) {
      Set<String> missing = new TreeSet<>(only);
      list(traces, ".json").forEach(trace -> missing.remove(stem(trace)));
      sweeps.forEach(folder -> missing.remove(folder.getFileName().toString()));
      if (!missing.isEmpty()) {
        throw new IllegalArgumentException(
            "crforgerender.only names no trace or sweep folder in " + traces + ": " + missing);
      }
    }
    for (Path trace : list(traces, ".json")) {
      String stem = stem(trace);
      if (only != null && !only.contains(stem)) {
        continue;
      }
      List<Cue> cues = new ArrayList<>();
      int[] last = {0};
      play(trace, tables, manifest, cues, last);
      CueLog log = new CueLog();
      cues.forEach(log::add);
      System.out.println(stem + ": ticks 0.." + last[0] + ", " + cues.size() + " cues, sha256 " + log.sha256());
      hold(traces.resolve(stem + ".cues.txt"), log, update);
      if (mixdown != null) {
        writeMix(Path.of(mixdown).resolve(stem + ".wav"), cues, last[0]);
      }
    }
    for (Path folder : sweeps) {
      if (only == null || only.contains(folder.getFileName().toString())) {
        sweep(folder, traces.resolve(folder.getFileName() + ".cues"), tables, manifest, update);
      }
    }
    System.out.println(
        "battle with the audio = battle alone, every tick of "
            + (only == null ? "every trace" : String.join(", ", only)));
  }

  private static String stem(Path trace) {
    return trace.getFileName().toString().replaceFirst("\\.json$", "");
  }

  /** The names {@code crforgerender.only} lists, or null when it is unset or blank (every trace). */
  static Set<String> only(String names) {
    if (names == null || names.isBlank()) {
      return null;
    }
    Set<String> wanted = new TreeSet<>();
    for (String name : names.split(",")) {
      if (!name.isBlank()) {
        wanted.add(name.strip());
      }
    }
    return wanted.isEmpty() ? null : wanted;
  }

  /** Holds each battle of a sweep folder to its committed cue hash, or writes them on an update. */
  private static void sweep(
      Path folder, Path golden, GameTables tables, AudioManifest manifest, boolean update)
      throws IOException, NoSuchAlgorithmException {
    Map<String, String> hashes = new TreeMap<>();
    // Every battle's cues in order: the one hash the sweep held before its per-battle files.
    MessageDigest all = MessageDigest.getInstance("SHA-256");
    int count = 0;
    for (Path trace : list(folder, ".json")) {
      List<Cue> cues = new ArrayList<>();
      play(trace, tables, manifest, cues, new int[1]);
      CueLog log = new CueLog();
      cues.forEach(log::add);
      String sha = log.sha256();
      all.update(log.text().getBytes(java.nio.charset.StandardCharsets.UTF_8));
      hashes.put(trace.getFileName().toString(), sha);
      System.out.println(folder.getFileName() + "/" + trace.getFileName() + ": " + cues.size() + " cues, sha256 " + sha);
      count += cues.size();
    }
    System.out.println(
        folder.getFileName() + ": " + hashes.size() + " battles, " + count + " cues, sha256 (these battles in order) "
            + HexFormat.of().formatHex(all.digest()));
    if (update) {
      SweepHashes.write(golden, hashes, true);
      return;
    }
    if (!Files.isDirectory(golden)) {
      throw new IllegalStateException("no committed cue hashes at " + golden + ": -Pcrforge.updateGolden");
    }
    List<String> wrong = SweepHashes.differences(hashes, SweepHashes.read(golden), true);
    if (!wrong.isEmpty()) {
      throw new IllegalStateException(
          "the cues changed: " + String.join("; ", wrong) + ". Review, then -Pcrforge.updateGolden");
    }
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
    Lockstep battles = new Lockstep(file, tables);
    BattleSession session = battles.shown().getSession();
    BattleAudio audio = new BattleAudio(manifest, cues::add);
    audio.battleStarted(new BattleStart(0, 0, session.tick(), List.of(), 0, false));
    // The interface's sounds, the deploy timers' and the hand's arrivals, as the plugin hands them over.
    InterfaceSounds interfaceSounds = InterfaceSounds.baked();
    HostTicks.follow(
        session,
        frame -> {
          List<crforgerender.audio.UiSound> sounds = interfaceSounds.tick(frame);
          audio.tick(frame, sounds, interfaceSounds.spawns());
        });
    battles.start();
    while (battles.step()) {
      // Lockstep compares the battles after each step.
    }
    session.setStepListener(null);
    audio.close();
    last[0] = session.tick();
  }

  private static void hold(Path logFile, CueLog log, boolean update)
      throws IOException {
    if (update) {
      Files.writeString(logFile, log.text());
    } else if (!Files.exists(logFile) || !Files.readString(logFile).equals(log.text())) {
      throw new IllegalStateException(
          "the cues differ from " + logFile + ". Review, then -Pcrforge.updateGolden");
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
}
