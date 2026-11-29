package crforgerender.harness;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import crforgerender.CrForgeRenderPlugin;
import crforgerender.SubTickClock;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntPredicate;
import org.crforge.core.battle.data.GameTables;
import org.crforge.desktop.presentation.PresentationHost;
import org.crforge.desktop.render.BattleRenderer;
import org.crforge.desktop.replay.ReplayPlayer;
import org.crforge.presentation.PresentContext;

/**
 * Plays replays through the real path, offscreen, and writes what it draws: the battle core steps,
 * crforge's {@link PresentationHost} finds the plugin with ServiceLoader and tells it each tick, and
 * the plugin paints with libGDX into a framebuffer, read back to PNG.
 *
 * <p>The window is hidden; only its OpenGL context is used. A fixed clock replaces the wall clock:
 * {@value #REFRESHES_A_TICK} refreshes a tick, as a 60 Hz display shows a 20 ticks/s battle, and
 * the plugin's timed fades follow the ticks, not the run's speed ({@link FixedClock}).
 *
 * <p>Checks, each stopping the run when it fails: the battle with the plugin attached matches the
 * same battle with none, tick by tick, in crforge's conformance observation (W-20 gate 1, {@link
 * Lockstep}), and the scenes of the run hash to the committed
 * value (gate 2). Pixels are hashed and reported, not held to a value, since they depend on the
 * driver (gate 3).
 *
 * <p>Two shapes of run. Given a replay, every refresh is painted, read back and hashed, and the
 * refreshes the system property {@code crforgerender.frames} names are written ({@link #frames}; by
 * default every one). Given a folder, its
 * replays are a sweep: the gates run on each, a scene is made for every tick, one tick in {@value
 * #SWEEP_PAINT_EVERY} is painted and none written, and what the scenes showed is reported
 * ({@link Coverage}). Each replay's scenes are held to their own committed hash, a line of the
 * golden file, so the system property {@code crforgerender.battles} can name some replays to play
 * and hold ({@link #battles}); an update plays every one.
 *
 * <p>Given a replay and the system property {@code crforgerender.ticks}, a list of ticks, it is a
 * stills run: the battle gate still runs on every tick, but only those ticks are painted and
 * written, each once, and the scenes are not held to a hash.
 */
public final class RenderReplay extends ApplicationAdapter {

  static final int WIDTH = 720;

  static final int HEIGHT = 1280;

  static final int REFRESHES_A_TICK = 3;

  static final int SWEEP_PAINT_EVERY = 8;

  private final Path replayPath;

  private final Path out;

  private final Path golden;

  private final int bottomSide;

  private Throwable failure;

  /** The refreshes a run of a replay writes as PNG, when it is not a stills run. */
  private final Frames written = frames(System.getProperty("crforgerender.frames"));

  /** The ticks a stills run writes, or null for every one. */
  private final IntPredicate stills = stills(System.getProperty("crforgerender.ticks"));

  static IntPredicate stills(String ticks) {
    if (ticks == null || ticks.isBlank()) {
      return null;
    }
    Set<Integer> wanted = new HashSet<>();
    for (String tick : ticks.split(",")) {
      wanted.add(Integer.parseInt(tick.strip()));
    }
    return wanted::contains;
  }

  /**
   * Which refreshes a run of a replay writes: every one, or the last refresh of chosen ticks, the
   * whole tick as a still. What is written changes nothing else: every refresh is still painted,
   * read back and hashed, and the scenes are made and held to their hash all the same.
   *
   * @param every write each tick that is a multiple of this, or 0 for none by that rule
   * @param ticks the ticks written besides
   */
  record Frames(boolean all, int every, Set<Integer> ticks) {
    boolean writes(int tick, int refresh) {
      return all
          || refresh == REFRESHES_A_TICK
              && (every > 0 && tick % every == 0 || ticks.contains(tick));
    }
  }

