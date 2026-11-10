package crforgerender;

import java.util.Map;
import java.util.TreeMap;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.TickFrame;

/**
 * The 3D actors' state from tick to tick (docs/findings/3d-first-actor.md): which ASM state each
 * shows, since which tick, and the way it last headed. Built from the ticks told only, so a step
 * back starts it again, as {@link Scene.Units} does.
 */
final class Actors3d {

  private static final class Track {
    String state;

    int stateTick;

    /** The last heading the battle told, in the arena: x along the width, y towards side 1. */
    int headingX;

    int headingY;
  }

  private static final float HIDDEN_ALPHA = 0.5f;

  private final Map<String, Actor3d> actors;

  private final Map<Integer, Track> tracks = new TreeMap<>();

  /** @param actors the baked actors, by row name */
  Actors3d(Map<String, Actor3d> actors) {
    this.actors = Map.copyOf(actors);
  }

  static Actors3d none() {
    return new Actors3d(Map.of());
  }

  /** Whether an entity is drawn as a 3D actor: a troop whose row the 3D bake baked. */
  boolean draws(EntityFrame entity) {
    return entity.kind() == EntityKind.TROOP && actors.containsKey(entity.name());
  }

  Actor3d actor(String name) {
    return actors.get(name);
  }

  /** Takes a tick: each actor's state and heading. */
  void tick(TickFrame frame) {
    Map<Integer, Track> kept = new TreeMap<>();
    for (EntityFrame entity : frame.entities()) {
      if (!draws(entity)) {
        continue;
      }
      Actor3d actor = actors.get(entity.name());
      Track track = tracks.get(entity.id());
      if (track == null) {
        track = new Track();
        // Before a first heading: facing the other side, as a 2D unit does (docs/parity/README.md,
        // facing).
        track.headingY = entity.side() == 0 ? 1 : -1;
      }
      String state = state(actor, entity);
      if (!state.equals(track.state)) {
        track.state = state;
        track.stateTick = frame.tick();
      }
      if (entity.headingX() != 0 || entity.headingY() != 0) {
        track.headingX = entity.headingX();
        track.headingY = entity.headingY();
      }
      kept.put(entity.id(), track);
    }
    tracks.clear();
    tracks.putAll(kept);
  }

  /**
   * The ASM state a battle state asks for: the 2D clip slot its token stands for (W-05's slot
   * table), through the client's AnimState remapping, as W-06 and W-05 read it. A state the ASM
   * lacks falls back to its default, as a 2D row's missing clip falls back to idle.
   */
  static String state(Actor3d actor, EntityFrame entity) {
    int slot =
        switch (Scene.Units.action(entity)) {
          case "run1", "dash1", "jump1" -> 0;
          case "attack1" -> 2;
          case "deploy1" -> 5;
          case "ability1" -> 12;
          default -> 1;
        };
    String name = actor.remap.get(slot);
    return name != null && actor.states.containsKey(name) ? name : actor.defaultState;
  }

  /**
   * The frame of a state's clip at a tick. An attack is scheduled to the battle's attack timer by
   * the same rule as a 2D attack clip ({@link ClipClock#attackFrame}), with the ASM's {@code
   * action_frame} as its label. A looping state wraps at its clip's length, the time of its last key;
   * any other plays once and holds its last key, as its ASM gives no Loop.
   */
  static int frame(Actor3d actor, Actor3d.State state, String token, int ticksInState) {
    Actor3d.Clip clip = actor.clips.get(state.clip());
    Integer label = state.markers().get("action_frame");
    if (token.equals("attack1") && actor.hitSpeedMs > 0 && label != null && label > 0) {
      return ClipClock.attackFrame(
          Scene.Units.attackTimerMs(actor.loadTimeMs, ticksInState),
          actor.hitSpeedMs,
          clip.frames() * 1000 / clip.fps(),
          clip.frames(),
          label);
    }
    long elapsed = (long) ticksInState * ClipClock.TICK_MS * clip.fps() / 1000;
    if (state.loop() && clip.frames() > 1) {
      return (int) (elapsed % (clip.frames() - 1));
    }
    return (int) Math.min(elapsed, clip.frames() - 1);
  }

  /** An actor as a scene shows it, at a point, or null for an entity this does not draw. */
  Scene.Actor scene(EntityFrame entity, int tick, float x, float y, int bottomSide) {
    Track track = tracks.get(entity.id());
    if (track == null || !draws(entity)) {
      return null;
    }
    Actor3d actor = actors.get(entity.name());
    Actor3d.State state = actor.states.get(track.state);
    int frame = frame(actor, state, Scene.Units.action(entity), tick - track.stateTick);
    // The view turns the arena half round for side 1 at the bottom.
    float viewX = bottomSide == 0 ? track.headingX : -track.headingX;
    float viewY = bottomSide == 0 ? track.headingY : -track.headingY;
    float yaw = Pose3d.yaw(actor, viewX, viewY);
    int lift = entity.air() ? Projection.lift(actor.flyingHeight) : 0;
    return new Scene.Actor(
        entity.id(), entity.side(), entity.name(), state.name(), state.clip(), frame, yaw, x, y, lift,
        entity.hidden() ? HIDDEN_ALPHA : 1f);
  }

  /** The lift of an actor's health bar: as a 2D flyer's, its row's flying height through the projection. */
  int lift(EntityFrame entity) {
    return entity.air() ? Projection.lift(actors.get(entity.name()).flyingHeight) : 0;
  }
}
