package crforgerender;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import org.crforge.presentation.BattleStart;
import org.crforge.presentation.PresentContext;
import org.crforge.presentation.PresentationPlugin;
import org.crforge.presentation.TickFrame;

/**
 * The renderer plugin, first slice: draws one 2D unit, the Archer, with its real art from the ticks
 * the host tells, and a visible stand-in for everything else (docs/parity/README.md).
 *
 * <p>A refresh shows the state between the last two ticks: both ends are the battle's own, and the
 * tween is presentation only (W-13). Clip frames hold between ticks. The host gives no time between
 * refreshes, so how far between the ticks a refresh is comes from a {@link SubTickClock}.
 */
public final class CrForgeRenderPlugin implements PresentationPlugin {

  private static final String ROW = "Archer";

  private static final int DIRECTIONS = 9;

  private static final String ART = "/crforge-render/16.635.3/chr_archer/";

  private static SubTickClock nextClock;

  private static Consumer<String> nextSceneListener;

  private final SubTickClock clock;

  private final Consumer<String> sceneListener;

  private UnitArt art;

  private SceneRenderer renderer;

  private Scene.Units units;

  private BattleStart battle;

  private TickFrame previous;

  private TickFrame latest;

  private int viewBottomSide;

  public CrForgeRenderPlugin() {
    clock = nextClock != null ? nextClock : new SubTickClock.Wall();
    sceneListener = nextSceneListener;
  }

  /**
   * An offline run's clock and a listener for each scene's text, for the plugins constructed from
   * now on: the host constructs a plugin, so a harness cannot hand it them.
   *
   * @param clock the clock, or null for the wall clock
   * @param sceneListener what hears each scene, or null for nothing
   */
  public static void offline(SubTickClock clock, Consumer<String> sceneListener) {
    nextClock = clock;
    nextSceneListener = sceneListener;
  }

  @Override
  public String id() {
    return "crforge-render";
  }

  @Override
  public void battleStarted(BattleStart battle) {
    if (art == null) {
      // No art, no plugin: this throws to the host, which goes back to the built-in visualizer.
      art = UnitArt.parse(new String(resource(ART + "unit.json"), StandardCharsets.UTF_8));
    }
    this.battle = battle;
    units = new Scene.Units(art, ROW, DIRECTIONS);
    previous = null;
    latest = null;
  }

  @Override
  public void tick(TickFrame frame) {
    previous = latest;
    latest = frame;
    units.tick(frame, viewBottomSide);
    clock.ticked();
  }

  @Override
  public void present(PresentContext context) {
    viewBottomSide = context.bottomSide();
    if (latest == null) {
      return;
    }
    if (renderer == null) {
      renderer = new SceneRenderer(art, resource(ART + art.atlasFile));
    }
    Scene scene = Scene.of(previous, latest, clock.alpha(), units, context.bottomSide());
    if (sceneListener != null) {
      sceneListener.accept(scene.text());
    }
    renderer.paint(scene, battle.arenaWidthUnits(), battle.arenaHeightUnits());
  }

  @Override
  public void close() {
    if (renderer != null) {
      renderer.close();
      renderer = null;
    }
  }

  private static byte[] resource(String path) {
    try (InputStream in = CrForgeRenderPlugin.class.getResourceAsStream(path)) {
      if (in == null) {
        throw new IllegalStateException(
            "no baked art at " + path + ": run the bake, ./gradlew :plugin:bake");
      }
      return in.readAllBytes();
    } catch (IOException e) {
      throw new IllegalStateException("cannot read " + path, e);
    }
  }
}