  /**
   * The refreshes to write: {@code all} (or nothing given) for every one, else a comma list of
   * {@code every:N}, the ticks that are multiples of N, and tick numbers, for example {@code
   * every:10,215}; each such tick is written at its last refresh. {@code none} writes nothing.
   */
  static Frames frames(String spec) {
    if (spec == null || spec.isBlank() || spec.strip().equals("all")) {
      return new Frames(true, 0, Set.of());
    }
    int every = 0;
    Set<Integer> ticks = new HashSet<>();
    for (String part : spec.split(",")) {
      String item = part.strip();
      if (item.equals("none")) {
        continue;
      }
      if (item.startsWith("every:")) {
        every = Integer.parseInt(item.substring("every:".length()));
        if (every <= 0) {
          throw new IllegalArgumentException("crforgerender.frames: every:N needs N > 0, not " + item);
        }
      } else {
        ticks.add(Integer.parseInt(item));
      }
    }
    return new Frames(false, every, Set.copyOf(ticks));
  }

  private RenderReplay(Path replayPath, Path out, Path golden, int bottomSide) {
    this.replayPath = replayPath;
    this.out = out;
    this.golden = golden;
    this.bottomSide = bottomSide;
  }

  /** Args: the replay or folder of replays, the output folder, the file holding the scenes' hash. */
  public static void main(String[] args) throws Exception {
    int bottomSide = Integer.getInteger("crforgerender.bottomSide", 0);
    RenderReplay run = new RenderReplay(Path.of(args[0]), Path.of(args[1]), Path.of(args[2]), bottomSide);
    Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
    config.setInitialVisible(false);
    config.setWindowedMode(64, 64);
    config.setTitle("crforge-render harness");
    new Lwjgl3Application(run, config);
    if (run.failure != null) {
      throw new IllegalStateException("the render failed", run.failure);
    }
  }

  @Override
  public void create() {
    try {
      if (Files.isDirectory(replayPath)) {
        sweep();
      } else {
        play();
      }
    } catch (Throwable t) {
      failure = t;
    }
    Gdx.app.exit();
  }

  private void play() throws IOException, NoSuchAlgorithmException {
    Files.createDirectories(out.resolve("frames"));
    FixedClock clock = new FixedClock();
    List<String> scenes = new ArrayList<>();
    CrForgeRenderPlugin.offline(clock, scenes::add, stills);
    MessageDigest scenesHash = MessageDigest.getInstance("SHA-256");
    MessageDigest pixels = MessageDigest.getInstance("SHA-256");
    FrameBuffer target = new FrameBuffer(Pixmap.Format.RGBA8888, WIDTH, HEIGHT, false);
    int[] refreshes = {0};
    int lastTick;
    // Hashing and writing a refresh's pixels, most of a run's time when every refresh is written,
    // happen on other threads (Readback), the hash in order, while the next refreshes are painted.
    try (OutputStream sceneFile = Files.newOutputStream(out.resolve("scenes.txt"));
        Readback readback = new Readback()) {
      lastTick =
          run(
              replayPath,
              GameTables.loadConfigured(),
              clock,
              REFRESHES_A_TICK,
              null,
              target,
              (tick, refresh) -> {
                if (stills != null && !(stills.test(tick) && refresh == REFRESHES_A_TICK)) {
                  return;
                }
                Pixmap image = read();
                FileHandle file =
                    stills != null || written.writes(tick, refresh) ? frameFile(tick, refresh) : null;
                readback.submit(image, pixels, file);
                refreshes[0]++;
              },
              () -> {
                for (String scene : scenes) {
                  byte[] bytes = scene.getBytes(StandardCharsets.UTF_8);
                  scenesHash.update(bytes);
                  sceneFile.write(bytes);
                }
                scenes.clear();
              });
      readback.finish();
    }
    target.dispose();

    String scenesSha = HexFormat.of().formatHex(scenesHash.digest());
    String pixelsSha = HexFormat.of().formatHex(pixels.digest());
    String summary =
        "ticks 0.."
            + lastTick
            + ", "
            + refreshes[0]
            + " refreshes, "
            + WIDTH
            + "x"
            + HEIGHT
            + "\nbattle with the plugin = battle alone, every tick\nscenes sha256 "
            + scenesSha
            + "\npixels sha256 "
            + pixelsSha
            + "\nGL "
            + Gdx.gl.glGetString(GL20.GL_RENDERER)
            + "\n";
    Files.writeString(out.resolve("summary.txt"), summary);
    System.out.print(summary);
    if (bottomSide == 0 && stills == null) {
      checkGolden(scenesSha);
    }
  }

