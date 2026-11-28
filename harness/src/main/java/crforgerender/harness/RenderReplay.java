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
import java.util.List;
import java.util.Set;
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
 * {@value #REFRESHES_A_TICK} refreshes a tick, as a 60 Hz display shows a 20 ticks/s battle.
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
 * ({@link Coverage}).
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
              clock,
              REFRESHES_A_TICK,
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
    List<Path> replays;
    try (var files = Files.list(replayPath)) {
      replays = files.filter(file -> file.toString().endsWith(".json")).sorted().toList();
    }
    FixedClock clock = new FixedClock();
    clock.alpha = 1;
    Coverage coverage = new Coverage();
    MessageDigest scenesHash = MessageDigest.getInstance("SHA-256");
    MessageDigest pixels = MessageDigest.getInstance("SHA-256");
    FrameBuffer target = new FrameBuffer(Pixmap.Format.RGBA8888, WIDTH, HEIGHT, false);
    StringBuilder lines = new StringBuilder();
    for (Path replay : replays) {
      List<String> scenes = new ArrayList<>();
      CrForgeRenderPlugin.offline(clock, scenes::add, tick -> tick % SWEEP_PAINT_EVERY == 0);
      int last =
          run(
              replay,
              clock,
              1,
              target,
              (tick, refresh) -> {
                if (tick % SWEEP_PAINT_EVERY == 0) {
                  Pixmap image = read();
                  pixels.update(image.getPixels().duplicate());
                  image.dispose();
                }
              },
              () -> {
                for (String scene : scenes) {
                  scenesHash.update(scene.getBytes(StandardCharsets.UTF_8));
                  coverage.read(scene);
                }
                scenes.clear();
              });
      lines.append(replay.getFileName()).append(": ticks 0..").append(last).append('\n');
      System.out.println(replay.getFileName() + ": ticks 0.." + last);
    }
    target.dispose();
    String scenesSha = HexFormat.of().formatHex(scenesHash.digest());
    lines
        .append("battle with the plugin = battle alone, every tick of every replay\n")
        .append("scenes sha256 ")
        .append(scenesSha)
        .append("\npixels sha256 (one tick in ")
        .append(SWEEP_PAINT_EVERY)
        .append(") ")
        .append(HexFormat.of().formatHex(pixels.digest()))
        .append("\nGL ")
        .append(Gdx.gl.glGetString(GL20.GL_RENDERER))
        .append('\n');
    Files.writeString(out.resolve("summary.txt"), lines.toString());
    Files.writeString(out.resolve("coverage.tsv"), coverage.table());
    System.out.print(lines);
    if (bottomSide == 0) {
      checkGolden(scenesSha);
    }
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
   */
  private int run(
      Path replayFile,
      FixedClock clock,
      int refreshesATick,
      FrameBuffer target,
      Refresh onRefresh,
      AfterTick afterTick)
      throws IOException {
    Lockstep battles = new Lockstep(replayFile, GameTables.loadConfigured());
    ReplayPlayer shown = battles.shown();
    PresentationHost host = PresentationHost.discover(new BattleRenderer());
    PresentContext context = new PresentContext(0, 0, WIDTH, HEIGHT, bottomSide);

    // The view is told once before the first tick, so that the plugin knows which way it looks.
    target.begin();
    host.present(null, null, null, context);
    target.end();
    host.follow(shown.getSession());
    battles.start();
    while (true) {
      int tick = shown.getSession().tick();
      for (int refresh = 1; refresh <= refreshesATick; refresh++) {
        clock.alpha = (float) refresh / refreshesATick;
        target.begin();
        Gdx.gl.glClearColor(0, 0, 0, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        host.present(null, null, null, context);
        onRefresh.painted(tick, refresh);
        target.end();
      }
      afterTick.run();
      if (!battles.step()) {
        break;
      }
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

  /** The clock of an offline run. */
  private static final class FixedClock implements SubTickClock {
    float alpha;

    @Override
    public void ticked() {}

    @Override
    public float alpha() {
      return alpha;
    }
  }
}
