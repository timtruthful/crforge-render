package crforgerender;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.TickFrame;

/**
 * The arena a battle stands in: the location's art, which stays in its place, and the towers, kept from
 * tick to tick from what the ticks tell. Everything here is a pure function of the ticks told and
 * the view: docs/parity/README.md says what each part rests on.
 */
final class Stage {

  /**
   * A tower's pose beyond its clip: the turret's frame and mirror, how far a shot has pushed it across
   * and down its parent clip, in that clip's units, and the ruler in its slot. A unit whose turret is
   * posed takes the same, with no ruler (Scene.Units#turretPose).
   */
  record KingPose(
      int turretFrame,
      boolean turretMirrored,
      float turretPushX,
      float turretPushY,
      String rulerSc,
      String rulerExport) {}

  /** A clip-unit scale that the painter's camera shows at one art unit to a clip unit. */
  private static final float SCALE = Scene.Units.GAME_UNITS_PER_CLIP_UNIT;

  /** Game units a troop's art is lifted for each unit of its row's height: chosen by eye. */
  private static final float TROOP_LIFT_PER_HEIGHT = 0.5f;

  private static final String IDLE = "idle1";

  private static final String ATTACK = "attack1";


  /**
   * Ticks from when a frame shows the King's condition to its first visit: crforge's TowerEntity
   * gives seventy from the tick the battle sees it, which is the tick after a frame first tells a
   * tower gone.
   */
  private static final int KING_WAKE_TICKS = 71;

  /** What a sprite's id is for art that belongs to no entity. {@link Scene#text()} shortens them. */
  static int decoId(int index) {
    return -1 - index;
  }

  private static final class Known {
    final int id;

    final String name;

    final int side;

    final int x;

    final int y;

    Known(EntityFrame entity) {
      id = entity.id();
      name = entity.name();
      side = entity.side();
      x = entity.x();
      y = entity.y();
    }
  }

  private static final class TroopState {
    final Facing facing;

    EntityState state;

    int stateTick;

    TroopState(int directions) {
      facing = new Facing(directions);
    }
  }

  private final Arena arena;

  private final ArtLibrary library;

  private final Map<Integer, Known> standing = new TreeMap<>();

  private final Map<Integer, TroopState> troops = new TreeMap<>();

  private final Map<Integer, Integer> wokenAtTick = new TreeMap<>();

  private final Map<Integer, int[]> aims = new TreeMap<>();

  /** The tick each tower whose turret is posed was first told. */
  private final Map<Integer, Integer> seenAtTick = new TreeMap<>();

  /** The tick each such tower last fired: a projectile of its row first told on its side. */
  private final Map<Integer, Integer> shotAtTick = new TreeMap<>();

  /** The projectiles the last tick told, by id. */
  private final Set<Integer> projectiles = new TreeSet<>();

  /** Whether no tick has been told yet: then nothing has just been fired. */
  private boolean first = true;

  /** The tick last told. */
  private int tick;

  private final List<Known> ruins = new ArrayList<>();

  private int bottomSide;

  /** The tower skin set each side's towers ask, by side; null for one that asks none. */
  private final Arena.SkinSet[] skins;

  /**
   * The art a tower is drawn in: its body's file and exports for the viewer's side and the other, its
   * top's file and exports, and the clip its bar is put on when that is the body's own. A tower whose
   * side asks no set, or whose row a set answers nothing for, keeps its row's art.
   */
  private record Look(
      String sc, String blue, String red, String topSc, String blueTop, String redTop, boolean barOnBody) {}

  Stage(Arena arena, ArtLibrary library) {
    this(arena, library, new TowerSkins.Side[] {TowerSkins.Side.NONE, TowerSkins.Side.NONE});
  }

  /**
   * A stage whose towers are drawn in each side's tower skin set ({@link TowerSkins}).
   *
   * @param sides each side's outcome, by side
   */
  Stage(Arena arena, ArtLibrary library, TowerSkins.Side[] sides) {
    this.arena = arena;
    this.library = library;
    skins = new Arena.SkinSet[] {sides[0].set(), sides[1].set()};
  }

