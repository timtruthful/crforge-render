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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import crforgerender.CrForgeRenderPlugin;
import crforgerender.GameVersion;
import crforgerender.SubTickClock;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.crforge.presentation.AttackFrame;
import org.crforge.presentation.BattleStart;
import org.crforge.presentation.DashTimerFrame;
import org.crforge.presentation.DeployArea;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.ForcedAnimationFrame;
import org.crforge.presentation.MakerFrame;
import org.crforge.presentation.PlacementPreview;
import org.crforge.presentation.PresentContext;
import org.crforge.presentation.TickFrame;

/**
 * Draws every row of the roster alone, through the plugin's public API, in the poses it has: one
 * small image per row and pose, and {@code cells.tsv} saying which did not draw their own art: a
 * stand-in does not count. This is the check that no row's art silently fails, and {@code make_roster_artifacts.py} makes the sheets to look at
 * from it. No battle is involved: the frames are made up here, and only exercise the art.
 */
public final class RosterSheet extends ApplicationAdapter {

  private static final int SIZE = 300;

  private static final int ARENA = 8000;

  private static final int[] TICKS = {8, 16, 32};

  /** A pose: a state, a side and a heading. */
  private record Pose(String name, EntityState state, int side, int headingX, int headingY) {}

  private static final List<Pose> UNIT_POSES =
      List.of(
          new Pose("run-blue", EntityState.MOVING, 0, 100, 100),
          new Pose("attack-red", EntityState.ATTACKING, 1, 100, -100),
          new Pose("idle-blue", EntityState.STANDING, 0, 0, 100));

  private static final List<Pose> OTHER_POSES =
      List.of(
          new Pose("blue", EntityState.NONE, 0, 100, 100),
          new Pose("red", EntityState.NONE, 1, 100, -100));

  private final Path out;

  private Throwable failure;

  private RosterSheet(Path out) {
    this.out = out;
  }

  /** Args: the output folder. */
  public static void main(String[] args) throws Exception {
    RosterSheet run = new RosterSheet(Path.of(args[0]));
    Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
    config.setInitialVisible(false);
    config.setWindowedMode(64, 64);
    config.setTitle("crforge-render roster sheet");
    new Lwjgl3Application(run, config);
    if (run.failure != null) {
      throw new IllegalStateException("the sheet failed", run.failure);
    }
  }

  @Override
  public void create() {
    try {
      draw();
    } catch (Throwable t) {
      failure = t;
    }
    Gdx.app.exit();
  }

