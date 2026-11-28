package crforgerender;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Matrix4;
import crforgerender.effects.Look;
import crforgerender.effects.Reach;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.PresentContext;

/** Paints a {@link Scene} with libGDX, on the viewport the host has set up for the arena. */
final class SceneRenderer implements AutoCloseable {

  private static final int TILE = 1000;

  /** Stand-in ground: the river's rows and the bridges' columns, from crforge's tile map. */
  private static final int RIVER_FROM = 15 * TILE;

  private static final int RIVER_TO = 17 * TILE;

  private static final int[][] BRIDGES = {{2500, 4500}, {13500, 15500}};

  private static final Color GROUND_LIGHT = new Color(0.42f, 0.56f, 0.34f, 1);

  private static final Color GROUND_DARK = new Color(0.39f, 0.53f, 0.32f, 1);

  private static final Color RIVER = new Color(0.25f, 0.47f, 0.69f, 1);

  private static final Color BRIDGE = new Color(0.5f, 0.42f, 0.32f, 1);

  /** Stand-ins take the colours the art does: blue for the side at the bottom of the view. */
  private static final Color BLUE = new Color(0.2f, 0.45f, 0.9f, 1);

  private static final Color RED = new Color(0.85f, 0.25f, 0.25f, 1);

  /**
   * RGBA bytes of atlases held on the graphics side, the HUD's own among them on every paint; the
   * least recently drawn go first.
   */
  static final long ATLAS_BYTES_HELD = 720L * 1024 * 1024;

  /**
   * The bytes held, {@link #ATLAS_BYTES_HELD} unless the system property {@code
   * crforgerender.atlasMegabytes} names another. What is held changes no pixel, only how often an
   * atlas let go is decoded again: the roster sweep, whose battles draw more than the default holds,
   * sets it so as not to decode the same atlases over and over (docs/validation.md).
   */
  private final long atlasBytesHeld = Long.getLong("crforgerender.atlasMegabytes", ATLAS_BYTES_HELD >> 20) << 20;

  private static final int MAX_NESTING = 16;

  /** How far above its entity a bar sits, in game units, before the art's lift and the row's offset. */
  private static final int BAR_ABOVE = 1500;

  /**
   * The pose of what is being painted, a King tower or a unit whose turret is posed, or null for
   * anything else.
   */
  private Stage.KingPose pose;

  private final ArtLibrary library;

  private final ArtBatch batch = new ArtBatch();

  private final ShapeRenderer shapes = new ShapeRenderer();

  private final ShadowPass shadows;

  /** The atlases on the graphics side, by their content ({@link #contentKey}), least recently drawn first. */
  private final Map<String, Texture> atlases = new LinkedHashMap<>(16, 0.75f, true);

  /**
   * Each atlas file's content key, by file name. The effects bake carries some of the roster bake's
   * atlases again under another name ({@code fx_chr_lumberjack_evolution_0.png} is {@code
   * chr_lumberjack_evolution_0.png}, byte for byte), and one texture serves both names.
   */
  private final Map<String, String> contents = new HashMap<>();

  private long atlasBytes;

  private final Matrix4 projection = new Matrix4();

  private float[] strip = new float[1024 * 6];

  private final HudPainter hudPainter;

  private final HudData hudData;

  /** The 3D bake's actors, by row name. */
  private final Map<String, Actor3d> actors;

  private final ActorPainter actorPainter;

  private final float[] quad = new float[4 * 6];

  /** Where the last paint drew each character's own art, for the host's pick. */
  private final DrawnArt drawn = new DrawnArt();

  /** Whether the last paint drew the HUD, and so the hand {@link #hand} tells. */
  private boolean drawnHud;

  SceneRenderer(ArtLibrary library, HudData hud, Roster.ShadowLook shadowLook) {
    this(library, hud, shadowLook, Map.of(), System::nanoTime);
  }