  /**
   * A tower's art, by the client's building setup (docs/provenance/hud.md, hud-021 and hud-028): when
   * its side's set answers its row, the body is the set's file and names. For a row with
   * IsSummonerTower and no IsSummoner (the princess towers) the set's names are also its bar's clip,
   * and its top the set's; for any other (the King) they replace only the body. A set the bake
   * could not show the shown export of leaves the row's own art (the bake's gaps).
   */
  private Look look(EntityFrame entity, Arena.Tower row, int view) {
    Arena.SkinSet set = entity.side() == 0 || entity.side() == 1 ? skins[entity.side()] : null;
    Arena.SkinNames names = set == null ? null : set.names(row.skinType());
    boolean blue = entity.side() == view;
    if (names == null || (blue ? names.blue() : names.red()) == null) {
      return new Look(row.sc(), row.blue(), row.red(), row.sc(), row.blueTop(), row.redTop(), false);
    }
    if (row.skinBar()) {
      return new Look(set.sc(), names.blue(), names.red(), set.sc(), names.blueTop(), names.redTop(), true);
    }
    return new Look(set.sc(), names.blue(), names.red(), row.sc(), row.blueTop(), row.redTop(), false);
  }

  String location() {
    return arena.location;
  }

  private Arena.Tower row(EntityFrame entity) {
    return entity.kind() == EntityKind.TOWER ? arena.towers.get(entity.name()) : null;
  }

  /** Whether an entity is a tower this stage draws. A standing one has hit points left. */
  boolean shows(EntityFrame entity) {
    return row(entity) != null && entity.hitPoints() > 0;
  }

  /**
   * Whether an entity is a destroyed tower still told: the battle keeps a king tower in its list
   * after it dies. Its ruin is what shows.
   */
  boolean ruined(EntityFrame entity) {
    return row(entity) != null && entity.hitPoints() <= 0;
  }

  /** Takes a tick: which towers stand, and what those standing do. */
  void tick(TickFrame frame, int viewBottomSide) {
    bottomSide = viewBottomSide;
    tick = frame.tick();
    shots(frame);
    Map<Integer, Known> now = new TreeMap<>();
    int[] princessTowers = new int[2];
    for (EntityFrame entity : frame.entities()) {
      if (entity.kind() == EntityKind.TOWER && !entity.king() && entity.hitPoints() > 0) {
        princessTowers[entity.side()]++;
      }
      if (shows(entity)) {
        now.put(entity.id(), new Known(entity));
      }
    }
    standing.forEach(
        (id, tower) -> {
          if (!now.containsKey(id)) {
            ruins.add(tower);
          }
        });
    standing.clear();
    standing.putAll(now);
    for (EntityFrame entity : frame.entities()) {
      if (!shows(entity)) {
        continue;
      }
      Arena.Tower row = row(entity);
      if (row.troop() != null) {
        troop(entity, row.troop(), frame.tick());
      }
      if (entity.king()) {
        // The row's condition, as the battle answers it: its own side's king tower below its
        // maximum, or that side down to fewer than two princess towers.
        boolean woken = entity.hitPoints() < entity.maxHitPoints() || princessTowers[entity.side()] < 2;
        if (woken) {
          wokenAtTick.putIfAbsent(entity.id(), frame.tick());
        }
        // A turret turns to a target only once the King can act: until then the battle still tells
        // the target it took on its first ticks, and a heading alone does not move it.
        Integer since = wokenAtTick.get(entity.id());
        int[] aim = entity.hasTarget() ? aim(entity) : null;
        if (since != null && frame.tick() - since >= KING_WAKE_TICKS && aim != null) {
          aims.put(entity.id(), aim);
        }
      }
    }
  }

