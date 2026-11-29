package crforgerender;

import crforgerender.audio.BattleAudio;
import crforgerender.audio.UiSound;
import crforgerender.effects.EffectTable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntPredicate;
import org.crforge.presentation.ArenaProjection;
import org.crforge.presentation.BattleStart;
import org.crforge.presentation.CardCommand;
import org.crforge.presentation.CardFrame;
import org.crforge.presentation.DeathFrame;
import org.crforge.presentation.DeployArea;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.PlacementPreview;
import org.crforge.presentation.PresentContext;
import org.crforge.presentation.PresentationPlugin;
import org.crforge.presentation.SideFrame;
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

  /** What the plugins constructed from now on share across their battles, or null for nothing. */
  private static Kept nextKept;

  private final Kept kept;

  private final SubTickClock clock;

  private final Consumer<String> sceneListener;

  private final IntPredicate paintTick;

  private Roster roster;

  private EffectTable effectTable;

  private EffectsHook effects;
  private Arena arena;

  private final ArtLibrary library;

  private SceneRenderer renderer;

  private Scene.Units units;

  private Stage stage;

  private Map<String, Actor3d> actorRows;

  /** The 3D rows whose prefab holds no model, which the client draws nothing of. */
  private Set<String> modelless;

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

  /** The deploy-area overlay of the side whose card is selected, or the viewer's while a hold runs. */
  private DeployOverlay overlay = new DeployOverlay();

  /** The client's show flag for the overlay and its hold, kept from refresh to refresh as the client keeps them. */
  private final OverlayFlag overlayFlag = new OverlayFlag();

  /** When the last refresh came, by the clock's {@link SubTickClock#nanos}, for the overlay's fades; 0 before one. */
  private long lastPresentNanos;

  /**
   * The last tap on the arena with no card selected: its y on the stage, and when it came up by the
   * clock's {@link SubTickClock#nanos}, 0 for none. The client's floater for it restarts at a new one, its text the same.
   */
  private float noCardTapY;

  private long noCardTapNanos;

  /** The last refresh's rectangle width, in pixels, for the drag's start. */
  private int viewWidth = 640;

  /** The last refresh's rectangle height, in pixels. */
  private int viewHeight = 1138;

  public CrForgeRenderPlugin() {
    clock = nextClock != null ? nextClock : new SubTickClock.Wall();
    sceneListener = nextSceneListener;
    paintTick = nextPaintTick;
    kept = nextKept;
    library = kept != null ? kept.library : new ArtLibrary.Baked();
    audio = new BattleAudio(nextOffline ? cue -> {} : null);
  }

  /**
   * What an offline run's plugins share across its battles: the bakes' tables, parsed once (none of
   * them is changed after its parse: docs/validation.md), the art read from the bake, and the atlases
   * on the graphics side, which belong to the GL context and outlive the plugins. Each battle's plugin
   * would otherwise parse the same tables and decode the same atlases again. What is shared changes
   * no scene and no pixel, only what is parsed and decoded again.
   */
  public static final class Kept implements AutoCloseable {

    private final ArtLibrary library = new ArtLibrary.Baked();

    private final Atlases atlases = new Atlases(library);

    private Roster roster;

    private HudData hud;

    private EffectTable effects;

    private Map<String, Actor3d> actors;

    private Set<String> modelless;

    private Arena arena;

    private Kept() {}

    /** Parses the bakes' tables the first time; throws as a plugin does when a bake is missing. */
    private void parse() {
      if (roster == null) {
        roster = ArtLibrary.Baked.roster();
        hud = ArtLibrary.Baked.hud();
        effects = ArtLibrary.Baked.effects();
        actors = ArtLibrary.Baked.actors();
        modelless = ArtLibrary.Baked.modelless();
      }
    }

    private Arena arena() {
      if (arena == null) {
        arena = ArtLibrary.Baked.arena();
      }
      return arena;
    }

    /** How many atlases the plugins sharing these decoded, for the run's report. */
    public String atlasesDecoded() {
      return atlases.decodedText();
    }

    /** Lets go of the atlases and stops the plugins constructed from now on sharing anything. */
    @Override
    public void close() {
      if (nextKept == this) {
        nextKept = null;
      }
      atlases.close();
    }
  }

  /**
   * For an offline run of many battles: the plugins constructed from now on, until the result is
   * closed, share their tables, their art and their atlases ({@link Kept}). Close it on the GL
   * thread, after the last of those plugins is closed.
   */
  public static Kept keepAcrossBattles() {
    nextKept = new Kept();
    return nextKept;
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
      if (kept != null) {
        kept.parse();
        roster = kept.roster;
        hudData = kept.hud;
        effectTable = kept.effects;
        actorRows = kept.actors;
        modelless = kept.modelless;
      } else {
        roster = ArtLibrary.Baked.roster();
        hudData = ArtLibrary.Baked.hud();
        effectTable = ArtLibrary.Baked.effects();
        actorRows = ArtLibrary.Baked.actors();
        modelless = ArtLibrary.Baked.modelless();
      }
    }
    this.battle = battle;
    audio.battleStarted(battle);
    units =
        new Scene.Units(
            roster, library, effectTable::buffScalePercent, effectTable::filterScalePercent,
            effectTable::drawsInBodyNode);
    // The location's art is laid out for the standard arena; any other shows the stand-in ground.
    if (battle.arenaWidthUnits() == Arena.WIDTH && battle.arenaHeightUnits() == Arena.LENGTH) {
      if (arena == null) {
        arena = kept != null ? kept.arena() : ArtLibrary.Baked.arena();
      }
      stage = new Stage(arena, library, TowerSkins.of(battle, arena.skinSets));
    } else {
      stage = null;
    }
    actors = new Actors3d(actorRows, modelless);
    huds =
        new Hud.Tracker(
            clip -> {
              ScArt.Clip banner = library.art(HudPainter.UI).export(clip);
              return banner == null ? 0 : banner.frameCount();
            });
    hud = null;
    effects = new EffectsHook(effectTable, roster, library, units, hudData, actors);
    previous = null;
    latest = null;
    drawnArena = null;
    // A new battle's towers all stand: nothing opens from the last one's.
    overlay = new DeployOverlay();
    overlayFlag.reset();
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
    for (DeathFrame death : frame.deaths()) {
      overlayFlag.died(death.name(), hudData.holdsOverlay(death.name()), death.side() == viewBottomSide);
    }
    clock.ticked();
    // The interface's sounds of the tick: the deploy timers', then each card arriving in a hand slot.
    List<UiSound> interfaceSounds = new ArrayList<>(effects.interfaceSounds());
    interfaceSounds.addAll(huds.arrivalSounds());
    audio.tick(frame, interfaceSounds, InterfaceSounds.spawns(effects.drops()));
  }

  @Override
  public void present(PresentContext context) {
    if (latest != null) {
      audio.input(latest.tick(), selectSounds(selectedSide, selectedSlot, context, latest, hudData));
    }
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
    SceneRenderer.Playing playing = playing(context, camera, scene.tick());
    if (paintTick == null || paintTick.test(scene.tick())) {
      if (renderer == null) {
        renderer =
            new SceneRenderer(
                library, hudData, roster.shadowLook, actorRows, clock::nanos, kept == null ? null : kept.atlases);
      }
      renderer.paint(scene, hud == null ? null : hud.at(subTick), camera, selectedSide, selectedSlot, playing);
    }
  }

  /**
   * What playing from the hand draws this refresh (docs/parity/README.md, hand-input): the selected
   * side's deploy-area overlay, shown as the client's flag follows the selected card's row in the form of
   * its next play ({@link DeployOverlay#show}), or held by a tower of the other side falling, when with
   * no card selected it is the viewer's ({@link OverlayFlag}); a dragged card at its fade towards the
   * arena's near edge; and, once it has faded out, the ghost of the host's placement of it, its units at
   * the client's drag alpha.
   */
  private SceneRenderer.Playing playing(PresentContext context, ArenaCamera camera, int tick) {
    long now = clock.nanos();
    float seconds = lastPresentNanos == 0 ? 0 : (now - lastPresentNanos) / 1e9f;
    lastPresentNanos = now;
    viewWidth = context.viewportWidth();
    viewHeight = context.viewportHeight();
    boolean selection = selectedSide != PresentContext.NO_SELECTION && selectedSlot != PresentContext.NO_SELECTION;
    CardFrame selected = selection ? handCard(latest, selectedSide, selectedSlot) : CardFrame.NONE;
    HudData.CardDeploy card = selection ? hudData.deploy(selected.name(), Hud.form(selected)) : null;
    boolean held = overlayFlag.held();
    boolean shown = overlayFlag.update(card, seconds);
    overlay.update(
        selection ? deployArea(latest, selectedSide) : held ? deployArea(latest, viewBottomSide) : DeployArea.NONE,
        shown,
        card != null && card.fullLane(),
        seconds);
    HandInput.Drag drag = handInput.drag();
    float fade = 1;
    if (drag != null) {
      fade = dragFade(drag, camera.projection(), battle.arenaHeightUnits(), context.viewportWidth(), context.viewportHeight());
      handInput.faded(fade);
      drag = handInput.drag();
    }
    List<Scene.Sprite> ghosts = new ArrayList<>();
    PlacementPreview placement = context.placement();
    if (drag != null && drag.ghost() && placement.placed() && drag.cell().side() == selectedSide) {
      // The client's ghost units keep the drag alpha from their making to the drag's end; the ghost's
      // own fade, 1 less the card's, is its placement marker's and level text's, not drawn.
      float alpha = hudData.dragObjectAlpha();
      int[] leader = leader(latest, selectedSide);
      for (PlacementPreview.PlacedUnit unit : placement.units()) {
        Scene.Sprite ghost = units.ghost(unit.name(), selectedSide, unit.x(), unit.y(), tick, alpha, leader);
        if (ghost != null) {
          ghosts.add(ghost);
        }
      }
    }
    HudPainter.Floater floater =
        noCardTapNanos == 0 ? null : new HudPainter.Floater(noCardTapY, (now - noCardTapNanos) / 1e9f);
    return new SceneRenderer.Playing(overlay, ghosts, drag, fade, floater);
  }

  /**
   * The other side's leader, which the client's ghost turns its units towards each frame (16.402.20,
   * {@code FUN_00e35d5c}, the battle's leader of the other team): its King tower, as {x, y} in game
   * units, or null when the frame holds none.
   */
  static int[] leader(TickFrame frame, int side) {
    if (frame == null) {
      return null;
    }
    for (EntityFrame entity : frame.entities()) {
      if (entity.king() && entity.side() != side) {
        return new int[] {entity.x(), entity.y()};
      }
    }
    return null;
  }

  /**
   * The sounds of a card the host has newly selected (16.402.20: the card item's select, {@code
   * FUN_009e11b4}, plays them as its selected flag turns on, through {@code FUN_009e12e4}): its
   * rarity row's {@code SpellSelectedSound} when it names one, then the client's own select sound.
   * Selecting the card already selected, or none, sounds nothing.
   *
   * @param wasSide the side selected at the refresh before, or {@link PresentContext#NO_SELECTION}
   * @param wasSlot its slot, or {@link PresentContext#NO_SELECTION}
   * @param context this refresh's context
   * @param frame the frame shown
   * @param cards the HUD bake's cards, for the card's rarity
   */
  static List<UiSound> selectSounds(int wasSide, int wasSlot, PresentContext context, TickFrame frame, HudData cards) {
    int side = context.selectedSide();
    int slot = context.selectedSlot();
    if (side == PresentContext.NO_SELECTION || slot == PresentContext.NO_SELECTION || (side == wasSide && slot == wasSlot)) {
      return List.of();
    }
    String card = selectedCard(frame, side, slot);
    if (card.isEmpty()) {
      return List.of();
    }
    String rarity = cards.rarity(card);
    List<UiSound> sounds = new ArrayList<>();
    if (!rarity.isEmpty()) {
      sounds.add(new UiSound(SELECT_SOUND + ":" + rarity, side));
    }
    sounds.add(new UiSound(SELECT_SOUND, side));
    return List.copyOf(sounds);
  }

  /** The client's select sound, a global of the audio manifest (16.402.20: the tables' root {@code +0xa00}). */
  static final String SELECT_SOUND = "select_spell";

  /** The name of a side's card in a hand slot in a frame, or an empty string for none. */
  static String selectedCard(TickFrame frame, int side, int slot) {
    return handCard(frame, side, slot).name();
  }

  /** A side's card in a hand slot in a frame, or {@link CardFrame#NONE}. */
  static CardFrame handCard(TickFrame frame, int side, int slot) {
    for (SideFrame sideFrame : frame.sides()) {
      if (sideFrame.side() == side && slot >= 0 && slot < sideFrame.hand().size()) {
        return sideFrame.hand().get(slot);
      }
    }
    return CardFrame.NONE;
  }

  /** A side's deploy area in a frame, or {@link DeployArea#NONE}. */
  static DeployArea deployArea(TickFrame frame, int side) {
    for (SideFrame sideFrame : frame.sides()) {
      if (sideFrame.side() == side) {
        return sideFrame.deployArea();
      }
    }
    return DeployArea.NONE;
  }

  /**
   * A dragged card's fade ({@link HandInput#fade}), in the HUD stage's units: from its cell's centre
   * towards the arena's edge on its hand's side, the deploy line. The client draws the line a number
   * of tiles in from that edge given by a logic global, which its loader leaves at 0 in this build
   * (docs/findings/hud.md, "The drag").
   */
  static float dragFade(HandInput.Drag drag, ArenaProjection projection, int arenaHeight, int viewWidth, int viewHeight) {
    float perPixel = 1 / HudPainter.pixelsPerUnit(viewWidth, viewHeight);
    float place = (drag.cell().bottom() + drag.cell().top()) / 2;
    float near = projection.pixelY(0);
    float far = projection.pixelY(arenaHeight);
    int toward = place < (near + far) / 2 ? 1 : -1;
    float line = toward > 0 ? Math.min(near, far) : Math.max(near, far);
    return HandInput.fade(place * perPixel, line * perPixel, drag.y() * perPixel, toward);
  }

  /**
   * The pointer's moves, for a drag from the hand the HUD draws: once it is held more than {@link
   * HandInput#DRAG_START} of the HUD stage's units from a press on a card, the card follows it
   * (docs/parity/README.md, hand-input).
   */
  @Override
  public void pointerMoved(float pixelX, float pixelY, boolean held) {
    handInput.pointerMoved(pixelX, pixelY, held, HandInput.DRAG_START * HudPainter.pixelsPerUnit(viewWidth, viewHeight));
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
    CardCommand command = handInput.command(cells, drawnArena, selectedSide, selectedSlot, pixelX, pixelY, released);
    float[] tap = handInput.noCardTap();
    if (tap != null) {
      noCardTapY = (viewHeight - tap[1]) / HudPainter.pixelsPerUnit(viewWidth, viewHeight);
      noCardTapNanos = clock.nanos();
    }
    return command;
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
