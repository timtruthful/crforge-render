package crforgerender;

import crforgerender.effects.Look;
import crforgerender.effects.Reach;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import org.crforge.presentation.AttackFrame;
import org.crforge.presentation.DashTimerFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.ForcedAnimationFrame;
import org.crforge.presentation.MakerFrame;
import org.crforge.presentation.StatusFrame;
import org.crforge.presentation.TickFrame;

/**
 * What one display refresh shows, in paint order, as plain values: a pure function of the ticks told
 * and the time between the last two. The same trace gives the same scenes, whatever the graphics
 * driver does with them, so a scene's text is what a determinism check compares.
 */
final class Scene {

  /**
   * Paint groups, lowest first. Effects' layers are W-16's table, in the same order. The location's
   * ground and ruins lie under the characters' silhouettes, which the client's layers put under
   * `Ground` (docs/findings/character-shadow.md, "The layer").
   */
  private static final int UNDER = 0;

  private static final int SHADOW = 1;

  private static final int GROUND = 2;

  private static final int OBJECT = 3;

  private static final int ABOVE = 4;

  private static final int BARS = 5;

  /**
   * A clip's frame at a point: a unit's body, a building, a projectile or an effect's part.
   *
   * @param id the entity's id
   * @param side the battle's side of the entity
   * @param row the row whose art it is
   * @param sc the file of the art
   * @param clip the export
   * @param frame the export's frame
   * @param mirrored whether its x is turned round
   * @param x where its origin is along the arena's width, in game units
   * @param y where it is along the arena's length
   * @param lift how far above the ground it shows, in game units
   * @param scale game units a clip unit covers
   * @param angle its turn in degrees, clockwise on screen
   * @param timeMs how long its clip has run, for its children's clocks
   * @param alpha how opaque it is, 0 to 1
   * @param syncChildren whether children as long as the clip and on for all of it show its frame,
   *     not their own clock
   * @param look how it is recoloured and nudged, or null for not at all: a unit's filters and hit
   *     (docs/findings/effects-colour.md)
   * @param reach a beam's way to its target, or null for none: the painter turns the clip along it and
   *     stretches it to cover it, replacing its scale and angle
   */
  record Sprite(
      int id,
      int side,
      String row,
      String sc,
      String clip,
      int frame,
      boolean mirrored,
      float x,
      float y,
      int lift,
      float scale,
      float angle,
      int timeMs,
      float alpha,
      boolean syncChildren,
      Look look,
      Reach reach) {

    /** A sprite with no look. */
    Sprite(
        int id,
        int side,
        String row,
        String sc,
        String clip,
        int frame,
        boolean mirrored,
        float x,
        float y,
        int lift,
        float scale,
        float angle,
        int timeMs,
        float alpha,
        boolean syncChildren) {
      this(id, side, row, sc, clip, frame, mirrored, x, y, lift, scale, angle, timeMs, alpha, syncChildren, null, null);
    }

    /** The same sprite at another alpha. */
    Sprite withAlpha(float with) {
      return new Sprite(
          id, side, row, sc, clip, frame, mirrored, x, y, lift, scale, angle, timeMs, with, syncChildren, look, reach);
    }

    /** The same sprite at another scale. */
    Sprite withScale(float with) {
      return new Sprite(
          id, side, row, sc, clip, frame, mirrored, x, y, lift, with, angle, timeMs, alpha, syncChildren, look, reach);
    }

    /** The same sprite with a look. */
    Sprite withLook(Look with) {
      return new Sprite(
          id, side, row, sc, clip, frame, mirrored, x, y, lift, scale, angle, timeMs, alpha, syncChildren, with, reach);
    }

    /**
     * As a record prints itself, without the look or the reach when there is none: a scene with nothing recoloured
     * reads as it did before the colour channel, so its hash holds.
     */
    @Override
    public String toString() {
      String text =
          "Sprite[id=" + id + ", side=" + side + ", row=" + row + ", sc=" + sc + ", clip=" + clip + ", frame=" + frame
              + ", mirrored=" + mirrored + ", x=" + x + ", y=" + y + ", lift=" + lift + ", scale=" + scale + ", angle="
              + angle + ", timeMs=" + timeMs + ", alpha=" + alpha + ", syncChildren=" + syncChildren;
      if (look != null) {
        text += ", look=" + look;
      }
      if (reach != null) {
        text += ", reach=" + reach;
      }
      return text + "]";
    }
  }

  /**
   * A visible stand-in for something with no art yet (docs/parity/README.md), in game units.
   *
   * @param lift how far above the ground it shows: a projectile's height through the projection, 0
   *     for anything else
   * @param hp the hit points left as a share, or -1 for an entity without hit points
   */
  record Placeholder(
      int id, EntityKind kind, String name, int side, float x, float y, int lift, int radius, float hp) {}

  /**
   * A 3D actor at a frame of an ASM state's clip (docs/findings/3d-first-actor.md), in game units.
   * What the pose is follows from these values and the bake, so a scene's text holds the pose.
   *
   * @param state the ASM state shown
   * @param clip the state's clip
   * @param frame the clip's frame
   * @param yaw the actor's turn about the vertical, in degrees, counter-clockwise seen from above, in
   *     the camera's space
   * @param lift how far above the ground it shows, in game units
   * @param alpha how opaque it is, 0 to 1
   * @param held the parts a held hide keeps hidden from an earlier entry of the state, by name, in
   *     order (docs/findings/3d-more-actors.md, "Hidden meshes")
   * @param riders each rider's state and frame, in the order of the actor's {@link Actor3d#riders}
   *     (docs/findings/3d-more-actors.md, "Mount points")
   */
  record Actor(
      int id,
      int side,
      String name,
      String state,
      String clip,
      int frame,
      float yaw,
      float x,
      float y,
      int lift,
      float alpha,
      List<String> held,
      List<RiderPose> riders) {

    Actor {
      held = List.copyOf(held);
      riders = List.copyOf(riders);
    }

    Actor(
        int id,
        int side,
        String name,
        String state,
        String clip,
        int frame,
        float yaw,
        float x,
        float y,
        int lift,
        float alpha,
        List<String> held) {
      this(id, side, name, state, clip, frame, yaw, x, y, lift, alpha, held, List.of());
    }

    /** Whether a part is drawn: not hidden at the clip's frame, nor held hidden. */
    boolean shows(Actor3d.State shown, Actor3d.Part part) {
      return shown.shows(part, frame) && !held.contains(part.name());
    }

    /**
     * The record's own text, with the held parts and the riders only where there are any, so a
     * scene with none reads, and hashes, as before they were added.
     */
    @Override
    public String toString() {
      return "Actor[id=" + id + ", side=" + side + ", name=" + name + ", state=" + state + ", clip=" + clip
          + ", frame=" + frame + ", yaw=" + yaw + ", x=" + x + ", y=" + y + ", lift=" + lift + ", alpha="
          + alpha + (held.isEmpty() ? "" : ", held=" + held) + (riders.isEmpty() ? "" : ", riders=" + riders) + "]";
    }
  }

  /**
   * A rider's ASM state and the frame of its clip, as its carrier's controller has it shown
   * (docs/findings/3d-more-actors.md, "Mount points").
   */
  record RiderPose(String state, String clip, int frame) {

    /** Whether a part of the rider is drawn: not hidden at its clip's frame. */
    boolean shows(Actor3d.State shown, Actor3d.Part part) {
      return shown.shows(part, frame);
    }
  }

  /**
   * An entity's health bar, in game units.
   *
   * @param lift how far above the entity a unit's bar shows, in game units, before the renderer's
   *     own height and the row's offset
   * @param anchor for a tower, the point of its art the client puts the bar at before the row's
   *     offsets, in clip units down the screen: the top of its art's bounds, rounded up. NaN for
   *     anything else
   * @param level the entity's level, counted from 1 as the match counts a card's level, or {@link
   *     EntityFrame#NO_LEVEL} for a frame that tells none
   * @param introMs for a king tower, how long its bar's intro has run, in milliseconds: from the
   *     tick the King woke, or {@link #ASLEEP} before it ({@link Stage#barIntroMs}); {@link
   *     #NO_INTRO} for any other bar
   */
  record Bar(
      int id,
      String name,
      EntityKind kind,
      int side,
      float x,
      float y,
      int lift,
      float anchor,
      int hitPoints,
      int maxHitPoints,
      int level,
      int introMs) {

    /** A bar whose clips the King's controller does not hold: drawn settled, on {@code stop}. */
    static final int NO_INTRO = Integer.MIN_VALUE;

    /** A king tower's bar while the King sleeps: on its intro's first frame. */
    static final int ASLEEP = -1;

    Bar(
        int id,
        String name,
        EntityKind kind,
        int side,
        float x,
        float y,
        int lift,
        float anchor,
        int hitPoints,
        int maxHitPoints,
        int level) {
      this(id, name, kind, side, x, y, lift, anchor, hitPoints, maxHitPoints, level, NO_INTRO);
    }
  }