  private void sweep() throws IOException, NoSuchAlgorithmException {
    Files.createDirectories(out);
    List<Path> all;
    try (var files = Files.list(replayPath)) {
      all = files.filter(file -> file.toString().endsWith(".json")).sorted().toList();
    }
    List<Path> replays = battles(all, System.getProperty("crforgerender.battles"));
    boolean every = replays.size() == all.size();
    if (!every && Boolean.getBoolean("crforgerender.updateGolden")) {
      throw new IllegalArgumentException(
          "an update writes every battle's scene hash, so it plays every battle: drop crforgerender.battles");
    }
    FixedClock clock = new FixedClock();
    clock.alpha = 1;
    Coverage coverage = new Coverage();
    MessageDigest pixels = MessageDigest.getInstance("SHA-256");
    // Every scene of the battles played, in order: the one hash the sweep held before its lines.
    MessageDigest allScenes = MessageDigest.getInstance("SHA-256");
    FrameBuffer target = new FrameBuffer(Pixmap.Format.RGBA8888, WIDTH, HEIGHT, false);
    // The battles share one load of the tables, which no battle changes (Lockstep's two already do).
    GameTables tables = GameTables.loadConfigured();
    StringBuilder lines = new StringBuilder();
    String decoded;
    Map<String, String> scenesShas = new LinkedHashMap<>();
    // The pixel hash runs on another thread, in the order painted, as a single replay's does. The
    // battles' plugins share the bakes' tables, parsed once, and the atlases decoded, which change no
    // scene and no pixel (CrForgeRenderPlugin.Kept): each battle would otherwise parse and decode
    // them again.
    try (CrForgeRenderPlugin.Kept kept = CrForgeRenderPlugin.keepAcrossBattles();
        Readback readback = new Readback()) {
      for (Path replay : replays) {
        List<String> scenes = new ArrayList<>();
        MessageDigest scenesHash = MessageDigest.getInstance("SHA-256");
        CrForgeRenderPlugin.offline(clock, scenes::add, tick -> tick % SWEEP_PAINT_EVERY == 0);
        int last =
            run(
                replay,
                tables,
                clock,
                1,
                tick -> tick % SWEEP_PAINT_EVERY == 0,
                target,
                (tick, refresh) -> readback.submit(read(), pixels, null),
                () -> {
                  for (String scene : scenes) {
                    byte[] bytes = scene.getBytes(StandardCharsets.UTF_8);
                    scenesHash.update(bytes);
                    allScenes.update(bytes);
                    coverage.read(scene);
                  }
                  scenes.clear();
                });
        String name = replay.getFileName().toString();
        String sha = HexFormat.of().formatHex(scenesHash.digest());
        scenesShas.put(name, sha);
        String line = name + ": ticks 0.." + last + ", scenes sha256 " + sha;
        lines.append(line).append('\n');
        System.out.println(line);
      }
      readback.finish();
      decoded = kept.atlasesDecoded();
    }
    target.dispose();
    lines
        .append(
            every
                ? "battle with the plugin = battle alone, every tick of every replay\n"
                : "battle with the plugin = battle alone, every tick of these "
                    + replays.size()
                    + " of the "
                    + all.size()
                    + " replays\n")
        .append("scenes sha256 (these replays in order) ")
        .append(HexFormat.of().formatHex(allScenes.digest()))
        .append("\npixels sha256 (one tick in ")
        .append(SWEEP_PAINT_EVERY)
        .append(") ")
        .append(HexFormat.of().formatHex(pixels.digest()))
        .append("\n")
        .append(decoded)
        .append("\nGL ")
        .append(Gdx.gl.glGetString(GL20.GL_RENDERER))
        .append('\n');
    Files.writeString(out.resolve("summary.txt"), lines.toString());
    Files.writeString(out.resolve("coverage.tsv"), coverage.table());
    System.out.print(lines);
    if (bottomSide == 0) {
      checkSweepGolden(scenesShas, every);
    }
  }