  private void draw() throws Exception {
    Files.createDirectories(out.resolve("cells"));
    JsonNode rows;
    try (InputStream in = CrForgeRenderPlugin.class.getResourceAsStream("/crforge-render/" + GameVersion.DATA_VERSION + "/roster.json")) {
      rows = new ObjectMapper().readTree(in).get("rows");
    }
    SubTickClock fixed =
        new SubTickClock() {
          @Override
          public void ticked() {}

          @Override
          public float alpha() {
            return 1;
          }
        };
    String[] scene = new String[1];
    CrForgeRenderPlugin.offline(fixed, text -> scene[0] = text);
    CrForgeRenderPlugin plugin = new CrForgeRenderPlugin();
    FrameBuffer target = new FrameBuffer(Pixmap.Format.RGBA8888, SIZE, SIZE, false);
    PresentContext context = new PresentContext(0, 0, SIZE, SIZE, 0, PresentContext.NO_SELECTION,
        PresentContext.NO_SELECTION, DeployArea.NONE, PlacementPreview.NONE);
    StringBuilder table = new StringBuilder("row\tkind\tpose\tcell\tdrew\n");
    byte[] blank = blank(plugin, target, context);
    List<String> names = new ArrayList<>();
    rows.fieldNames().forEachRemaining(names::add);
    names.sort(String::compareTo);
    for (String name : names) {
      String kind = rows.get(name).get("kind").asText();
      EntityKind entityKind =
          switch (kind) {
            case "CHARACTER" -> EntityKind.TROOP;
            case "BUILDING" -> EntityKind.BUILDING;
            case "PROJECTILE" -> EntityKind.PROJECTILE;
            default -> EntityKind.AREA_EFFECT;
          };
      boolean unit = entityKind == EntityKind.TROOP || entityKind == EntityKind.BUILDING;
      boolean air = rows.get(name).path("flyingHeight").asInt() > 0;
      for (Pose pose : unit ? UNIT_POSES : OTHER_POSES) {
        // A one-shot effect may have ended by a late tick, or not yet begun by an early one.
        boolean drew = false;
        Pixmap image = null;
        for (int ticks : TICKS) {
          if (image != null) {
            image.dispose();
          }
          plugin.battleStarted(new BattleStart(ARENA, ARENA, 0, List.of(), 0, false));
          target.begin();
          plugin.present(context);
          for (int tick = 0; tick < ticks; tick++) {
            plugin.tick(frame(tick, name, entityKind, air, pose));
          }
          Gdx.gl.glClearColor(0, 0, 0, 1);
          Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
          plugin.present(context);
          image = RenderReplay.read(SIZE, SIZE);
          target.end();
          drew = scene[0].contains("\nSprite[") && !same(image.getPixels(), blank);
          if (drew) {
            break;
          }
        }
        String cell = name + "-" + pose.name + ".png";
        PixmapIO.writePNG(new FileHandle(out.resolve("cells").resolve(cell).toFile()), image, 1, false);
        image.dispose();
        table.append(name).append('\t').append(kind).append('\t').append(pose.name).append('\t')
            .append(cell).append('\t').append(drew).append('\n');
      }
    }
    plugin.close();
    target.dispose();
    Files.writeString(out.resolve("cells.tsv"), table.toString());
  }

  /** The image of an empty arena, against which a cell is compared. */
  private static byte[] blank(CrForgeRenderPlugin plugin, FrameBuffer target, PresentContext context) {
    plugin.battleStarted(new BattleStart(ARENA, ARENA, 0, List.of(), 0, false));
    target.begin();
    plugin.present(context);
    plugin.tick(tickFrame(0, List.of()));
    Gdx.gl.glClearColor(0, 0, 0, 1);
    Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
    plugin.present(context);
    Pixmap image = RenderReplay.read(SIZE, SIZE);
    target.end();
    ByteBuffer pixels = image.getPixels();
    byte[] copy = new byte[pixels.remaining()];
    pixels.duplicate().get(copy);
    image.dispose();
    return copy;
  }

  private static boolean same(ByteBuffer pixels, byte[] blank) {
    ByteBuffer view = pixels.duplicate();
    for (byte value : blank) {
      if (view.get() != value) {
        return false;
      }
    }
    return true;
  }

  private static TickFrame frame(int tick, String name, EntityKind kind, boolean air, Pose pose) {
    boolean projectile = kind == EntityKind.PROJECTILE;
    boolean area = kind == EntityKind.AREA_EFFECT;
    EntityFrame entity =
        new EntityFrame(
            1, kind, pose.side, name, ARENA / 2, ARENA / 4, area ? 2000 : 500, 0, 0, 0, 0, air,
            false, pose.state, false, false, false, 0, 0, pose.headingX, pose.headingY,
            projectile ? ARENA / 2 + 100 : 0, projectile ? ARENA / 4 + 100 : 0, 0, List.of(), false,
            EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
            ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
            DashTimerFrame.NONE);
    return tickFrame(tick, List.of(entity));
  }

  private static TickFrame tickFrame(int tick, List<EntityFrame> entities) {
    return new TickFrame(tick, tick * 50, false, -1, entities, false, 0, List.of(), 0, 0, 0, 0, 0,
        List.of(), List.of(), List.of(), List.of(), List.of());
  }
}