  /**
   * Which towers fired on this tick. The client starts a turret's push as the attack's fire routine
   * hands its new projectile to the graphics; the API does not say who fired, so a projectile of a
   * tower's row first told on its side is that tower's (the side's only King for KingProjectile). At
   * the first tick told nothing has just been fired, as a step back's first tick may be far in.
   */
  private void shots(TickFrame frame) {
    Set<Integer> now = new TreeSet<>();
    for (EntityFrame entity : frame.entities()) {
      Arena.Tower row = row(entity);
      if (row != null && row.turretMovement() >= 0 && entity.hitPoints() > 0) {
        seenAtTick.putIfAbsent(entity.id(), frame.tick());
      }
      if (entity.kind() != EntityKind.PROJECTILE) {
        continue;
      }
      now.add(entity.id());
      if (first || projectiles.contains(entity.id())) {
        continue;
      }
      for (EntityFrame tower : frame.entities()) {
        Arena.Tower towerRow = row(tower);
        if (towerRow != null
            && towerRow.turretMovement() >= 0
            && tower.side() == entity.side()
            && tower.hitPoints() > 0
            && entity.name().equals(towerRow.projectile())) {
          shotAtTick.put(tower.id(), frame.tick());
        }
      }
    }
    projectiles.clear();
    projectiles.addAll(now);
    first = false;
  }

  /**
   * Takes a change of view with no tick told. Each troop's facing turns half a turn from what it
   * shows, as a unit's does. A turret's aim is kept in the arena's terms, so it needs nothing.
   */
  void flipView(int viewBottomSide) {
    bottomSide = viewBottomSide;
    troops.values().forEach(state -> state.facing.halfTurn());
  }

  private void troop(EntityFrame entity, Arena.Troop troop, int tick) {
    TroopState state = troops.get(entity.id());
    boolean blue = entity.side() == bottomSide;
    if (state == null) {
      int directions = (blue ? troop.blueClips() : troop.redClips()).tokens().get(IDLE).length;
      state = new TroopState(directions);
      state.facing.start(blue ? 0 : directions - 1, tick);
      troops.put(entity.id(), state);
    }
    if (state.state != entity.state()) {
      state.state = entity.state();
      state.stateTick = tick;
    }
    int[] aim = aim(entity);
    if (aim != null) {
      state.facing.update(aim[0], aim[1], bottomSide, tick);
    }
  }

  /** Where a tower looks: at the target it holds, or else along the heading told, or null. */
  private static int[] aim(EntityFrame entity) {
    if (entity.hasTarget()) {
      int dx = entity.targetX() - entity.x();
      int dy = entity.targetY() - entity.y();
      if (dx != 0 || dy != 0) {
        return new int[] {dx, dy};
      }
    }
    if (entity.headingX() != 0 || entity.headingY() != 0) {
      return new int[] {entity.headingX(), entity.headingY()};
    }
    return null;
  }

  /** Art that holds its one frame: only its children move, on the battle's clock. */
  private Scene.Sprite still(int id, int side, String row, String sc, String export, float x, float y, int tick) {
    return new Scene.Sprite(id, side, row, sc, export, 0, false, x, y, 0, SCALE, 0, tick * ClipClock.TICK_MS, 1f, false);
  }

  /** The arena's x of a point of the location, as this view has it. */
  private float arenaX(int x, int view) {
    return view == 0 ? x : Arena.WIDTH - x;
  }

  /** The arena's y of a point of the location, as this view has it: the view's far edge is its 0. */
  private float arenaY(int y, int view) {
    return view == 0 ? Arena.LENGTH - y : y;
  }

  private Scene.Sprite deco(Arena.Deco deco, int index, int view, int tick) {
    return still(decoId(index), view, arena.location, deco.sc(), deco.export(), arenaX(deco.x(), view), arenaY(deco.y(), view), tick);
  }

  /** What lies under everything: the ground, then the ruins. */
  List<Scene.Sprite> under(int view, int tick) {
    List<Scene.Sprite> sprites = new ArrayList<>();
    sprites.add(deco(arena.ground, arena.decos.size(), view, tick));
    for (Known ruin : ruins) {
      Arena.Ruin art = arena.towers.get(ruin.name).ruin();
      if (art != null) {
        sprites.add(still(ruin.id, ruin.side, ruin.name, art.sc(), art.export(), ruin.x, ruin.y, tick));
      }
    }
    return sprites;
  }

  /** The decos, further from the viewer first, with ties in the location's order. */
  List<Scene.Sprite> decos(int view, int tick) {
    List<Scene.Sprite> sprites = new ArrayList<>();
    for (int i = 0; i < arena.decos.size(); i++) {
      sprites.add(deco(arena.decos.get(i), i, view, tick));
    }
    sprites.sort(
        Comparator.comparingDouble(sprite -> view == 0 ? -sprite.y() : sprite.y()));
    return sprites;
  }