  /**
   * A body's clip drawn again as a shape on the ground (docs/findings/character-shadow.md). Its
   * matrix runs in game units, x to the viewer's right and y down the view, whichever side is at
   * the bottom.
   *
   * @param a x along the clip's x
   * @param c x along the clip's y
   * @param d y along the clip's y
   * @param offsetX added to x
   * @param offsetY added to y
   */
  record Silhouette(
      int id,
      String sc,
      String clip,
      int frame,
      float x,
      float y,
      float a,
      float c,
      float d,
      float offsetX,
      float offsetY,
      int timeMs,
      float alpha,
      boolean syncChildren) {}

  /** What paints over the entities: the effects (crforgerender.effects), by scene layer. */
  interface Overlay {
    void paint(float alpha, int bottomSide, BiConsumer<String, Sprite> add);

    /** Whether it draws an entity that has no art of its own, so that it needs no stand-in. */
    boolean drawsArea(EntityFrame entity);

    /** How an entity's own art is recoloured and nudged at this tick, or null for not at all. */
    default Look look(int id, int bottomSide) {
      return null;
    }

    /** How opaque an entity's own body is at this tick, over what its state gives: 1 for as it is. */
    default float alpha(int id) {
      return 1f;
    }
  }

  /** One item to paint: exactly one of the fields is set. */
  record Item(Sprite sprite, Placeholder placeholder, Bar bar, Silhouette silhouette, Actor actor) {
    Item(Sprite sprite, Placeholder placeholder, Bar bar, Silhouette silhouette) {
      this(sprite, placeholder, bar, silhouette, null);
    }
  }

  private final int tick;

  private final int bottomSide;

  private final List<Item> items;

  /** The location shown, or null for the stand-in ground and the host's rectangle as the camera. */
  private final String location;

  /** The King towers' poses and the posed turrets of units, by entity id. */
  private final Map<Integer, Stage.KingPose> poses;

  /**
   * The items that are a character's own art: its body and what the row draws over it, a tower's
   * sprites, a 3D actor, a stand-in. Not its shadow, its effects or its bar. What the host's pick
   * answers on (docs/parity/README.md, host-input); not part of the scene's text.
   */
  private final Set<Item> ownArt;

  Scene(int tick, int bottomSide, List<Item> items, String location, Map<Integer, Stage.KingPose> poses) {
    this(tick, bottomSide, items, location, poses, Set.of());
  }

  Scene(
      int tick,
      int bottomSide,
      List<Item> items,
      String location,
      Map<Integer, Stage.KingPose> poses,
      Set<Item> ownArt) {
    this.tick = tick;
    this.bottomSide = bottomSide;
    this.items = List.copyOf(items);
    this.location = location;
    this.poses = Map.copyOf(poses);
    Set<Item> own = Collections.newSetFromMap(new IdentityHashMap<>());
    own.addAll(ownArt);
    this.ownArt = Collections.unmodifiableSet(own);
  }

  /** Whether an item of this scene is a character's own art, which a pick lands on. */
  boolean isOwnArt(Item item) {
    return ownArt.contains(item);
  }

  String location() {
    return location;
  }

  /** How a King tower or a unit's turret is posed, or null. */
  Stage.KingPose pose(int id) {
    return poses.get(id);
  }

  int tick() {
    return tick;
  }

  int bottomSide() {
    return bottomSide;
  }

  List<Item> items() {
    return items;
  }

  /** Every value of the scene, one line an item. */
  String text() {
    StringBuilder out = new StringBuilder("scene tick=" + tick + " bottom=" + bottomSide);
    if (location != null) {
      out.append(" location=").append(location);
    }
    out.append('\n');
    new TreeMap<>(poses).forEach((id, pose) -> out.append(id).append(' ').append(pose).append('\n'));
    for (Item item : items) {
      if (item.sprite != null && item.sprite.id() < 0) {
        // All that can change of the location's art: its clock, and where it falls in the paint order.
        out.append('d').append(-1 - item.sprite.id()).append(' ').append(item.sprite.timeMs());
      } else {
        out.append(
            item.sprite != null
                ? item.sprite
                : item.placeholder != null
                    ? item.placeholder
                    : item.bar != null
                        ? item.bar
                        : item.silhouette != null ? item.silhouette : item.actor);
      }
      out.append('\n');
    }
    return out.toString();
  }

  /**
   * Keeps what an entity's clips need from tick to tick. Its state is built from the ticks told: a
   * step back starts it again (docs/parity/README.md, step-back history).
   */
  static final class Units {

    private static final class Unit {
      final Facing facing;

      final int firstTick;

      /** A per-entity shift of the walk, so that a group does not step in unison. */
      final int runPhaseTicks;

      EntityState state;

      int stateTick;

      /**
       * A projectile's last way to its aim, in the arena, kept while it does not move (none yet:
       * both 0), or the last heading told of a row whose turret is posed; its first place, for a
       * roll. The screen's turn is taken from it as it is drawn, so a view flipped between ticks
       * turns it too.
       */
      int headingX;

      int headingY;

      int startX;

      int startY;

      /**
       * The battle's hide counter of a row that hides while it does not attack, stepped again from
       * the states told (Hiding), and the tick it was last stepped on.
       */
      int hideCounterMs;

      int hideTick;

      /**
       * The attack sequence step whose clip an attack shows, held across ticks as the client holds
       * it, and {@link AttackClips#NO_STEP} outside an attack (docs/findings/attack-clips.md).
       */
      int heldStep = AttackClips.NO_STEP;

      /** The token an attack shows this tick, by {@link AttackClips}; null outside an attack. */
      String attackToken;

      /** The attack clip shown last tick, and its frame (-1 where not scheduled), while attacking. */
      String lastAttackToken;

      /** The tick a row whose turret is posed last fired, by {@link #shots}; -1 before any. */
      int shotTick = -1;

      int lastAttackFrame = -1;

      Unit(int directions, int firstTick, SplittableRandom random) {
        this.firstTick = firstTick;
        facing = new Facing(directions);
        runPhaseTicks = random.nextInt(RUN_PHASE_TICKS);
      }
    }

    private static final int RUN_PHASE_TICKS = 20;

    /** A ghost's id: no entity's, so nothing of the battle's state is touched. */
    static final int GHOST_ID = -2;

    private static final String IDLE = "idle1";

    private static final String ATTACK = "attack1";

    /** The charge's token: slot 3, W-05's {@code _charge1_} (Believed). */
    static final String CHARGE = "charge1";

    /** Game units a clip's unit covers: docs/parity/README.md, placement-scale. */
    static final float GAME_UNITS_PER_CLIP_UNIT = 40f;

    private final Roster roster;

    private final ArtLibrary library;

    private final Map<Integer, Unit> units = new TreeMap<>();

    /** The projectiles the last tick told, by id. */
    private final Set<Integer> projectiles = new TreeSet<>();

    /** The entities the last tick told, by id: the carriers {@link #buffFactor} walks up. */
    private final Map<Integer, EntityFrame> told = new TreeMap<>();

    /** Whether no tick has been told yet: then nothing has just been fired. */
    private boolean first = true;

    private int bottomSide;

    /** The percent each buff scales its carrier's body by, 0 for none: placement-scale. */
    private final ToIntFunction<String> buffScales;

    /** The percent each buff grows its carrier to through its filter, 0 for none: placement-scale. */
    private final ToIntFunction<String> filterScales;

    /** Whether a row draws its body in its body node, with no directional clips (no UseAnimator). */
    private final Predicate<String> bodyNodeRows;

    Units(Roster roster, ArtLibrary library) {
      this(roster, library, buff -> 0);
    }

    Units(Roster roster, ArtLibrary library, ToIntFunction<String> buffScales) {
      this(roster, library, buffScales, buff -> 0, row -> false);
    }

    Units(
        Roster roster,
        ArtLibrary library,
        ToIntFunction<String> buffScales,
        ToIntFunction<String> filterScales,
        Predicate<String> bodyNodeRows) {
      this.roster = roster;
      this.library = library;
      this.buffScales = buffScales;
      this.filterScales = filterScales;
      this.bodyNodeRows = bodyNodeRows;
    }