  /** @param nanos the refreshes' clock, for the HUD's timed moves ({@link SubTickClock#nanos}) */
  SceneRenderer(
      ArtLibrary library,
      HudData hud,
      Roster.ShadowLook shadowLook,
      Map<String, Actor3d> actors,
      LongSupplier nanos) {
    this.library = library;
    this.actors = Map.copyOf(actors);
    actorPainter = new ActorPainter(library);
    hudData = hud;
    hudPainter = new HudPainter(library, batch, this::texture, hud, nanos);
    shadows = new ShadowPass(shadowLook);
  }

  /**
   * Paints a scene through a camera, and the HUD over it when a match has one. With no location the
   * arena keeps the host's whole rectangle, so the panels cover its ends; a location's camera frames
   * the arena as the client frames a replay (docs/parity/README.md, camera and hud-layout). The
   * plugin reports the same camera to the host, which maps its clicks and hovers back through it.
   *
   * <p>The card the host has selected draws as selected in its hand.
   *
   * @param scene what to paint
   * @param hud the HUD over it, or null for none
   * @param camera the camera
   * @param selectedSide the side whose card is selected, or {@link PresentContext#NO_SELECTION}
   * @param selectedSlot its hand slot, or {@link PresentContext#NO_SELECTION}
   */
  void paint(Scene scene, Hud hud, ArenaCamera camera, int selectedSide, int selectedSlot) {
    paint(scene, hud, camera, selectedSide, selectedSlot, Playing.NONE);
  }

  /**
   * What playing from the hand adds to a paint (docs/parity/README.md, hand-input).
   *
   * @param overlay the deploy-area overlay, or null for none
   * @param ghosts the deploy ghost's units, in the arena
   * @param drag the drag from the hand, or null for none
   * @param fade the dragged card's fade, 0 when hidden
   * @param floater the text shown at a tap on the arena with no card selected, or null for none
   */
  record Playing(
      DeployOverlay overlay, List<Scene.Sprite> ghosts, HandInput.Drag drag, float fade, HudPainter.Floater floater) {

    static final Playing NONE = new Playing(null, List.of(), null, 1, null);

    Playing {
      ghosts = List.copyOf(ghosts);
    }
  }