  /** A standing tower's sprites at a tick, in paint order. */
  List<Scene.Sprite> tower(EntityFrame entity, int tick, float x, float y, int view) {
    Arena.Tower row = row(entity);
    boolean blue = entity.side() == view;
    List<Scene.Sprite> sprites = new ArrayList<>();
    Look look = look(entity, row, view);
    String export = blue ? look.blue() : look.red();
    sprites.add(
        entity.king()
            ? new Scene.Sprite(
                entity.id(), entity.side(), entity.name(), look.sc(), export, kingFrame(entity, look, tick), false, x, y,
                0, SCALE, 0, kingTimeMs(entity, tick), 1f, true)
            : still(entity.id(), entity.side(), entity.name(), look.sc(), export, x, y, tick));
    if (row.troop() != null) {
      Scene.Sprite troop = troopSprite(entity, row, tick, x, y, blue);
      sprites.add(troop);
      String troopTop = blue ? row.troop().blueTop() : row.troop().redTop();
      if (troopTop != null) {
        // As a unit's top: its first frame at the troop's place, held, over the troop.
        sprites.add(
            new Scene.Sprite(
                entity.id(), entity.side(), troop.row(), troop.sc(), troopTop, 0, troop.mirrored(), x, y,
                troop.lift(), SCALE, 0, troop.timeMs(), 1f, false));
      }
    }
    String top = blue ? look.blueTop() : look.redTop();
    if (top != null) {
      sprites.add(still(entity.id(), entity.side(), entity.name(), look.topSc(), top, x, y, tick));
    }
    return sprites;
  }

  private Scene.Sprite troopSprite(EntityFrame entity, Arena.Tower row, int tick, float x, float y, boolean blue) {
    Arena.Troop troop = row.troop();
    TroopState state = troops.get(entity.id());
    Roster.ClipSet clips = blue ? troop.blueClips() : troop.redClips();
    String token = entity.state() == EntityState.ATTACKING && clips.has(ATTACK) ? ATTACK : IDLE;
    int[] digits = clips.tokens().get(token);
    String name = (blue ? troop.blue() : troop.red()) + "_" + token + "_" + digits[state.facing.clip()];
    ScArt.Clip clip = library.art(troop.sc()).export(name);
    int inState = tick - state.stateTick;
    int label = clip.label("action_frame");
    AttackTime attack = AttackTime.of(entity, row.loadTimeMs(), row.hitSpeedMs(), inState);
    boolean scheduled = token.equals(ATTACK) && label > 0 && attack.periodMs() > 0;
    int frame =
        scheduled
            ? ClipClock.attackFrame(
                attack.timerMs(),
                attack.periodMs(),
                clip.durationMs(),
                clip.frameCount(),
                label)
            : ClipClock.loopFrame(inState, clip.fps(), clip.frameCount());
    return new Scene.Sprite(
        entity.id(), entity.side(), troop.row(), troop.sc(), name, frame, state.facing.mirrored(), x, y,
        (int) (troop.height() * TROOP_LIFT_PER_HEIGHT), SCALE, 0, inState * ClipClock.TICK_MS, 1f, scheduled);
  }

  /**
   * The King tower's frame: {@code idle} asleep, then {@code start} to {@code stop} at the clip's
   * own rate from the tick the battle's condition first held, then {@code stop}.
   */
  private int kingFrame(EntityFrame entity, Look look, int tick) {
    Integer woken = wokenAtTick.get(entity.id());
    ScArt.Clip clip = library.art(look.sc()).export(entity.side() == bottomSide ? look.blue() : look.red());
    int idle = Math.max(clip.label("idle"), 0);
    if (woken == null) {
      return idle;
    }
    int start = clip.label("start");
    int stop = clip.label("stop");
    if (start < 0 || stop < start) {
      return idle;
    }
    return Math.min(stop, start + kingTimeMs(entity, tick) * clip.fps() / 1000);
  }