    /**
     * What a running filter buff grows a body by, as 16.402.20's buff graphics object works it out
     * each frame (FUN_00934f74, docs/findings/unit-art-scale.md, "A buff with a filter scales through
     * it"): for each buff whose row names a filter and a Scale, {@code v} is the smaller of its time
     * left and its time spent ({@code FUN_01086f1c}), eased from the previous tick's by the frame's
     * share of the tick, and the growth is {@code 1 + min(v * 0.0025, 1) * (Scale - 100) / 100}. Each
     * such buff sets the same nodes in the list's order, so the last one told wins. A buff not told
     * on the previous tick eases from 0. 1 for none.
     *
     * @param statuses the buffs told on this tick, in order
     * @param before the buffs told on the previous tick, or null
     * @param share the frame's share of the way from the previous tick to this one
     * @param filterScales each buff's filter Scale, 0 for none
     * @return the growth
     */
    static float filterGrowth(
        List<StatusFrame> statuses, List<StatusFrame> before, float share, ToIntFunction<String> filterScales) {
      float growth = 1f;
      List<StatusFrame> unmatched = before == null ? new ArrayList<>() : new ArrayList<>(before);
      for (StatusFrame status : statuses) {
        int percent = filterScales.applyAsInt(status.name());
        if (percent == 0) {
          continue;
        }
        float previous = 0;
        for (int i = 0; i < unmatched.size(); i++) {
          if (unmatched.get(i).name().equals(status.name())) {
            previous = filterTime(unmatched.remove(i));
            break;
          }
        }
        float v = previous + share * (filterTime(status) - previous);
        growth = 1 + Math.min(v * 0.0025f, 1f) * (percent - 100) * 0.01f;
      }
      return growth;
    }

    /**
     * A buff's filter time in milliseconds: the smaller of its time left and its time spent, as
     * {@code FUN_01086f1c} takes {@code min(|a|, |a - b|)} of the instance's {@code +0x8} and {@code
     * +0xc}, Believed its time left and its whole time. A buff that never runs out (-1 for both) gives
     * 0, no growth, by the same formula.
     */
    private static float filterTime(StatusFrame status) {
      int left = status.remainingMs();
      return Math.min(Math.abs(left), Math.abs(left - status.totalMs()));
    }

    /**
     * What a character's body is scaled by beyond its row's Scale: 16.402.20's buff list on its
     * graphics multiplies Scale / 100 of each buff it holds whose row scales the body
     * (docs/findings/unit-art-scale.md, "The buff factor"). Each instance told counts, so stacked
     * instances multiply (Believed: one list entry per instance). Projectiles and area effects hold no
     * such list. A character attached to a carrier then takes the carrier's factor, and so on up the
     * chain ("The owner chain"): each holder's own buffs, not its row's Scale. The client goes on only
     * through a holder with the character graphics, so a carrier that is a projectile or an area
     * effect ends the chain, as does one the last tick did not tell or one already counted.
     */
    float buffFactor(EntityFrame entity) {
      float factor = 1f;
      Set<Integer> counted = new TreeSet<>();
      EntityFrame holder = entity;
      while (holder != null && counted.add(holder.id())) {
        factor = factor * ownBuffFactor(holder);
        holder =
            holder.carrierId() == EntityFrame.NO_CARRIER ? null : told.get(holder.carrierId());
        if (holder != null
            && (holder.kind() == EntityKind.PROJECTILE || holder.kind() == EntityKind.AREA_EFFECT)) {
          holder = null;
        }
      }
      return factor;
    }

    /** The product of Scale / 100 over the body-scaling buffs told on the entity itself. */
    private float ownBuffFactor(EntityFrame entity) {
      if (entity.kind() == EntityKind.PROJECTILE || entity.kind() == EntityKind.AREA_EFFECT) {
        return 1f;
      }
      float factor = 1f;
      for (StatusFrame status : entity.statuses()) {
        int percent = buffScales.applyAsInt(status.name());
        if (percent != 0) {
          factor = factor * percent * 0.01f;
        }
      }
      return factor;
    }

    /** Takes a tick: the states and facings of the entities in it. */
    void tick(TickFrame frame, int viewBottomSide) {
      bottomSide = viewBottomSide;
      told.clear();
      for (EntityFrame entity : frame.entities()) {
        told.put(entity.id(), entity);
      }
      Map<Integer, Unit> kept = new TreeMap<>();
      for (EntityFrame entity : frame.entities()) {
        Roster.Row row = row(entity);
        if (row == null) {
          continue;
        }
        Unit unit = units.get(entity.id());
        boolean fresh = unit == null;
        if (unit == null) {
          int directions = directions(row, entity.side());
          unit =
              new Unit(
                  directions,
                  frame.tick(),
                  VisualRandom.of(
                      entity.id(), entity.name(), frame.tick(), entity.x(), entity.y()));
          // Before a first heading: facing the other side. Tracked, docs/parity/README.md.
          unit.facing.start(entity.side() == bottomSide ? 0 : directions - 1, frame.tick());
          unit.startX = entity.x();
          unit.startY = entity.y();
        }
        if (entity.kind() == EntityKind.PROJECTILE) {
          // Aim is a place in the arena, and a homing row's follows its target.
          int dx = entity.aimX() - entity.x();
          int dy = entity.aimY() - entity.y();
          if (dx != 0 || dy != 0) {
            unit.headingX = dx;
            unit.headingY = dy;
          }
        }
        if (unit.state != entity.state()) {
          unit.state = entity.state();
          unit.stateTick = frame.tick();
        }
        if (row.turretMovement() >= 0 && (entity.headingX() != 0 || entity.headingY() != 0)) {
          unit.headingX = entity.headingX();
          unit.headingY = entity.headingY();
        }
        unit.facing.update(entity.headingX(), entity.headingY(), bottomSide, frame.tick());
        unit.attackToken = attackToken(row, unit, entity, frame.tick());
        if (row.hiding() != null) {
          hide(unit, row.hiding(), entity, frame.tick(), fresh);
        }
        kept.put(entity.id(), unit);
      }
      units.clear();
      units.putAll(kept);
      shots(frame);
    }

    /**
     * Which rows whose turret is posed fired on this tick. The client starts a turret's push as the
     * attack's fire routine hands its new projectile to the graphics; the API does not say who fired,
     * so a new projectile of such a row's Projectile is the nearest of its side's rows that fire it,
     * those attacking first, as the effects' {@code projectile-launch} infers it. At the first tick
     * told nothing has just been fired.
     */
    private void shots(TickFrame frame) {
      Set<Integer> now = new TreeSet<>();
      for (EntityFrame projectile : frame.entities()) {
        if (projectile.kind() != EntityKind.PROJECTILE) {
          continue;
        }
        now.add(projectile.id());
        if (first || projectiles.contains(projectile.id())) {
          continue;
        }
        EntityFrame owner = null;
        long best = Long.MAX_VALUE;
        for (EntityFrame entity : frame.entities()) {
          Roster.Row row = row(entity);
          if (row == null
              || row.turretMovement() < 0
              || entity.side() != projectile.side()
              || !projectile.name().equals(row.projectile())) {
            continue;
          }
          long dx = entity.x() - projectile.x();
          long dy = entity.y() - projectile.y();
          long score = dx * dx + dy * dy + (entity.state() == EntityState.ATTACKING ? 0 : 1L << 40);
          if (score < best) {
            best = score;
            owner = entity;
          }
        }
        if (owner != null) {
          units.get(owner.id()).shotTick = frame.tick();
        }
      }
      projectiles.clear();
      projectiles.addAll(now);
      first = false;
    }

    /**
     * How the client poses a unit's {@code turret} child at a tick, or null for a row it does not
     * pose or art with no such child: a row with HasRotationOnTimeline whose graphics hold no set of
     * directional clips (docs/findings/aim-angles.md, the turret's rule). The angle is the last
     * heading told, as {@code facing} takes it, or towards the other side before one; the push runs
     * from the client's 100 s at the first tick told, and from 0 at each shot.
     */
    Stage.KingPose turretPose(EntityFrame entity, int tick) {
      Roster.Row row = row(entity);
      Unit unit = units.get(entity.id());
      if (row == null || unit == null || row.turretMovement() < 0 || !row.hasOwnArt()) {
        return null;
      }
      String export = bodyArt(row, entity).clips().exact();
      if (export == null) {
        return null;
      }
      ScArt art = library.art(row.sc());
      ScArt.Clip clip = art.export(export);
      int slot = clip.named("turret");
      if (slot < 0) {
        return null;
      }
      int frames = art.clips.get(clip.children()[slot]).frameCount();
      int angle =
          unit.headingX == 0 && unit.headingY == 0
              ? (entity.side() == bottomSide ? 0 : 180)
              : Turret.angle(unit.headingX, unit.headingY, bottomSide);
      float seconds =
          unit.shotTick >= 0
              ? (tick - unit.shotTick) * ClipClock.TICK_MS / 1000f
              : Turret.START_SECONDS + (tick - unit.firstTick) * ClipClock.TICK_MS / 1000f;
      float push = Turret.push(row.turretMovement(), seconds);
      return new Stage.KingPose(
          Turret.frame(angle, frames),
          Turret.mirrored(angle, frames),
          Turret.pushX(angle, push),
          Turret.pushY(angle, push),
          null,
          null);
    }