  /** As the other, with what playing from the hand draws: the deploy-area overlay, the ghost and the drag. */
  void paint(Scene scene, Hud hud, ArenaCamera camera, int selectedSide, int selectedSlot, Playing playing) {
    float left = camera.left();
    float right = camera.right();
    float near = camera.near();
    float far = camera.far();
    int viewWidth = camera.viewWidth();
    int viewHeight = camera.viewHeight();
    // The two sides' views are half a turn apart.
    if (scene.bottomSide() == 0) {
      projection.setToOrtho(left, right, near, far, -1, 1);
    } else {
      projection.setToOrtho(right, left, far, near, -1, 1);
    }
    if (scene.location() == null) {
      ground(camera.arenaWidth(), camera.arenaHeight());
    }
    // Game units a HUD clip unit, across and along: a bar and a deploy timer show at the HUD's
    // scale, whatever the camera.
    float[] perClipUnit =
        perClipUnit(camera.halfWidth(), camera.halfLength(), viewWidth, viewHeight);
    Gdx.gl.glEnable(GL20.GL_BLEND);
    Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    boolean drawing = false;
    boolean shaded = false;
    int time = scene.tick() * ClipClock.TICK_MS;
    // Pixels a game unit across the arena covers, for the 3D actors' offscreen size.
    float pixelsPerGameUnit = viewWidth / (2 * camera.halfWidth());
    drawn.clear();
    List<Scene.Sprite> timers = new ArrayList<>();
    for (Scene.Item item : scene.items()) {
      if (isTimer(item)) {
        // The client adds a deploy timer to the battle HUD after its other children: drawn after them.
        timers.add(item.sprite());
        continue;
      }
      if (item.silhouette() != null) {
        // The silhouettes go through the shadow pass together, where the first falls in the order:
        // over the location's ground, under what stands on it.
        if (!shaded) {
          if (drawing) {
            batch.flush();
            drawing = false;
          }
          shadows.paint(scene, batch, projection, (shape, bottomSide) -> silhouette(shape, scene));
          shaded = true;
        }
        continue;
      }
      if (scene.isOwnArt(item)) {
        drawn.open(itemId(item));
      } else {
        drawn.close();
      }
      if (item.actor() != null) {
        if (drawing) {
          batch.flush();
          drawing = false;
        }
        actor(item.actor(), scene, pixelsPerGameUnit);
        continue;
      }
      if (item.sprite() != null || item.bar() != null) {
        if (!drawing) {
          batch.begin(projection);
          drawing = true;
        }
        if (item.sprite() != null) {
          sprite(item.sprite(), scene, perClipUnit);
        } else {
          bar(item.bar(), scene, time, perClipUnit);
        }
      } else {
        if (drawing) {
          batch.flush();
          drawing = false;
        }
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        placeholder(item.placeholder(), scene.bottomSide());
      }
    }
    drawn.close();
    if (drawing) {
      batch.flush();
    }
    // Over the battle and under the HUD: where the client layers them in its arena was not read.
    overlay(playing.overlay(), scene);
    if (!playing.ghosts().isEmpty()) {
      batch.begin(projection);
      for (Scene.Sprite ghost : playing.ghosts()) {
        sprite(ghost, scene, perClipUnit);
      }
      batch.flush();
    }
    drawnHud = hud != null;
    if (hud != null) {
      hudPainter.paint(
          hud, viewWidth, viewHeight, selectedSide, selectedSlot, playing.drag(), playing.fade(), playing.floater());
    }
    if (!timers.isEmpty()) {
      Gdx.gl.glEnable(GL20.GL_BLEND);
      Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
      batch.begin(projection);
      for (Scene.Sprite timer : timers) {
        sprite(timer, scene, perClipUnit);
      }
      batch.flush();
    }
    Gdx.gl.glDisable(GL20.GL_BLEND);
    release();
  }

  /**
   * The deploy-area overlay, by the client's rule (docs/findings/hud.md, "The deploy-area overlay"):
   * on each tile drawn, the base piece, scaled while the tile opens, and the border pieces its
   * neighbours call for, each at the tile's centre in the arena's layer (15 art units for every 500
   * game units across, 12 along), at the overlay's alpha.
   */
  private void overlay(DeployOverlay overlay, Scene scene) {
    if (overlay == null || overlay.alpha() <= 0 || overlay.side() < 0) {
      return;
    }
    ScArt art = library.art(HudPainter.UI);
    int step = scene.bottomSide() == 0 ? 1 : -1;
    // A clip's x runs across the screen and its y down it, whichever way the arena is turned.
    float across = step / ArenaCamera.ART_PER_UNIT_X;
    float down = -step / ArenaCamera.ART_PER_UNIT_Y;
    int[] color = {255, 255, 255, Math.round(255 * overlay.alpha()), 0, 0, 0};
    Integer base = art.exports.get(DeployOverlay.BASE);
    batch.begin(projection);
    for (int row = 0; row < overlay.height(); row++) {
      for (int column = 0; column < overlay.width(); column++) {
        if (!overlay.drawn(column, row)) {
          continue;
        }
        float x = column * TILE + TILE / 2f;
        float y = row * TILE + TILE / 2f;
        float scale = overlay.baseScale(column, row);
        if (base != null && scale > 0) {
          clip(art, base, 0, 0, new float[] {across * scale, 0, 0, down * scale, x, y}, color, 0, false, 0);
        }
        for (DeployOverlay.Piece piece : overlay.pieces(column, row, step, step)) {
          Integer id = art.exports.get(piece.export);
          if (id != null) {
            clip(art, id, 0, 0, new float[] {across, 0, 0, down, x, y}, color, 0, false, 0);
          }
        }
      }
    }
    batch.flush();
  }

