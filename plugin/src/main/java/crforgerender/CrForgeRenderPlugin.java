package crforgerender;

import crforgerender.audio.BattleAudio;
import crforgerender.effects.EffectTable;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntPredicate;
import org.crforge.presentation.ArenaProjection;
import org.crforge.presentation.BattleStart;
import org.crforge.presentation.CardCommand;
import org.crforge.presentation.PresentContext;
import org.crforge.presentation.PresentationPlugin;
import org.crforge.presentation.TickFrame;

/**
 * The renderer plugin: draws the 2D roster's real art from the ticks the host tells, and a visible
 * stand-in for everything else (docs/parity/README.md).
 *
 * <p>A refresh shows the state between the last two ticks: both ends are the battle's own, and the
 * tween is presentation only (W-13). Clip frames hold between ticks. The host gives no time between
 * refreshes, so how far between the ticks a refresh is comes from a {@link SubTickClock}.
 */
public final class CrForgeRenderPlugin implements PresentationPlugin {

  private static SubTickClock nextClock;

  private static Consumer<String> nextSceneListener;

  private static IntPredicate nextPaintTick;

  private static boolean nextOffline;

  private final SubTickClock clock;

  private final Consumer<String> sceneListener;

  private final IntPredicate paintTick;

  private Roster roster;

  private EffectTable effectTable;

  private EffectsHook effects;
  private Arena arena;

  private final ArtLibrary library = new ArtLibrary.Baked();

  private SceneRenderer renderer;

  private Scene.Units units;

  private Stage stage;

  private Map<String, Actor3d> actorRows;

  private Actors3d actors;

  private HudData hudData;

  private Hud.Tracker huds;

  private Hud hud;

  private final BattleAudio audio;

  private BattleStart battle;

  private TickFrame previous;

  private TickFrame latest;

  private int viewBottomSide;

  private ArenaProjection drawnArena;

  /** The card the host had selected at the last refresh, told by its context. */
  private int selectedSide = PresentContext.NO_SELECTION;

  private int selectedSlot = PresentContext.NO_SELECTION;

  private final HandInput handInput = new HandInput();

  public CrForgeRenderPlugin() {
    clock = nextClock != null ? nextClock : new SubTickClock.Wall();
    sceneListener = nextSceneListener;
    paintTick = nextPaintTick;
    audio = new BattleAudio(nextOffline ? cue -> {} : null);
  }

  /**
   * An offline run's clock and a listener for each scene's text, for the plugins constructed from
   * now on: the host constructs a plugin, so a harness cannot hand it them. Those plugins work out
   * their sound and play none: the cues have their own gate, and a run needs no device.
   *
   * @param clock the clock, or null for the wall clock
   * @param sceneListener what hears each scene, or null for nothing
   */
  public static void offline(SubTickClock clock, Consumer<String> sceneListener) {
    offline(clock, sceneListener, null);
  }

  /**
   * As {@link #offline(SubTickClock, Consumer)}, painting only some ticks: scenes are still made for
   * all of them, so a long check holds its hash without drawing every frame.
   *
   * @param clock the clock, or null for the wall clock
   * @param sceneListener what hears each scene, or null for nothing
   * @param paintTick which ticks to paint, or null for all
   */
  public static void offline(
      SubTickClock clock, Consumer<String> sceneListener, IntPredicate paintTick) {
    nextClock = clock;
    nextSceneListener = sceneListener;
    nextPaintTick = paintTick;
    nextOffline = true;
  }

  @Override
  public String id() {
    return "crforge-render";
  }

  @Override
  public void battleStarted(BattleStart battle) {
    if (roster == null) {
      // No art, no plugin: this throws to the host, which goes back to the built-in visualizer.
      roster = ArtLibrary.Baked.roster();
      hudData = ArtLibrary.Baked.hud();
      effectTable = ArtLibrary.Baked.effects();
      actorRows = ArtLibrary.Baked.actors();
    }
    this.battle = battle;
    audio.battleStarted(battle);
    units = new Scene.Units(roster, library, effectTable::buffScalePercent);
    // The location's art is laid out for the standard arena; any other shows the stand-in ground.
    if (battle.arenaWidthUnits() == Arena.WIDTH && battle.arenaHeightUnits() == Arena.LENGTH) {
      if (arena == null) {
        arena = ArtLibrary.Baked.arena();
      }
      stage = new Stage(arena, library, TowerSkins.of(battle, arena.skinSets));
    } else {
      stage = null;
    }
    actors = new Actors3d(actorRows);
    huds =
        new Hud.Tracker(
            clip -> {
              ScArt.Clip banner = library.art(HudPainter.UI).export(clip);
              return banner == null ? 0 : banner.frameCount();
            });
    hud = null;
    effects = new EffectsHook(effectTable, roster, library, units, hudData);
    previous = null;
    latest = null;
    drawnArena = null;
  }

