package crforgerender;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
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

    /**
     * A {@code Random} state's draws since it was entered, in order: one for the state, or, for an
     * attack, one a hit.
     */
    final List<String> draws = new ArrayList<>();

    /** The trace-seeded stream a {@code Random} state draws from (W-13), apart from the battle's. */
    SplittableRandom random;

    /**
     * The step of the row's attack sequence whose state an attack shows: the battle's step from the
     * tick its clip starts its wind-up, held until another is taken, and {@link
     * AttackClips#NO_STEP} outside an attack, which the client sets on any update outside one
     * (docs/findings/3d-more-actors.md, "Attack sequences"). While none is held, the battle's step
     * is drawn ({@link AttackClips#drawnStep}).
     */
    int shownStep = AttackClips.NO_STEP;

    /**
     * The run variant a dash or jump shows, drawn on entering one ({@link #runVariant}), or -1
     * outside them, as the client lets its draw go on any update in another state.
     */
    int runVariant = -1;

    /** The last heading the battle told, in the arena: x along the width, y towards side 1. */
    int headingX;

    int headingY;
  }

  private static final float HIDDEN_ALPHA = 0.5f;

  /** The largest value of the 15 bits the client's generator gives a draw. */
  static final int RANDOM_15_BITS = 0x7fff;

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
        track.random = VisualRandom.of(entity.id(), entity.name(), frame.tick(), entity.x(), entity.y());
        // Before a first heading: facing the other side, as a 2D unit does (docs/parity/README.md,
        // facing).
        track.headingY = entity.side() == 0 ? 1 : -1;
      }
      String action = Scene.Units.action(entity, actor.ingamePathfindVisible);
      if (!action.equals("dash1") && !action.equals("jump1")) {
        track.runVariant = -1;
      } else if (track.runVariant < 0) {
        int variants = runVariants(actor);
        track.runVariant =
            variants < 1 ? 0 : drawIndex(variants, track.random.nextInt(RANDOM_15_BITS + 1));
      }
      String state = entered(actor, state(actor, entity, track.runVariant), entity);
      if (!state.equals(track.state)) {
        track.state = state;
        track.stateTick = frame.tick();
        track.draws.clear();
      }
      int step = entity.attack().sequenceIndex();
      String token = Scene.Units.action(entity, actor.ingamePathfindVisible);
      if (!token.equals("attack1")) {
        track.shownStep = AttackClips.NO_STEP;
      } else if (step != track.shownStep
          && switchesStep(
              actor,
              step,
              token,
              AttackTime.of(entity, actor.loadTimeMs, actor.hitSpeedMs, frame.tick() - track.stateTick))) {
        track.shownStep = step;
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

  /** The run variants' AnimState slots, in the order the client draws among them. */
  static final int[] RUN_VARIANT_SLOTS = {4, 13, 14, 15};

  /**
   * The ASM state a battle state asks for: the 2D clip slot its token stands for (W-05's slot
   * table), through the client's AnimState remapping, as W-06 and W-05 read it. A state the ASM
   * lacks falls back to its default, as a 2D row's missing clip falls back to idle. A dash or a
   * jump shows its run variant ({@link #runVariantSlot}).
   *
   * @param runVariant the run variant drawn for a dash or jump, from 0
   */
  static String state(Actor3d actor, EntityFrame entity, int runVariant) {
    String action = Scene.Units.action(entity, actor.ingamePathfindVisible);
    int slot =
        switch (action) {
          case "run1" -> 0;
          case "dash1", "jump1" -> runVariantSlot(actor, action, runVariant);
          case "attack1" -> 2;
          case "deploy1" -> 5;
          case "ability1" -> 12;
          case "idle_ability1" -> 17;
          default -> 1;
        };
    String name = actor.remap.get(slot);
    return name != null && actor.states.containsKey(name) ? name : actor.defaultState;
  }

  /**
   * The state an ASM state shows a unit in: a {@code Selector} on {@code EquipState} enters its
   * entry for the value of the ASM the client shows. The client builds, for a row with a shield, a
   * second ASM whose {@code EquipState} is 1 beside the first's 0, and each update shows the second
   * while the unit's shield is above 0 (read in client 16.402.20, so approximated;
   * docs/findings/3d-more-actors.md, "Selector"). The two are apart, so a change of value enters
   * the other's state afresh, as a change of state does. Any other state is itself.
   */
  static String entered(Actor3d actor, String state, EntityFrame entity) {
    return actor.states.get(state).entered(equipState(actor, entity));
  }

  /** The {@code EquipState} of the ASM the client shows a unit with: 1 while its shield is up, else 0. */
  static int equipState(Actor3d actor, EntityFrame entity) {
    return actor.equipShield && entity.shield() > 0 ? 1 : 0;
  }

  /** Whether the actor's ASM has a baked state at an AnimState slot. */
  private static boolean has(Actor3d actor, int slot) {
    String name = actor.remap.get(slot);
    return name != null && actor.states.containsKey(name);
  }

  /**
   * How many run variants the client counts for a dash or jump (client 16.402.20, so approximated;
   * docs/findings/3d-more-actors.md, "Which battle value selects each slot"): slot 13 counts with
   * slot 4 for two, alone for one, and without it slot 4 counts one; slots 14 and 15 add one each.
   * For a 3D actor, a slot counts where the remapping names a state its ASM has (Believed).
   */
  static int runVariants(Actor3d actor) {
    int count = has(actor, 13) ? (has(actor, 4) ? 2 : 1) : (has(actor, 4) ? 1 : 0);
    return count + (has(actor, 14) ? 1 : 0) + (has(actor, 15) ? 1 : 0);
  }

  /**
   * The slot a dash or jump shows: with run variants, the drawn one's ({@link
   * #RUN_VARIANT_SLOTS}); with none, a dash shows slot 1, idle, and a jump slot 0, the run. The
   * index maps to its slot whether or not the lower slots exist, as the client's does: an actor
   * missing one asks for a slot with no clip (the client logs "Do not have animator for animation
   * state"), and the state lookup shows the default state there.
   */
  static int runVariantSlot(Actor3d actor, String action, int runVariant) {
    if (runVariants(actor) < 1) {
      return action.equals("dash1") ? 1 : 0;
    }
    return RUN_VARIANT_SLOTS[Math.max(0, Math.min(runVariant, RUN_VARIANT_SLOTS.length - 1))];
  }

  /**
   * Whether an attack shows the battle's sequence step {@code step} from this tick on, by the
   * client's rule (read in client 16.402.20, so approximated; docs/findings/3d-more-actors.md,
   * "Attack sequences"): while attacking, the step whose clip shows stays until the battle's step
   * differs and that step's clip, timed on the attack timer within its cycle as a first attack is,
   * would show a frame past 0, which is once its wind-up has begun. Until then the step before goes
   * on, through its follow-through. The timer is the battle's, told ({@link
   * AttackTime}).
   */
  static boolean switchesStep(Actor3d actor, int step, String token, AttackTime attack) {
    if (actor.attackSequence.isEmpty()
        || !token.equals("attack1")
        || attack.periodMs() <= 0
        || step < 0
        || step >= actor.attackSequence.size()) {
      return false;
    }
    Actor3d.State state = actor.states.get(actor.sequenceState(step));
    Actor3d.Clip clip = actor.clips.get(state.clip());
    return ClipClock.attackFrame(
            attack.timerMs() % attack.periodMs(),
            attack.periodMs(),
            clip.frames() * 1000 / clip.fps(),
            clip.frames(),
            state.release())
        > 0;
  }

  /**
   * The ASM state an actor shows in a battle state: an attack of a row drawn by its attack sequence
   * shows the state of the step shown ({@link #switchesStep}); any other, the battle state's own.
   */
  static String shownState(Actor3d actor, String state, String token, int shownStep) {
    if (actor.attackSequence.isEmpty() || !token.equals("attack1")) {
      return state;
    }
    return actor.sequenceState(shownStep);
  }

  /** A clip state and its frame, as a tick shows an ASM state. */
  record Shown(Actor3d.State state, int frame) {}

  /**
   * The clip state and frame an ASM state shows. A {@code Random} state shows one entry of its list,
   * drawn as the client draws it ({@link #drawIndex}), and draws again where the client enters it
   * again: the client gives its ASM a state and a frame on each update, and enters a state that does
   * not loop again when that frame goes back (docs/findings/3d-more-actors.md, "Random, Selector and
   * Sequence states"). In an attack the frame goes back once a hit, when the clip's follow-through
   * gives way to the next wind-up, so each hit shows its own draw, through its follow-through.
   */
  static Shown shown(
      Actor3d actor,
      String state,
      String token,
      int ticksInState,
      AttackTime attack,
      List<String> draws,
      SplittableRandom random) {
    Actor3d.State asm = actor.states.get(state);
    if (!asm.isRandom()) {
      return new Shown(asm, frame(actor, asm, token, ticksInState, attack));
    }
    int period = attack.periodMs();
    if (token.equals("attack1") && period > 0 && asm.random().stream().allMatch(e -> label(actor, e) > 0)) {
      int timer = attack.timerMs();
      int hits = timer / period;
      if (hits >= 1) {
        // Hit n (from 1) shows draw n - 1.
        Actor3d.State last = drawn(actor, asm, hits - 1, draws, random);
        Actor3d.Clip clip = actor.clips.get(last.clip());
        if (ClipClock.followsThrough(
            timer, period, clip.frames() * 1000 / clip.fps(), clip.frames(), label(actor, last.name()))) {
          return new Shown(last, frame(actor, last, token, ticksInState, attack));
        }
      }
      // The rest before the next hit, or its wind-up: its timer within the cycle, short of the period.
      Actor3d.State next = drawn(actor, asm, hits, draws, random);
      Actor3d.Clip clip = actor.clips.get(next.clip());
      return new Shown(
          next,
          ClipClock.attackFrame(
              timer % period,
              period,
              clip.frames() * 1000 / clip.fps(),
              clip.frames(),
              label(actor, next.name())));
    }
    Actor3d.State entry = drawn(actor, asm, 0, draws, random);
    return new Shown(entry, frame(actor, entry, token, ticksInState, attack));
  }

  private static int label(Actor3d actor, String state) {
    return actor.states.get(state).release();
  }

  /** A {@code Random} state's draw n since it was entered, drawing up to it in order. */
  private static Actor3d.State drawn(Actor3d actor, Actor3d.State asm, int n, List<String> draws, SplittableRandom random) {
    List<String> entries = asm.random();
    while (draws.size() <= n) {
      draws.add(entries.get(drawIndex(entries.size(), random.nextInt(RANDOM_15_BITS + 1))));
    }
    return actor.states.get(draws.get(n));
  }

  /**
   * The index the client draws for a list of {@code size} entries from 15 random bits: its integer
   * range draw from 0 to size - 1, {@code (int) (bits * (size - 1) * 3.051851e-05f + 0.5f)}, read in
   * client 16.402.20 (so approximated). Rounding makes the first and last entries half as likely as
   * the others when there are three or more; with two, each is as likely. The bits are the
   * trace-seeded stream's, not the client's generator's (W-13), so the draws are not the client's.
   */
  static int drawIndex(int size, int bits) {
    return (int) (bits * (float) (size - 1) * 3.051851e-05f + 0.5f);
  }

  /**
   * The frame of a state's clip at a tick. An attack is scheduled to the battle's attack timer by
   * the same rule as a 2D attack clip ({@link ClipClock#attackFrame}), with the ASM's {@code
   * action_frame}, else its {@code action_frame1}, as its label ({@link Actor3d.State#release}). A looping state wraps at its clip's length, the time of its last key;
   * any other plays once and holds its last key, as its ASM gives no Loop.
   */
  static int frame(Actor3d actor, Actor3d.State state, String token, int ticksInState, AttackTime attack) {
    Actor3d.Clip clip = actor.clips.get(state.clip());
    int label = state.release();
    if (token.equals("attack1") && attack.periodMs() > 0 && label > 0) {
      return ClipClock.attackFrame(
          attack.timerMs(),
          attack.periodMs(),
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
    String token = Scene.Units.action(entity, actor.ingamePathfindVisible);
    int ticksInState = tick - track.stateTick;
    Shown shown =
        shown(
            actor,
            shownState(
                actor,
                track.state,
                token,
                AttackClips.drawnStep(actor.attackSequence, track.shownStep, entity.attack().sequenceIndex())),
            token,
            ticksInState,
            AttackTime.of(entity, actor.loadTimeMs, actor.hitSpeedMs, ticksInState),
            track.draws,
            track.random);
    Actor3d.State state = shown.state();
    int frame = shown.frame();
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