  /**
   * Whether an item is a deploy timer: a child of the battle HUD in the client (16.402.20, {@code
   * FUN_009d5d24}), added after the HUD's panels, so drawn over them (docs/findings/deploy.md).
   */
  static boolean isTimer(Scene.Item item) {
    Scene.Sprite sprite = item.sprite();
    return sprite != null
        && HudPainter.UI.equals(sprite.sc())
        && (DeployTimers.PLAYER.equals(sprite.clip()) || DeployTimers.ENEMY.equals(sprite.clip()));
  }

  /** Where the last paint drew each character's own art. */
  DrawnArt drawn() {
    return drawn;
  }

  /** Where the last paint drew each hand card, in pixels; none when it drew no HUD. */
  List<HandInput.Cell> hand() {
    return drawnHud ? hudPainter.hand() : List.of();
  }

  private static int itemId(Scene.Item item) {
    if (item.sprite() != null) {
      return item.sprite().id();
    }
    if (item.actor() != null) {
      return item.actor().id();
    }
    return item.placeholder().id();
  }

  /**
   * A 3D actor: drawn offscreen, then its image laid with its centre at the actor's place, lifted as
   * a 2D flyer is, and its up the viewer's up whichever side is at the bottom. Its size is set across
   * the arena; along it the image keeps its own proportions on screen, as a 2D clip does under the
   * location's camera. The image's colour is premultiplied by its alpha, so it is laid as such
   * ({@link ArtBatch#PREMULTIPLIED}), and faded by its multiply's alpha, which the art shader scales
   * all four channels by.
   */
  private void actor(Scene.Actor shown, Scene scene, float pixelsPerGameUnit) {
    Actor3d actor = actors.get(shown.name());
    float seconds = scene.tick() * (ClipClock.TICK_MS / 1000f);
    Texture image = actorPainter.paint(shown, actor, pixelsPerGameUnit, seconds);
    float halfAcross = ActorPainter.halfSide(actor) * ActorPainter.GAME_UNITS_PER_MODEL_UNIT;
    float halfAlong = halfAcross * along(scene) / across(scene);
    float toScreen = scene.bottomSide() == 0 ? 1 : -1;
    float x = shown.x();
    float y = shown.y() + toScreen * shown.lift();
    int fade = Math.round(255 * shown.alpha());
    float mul = Color.toFloatBits(255, 255, 255, fade);
    float add = Color.toFloatBits(0, 0, 0, 255);
    float[][] corners = {{-1, -1, 0, 0}, {1, -1, 1, 0}, {-1, 1, 0, 1}, {1, 1, 1, 1}};
    for (int i = 0; i < 4; i++) {
      quad[6 * i] = x + toScreen * corners[i][0] * halfAcross;
      quad[6 * i + 1] = y + toScreen * corners[i][1] * halfAlong;
      quad[6 * i + 2] = mul;
      quad[6 * i + 3] = add;
      quad[6 * i + 4] = corners[i][2];
      quad[6 * i + 5] = corners[i][3];
      if (shown.alpha() > 0) {
        drawn.extend(quad[6 * i], quad[6 * i + 1]);
      }
    }
    batch.begin(projection);
    batch.strip(image, ArtBatch.PREMULTIPLIED, quad, 4);
    batch.flush();
    Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
  }

  private void ground(int width, int height) {
    shapes.setProjectionMatrix(projection);
    shapes.begin(ShapeRenderer.ShapeType.Filled);
    for (int row = 0; row * TILE < height; row++) {
      for (int col = 0; col * TILE < width; col++) {
        shapes.setColor((row + col) % 2 == 0 ? GROUND_LIGHT : GROUND_DARK);
        shapes.rect(col * TILE, row * TILE, TILE, TILE);
      }
    }
    shapes.setColor(RIVER);
    shapes.rect(0, RIVER_FROM, width, RIVER_TO - RIVER_FROM);
    shapes.setColor(BRIDGE);
    for (int[] bridge : BRIDGES) {
      shapes.rect(bridge[0], RIVER_FROM, bridge[1] - bridge[0], RIVER_TO - RIVER_FROM);
    }
    shapes.end();
  }