  /**
   * How long a king tower's bar has played its intro, in milliseconds, for {@link Scene.Bar#introMs}.
   * The King's controller (16.402.20, docs/findings/hud.md, "Health bars") holds the tower's bar clips
   * in its second list: asleep it sets them to frame 0, and as the King wakes it plays them from frame
   * 0 to their last, with the King's own {@code start}. So the bar's intro runs from the same tick as
   * {@link #kingFrame}, and without the 0.3 s delay that clip lacks too (king-activation). {@link
   * Scene.Bar#ASLEEP} before the King wakes, {@link Scene.Bar#NO_INTRO} for any other tower.
   */
  int barIntroMs(EntityFrame entity, int tick) {
    if (!entity.king()) {
      return Scene.Bar.NO_INTRO;
    }
    return wokenAtTick.containsKey(entity.id()) ? kingTimeMs(entity, tick) : Scene.Bar.ASLEEP;
  }

  /** How long the King's clip has run: from the tick the battle's condition first held. */
  private int kingTimeMs(EntityFrame entity, int tick) {
    Integer woken = wokenAtTick.get(entity.id());
    return woken == null ? 0 : (tick - woken) * ClipClock.TICK_MS;
  }

  /**
   * How a King tower is posed at this tick, or null for a tower with no ruler. A body with no
   * {@code turret} child has only its ruler posed.
   */
  KingPose pose(EntityFrame entity, int view) {
    Arena.Tower row = row(entity);
    if (row.ruler() == null) {
      return null;
    }
    boolean blue = entity.side() == view;
    Look look = look(entity, row, view);
    ScArt art = library.art(look.sc());
    ScArt.Clip clip = art.export(blue ? look.blue() : look.red());
    int slot = clip.named("turret");
    if (slot < 0) {
      // A body with no turret child, as many a skin set's King: the ruler still takes its place.
      return new KingPose(0, false, 0, 0, row.ruler().sc(), blue ? row.ruler().blue() : row.ruler().red());
    }
    int frames = art.clips.get(clip.children()[slot]).frameCount();
    int[] aim = aims.get(entity.id());
    // Asleep, or awake with nothing yet to look at: towards the other side, up or down the screen.
    int angle = aim == null ? (blue ? 0 : 180) : Turret.angle(aim[0], aim[1], view);
    float push = 0;
    if (row.turretMovement() >= 0) {
      // The client's timer starts at 100 s with the graphics, and from 0 at each shot.
      Integer shot = shotAtTick.get(entity.id());
      Integer seen = seenAtTick.get(entity.id());
      float seconds =
          shot != null
              ? (tick - shot) * ClipClock.TICK_MS / 1000f
              : Turret.START_SECONDS + (seen == null ? 0 : (tick - seen) * ClipClock.TICK_MS / 1000f);
      push = Turret.push(row.turretMovement(), seconds);
    }
    return new KingPose(
        Turret.frame(angle, frames),
        Turret.mirrored(angle, frames),
        Turret.pushX(angle, push),
        Turret.pushY(angle, push),
        row.ruler().sc(),
        blue ? row.ruler().blue() : row.ruler().red());
  }

  /**
   * The point of a tower's art its bar is put at, before the row's offsets, in clip units down the
   * screen from the tower's place: the top of the bounds of the clip its side shows (the row's
   * BlueExportName for the viewer's side, RedExportName for the other), rounded up, as the client
   * reads it when it makes the bar (docs/findings/hud.md, tower bars). The client fills that clip
   * only for a building whose row has an AttachedCharacter; for one with none, such as KingTower,
   * it reads no clip and the anchor is the tower's place, 0. 0 too for art with no bounds. When the
   * tower's side asks a tower skin set that answers a princess tower's row, the clip is the set's
   * body clip for that side, in the set's file (hud-021, hud-028); a set never moves the King's.
   */
  float barAnchor(EntityFrame entity, int view) {
    Arena.Tower row = row(entity);
    if (row == null) {
      return 0;
    }
    Look look = look(entity, row, view);
    if (row.troop() == null && !look.barOnBody()) {
      return 0;
    }
    String sc = look.barOnBody() ? look.sc() : row.sc();
    String blue = look.barOnBody() ? look.blue() : row.blue();
    String red = look.barOnBody() ? look.red() : row.red();
    float top = library.art(sc).top(entity.side() == view ? blue : red);
    return Float.isNaN(top) ? 0 : (float) Math.ceil(top);
  }
}
