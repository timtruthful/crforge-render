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
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.crforge.core.battle.data.GameTables;
import org.crforge.desktop.battle.BattleAdapter;
import org.crforge.desktop.battle.EntityView;
import org.crforge.desktop.presentation.PresentationHost;
import org.crforge.desktop.render.BattleRenderer;
import org.crforge.desktop.replay.ReplayFile;
import org.crforge.desktop.replay.ReplayPlayer;
import org.crforge.presentation.PresentContext;

/**
 * Plays a replay through the real path, offscreen, and writes what it draws: the battle core steps,
 * crforge's {@link PresentationHost} finds the plugin with ServiceLoader and tells it each tick, and
 * the plugin paints with libGDX into a framebuffer, read back to PNG.
 *
 * <p>The window is hidden; only its OpenGL context is used. A fixed clock replaces the wall clock:
 * {@value #REFRESHES_A_TICK} refreshes a tick, as a 60 Hz display shows a 20 ticks/s battle.
 *
 * <p>Checks, each stopping the run when it fails: the battle with the plugin attached matches the
 * same battle with none, tick by tick (W-20 gate 1), and the scenes of the run hash to the committed
 * value (gate 2). Pixels are hashed and reported, not held to a value, since they depend on the
 * driver (gate 3).
 */
public final class RenderReplay extends ApplicationAdapter {

  static final int WIDTH = 720;

  static final int HEIGHT = 1280;

  static final int REFRESHES_A_TICK = 3;

  private final Path replayPath;

  private final Path out;

  private final Path golden;

  private final int bottomSide;

  private Throwable failure;

  private RenderReplay(Path replayPath, Path out, Path golden, int bottomSide) {
    this.replayPath = replayPath;
    this.out = out;
    this.golden = golden;
    this.bottomSide = bottomSide;
  }

  /** Args: the replay, the output folder, the file holding the scenes' hash. */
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
      play();
    } catch (Throwable t) {
      failure = t;
    }
    Gdx.app.exit();
  }

  private void play() throws IOException, NoSuchAlgorithmException {
    Files.createDirectories(out.resolve("frames"));
    FixedClock clock = new FixedClock();
    List<String> scenes = new ArrayList<>();
    CrForgeRenderPlugin.offline(clock, scenes::add);

    GameTables tables = GameTables.loadConfigured();
    ReplayFile replay = ReplayFile.read(replayPath, tables);
    if (!replay.playable()) {
      throw new IllegalStateException("the replay is refused: " + replay.refusals());
    }
    ReplayPlayer shown = new ReplayPlayer(replay, tables);
    ReplayPlayer alone = new ReplayPlayer(replay, tables);
    PresentationHost host = PresentationHost.discover(new BattleRenderer());
    FrameBuffer target = new FrameBuffer(Pixmap.Format.RGBA8888, WIDTH, HEIGHT, false);
    PresentContext context = new PresentContext(0, 0, WIDTH, HEIGHT, bottomSide);
    MessageDigest pixels = MessageDigest.getInstance("SHA-256");
    MessageDigest scenesHash = MessageDigest.getInstance("SHA-256");
    StringBuilder allScenes = new StringBuilder();

    // The view is told once before the first tick, so that the plugin knows which way it looks.
    int refreshes = 0;
    target.begin();
    host.present(null, null, null, context);
    target.end();
    host.follow(shown.getSession());
    while (true) {
      int tick = shown.getSession().tick();
      for (int refresh = 1; refresh <= REFRESHES_A_TICK; refresh++) {
        clock.alpha = (float) refresh / REFRESHES_A_TICK;
        target.begin();
        Gdx.gl.glClearColor(0, 0, 0, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        host.present(null, null, null, context);
        Pixmap image = read();
        target.end();
        pixels.update(image.getPixels().duplicate());
        PixmapIO.writePNG(frameFile(tick, refresh), image, 1, false);
        image.dispose();
        refreshes++;
      }
      for (String scene : scenes) {
        allScenes.append(scene);
      }
      scenes.clear();
      if (!shown.stepOnce()) {
        break;
      }
      if (!alone.stepOnce()) {
        throw new IllegalStateException("the battle alone stopped before the shown one");
      }
      String withPlugin = simState(shown);
      String withNone = simState(alone);
      if (!withPlugin.equals(withNone)) {
        throw new IllegalStateException(
            "the plugin changed the battle at tick " + shown.getSession().tick());
      }
    }
    host.close();
    target.dispose();

    byte[] sceneBytes = allScenes.toString().getBytes(StandardCharsets.UTF_8);
    Files.write(out.resolve("scenes.txt"), sceneBytes);
    String scenesSha = HexFormat.of().formatHex(scenesHash.digest(sceneBytes));
    String pixelsSha = HexFormat.of().formatHex(pixels.digest());
    int lastTick = shown.getSession().tick();
    String summary =
        "ticks 0.."
            + lastTick
            + ", "
            + refreshes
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
    if (bottomSide == 0) {
      checkGolden(scenesSha);
    }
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
  private static Pixmap read() {
    Pixmap raw = Pixmap.createFromFrameBuffer(0, 0, WIDTH, HEIGHT);
    Pixmap image = new Pixmap(WIDTH, HEIGHT, Pixmap.Format.RGBA8888);
    ByteBuffer from = raw.getPixels();
    ByteBuffer to = image.getPixels();
    int stride = WIDTH * 4;
    byte[] row = new byte[stride];
    for (int y = 0; y < HEIGHT; y++) {
      from.position((HEIGHT - 1 - y) * stride);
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