  /** How much longer a game unit is across the arena under the scene's camera than a clip unit's 40. */
  private static float across(Scene scene) {
    return scene.location() == null ? 1 : 1 / ArenaCamera.ART_PER_UNIT_X / Scene.Units.GAME_UNITS_PER_CLIP_UNIT;
  }

  /** The same, along the arena. */
  private static float along(Scene scene) {
    return scene.location() == null ? 1 : 1 / ArenaCamera.ART_PER_UNIT_Y / Scene.Units.GAME_UNITS_PER_CLIP_UNIT;
  }

  private void silhouette(Scene.Silhouette shape, Scene scene) {
    int bottomSide = scene.bottomSide();
    // In clip units at the sprites' scale, so under the location's camera it takes their factors.
    float across = across(scene);
    float along = along(scene);
    ScArt art = library.art(shape.sc());
    Integer id = art.exports.get(shape.clip());
    float right = bottomSide == 0 ? 1 : -1;
    float down = -right;
    float[] matrix = {
      right * shape.a() * across,
      0,
      right * shape.c() * across,
      down * shape.d() * along,
      shape.x() + right * shape.offsetX() * across,
      shape.y() + down * shape.offsetY() * along
    };
    int[] color = {255, 255, 255, (int) (255 * shape.alpha()), 0, 0, 0};
    // The client poses the turret under its shadow holder as the body's (FUN_009455cc).
    pose = scene.pose(shape.id());
    clip(art, id, shape.frame(), shape.timeMs(), matrix, color, 0, shape.syncChildren(), 0);
    pose = null;
  }

  static float[] perClipUnit(float halfWidth, float halfLength, int viewWidth, int viewHeight) {
    float stagePixels = HudPainter.pixelsPerUnit(viewWidth, viewHeight);
    return new float[] {
      2 * halfWidth * stagePixels / viewWidth, 2 * halfLength * stagePixels / viewHeight
    };
  }

  private void sprite(Scene.Sprite sprite, Scene scene, float[] perClipUnit) {
    int bottomSide = scene.bottomSide();
    ScArt art = library.art(sprite.sc());
    Integer id = art.exports.get(sprite.clip());
    if (HudPainter.UI.equals(sprite.sc()) && id != null) {
      // A HUD clip at a point of the arena, a deploy timer: at the HUD's scale, as a bar is.
      float above = bottomSide == 0 ? 1 : -1;
      float[] hud = {above * perClipUnit[0], 0, 0, -above * perClipUnit[1], sprite.x(), sprite.y()};
      clip(art, id, sprite.frame(), sprite.timeMs(), hud, new int[] {255, 255, 255, 255, 0, 0, 0}, 0, false, 0);
      return;
    }
    // Under the location's camera a game unit is longer across the arena than along it.
    float across = across(scene);
    float along = along(scene);
    // A clip's y runs down the screen, and its x across it, whichever way the arena is turned.
    float screenX = (bottomSide == 0 ? sprite.scale() : -sprite.scale()) * (sprite.mirrored() ? -1 : 1) * across;
    float screenY = (bottomSide == 0 ? -sprite.scale() : sprite.scale()) * along;
    double turn = StrictMath.toRadians(sprite.angle());
    float cos = (float) StrictMath.cos(turn);
    float sin = (float) StrictMath.sin(turn);
    float above = bottomSide == 0 ? sprite.lift() : -sprite.lift();
    // The clip's matrix to the arena: turned in clip units, then scaled and placed.
    float[] matrix = {
      cos * screenX, sin * screenY, -sin * screenX, cos * screenY, sprite.x(), sprite.y() + above
    };
    int[] color = {255, 255, 255, (int) (255 * sprite.alpha()), 0, 0, 0};
    pose = scene.pose(sprite.id());
    Reach reach = sprite.reach();
    if (reach != null) {
      matrix = beam(reach, sprite.scale(), across, along, bottomSide, sprite.x(), sprite.y() + above);
    }
    Look look = sprite.look();
    if (look != null) {
      // The look's matrix runs in the clip's own units, before its placement, and its colour is the
      // parent of every part's (docs/findings/effects-colour.md).
      matrix = compose(matrix, new float[] {look.a(), look.b(), look.c(), look.d(), look.tx(), look.ty()}, 0);
      color = lookColor(look, sprite.alpha());
    }
    clip(art, id, sprite.frame(), sprite.timeMs(), matrix, color, 0, sprite.syncChildren(), 0);
    pose = null;
  }