    /** A row's clips and export for an entity: its side's, or its shield's while one holds. */
    private record BodyArt(Roster.ClipSet clips, String export) {}

    private BodyArt bodyArt(Roster.Row row, EntityFrame entity) {
      boolean blue = entity.side() == bottomSide;
      Roster.ClipSet clips = clips(row, blue);
      String export = blue ? row.blue() : row.red();
      // The shield's art while the battle says one holds: docs/parity/README.md, shield-art.
      Roster.ClipSet shield = blue ? row.blueShieldClips() : row.redShieldClips();
      if (entity.shield() > 0 && !shield.tokens().isEmpty()) {
        clips = shield;
        export = blue ? row.blueShield() : row.redShield();
      }
      return new BodyArt(clips, export);
    }

    /**
     * The attack token an attacking unit shows this tick, by the client's rule ({@link
     * AttackClips}), holding the sequence step it shows from tick to tick; null outside an attack,
     * which lets go of the step held, as any update of the client's outside an attack does. A slot
     * whose clip the row lacks shows {@code attack1} (the client reports it as an error).
     */
    private String attackToken(Roster.Row row, Unit unit, EntityFrame entity, int tick) {
      if (!action(entity, row.ingamePathfindVisible()).equals(ATTACK)) {
        unit.heldStep = AttackClips.NO_STEP;
        unit.lastAttackToken = null;
        return null;
      }
      Roster.Attack attack = row.attack();
      BodyArt look = bodyArt(row, entity);
      int clips = AttackClips.count(look.clips());
      AttackClips.Rule rule = AttackClips.rule(attack, clips);
      // A first step with a VisualHitSpeed takes another frame rule, and lets go of the step held on
      // every update: not drawn, it shows attack1 (docs/findings/attack-clips.md).
      if (rule == AttackClips.Rule.ONE || rule != AttackClips.Rule.CYCLE && attack.visualHitSpeedMs() > 0) {
        return null;
      }
      AttackTime time = AttackTime.of(entity, row.loadTimeMs(), row.hitSpeedMs(), tick - unit.stateTick);
      int slot =
          rule == AttackClips.Rule.CYCLE
              ? AttackClips.cycleSlot(time.timerMs(), time.periodMs(), attack.finishTimeMs(), clips)
              : sequenceSlot(row, unit, entity, look, time, rule == AttackClips.Rule.SEQUENCE_RESET);
      String token = AttackClips.token(slot);
      token = look.clips().has(token) ? token : ATTACK;
      if (rule == AttackClips.Rule.SEQUENCE_RESET) {
        // What the reset switch compares the step held against on the next tick.
        unit.lastAttackToken = token;
        unit.lastAttackFrame = attackClipFrame(attackClip(row, unit, look, token), time.timerMs(), time.periodMs());
      }
      return token;
    }

    /**
     * The slot of a row drawn by its attack sequence: the battle's step is taken once its clip, timed
     * on the attack timer within its cycle as a first attack is, shows a frame past 0, its wind-up
     * begun; with {@code ResetHitTimerWhenNoTarget}, also once the step held has played its clip to
     * the end. Until then the step held shows, timed on the whole timer.
     */
    private int sequenceSlot(Roster.Row row, Unit unit, EntityFrame entity, BodyArt look, AttackTime time, boolean reset) {
      List<Integer> sequence = row.attack().sequence();
      int battle = entity.attack().sequenceIndex();
      int timer = time.timerMs();
      int hitSpeed = time.periodMs();
      if (unit.heldStep != battle && AttackClips.inSequence(sequence, battle) && hitSpeed > 0) {
        int entry = sequence.get(battle);
        int taken = reset ? AttackClips.switchSlot(entry) : AttackClips.stepSlot(entry);
        boolean starts =
            attackClipFrame(attackClip(row, unit, look, AttackClips.token(taken)), timer % hitSpeed, hitSpeed) > 0;
        boolean ends = false;
        if (reset && unit.heldStep != AttackClips.NO_STEP) {
          String held = AttackClips.token(AttackClips.stepSlot(sequence.get(unit.heldStep)));
          ScArt.Clip clip = attackClip(row, unit, look, held);
          ends =
              held.equals(unit.lastAttackToken)
                  && AttackClips.playedOut(attackClipFrame(clip, timer, hitSpeed), unit.lastAttackFrame, clip.frameCount());
        }
        if (starts || ends) {
          unit.heldStep = battle;
          return taken;
        }
      }
      return AttackClips.stepSlot(sequence.get(AttackClips.drawnStep(sequence, unit.heldStep, battle)));
    }

    /** A unit's attack clip of a token in its facing; {@code attack1}'s where the row lacks the token. */
    private ScArt.Clip attackClip(Roster.Row row, Unit unit, BodyArt look, String token) {
      String shown = look.clips().has(token) ? token : ATTACK;
      int[] digits = look.clips().tokens().get(shown);
      int index = Math.min(unit.facing.clip(), digits.length - 1);
      return library.art(row.sc()).export(look.export() + "_" + shown + "_" + digits[index]);
    }

    /**
     * The frame an attack clip shows at an attack timer, by W-05's schedule, or -1 for a clip the
     * schedule does not time (no label past frame 0), as {@link #tokenSprite} draws it.
     */
    static int attackClipFrame(ScArt.Clip clip, int timerMs, int hitSpeedMs) {
      int label = clip.label("action_frame");
      label = label >= 0 ? label : clip.label("action_frame1");
      if (hitSpeedMs <= 0 || label <= 0) {
        return -1;
      }
      return ClipClock.attackFrame(timerMs, hitSpeedMs, clip.durationMs(), clip.frameCount(), label);
    }

    /**
     * Steps a hiding row's counter once for each tick since it was last stepped, in the state the
     * battle tells now, as the battle steps it once a tick from its state, and holds it in the states
     * whose visit ends before the battle's hide handler. A tick that says the row is hidden, and not
     * waiting to deploy, sets it to the hide time, where the battle has it.
     */
    private static void hide(Unit unit, Roster.Hide hiding, EntityFrame entity, int tick, boolean fresh) {
      boolean holds =
          entity.state() == EntityState.ATTACKING || entity.state() == EntityState.DEPLOYING;
      // The battle's state visit ends before its hide handler in these (crforge
      // core/src/main/java/org/crforge/core/pathfinding/state/EntityStateVisit.java @
      // e7eecc41ca3a1419a5c776d0fefa1aa5e43165ca, steps 3, 10 and 11).
      boolean skips =
          entity.state() == EntityState.WAITING_TO_DEPLOY
              || entity.state() == EntityState.FOLLOWING_REMOVED
              || entity.state() == EntityState.CLONE_SETUP;
      int steps = skips ? 0 : fresh ? 1 : Math.max(0, tick - unit.hideTick);
      for (int step = 0; step < steps; step++) {
        unit.hideCounterMs =
            Hiding.visit(unit.hideCounterMs, holds, Hiding.STEP_MS, hiding.hideTimeMs(), hiding.upTimeMs());
      }
      if (entity.hidden() && !entity.deploying()) {
        unit.hideCounterMs = hiding.hideTimeMs();
      }
      unit.hideTick = tick;
    }

    /** A hiding row's counter as last stepped, or 0 for an entity not kept: for tests. */
    int hideCounter(int id) {
      Unit unit = units.get(id);
      return unit == null ? 0 : unit.hideCounterMs;
    }

    /**
     * Takes a change of view with no tick told. Each unit's facing turns half a turn from what it
     * shows, not from its heading, so flipping back returns the same picture.
     */
    void flipView(int viewBottomSide) {
      bottomSide = viewBottomSide;
      units.values().forEach(unit -> unit.facing.halfTurn());
    }

    /**
     * How many directions a side's art has: its token with the most. A row with a timeline only has
     * one: a turn, if any, comes from its turret child.
     */
    private int directions(Roster.Row row, int side) {
      return clips(row, side == bottomSide).tokens().values().stream()
          .mapToInt(digits -> digits.length)
          .max()
          .orElse(1);
    }