  @Override
  public void tick(TickFrame frame) {
    previous = latest;
    latest = frame;
    units.tick(frame, viewBottomSide);
    actors.tick(frame);
    effects.tick(frame, viewBottomSide);
    if (stage != null) {
      stage.tick(frame, viewBottomSide);
    }
    hud = huds.of(frame, viewBottomSide);
    clock.ticked();
    audio.tick(frame, effects.interfaceSounds());
  }

  @Override
  public void present(PresentContext context) {
    audio.present();
    if (latest != null && context.bottomSide() != viewBottomSide) {
      units.flipView(context.bottomSide());
      effects.flipView(context.bottomSide());
      if (stage != null) {
        stage.flipView(context.bottomSide());
      }
      hud = huds.of(latest, context.bottomSide());
    }
    viewBottomSide = context.bottomSide();
    selectedSide = context.selectedSide();
    selectedSlot = context.selectedSlot();
    if (latest == null) {
      return;
    }
    float subTick = clock.alpha();
    Scene scene =
        Scene.of(previous, latest, subTick, units, stage, actors, context.bottomSide(), effects);
    ArenaCamera camera =
        ArenaCamera.of(
            scene.location() != null ? hudData.replayFraming() : null,
            battle.arenaWidthUnits(),
            battle.arenaHeightUnits(),
            context.viewportWidth(),
            context.viewportHeight(),
            context.bottomSide());
    // Reported for every refresh, painted or not: what a painted one would draw with.
    drawnArena = camera.projection();
    if (sceneListener != null) {
      sceneListener.accept(
          (hud == null ? scene.text() : scene.text() + hud.text()) + selectionText(selectedSide, selectedSlot));
    }
    if (paintTick == null || paintTick.test(scene.tick())) {
      if (renderer == null) {
        renderer = new SceneRenderer(library, hudData, roster.shadowLook, actorRows);
      }
      renderer.paint(scene, hud == null ? null : hud.at(subTick), camera, selectedSide, selectedSlot);
    }
  }

  /**
   * The camera the last refresh drew the arena with, so that the host's hovers and clicks land on
   * the battle position drawn under the mouse. Null until a refresh has a tick to show: the host
   * then takes its whole rectangle as the arena.
   */
  @Override
  public ArenaProjection arenaProjection() {
    return drawnArena;
  }

  /**
   * The character whose art the last painted refresh drew at a pixel, or {@link DrawnArt#NO_ENTITY}:
   * so that a hover or click on a flyer's lifted body or a tall sprite's head picks it, and the art
   * on top wins (docs/parity/README.md, host-input). The pixel is in the rectangle {@link #present}
   * was given, its row counted from the bottom, as {@link #arenaProjection} maps it. On no art the
   * answer is none, and the host picks on the ground point under the pixel.
   *
   * @param pixelX the pixel column, from the rectangle's left edge
   * @param pixelY the pixel row, from the rectangle's bottom edge
   * @return the character's id, or {@link DrawnArt#NO_ENTITY} for none
   */
  @Override
  public int entityAt(float pixelX, float pixelY) {
    return entityAt(drawnArena, renderer == null ? null : renderer.drawn(), pixelX, pixelY);
  }

  /** A pixel back through the projection a paint drew with, onto the art that paint drew. */
  static int entityAt(ArenaProjection projection, DrawnArt drawn, float pixelX, float pixelY) {
    if (projection == null || drawn == null) {
      return DrawnArt.NO_ENTITY;
    }
    return drawn.at(projection.x(pixelX), projection.y(pixelY));
  }

  /**
   * The selection, for the determinism gate: nothing when no card is selected, as in every offline
   * run, so a scene's text is unchanged there.
   */
  static String selectionText(int side, int slot) {
    return side == PresentContext.NO_SELECTION || slot == PresentContext.NO_SELECTION
        ? ""
        : "selected " + side + " " + slot + "\n";
  }

  /**
   * What a press or release on the drawn hand or arena asks of the host's hand, so the hand the HUD
   * draws plays cards (docs/parity/README.md, hand-input): a press on a card selects it, a release on
   * the arena after it plays it there, and a tap on the arena plays the selected card; as the
   * client's, a tap on the selected card keeps it selected. The host checks and carries out each
   * command under its own rules. The pixel is counted as for {@link #entityAt}.
   */
  @Override
  public CardCommand cardCommandAt(float pixelX, float pixelY, boolean released) {
    List<HandInput.Cell> cells = renderer == null ? List.of() : renderer.hand();
    return handInput.command(cells, drawnArena, selectedSide, selectedSlot, pixelX, pixelY, released);
  }

  @Override
  public void close() {
    audio.close();
    if (renderer != null) {
      renderer.close();
      renderer = null;
    }
  }
}