  /**
   * A beam's matrix (16.402.20's clip component): its clip's x turned along the way to its target and,
   * for a positive width, stretched to cover it, its y at the sprite's scale. The way is in game units
   * on screen; a clip unit covers {@code scale × across} of them across and {@code scale × along} along,
   * so the turn and the reach are taken in clip units, as the client takes them in its screen's pixels.
   */
  static float[] beam(Reach reach, float scale, float across, float along, int bottomSide, float x, float y) {
    float clipX = reach.x() / (scale * across);
    float clipY = reach.y() / (scale * along);
    double turn = StrictMath.atan2(clipY, clipX);
    float cos = (float) StrictMath.cos(turn);
    float sin = (float) StrictMath.sin(turn);
    float stretch = reach.width() > 0 ? (float) StrictMath.hypot(clipX, clipY) / reach.width() : 1;
    // Screen right and down in arena units, for the side at the bottom.
    float right = (bottomSide == 0 ? 1 : -1) * scale;
    float down = -right;
    return new float[] {
      cos * stretch * right * across, sin * stretch * down * along, -sin * right * across, cos * down * along, x, y
    };
  }

  /** A look's colour as a clip's parent colour, its alpha times the sprite's. */
  static int[] lookColor(Look look, float alpha) {
    return new int[] {
      look.mulR(), look.mulG(), look.mulB(), (int) (look.mulA() * alpha), look.addR(), look.addG(), look.addB()
    };
  }

  private void clip(
      ScArt art,
      int id,
      int frame,
      int timeMs,
      float[] parent,
      int[] parentColor,
      int parentMode,
      boolean syncChildren,
      int depth) {
    ScArt.Clip clip = art.clips.get(id);
    if (clip == null || depth > MAX_NESTING) {
      return;
    }
    int[] placed = clip.frames()[frame];
    for (int i = 0; i < placed.length; i += 3) {
      int slot = placed[i];
      if (ArtBatch.hidden(clip.blend(slot))) {
        continue;
      }
      int object = clip.children()[slot];
      float[] m = compose(parent, art.matrices, placed[i + 1] * 6);
      int[] color = compose(parentColor, art.colors, placed[i + 2] * 7);
      int blend = ArtBatch.inherit(parentMode, clip.blend(slot));
      if (pose != null && pose.rulerSc() != null && depth == 0 && slot == clip.named("king_dummy")) {
        // The ruler stands in the child's place, at the frame the tower shows.
        ScArt ruler = library.art(pose.rulerSc());
        clip(ruler, ruler.exports.get(pose.rulerExport()), frame, timeMs, m, color, blend, syncChildren, depth + 1);
        continue;
      }
      List<ScArt.Strip> strips = art.shapes.get(object);
      if (strips != null) {
        for (ScArt.Strip strip : strips) {
          draw(art, strip, m, color, blend);
        }
      } else {
        ScArt.Clip child = art.clips.get(object);
        if (child == null || child.frameCount() == 0) {
          continue;
        }
        int childFrame = clip.childFrame(slot, child, frame, timeMs, syncChildren);
        int childTime = clip.childTimeMs(slot, frame, timeMs);
        if (pose != null && depth == 0 && slot == clip.named("turret")) {
          // As the client sets the turret (FUN_009455cc): its frame, its x scale to 1 or -1 for the
          // mirror, and its place to where it stood at set-up plus a shot's push.
          childFrame = pose.turretFrame();
          m = compose(parent, turretMatrix(art, clip, slot, placed[i + 1], pose), 0);
        }
        clip(art, object, childFrame, childTime, m, color, blend, syncChildren, depth + 1);
      }
    }
  }