  /**
   * The sweep's replays to play: every one, or those a comma list names ({@code sweep-03} or {@code
   * sweep-03.json}), in the folder's order. A name with no replay is refused.
   */
  static List<Path> battles(List<Path> all, String names) {
    if (names == null || names.isBlank()) {
      return all;
    }
    Set<String> wanted = new HashSet<>();
    for (String name : names.split(",")) {
      String file = name.strip();
      if (!file.isEmpty()) {
        wanted.add(file.endsWith(".json") ? file : file + ".json");
      }
    }
    List<Path> chosen =
        all.stream().filter(path -> wanted.remove(path.getFileName().toString())).toList();
    if (!wanted.isEmpty()) {
      throw new IllegalArgumentException("crforgerender.battles names no sweep replay: " + new TreeSet<>(wanted));
    }
    return chosen;
  }

  /**
   * Holds the sweep's scenes to its committed hashes, one line a replay as {@code sha256sum} writes
   * them ({@code <sha256>  <file>}), or writes them on an update. A run of every replay must give
   * every committed line and no other; a run of some must give each of theirs.
   */
  private void checkSweepGolden(Map<String, String> scenesShas, boolean every) throws IOException {
    if (Boolean.getBoolean("crforgerender.updateGolden")) {
      StringBuilder file = new StringBuilder();
      scenesShas.forEach((name, sha) -> file.append(sha).append("  ").append(name).append('\n'));
      Files.writeString(golden, file.toString());
      return;
    }
    if (!Files.exists(golden)) {
      throw new IllegalStateException(
          "no committed scene hashes at " + golden + ": review a run, then -Pcrforge.updateGolden");
    }
    Map<String, String> committed = sweepGolden(Files.readString(golden));
    List<String> wrong = new ArrayList<>();
    scenesShas.forEach(
        (name, sha) -> {
          String expected = committed.get(name);
          if (!sha.equals(expected)) {
            wrong.add(name + " " + sha + ", committed " + (expected == null ? "none" : expected));
          }
        });
    if (every) {
      for (String name : committed.keySet()) {
        if (!scenesShas.containsKey(name)) {
          wrong.add(name + " is committed but is no replay of the sweep");
        }
      }
    }
    if (!wrong.isEmpty()) {
      throw new IllegalStateException(
          "the scenes changed: " + String.join("; ", wrong) + ". Review, then update");
    }
  }

  /** The committed sweep hashes, by replay file, from {@code <sha256>  <file>} lines. */
  static Map<String, String> sweepGolden(String text) {
    Map<String, String> hashes = new LinkedHashMap<>();
    for (String line : text.split("\n")) {
      if (line.isBlank()) {
        continue;
      }
      String[] parts = line.strip().split("\\s+");
      if (parts.length != 2 || parts[0].length() != 64) {
        throw new IllegalStateException("not a line of <sha256>  <file>: " + line);
      }
      hashes.put(parts[1], parts[0]);
    }
    return hashes;
  }

  /**
   * Hashes and writes the refreshes read back, off the thread that paints: one thread hashes them in
   * the order given, and {@value #WRITERS} more encode the PNGs, with at most {@value #PENDING}
   * refreshes, each holding its own image, waiting. The first failure is rethrown by {@link #finish}
   * or the next {@link #submit}.
   */
  private static final class Readback implements AutoCloseable {
    static final int WRITERS = 2;