    private static Roster.ClipSet clips(Roster.Row row, boolean blue) {
      return blue ? row.blueClips() : row.redClips();
    }

    /**
     * The row an entity shows, or null. A name alone is not enough: {@code HealSpirit} is both a
     * character, with art, and an area effect, with none.
     */
    private Roster.Row row(EntityFrame entity) {
      Roster.Row row = roster.row(entity.name());
      if (row == null) {
        return null;
      }
      boolean same =
          switch (entity.kind()) {
            case TROOP, BUILDING -> row.kind().equals("CHARACTER") || row.kind().equals("BUILDING");
            case PROJECTILE -> row.kind().equals("PROJECTILE");
            case AREA_EFFECT -> row.kind().equals("AEO");
            case TOWER -> false;
          };
      return same ? row : null;
    }

    /**
     * Whether an entity's side has clips to show. A side without them is a visible stand-in, never
     * nothing on screen.
     */
    boolean hasArt(EntityFrame entity) {
      Roster.Row row = row(entity);
      if (row == null) {
        return false;
      }
      boolean blue = entity.side() == bottomSide;
      Roster.ClipSet clips = clips(row, blue);
      if (row.hasOwnArt() && (clips.exact() != null || clips.has(IDLE))) {
        return true;
      }
      return row.effects().stream()
          .anyMatch(parts -> !(blue ? parts.blue() : parts.red()).isEmpty());
    }

    /**
     * Whether the art an entity shows has a clip of a token: its side's, or its shield's while one
     * holds, as its body draws.
     */
    boolean hasClip(EntityFrame entity, String token) {
      Roster.Row row = row(entity);
      return row != null && row.hasOwnArt() && bodyArt(row, entity).clips().has(token);
    }

    /**
     * How far up the screen an entity's art shows, in game units: a flyer's height is its row's
     * {@code FlyingHeight}, as the battle sets it, and the projection shows half of it. A homing shot
     * lands at its target's height, so it meets the flyer where the flyer is drawn.
     */
    int lift(EntityFrame entity) {
      return lift(entity, null, 1f);
    }

    /**
     * How far up the screen an entity's art shows: a character at its height as the battle tells it
     * ({@code EntityFrame.characterHeight}, fork PR #23: a flyer's FlyingHeight, a dash's arc to
     * JumpHeight and back, a river jump), tweened between ticks and placed through the client's
     * world-to-screen step (docs/findings/projectile-pose.md, "Height on screen"; Believed for
     * characters, step 5). Anything else shows on the ground.
     *
     * @param previous the entity as told the tick before, or null
     * @param share how far between the two ticks it is drawn, 0 to 1
     */
    int lift(EntityFrame entity, EntityFrame previous, float share) {
      if (!isCharacter(entity)) {
        return 0;
      }
      int before = previous == null ? entity.characterHeight() : previous.characterHeight();
      return Projection.lift(before + (entity.characterHeight() - before) * share);
    }

    /** An entity's sprites at a tick, at a point, each with its paint group. */
    void sprites(
        EntityFrame entity, int tick, float x, float y, EntityFrame previous, float alpha, Paint paint) {
      sprites(entity, tick, x, y, previous, alpha, paint, null);
    }

    /** As the other, with how its own art is recoloured and nudged: its body and what it draws over it. */
    void sprites(
        EntityFrame entity, int tick, float x, float y, EntityFrame previous, float alpha, Paint paint, Look look) {
      sprites(entity, tick, x, y, previous, alpha, paint, look, 1f);
    }

    /**
     * As the other, with the body's alpha over what its state gives: a unit whose drop is held to its
     * mark shows at the client's drag alpha (docs/findings/deploy.md).
     */
    void sprites(
        EntityFrame entity,
        int tick,
        float x,
        float y,
        EntityFrame previous,
        float alpha,
        Paint paint,
        Look look,
        float bodyAlpha) {
      Roster.Row row = row(entity);
      Unit unit = units.get(entity.id());
      if (row.hasOwnArt()) {
        Sprite body = body(row, unit, entity, tick, x, y, previous, alpha);
        if (body != null && look != null) {
          body = body.withLook(look);
        }
        if (body != null && bodyAlpha != 1f) {
          body = body.withAlpha(body.alpha() * bodyAlpha);
        }
        if (body != null) {
          int group = row.kind().equals("AEO") ? GROUND : OBJECT;
          // A running filter buff grows the gfx's own node, which holds a directional clip: the body
          // alone. The shadow's holder and the top are other nodes (docs/findings/unit-art-scale.md).
          Sprite drawn = body;
          if (isCharacter(entity) && !bodyNodeRows.test(row.name())) {
            float growth =
                filterGrowth(entity.statuses(), previous == null ? null : previous.statuses(), alpha, filterScales);
            if (growth != 1f) {
              drawn = body.withScale(body.scale() * growth);
            }
          }
          if (isCharacter(entity)) {
            paint.addOwn(group, drawn);
          } else {
            paint.add(group, drawn);
          }
          Sprite shadow = projectileShadow(row, entity, unit, tick, body);
          if (shadow != null) {
            paint.add(GROUND, shadow);
          }
          Silhouette silhouette = silhouette(row, body);
          if (silhouette != null) {
            paint.groups.get(SHADOW).add(new Item(null, null, null, silhouette));
          }
          Sprite top = top(row, entity, body);
          if (top != null) {
            if (isCharacter(entity)) {
              paint.addOwn(OBJECT, top);
            } else {
              paint.add(OBJECT, top);
            }
          }
        }
      }
      for (Roster.EffectParts parts : row.effects()) {
        effect(row, parts, unit, entity, tick, x, y, paint);
      }
    }

    /** The body an entity shows at a tick, or null: what clip-driven moments read. */
    Sprite pose(EntityFrame entity, int tick) {
      Roster.Row row = row(entity);
      Unit unit = units.get(entity.id());
      if (row == null || unit == null || !row.hasOwnArt()) {
        return null;
      }
      return body(row, unit, entity, tick, entity.x(), entity.y(), null, 1f);
    }

    /**
     * A deploy ghost's unit (docs/findings/hud.md, "The deploy ghost"): its body as it stands, as a
     * unit first seen at its creation point stands, at an alpha; null for a row with no 2D art of its
     * own. The client makes each of a play's characters for its ghost; their clip and tint were not
     * read. Each frame the ghost's update turns each of them towards the other side's leader
     * (16.402.20, {@code FUN_009e4eb4} through {@code FUN_01084d04} and {@code FUN_00e35d5c}), so it
     * faces the other side's King tower where one stands, else the side's forward view. A flyer's
     * ghost stands at its row's FlyingHeight, the height the battle makes it at.
     *
     * @param name the unit's row name
     * @param side the side playing it
     * @param x its creation point across, in game units
     * @param y its creation point along
     * @param tick the tick shown, which runs its idle clip
     * @param alpha its alpha, 0 to 1
     * @param leader the other side's King tower as {x, y} in game units, or null for none
     */
    Sprite ghost(String name, int side, float x, float y, int tick, float alpha, int[] leader) {
      Roster.Row row = roster.row(name);
      if (row == null || !row.hasOwnArt() || !(row.kind().equals("CHARACTER") || row.kind().equals("BUILDING"))) {
        return null;
      }
      EntityFrame entity =
          new EntityFrame(
              GHOST_ID, row.kind().equals("BUILDING") ? EntityKind.BUILDING : EntityKind.TROOP, side, name,
              Math.round(x), Math.round(y), 0, 1, 1, 0, 0, row.flyingHeight() > 0, false, EntityState.STANDING,
              false, false, false, 0, 0, 0, 0, 0, 0, 0, List.of(), false, EntityFrame.NO_LEVEL,
              AttackFrame.NONE, EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE,
              EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, row.flyingHeight(),
              DashTimerFrame.NONE);
      int directions = directions(row, side);
      Unit unit = new Unit(directions, 0, new SplittableRandom(0));
      unit.facing.start(side == bottomSide ? 0 : directions - 1, 0);
      if (leader != null) {
        unit.facing.update(leader[0] - Math.round(x), leader[1] - Math.round(y), bottomSide, 0);
      }
      unit.state = EntityState.STANDING;
      Sprite body = body(row, unit, entity, tick, x, y, null, 1f);
      return body == null ? null : body.withAlpha(body.alpha() * alpha);
    }