  /**
   * The turret's matrix in its parent clip as the client sets it: the art's, with its x scale (the
   * matrix's {@code a}) 1, or -1 mirrored, and its place the one it has on the clip's first frame, as
   * the graphics' set-up reads it, plus the pose's push.
   */
  static float[] turretMatrix(ScArt art, ScArt.Clip clip, int slot, int matrix, Stage.KingPose pose) {
    int rest = matrix;
    int[] first = clip.frames()[0];
    for (int i = 0; i < first.length; i += 3) {
      if (first[i] == slot) {
        rest = first[i + 1];
        break;
      }
    }
    int at = matrix * 6;
    return new float[] {
      pose.turretMirrored() ? -1f : 1f,
      art.matrices[at + 1],
      art.matrices[at + 2],
      art.matrices[at + 3],
      art.matrices[rest * 6 + 4] + pose.turretPushX(),
      art.matrices[rest * 6 + 5] + pose.turretPushY()
    };
  }

  static float[] compose(float[] p, float[] matrices, int at) {
    float a = matrices[at];
    float b = matrices[at + 1];
    float c = matrices[at + 2];
    float d = matrices[at + 3];
    float tx = matrices[at + 4];
    float ty = matrices[at + 5];
    return new float[] {
      p[0] * a + p[2] * b,
      p[1] * a + p[3] * b,
      p[0] * c + p[2] * d,
      p[1] * c + p[3] * d,
      p[0] * tx + p[2] * ty + p[4],
      p[1] * tx + p[3] * ty + p[5]
    };
  }

  static int[] compose(int[] parent, int[] colors, int at) {
    int[] out = new int[7];
    for (int i = 0; i < 4; i++) {
      out[i] = parent[i] * colors[at + i] / 255;
    }
    for (int i = 4; i < 7; i++) {
      out[i] = Math.min(255, parent[i] + colors[at + i]);
    }
    return out;
  }

  private void draw(ScArt art, ScArt.Strip strip, float[] m, int[] color, int blend) {
    ScArt.Atlas atlas = art.atlases.get(strip.atlas());
    Texture texture = texture(atlas);
    float[] p = strip.points();
    int count = p.length / 4;
    if (this.strip.length < count * 6) {
      this.strip = new float[count * 6];
    }
    float mul = Color.toFloatBits(color[0], color[1], color[2], color[3]);
    float add = Color.toFloatBits(color[4], color[5], color[6], 255);
    for (int i = 0; i < count; i++) {
      float x = p[4 * i];
      float y = p[4 * i + 1];
      this.strip[6 * i] = m[0] * x + m[2] * y + m[4];
      this.strip[6 * i + 1] = m[1] * x + m[3] * y + m[5];
      this.strip[6 * i + 2] = mul;
      this.strip[6 * i + 3] = add;
      this.strip[6 * i + 4] = p[4 * i + 2];
      this.strip[6 * i + 5] = p[4 * i + 3];
      if (color[3] > 0) {
        drawn.extend(this.strip[6 * i], this.strip[6 * i + 1]);
      }
    }
    batch.strip(texture, blend, this.strip, count);
  }

  private Texture texture(ScArt.Atlas atlas) {
    byte[] png = null;
    String key = contents.get(atlas.file());
    if (key == null) {
      png = library.atlas(atlas.file());
      key = contentKey(png);
      contents.put(atlas.file(), key);
    }
    Texture texture = atlases.get(key);
    if (texture == null) {
      if (png == null) {
        png = library.atlas(atlas.file());
      }
      Pixmap pixmap = new Pixmap(png, 0, png.length);
      texture = new Texture(pixmap);
      texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
      pixmap.dispose();
      atlases.put(key, texture);
      atlasBytes += 4L * texture.getWidth() * texture.getHeight();
    }
    return texture;
  }