    static final int PENDING = 2 * WRITERS + 2;

    private final ExecutorService hasher = Executors.newSingleThreadExecutor(Readback::daemon);

    private final ExecutorService writers = Executors.newFixedThreadPool(WRITERS, Readback::daemon);

    private final Semaphore room = new Semaphore(PENDING);

    private final AtomicReference<Throwable> failure = new AtomicReference<>();

    private static Thread daemon(Runnable work) {
      Thread t = new Thread(work, "render-readback");
      t.setDaemon(true);
      return t;
    }

    /** Hashes the image into the digest, writes it to the file unless that is null, disposes it. */
    void submit(Pixmap image, MessageDigest pixels, FileHandle file) throws IOException {
      rethrow();
      room.acquireUninterruptibly();
      hasher.execute(
          () -> {
            boolean handed = false;
            try {
              if (failure.get() == null) {
                pixels.update(image.getPixels().duplicate());
                if (file != null) {
                  writers.execute(() -> write(image, file));
                  handed = true;
                }
              }
            } catch (Throwable t) {
              failure.compareAndSet(null, t);
            } finally {
              if (!handed) {
                image.dispose();
                room.release();
              }
            }
          });
    }

    private void write(Pixmap image, FileHandle file) {
      try {
        if (failure.get() == null) {
          PixmapIO.writePNG(file, image, 1, false);
        }
      } catch (Throwable t) {
        failure.compareAndSet(null, t);
      } finally {
        image.dispose();
        room.release();
      }
    }

    /** Waits for every refresh given to be hashed and written. */
    void finish() throws IOException {
      // The hasher hands the writers their work, so it finishes first.
      await(hasher);
      await(writers);
      rethrow();
    }

    private static void await(ExecutorService service) throws IOException {
      service.shutdown();
      try {
        if (!service.awaitTermination(1, TimeUnit.HOURS)) {
          throw new IOException("the readback threads did not finish");
        }
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IOException("interrupted waiting for the readback threads", e);
      }
    }

    private void rethrow() throws IOException {
      Throwable t = failure.get();
      if (t != null) {
        throw new IOException("hashing or writing a refresh failed", t);
      }
    }

    @Override
    public void close() {
      hasher.shutdownNow();
      writers.shutdownNow();
    }
  }

  /** What is done with a refresh, while the framebuffer holds it. */
  private interface Refresh {
    void painted(int tick, int refresh) throws IOException;
  }

  /** What is done after each tick's refreshes. */
  private interface AfterTick {
    void run() throws IOException;
  }