    /** A projectile's shadow: on the ground under it, at its own size, turned with the art. */
    private Sprite projectileShadow(Roster.Row row, EntityFrame entity, Unit unit, int tick, Sprite body) {
      String export = entity.side() == bottomSide ? row.blueShadow() : row.redShadow();
      if (export == null) {
        return null;
      }
      ScArt.Clip clip = library.art(row.sc()).export(export);
      int frame = ClipClock.loopFrame(tick - unit.firstTick, clip.fps(), clip.frameCount());
      return new Sprite(
          entity.id(), entity.side(), row.name(), row.sc(), export, frame, false, body.x(), body.y(), 0,
          GAME_UNITS_PER_CLIP_UNIT, row.shadowDisableRotate() ? 0 : body.angle(), body.timeMs(), 1f, false);
    }

    /**
     * The client's silhouette of a body: its clip and frame, scaled, upside down unless the row says
     * otherwise, leaning and moved, on the ground under it (docs/findings/character-shadow.md).
     */
    private Silhouette silhouette(Roster.Row row, Sprite body) {
      Roster.Shadow shadow = row.shadow();
      if (shadow == null || roster.shadowLook == null) {
        return null;
      }
      float units = GAME_UNITS_PER_CLIP_UNIT;
      // The body's own scale carries through, and a mirrored body mirrors only its width: the lean
      // and the offset are the light's, not the unit's.
      float a = body.scale() * shadow.scaleX() / 100f * (body.mirrored() ? -1 : 1);
      float d = -body.scale() * shadow.scaleY() / 100f;
      return new Silhouette(
          body.id(), body.sc(), body.clip(), body.frame(), body.x(), body.y(), a,
          units * shadow.skew() / 100f, d, units * shadow.x(), units * shadow.y(), body.timeMs(),
          body.alpha(), body.syncChildren());
    }

    /** A part the row draws over the body: its first frame at the body's place, held. */
    private Sprite top(Roster.Row row, EntityFrame entity, Sprite body) {
      String export = entity.side() == bottomSide ? row.blueTop() : row.redTop();
      if (export == null) {
        return null;
      }
      return new Sprite(
          entity.id(), entity.side(), row.name(), row.sc(), export, 0, body.mirrored(), body.x(), body.y(),
          body.lift(), body.scale(), 0, body.timeMs(), body.alpha(), false, body.look(), null);
    }

    private Sprite body(
        Roster.Row row,
        Unit unit,
        EntityFrame entity,
        int tick,
        float x,
        float y,
        EntityFrame previous,
        float share) {
      boolean blue = entity.side() == bottomSide;
      BodyArt body = bodyArt(row, entity);
      Roster.ClipSet clips = body.clips();
      String export = body.export();
      ScArt art = library.art(row.sc());
      float scale = GAME_UNITS_PER_CLIP_UNIT * row.scalePercent() / 100f * buffFactor(entity);
      float alpha = entity.hidden() ? HIDDEN_ALPHA : 1f;
      int lift = lift(entity, previous, share);
      String token = token(entity, row, clips);
      if (ATTACK.equals(token) && unit.attackToken != null) {
        token = unit.attackToken;
      }
      if (entity.state() == EntityState.MOVING
          && !entity.deploying()
          && DashClips.windingUp(entity.dashTimers())) {
        // The client's MOVING branch takes slot 4 or 1 while the dash wind-up runs, over the
        // charge's slot (docs/findings/dash-leap.md).
        String windUp = DashClips.windUpToken(row, clips);
        token = windUp != null ? windUp : token;
      }
      if (token != null) {
        return tokenSprite(row, unit, entity, tick, x, y, clips, export, token, art, scale, lift, alpha);
      }
      if (clips.exact() == null) {
        return null;
      }
      ScArt.Clip clip = art.export(clips.exact());
      int age = (tick - unit.firstTick) * ClipClock.TICK_MS;
      float angle = 0;
      int frame;
      boolean mirrored = false;
      boolean sync = false;
      if (row.kind().equals("PROJECTILE")) {
        int before = previous == null ? entity.height() : previous.height();
        int climb = entity.height() - before;
        float height = before + climb * share;
        angle =
            unit.headingX == 0 && unit.headingY == 0
                ? ProjectilePose.NO_HEADING
                : ProjectilePose.screenDegrees(unit.headingX, unit.headingY, bottomSide);
        if (row.flyingBody()) {
          // It flies to a point and hits what it passes: its clip plays, and only the ball bounces.
          frame = ClipClock.loopFrame(tick - unit.firstTick, clip.fps(), clip.frameCount());
          if (row.name().equals("BowlerProjectile")) {
            height +=
                ProjectilePose.bounce(
                    (float) StrictMath.hypot(x - unit.startX, y - unit.startY), row.speed());
          }
        } else if (row.use360Frames()) {
          frame = ProjectilePose.spinFrame(climb, row.speed(), clip.frameCount(), blue);
          angle += ProjectilePose.spinOffset(blue);
        } else {
          frame = ProjectilePose.slopeFrame(climb, clip.frameCount());
        }
        scale *= ProjectilePose.heightScale(height);
        lift = Projection.lift(height);
      } else if (row.rotationOnTimeline()) {
        // The client's set-up stops such a row's clip where it is made, on its first frame, and the
        // update poses only its turret child (turretPose; docs/findings/aim-angles.md).
        frame = 0;
        sync = true;
      } else if (row.hiding() != null && Hiding.has(clip)) {
        // Rising and hiding by the battle's hide counter, the client's rule
        // (docs/findings/hiding-buildings.md).
        frame =
            Hiding.frame(unit.hideCounterMs, row.hiding().hideTimeMs(), row.hiding().upTimeMs(), clip);
        sync = true;
      } else {
        frame = ClipClock.loopFrame(tick - unit.firstTick, clip.fps(), clip.frameCount());
      }
      return new Sprite(
          entity.id(), entity.side(), row.name(), row.sc(), clips.exact(), frame, mirrored, x, y, lift, scale,
          angle, age, alpha, sync);
    }

    private Sprite tokenSprite(
        Roster.Row row,
        Unit unit,
        EntityFrame entity,
        int tick,
        float x,
        float y,
        Roster.ClipSet clips,
        String export,
        String token,
        ScArt art,
        float scale,
        int lift,
        float alpha) {
      int[] digits = clips.tokens().get(token);
      // A digit is a direction's number: a token with fewer stops at its last (docs/parity/README.md,
      // facing).
      int index = Math.min(unit.facing.clip(), digits.length - 1);
      String name = export + "_" + token + "_" + digits[index];
      ScArt.Clip clip = art.export(name);
      int inState = tick - unit.stateTick;
      int label = clip.label("action_frame");
      label = label >= 0 ? label : clip.label("action_frame1");
      // The charge's slot is timed in the client's branch for the run's (slots 0, 3, 10, 27).
      int clock = token.startsWith("run") || token.equals(CHARGE) ? inState + unit.runPhaseTicks : inState;
      int frame;
      boolean scheduled = true;
      AttackTime attack = AttackTime.of(entity, row.loadTimeMs(), row.hitSpeedMs(), inState);
      if (token.startsWith("attack") && attack.periodMs() > 0 && label > 0) {
        // A first-step VisualHitSpeed times the clip on it, by its own rule (AttackClips.timing).
        int period = AttackClips.periodMs(row, attack.periodMs());
        frame =
            switch (AttackClips.timing(row)) {
              case LINEAR -> ClipClock.linearAttackFrame(attack.timerMs(), period, clip.frameCount());
              case SCHEDULE_UNWRAPPED ->
                  ClipClock.unwrappedAttackFrame(
                      attack.timerMs(), period, clip.durationMs(), clip.frameCount(), label);
              case SCHEDULE ->
                  ClipClock.attackFrame(attack.timerMs(), period, clip.durationMs(), clip.frameCount(), label);
            };
      } else if (dashFrame(row, entity, token, clip) >= 0) {
        frame = dashFrame(row, entity, token, clip);
      } else if (token.startsWith("deploy") && row.deployTimeMs() > 0) {
        frame =
            Math.min(
                clip.frameCount() - 1,
                inState * ClipClock.TICK_MS * clip.frameCount() / row.deployTimeMs());
      } else {
        frame = ClipClock.loopFrame(clock, clip.fps(), clip.frameCount());
        scheduled = false;
      }
      return new Sprite(
          entity.id(), entity.side(), row.name(), row.sc(), name, frame, unit.facing.mirrored(), x, y, lift, scale,
          0, clock * ClipClock.TICK_MS, alpha, scheduled);
    }