  /** What identifies an atlas's content: the SHA-256 of its file's bytes. */
  static String contentKey(byte[] file) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Lets go of the least recently drawn atlases, between paints. A later draw loads them again. */
  private void release() {
    Iterator<Map.Entry<String, Texture>> eldest = atlases.entrySet().iterator();
    while (atlasBytes > atlasBytesHeld && eldest.hasNext()) {
      Texture texture = eldest.next().getValue();
      atlasBytes -= 4L * texture.getWidth() * texture.getHeight();
      texture.dispose();
      eldest.remove();
    }
  }

  private void placeholder(Scene.Placeholder placeholder, int bottomSide) {
    shapes.setProjectionMatrix(projection);
    shapes.begin(ShapeRenderer.ShapeType.Filled);
    Color color = placeholder.side() == bottomSide ? BLUE : RED;
    float x = placeholder.x();
    float y = placeholder.y() + (bottomSide == 0 ? placeholder.lift() : -placeholder.lift());
    if (placeholder.kind() == EntityKind.PROJECTILE) {
      shapes.setColor(Color.WHITE);
      shapes.circle(x, y, 160, 12);
    } else if (placeholder.kind() == EntityKind.AREA_EFFECT) {
      shapes.setColor(color.r, color.g, color.b, 0.35f);
      shapes.circle(x, y, Math.max(placeholder.radius(), 300), 24);
    } else {
      float half = Math.max(placeholder.radius(), 400);
      drawn.extend(x - half, y - half);
      drawn.extend(x + half, y + half);
      shapes.setColor(color);
      shapes.rect(x - half, y - half, 2 * half, 2 * half);
    }
    shapes.end();
  }

  /**
   * Where along the arena a tower's bar goes, in game units: its anchor plus its row's offset for its
   * side, clip units down the screen, at the art's scale.
   *
   * @param bar the bar
   * @param bottomSide the side at the bottom of the view
   * @param sideOffset the row's offset for the bar's side ({@link HudData#sideOffsetY})
   * @param along how much longer a game unit is along the arena than a clip unit's 40
   */
  static float towerBarY(Scene.Bar bar, int bottomSide, int sideOffset, float along) {
    float above = bottomSide == 0 ? 1 : -1;
    return bar.y() - above * (bar.anchor() + sideOffset) * Scene.Units.GAME_UNITS_PER_CLIP_UNIT * along;
  }

  /**
   * A bar's clip at its entity, as the viewer sees it: clips run down the screen either way. A
   * tower's bar is put where the client puts it: its art's anchor plus the row's offset for its
   * side, in clip units at the art's scale. A unit's is lifted a chosen height (docs/parity/README.md,
   * health-bar).
   */
  private void bar(Scene.Bar bar, Scene scene, int time, float[] perClipUnit) {
    int bottomSide = scene.bottomSide();
    boolean own = bar.side() == bottomSide;
    float above = bottomSide == 0 ? 1 : -1;
    float y;
    if (Float.isNaN(bar.anchor())) {
      float lift = BAR_ABOVE + bar.lift() - hudData.offsetY(bar.name()) * perClipUnit[1];
      y = bar.y() + above * lift;
    } else {
      y = towerBarY(bar, bottomSide, hudData.sideOffsetY(bar.name(), own), along(scene));
    }
    float[] matrix = {above * perClipUnit[0], 0, 0, -above * perClipUnit[1], bar.x(), y};
    hudPainter.bar(bar, own, matrix, time);
  }

  @Override
  public void close() {
    batch.close();
    shadows.close();
    actorPainter.close();
    shapes.dispose();
    atlases.values().forEach(Texture::dispose);
    atlases.clear();
  }
}