  /**
   * Plays one replay through the host, checking the battle against one with no plugin on every tick
   * ({@link Lockstep}).
   *
   * <p>Given the ticks painted, a run is told every tick's refreshes, which make its scenes, but binds
   * and clears the framebuffer only for the ticks painted: the plugin paints only those
   * ({@link CrForgeRenderPlugin#offline(SubTickClock, java.util.function.Consumer, IntPredicate)}),
   * so the others leave nothing in it. And a painted refresh is read back, {@code onRefresh}, just
   * before the next painted one is cleared, or at the end, not as soon as it is painted: software GL
   * draws it on its own threads while the ticks between are stepped and their scenes made. Nothing
   * else draws into the framebuffer in between, so it holds the same pixels, and they are given in
   * the same order.
   *
   * @param painted the ticks painted, or null for every one, each read back as soon as it is painted
   */
  private int run(
      Path replayFile,
      GameTables tables,
      FixedClock clock,
      int refreshesATick,
      IntPredicate painted,
      FrameBuffer target,
      Refresh onRefresh,
      AfterTick afterTick)
      throws IOException {
    Lockstep battles = new Lockstep(replayFile, tables);
    ReplayPlayer shown = battles.shown();
    PresentationHost host = PresentationHost.discover(new BattleRenderer());
    PresentContext context = new PresentContext(0, 0, WIDTH, HEIGHT, bottomSide);

    // The view is told once before the first tick, so that the plugin knows which way it looks.
    target.begin();
    host.present(null, null, null, context);
    target.end();
    host.follow(shown.getSession());
    battles.start();
    // The painted refresh not yet read back, as {tick, refresh}, when the ticks painted are given.
    int[] unread = null;
    while (true) {
      int tick = shown.getSession().tick();
      for (int refresh = 1; refresh <= refreshesATick; refresh++) {
        clock.alpha = (float) refresh / refreshesATick;
        if (painted != null && !painted.test(tick)) {
          host.present(null, null, null, context);
          continue;
        }
        target.begin();
        if (unread != null) {
          onRefresh.painted(unread[0], unread[1]);
        }
        Gdx.gl.glClearColor(0, 0, 0, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        host.present(null, null, null, context);
        if (painted == null) {
          onRefresh.painted(tick, refresh);
        } else {
          unread = new int[] {tick, refresh};
        }
        target.end();
        if (painted != null) {
          // Hands the paint to software GL's threads now, not at the read.
          Gdx.gl.glFlush();
        }
      }
      afterTick.run();
      if (!battles.step()) {
        break;
      }
    }
    if (unread != null) {
      target.begin();
      onRefresh.painted(unread[0], unread[1]);
      target.end();
    }
    host.close();
    System.out.println(replayFile.getFileName() + ": sim trace sha256 " + battles.sha256());
    return shown.getSession().tick();
  }

  private void checkGolden(String scenesSha) throws IOException {
    if (Boolean.getBoolean("crforgerender.updateGolden")) {
      Files.writeString(golden, scenesSha + "\n");
      return;
    }
    if (!Files.exists(golden)) {
      throw new IllegalStateException(
          "no committed scene hash at " + golden + ": review a run, then -Pcrforge.updateGolden");
    }
    String expected = Files.readString(golden).strip();
    if (!expected.equals(scenesSha)) {
      throw new IllegalStateException(
          "the scenes changed: " + scenesSha + ", committed " + expected + ". Review, then update");
    }
  }

  /** What the framebuffer holds, top row first and opaque: blending writes the alpha channel too. */
  static Pixmap read() {
    return read(WIDTH, HEIGHT);
  }

  /** What a framebuffer of a size holds, top row first and opaque. */
  static Pixmap read(int width, int height) {
    Pixmap raw = Pixmap.createFromFrameBuffer(0, 0, width, height);
    Pixmap image = new Pixmap(width, height, Pixmap.Format.RGBA8888);
    ByteBuffer from = raw.getPixels();
    ByteBuffer to = image.getPixels();
    int stride = width * 4;
    byte[] row = new byte[stride];
    for (int y = 0; y < height; y++) {
      from.position((height - 1 - y) * stride);
      from.get(row);
      for (int x = 3; x < stride; x += 4) {
        row[x] = (byte) 255;
      }
      to.position(y * stride);
      to.put(row);
    }
    from.position(0);
    to.position(0);
    raw.dispose();
    return image;
  }

  private FileHandle frameFile(int tick, int refresh) {
    return new FileHandle(
        out.resolve("frames").resolve(String.format("t%04d-%d.png", tick, refresh)).toFile());
  }

  /**
   * The clock of an offline run: the share of the tick is set, and the time is the ticks told and
   * that share, 50 ms a tick, so the plugin's timed fades follow the battle, not the run's speed.
   */
  static final class FixedClock implements SubTickClock {
    static final long TICK_NANOS = 50_000_000L;

    float alpha;

    private long ticks;

    @Override
    public void ticked() {
      ticks++;
    }

    @Override
    public float alpha() {
      return alpha;
    }

    @Override
    public long nanos() {
      return ticks * TICK_NANOS + Math.round(alpha * TICK_NANOS);
    }
  }
}