    /**
     * The frame a run variant shows by its labels while a dash winds up, flies or lands, by the told
     * dash timers (DashClips), or -1 where that rule does not time it.
     */
    private static int dashFrame(Roster.Row row, EntityFrame entity, String token, ScArt.Clip clip) {
      if (!token.startsWith("dash") && !token.startsWith("jump")) {
        return -1;
      }
      boolean dashing = entity.state() == EntityState.DASHING;
      if (!dashing && entity.state() != EntityState.MOVING) {
        return -1;
      }
      return DashClips.frame(clip, row.dash(), dashing, entity.dashTimers());
    }

    private void effect(
        Roster.Row row,
        Roster.EffectParts parts,
        Unit unit,
        EntityFrame entity,
        int tick,
        float x,
        float y,
        Paint paint) {
      List<Roster.Component> components =
          entity.side() == bottomSide ? parts.blue() : parts.red();
      int age = (tick - unit.firstTick) * ClipClock.TICK_MS;
      for (Roster.Component part : components) {
        int run = age - part.timeMs();
        if (run < 0) {
          continue;
        }
        ScArt art = library.art(part.sc());
        ScArt.Clip clip = art.export(part.export());
        int frames = clip.frameCount();
        int duration = Math.max(clip.durationMs(), ClipClock.TICK_MS);
        if (!parts.loop() && run >= duration && frames > 1) {
          continue;
        }
        int clock = run / ClipClock.TICK_MS;
        int frame = ClipClock.loopFrame(clock, clip.fps(), frames);
        // Every column's parts, the ScaledEffect's too, at the art's own scale and the part's: client
        // 16.402.20's area graphics give the ScaledEffect's run no radius, and each part of one effect
        // shares the scale (docs/findings/area-scale.md).
        float scale = GAME_UNITS_PER_CLIP_UNIT * part.scalePercent() / 100f;
        Sprite sprite =
            new Sprite(
                entity.id(), entity.side(), row.name(), part.sc(), part.export(), frame, false, x, y, 0, scale, 0,
                clock * ClipClock.TICK_MS, 1f, false);
        paint.add(group(part.layer()), sprite);
      }
    }

    private static int group(String layer) {
      return switch (layer) {
        // The client's layers under `Shadow` (docs/findings/effects-composition.md, "Layers").
        case "Background1", "Background2", "Background3", "Base" -> UNDER;
        case "Object" -> OBJECT;
        case "Above", "HealthBars", "Overlay" -> ABOVE;
        // Not a scene layer of the client's: where the timer's container sits was not read.
        case EffectsHook.TIMER_LAYER -> BARS;
        default -> GROUND;
      };
    }

    private static final float HIDDEN_ALPHA = 0.5f;

    /**
     * The token of a battle state (W-05, "Clip selection"), or null for a row with no clip for it.
     * A state whose clip the row lacks falls back: to idle, as the client does for deploy,
     * and for the others as a tracked choice (docs/parity/README.md, state-clips).
     */
    static String token(EntityFrame entity, Roster.Row row, Roster.ClipSet clips) {
      if (clips.tokens().isEmpty()) {
        return null;
      }
      String wanted = action(entity, row.ingamePathfindVisible());
      if (clips.has(wanted)) {
        return wanted;
      }
      if (wanted.equals(CHARGE)) {
        // A charge whose slot has no clip takes slot 1 in the client, not the run.
        return clips.has(IDLE) ? IDLE : null;
      }
      if (wanted.equals("dash1") && clips.has("jump1")) {
        // On 16.635 a dashing row's run variant is its jump1 where it has no dash1: the Mega
        // Knight's carries the labels of the client's dash frame rule (DashClips).
        return "jump1";
      }
      String moving = wanted.equals("dash1") || wanted.equals("jump1") ? "run1" : null;
      if (moving != null && clips.has(moving)) {
        return moving;
      }
      return clips.has(IDLE) ? IDLE : null;
    }

    /**
     * Whether a unit shows its charge: client 16.402.20's character graphics update takes slot 3
     * for logic state 1 (MOVING) when its movement component's charge value ({@code +0x1e0}) is
     * 10000 or more, and the slot has a clip; with none, slot 1 (docs/findings/state-clips.md,
     * "The charge"). That value is the charge progress the battle tells: the client's charge
     * bookkeeping ({@code FUN_010cf8d4}) is the fork's {@code ChargeBookkeeping} line for line.
     */
    static boolean charged(EntityFrame entity) {
      return entity.state() == EntityState.MOVING && entity.chargeProgress() >= EntityFrame.CHARGE_COMPLETE;
    }

    /**
     * The token a state asks for, by the clip slot client 16.402.20's character graphics update
     * takes for the logic state (docs/findings/state-clips.md; approximated): crforge's state n is
     * the client's n less one. Run 0, idle 1, attack 2, deploy 5, ability 12, ability idle 17, and
     * charge 3 for a MOVING unit whose charge is complete ({@link #charged}).
     *
     * @param ingamePathfindVisible the row's IngamePathfindVisible: in INGAME_PATHFIND, the run with
     *     it and idle without
     */
    static String action(EntityFrame entity, boolean ingamePathfindVisible) {
      if (entity.deploying()) {
        return "deploy1";
      }
      return switch (entity.state()) {
        case MOVING -> charged(entity) ? CHARGE : "run1";
        case INGAME_PATHFIND -> ingamePathfindVisible ? "run1" : IDLE;
        case ATTACKING -> ATTACK;
        // The client takes slot 5 for MORPHING (9) as for deploying (4).
        case DEPLOYING, WAITING_TO_DEPLOY, MORPHING -> "deploy1";
        case DASHING -> "dash1";
        case JUMPING -> "jump1";
        case CASTING -> "ability1";
        case ABILITY_FOLLOW_UP -> "idle_ability1";
        // STANDING, and the client's slot 1 for SPAWN_PATHFIND (6), CLONE_SETUP (8),
        // ROUTE_FOLLOWING_ALTERNATE (15) and every other state its branch does not name.
        default -> IDLE;
      };
    }
  }

  /** Collects an entity's sprites by paint group. */
  private static final class Paint {
    final List<List<Item>> groups =
        List.of(
            new ArrayList<>(),
            new ArrayList<>(),
            new ArrayList<>(),
            new ArrayList<>(),
            new ArrayList<>(),
            new ArrayList<>());

    /** Items that are a character's own art, by identity: see {@link Scene#isOwnArt}. */
    final Set<Item> ownArt = Collections.newSetFromMap(new IdentityHashMap<>());

    void add(int group, Sprite sprite) {
      groups.get(group).add(new Item(sprite, null, null, null));
    }

    /** Adds a character's own art. */
    void addOwn(int group, Item item) {
      groups.get(group).add(item);
      ownArt.add(item);
    }

    void addOwn(int group, Sprite sprite) {
      addOwn(group, new Item(sprite, null, null, null));
    }
  }

  /**
   * The scene of a refresh.
   *
   * @param previous the tick before the latest, or null for none
   * @param latest the latest tick
   * @param alpha how far from the previous to the latest the refresh is, 0 to 1
   * @param units the entities' clips
   * @param bottomSide the side at the bottom of the view
   * @return the scene
   */
  static Scene of(TickFrame previous, TickFrame latest, float alpha, Units units, int bottomSide) {
    return of(previous, latest, alpha, units, null, bottomSide, null);
  }

  /** As the other, with what paints over the entities, or null for nothing. */
  static Scene of(
      TickFrame previous, TickFrame latest, float alpha, Units units, int bottomSide, Overlay overlay) {
    return of(previous, latest, alpha, units, null, bottomSide, overlay);
  }

  /**
   * The scene of a refresh, in an arena.
   *
   * @param stage the arena and its towers, or null for stand-ins
   * @see #of(TickFrame, TickFrame, float, Units, int)
   */
  static Scene of(
      TickFrame previous, TickFrame latest, float alpha, Units units, Stage stage, int bottomSide) {
    return of(previous, latest, alpha, units, stage, bottomSide, null);
  }

  /**
   * The scene of a refresh, in an arena if there is one, with what paints over the entities.
   *
   * @param stage the arena and its towers, or null for stand-ins
   * @param overlay what paints over the entities, or null for nothing
   */
  static Scene of(
      TickFrame previous,
      TickFrame latest,
      float alpha,
      Units units,
      Stage stage,
      int bottomSide,
      Overlay overlay) {
    return of(previous, latest, alpha, units, stage, Actors3d.none(), bottomSide, overlay);
  }

  /**
   * As the other, with the 3D actors: an entity one draws is drawn by it, not by the 2D roster.
   *
   * @param actors the 3D actors' states
   */
  static Scene of(
      TickFrame previous,
      TickFrame latest,
      float alpha,
      Units units,
      Stage stage,
      Actors3d actors,
      int bottomSide,
      Overlay overlay) {
    Map<Integer, EntityFrame> before = new TreeMap<>();
    if (previous != null) {
      for (EntityFrame entity : previous.entities()) {
        before.put(entity.id(), entity);
      }
    }
    List<EntityFrame> ordered = new ArrayList<>(latest.entities());
    Map<Integer, EntityFrame> told = new TreeMap<>();
    for (EntityFrame entity : ordered) {
      told.put(entity.id(), entity);
    }
    Map<Integer, EntityFrame> sortsAt = new TreeMap<>();
    for (EntityFrame entity : ordered) {
      sortsAt.put(entity.id(), sortHolder(entity, told));
    }
    // Further from the viewer first, and what flies over what walks. A stand-in for the client's
    // order: docs/parity/README.md, z-order. A carried character sorts at its carrier's place.
    ordered.sort(
        (p, q) -> {
          EntityFrame pk = sortsAt.get(p.id());
          EntityFrame qk = sortsAt.get(q.id());
          if (pk.air() != qk.air()) {
            return pk.air() ? 1 : -1;
          }
          int byDepth =
              bottomSide == 0 ? Integer.compare(qk.y(), pk.y()) : Integer.compare(pk.y(), qk.y());
          return byDepth != 0 ? byDepth : Integer.compare(p.id(), q.id());
        });
    Paint paint = new Paint();
    Map<Integer, Stage.KingPose> poses = new TreeMap<>();
    List<Sprite> decos = List.of();
    if (stage != null) {
      stage.under(bottomSide, latest.tick()).forEach(sprite -> paint.add(UNDER, sprite));
      decos = stage.decos(bottomSide, latest.tick());
    }
    int nextDeco = 0;
    for (EntityFrame entity : ordered) {
      // The decos go among what walks, by the same depth: what flies is over them.
      EntityFrame key = sortsAt.get(entity.id());
      while (nextDeco < decos.size()
          && (key.air() || isFurther(decos.get(nextDeco).y(), key.y(), bottomSide))) {
        paint.add(OBJECT, decos.get(nextDeco++));
      }
      if (stage != null && stage.ruined(entity)) {
        continue;
      }
      EntityFrame from = before.get(entity.id());
      float x = lerp(from == null ? entity.x() : from.x(), entity.x(), alpha);
      float y = lerp(from == null ? entity.y() : from.y(), entity.y(), alpha);
      float hp = entity.maxHitPoints() > 0 ? (float) entity.hitPoints() / entity.maxHitPoints() : -1;
      Actor shown = actors.scene(entity, latest.tick(), x, y, bottomSide);
      if (stage != null && stage.shows(entity)) {
        // A tower takes its looks as a unit does, a Freeze's tint among them (docs/parity/effects.md).
        Look towerLook = overlay == null ? null : overlay.look(entity.id(), bottomSide);
        stage
            .tower(entity, latest.tick(), x, y, bottomSide)
            .forEach(sprite -> paint.addOwn(OBJECT, towerLook == null ? sprite : sprite.withLook(towerLook)));
        Stage.KingPose pose = stage.pose(entity, bottomSide);
        if (pose != null) {
          poses.put(entity.id(), pose);
        }
        paint.groups.get(BARS).add(new Item(null, null, new Bar(entity.id(), entity.name(), entity.kind(), entity.side(), x, y, 0, stage.barAnchor(entity, bottomSide), entity.hitPoints(), entity.maxHitPoints(), entity.level(), stage.barIntroMs(entity, latest.tick())), null));
      } else if (shown != null) {
        if (isCharacter(entity)) {
          paint.addOwn(OBJECT, new Item(null, null, null, null, shown));
        } else {
          paint.groups.get(OBJECT).add(new Item(null, null, null, null, shown));
        }
        if (hp >= 0) {
          paint.groups.get(BARS).add(new Item(null, null, new Bar(entity.id(), entity.name(), entity.kind(), entity.side(), x, y, actors.lift(entity), Float.NaN, entity.hitPoints(), entity.maxHitPoints(), entity.level()), null));
        }
      } else if (units.hasArt(entity)) {
        Look look = overlay == null ? null : overlay.look(entity.id(), bottomSide);
        float bodyAlpha = overlay == null ? 1f : overlay.alpha(entity.id());
        units.sprites(entity, latest.tick(), x, y, from, alpha, paint, look, bodyAlpha);
        Stage.KingPose turret = units.turretPose(entity, latest.tick());
        if (turret != null) {
          poses.put(entity.id(), turret);
        }
        if (hp >= 0 && entity.kind() != EntityKind.PROJECTILE) {
          int lift = units.lift(entity, from, alpha);
          paint.groups.get(BARS).add(new Item(null, null, new Bar(entity.id(), entity.name(), entity.kind(), entity.side(), x, y, lift, Float.NaN, entity.hitPoints(), entity.maxHitPoints(), entity.level()), null));
        }
      } else {
        if (hp >= 0 && entity.kind() != EntityKind.PROJECTILE && entity.kind() != EntityKind.AREA_EFFECT) {
          paint.groups.get(BARS).add(new Item(null, null, new Bar(entity.id(), entity.name(), entity.kind(), entity.side(), x, y, 0, Float.NaN, entity.hitPoints(), entity.maxHitPoints(), entity.level()), null));
        }
        if (overlay != null && overlay.drawsArea(entity)) {
          continue;
        }
        if (actors.drawsNothing(entity)) {
          // Its prefab holds no model: the client shows only its bar (3d-remaining).
          continue;
        }
        Item standIn =
                new Item(
                    null,
                    new Placeholder(
                        entity.id(),
                        entity.kind(),
                        entity.name(),
                        entity.side(),
                        x,
                        y,
                        entity.kind() == EntityKind.PROJECTILE
                            ? Projection.lift(
                                lerp(from == null ? entity.height() : from.height(), entity.height(), alpha))
                            : 0,
                        entity.radius(),
                        hp),
                    null,
                    null);
        int group = entity.kind() == EntityKind.AREA_EFFECT ? GROUND : OBJECT;
        if (isCharacter(entity)) {
          paint.addOwn(group, standIn);
        } else {
          paint.groups.get(group).add(standIn);
        }
      }
    }
    while (nextDeco < decos.size()) {
      paint.add(OBJECT, decos.get(nextDeco++));
    }
    if (overlay != null) {
      overlay.paint(alpha, bottomSide, (layer, sprite) -> paint.add(Units.group(layer), sprite));
    }
    List<Item> items = new ArrayList<>();
    paint.groups.forEach(items::addAll);
    return new Scene(
        latest.tick(), bottomSide, items, stage == null ? null : stage.location(), poses, paint.ownArt);
  }

  /** A troop, a building or a tower: what the host's pick takes, as its own pick does. */
  static boolean isCharacter(EntityFrame entity) {
    EntityKind kind = entity.kind();
    return kind == EntityKind.TROOP || kind == EntityKind.BUILDING || kind == EntityKind.TOWER;
  }

  /**
   * The entity whose place a character is sorted at: the end of its chain of carriers. 16.402.20 places
   * each of a character's parts with a sort key, the screen height of its ground point, by which a
   * sub-layer orders its children ({@code FUN_00951b84}, {@code FUN_00956a88}); for a character whose
   * logic holds a holder ({@code +0x180}) with the character graphics, the key is the holder's own
   * (docs/findings/unit-art-scale.md, "A carried character sorts with its holder"). A carrier that is a
   * projectile or an area effect, or that the tick did not tell, ends the chain, as in {@code
   * Units.buffFactor}.
   */
  static EntityFrame sortHolder(EntityFrame entity, Map<Integer, EntityFrame> told) {
    EntityFrame key = entity;
    if (key.kind() == EntityKind.PROJECTILE || key.kind() == EntityKind.AREA_EFFECT) {
      return key;
    }
    Set<Integer> seen = new TreeSet<>();
    while (seen.add(key.id()) && key.carrierId() != EntityFrame.NO_CARRIER) {
      EntityFrame holder = told.get(key.carrierId());
      if (holder == null
          || holder.kind() == EntityKind.PROJECTILE
          || holder.kind() == EntityKind.AREA_EFFECT) {
        break;
      }
      key = holder;
    }
    return key;
  }

  /** Whether a point on the arena's length is as far from the viewer as another, or further. */
  private static boolean isFurther(float y, int than, int bottomSide) {
    return bottomSide == 0 ? y >= than : y <= than;
  }

  private static float lerp(int from, int to, float alpha) {
    return from + (to - from) * alpha;
  }
}
