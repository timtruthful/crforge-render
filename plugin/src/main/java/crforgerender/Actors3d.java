package crforgerender;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.TreeSet;
import org.crforge.presentation.AnimationParameterFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.ForcedAnimationFrame;
import org.crforge.presentation.TickFrame;

/**
 * The 3D actors' state from tick to tick (docs/findings/3d-first-actor.md): which ASM state each
 * shows, since which tick, and the way it last headed. Built from the ticks told only, so a step
 * back starts it again, as {@link Scene.Units} does.
 */
final class Actors3d {

  private static final class Track {
    /** The ASM state shown: the state asked for, or the entry a {@code Selector} asked for enters. */
    String state;

    int stateTick;

    /** The ASM state asked for, before a {@code Selector} enters its entry. */
    String asked;

    /**
     * The frame {@link #state} was entered at: the frame of the entry before it, carried over when
     * a {@code Selector} on {@code PropState} changed entry by its value, else 0 (client 16.402.20,
     * {@code FUN_0088dd68}; docs/findings/3d-more-actors.md, "Selector").
     */
    int carriedFrame;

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

    /**
     * The ASM state the parts in {@link #held} were hidden in: the state the client's player last
     * set, which a held hide outlasts the entry of (docs/findings/3d-more-actors.md, "Hidden
     * meshes").
     */
    String heldIn;

    /** The parts a held hide of {@link #heldIn} has hidden since the actor last showed another state. */
    final Set<String> held = new TreeSet<>();

    /**
     * The start tick of the forced animation last told ({@link ForcedAnimationFrame#startTick}), -1
     * for none, and whether the client's timing has ended it: the battle holds a run until its stop,
     * and the view times it ({@link #forcedEnds}).
     */
    int forcedStart = -1;

    boolean forcedOver;

    /** Whether the state shown this tick is a forced custom state. */
    boolean forcing;

    /**
     * The angle the client turns the actor by, held as its character graphics hold it: the heading's
     * angle in whole degrees by the client's table arctangent ({@link CardPlays#angle}), changed at
     * most once in {@link Facing#CHANGE_LIMIT_TICKS} (docs/findings/3d-more-actors.md, "How the
     * client turns a 3D actor").
     */
    int angle;

    /** The tick {@link #angle} last changed on. */
    int angleTick;

    /** Each rider's state, in the order of the actor's {@link Actor3d#riders}. */
    final List<RiderTrack> riders = new ArrayList<>();
  }

  /**
   * A rider's state (docs/findings/3d-more-actors.md, "Mount points"): the state its ASM shows,
   * since which tick, and the state name its carrier's controller last gave it.
   */
  private static final class RiderTrack {
    String state;

    int stateTick;

    String given;
  }

  private static final float HIDDEN_ALPHA = 0.5f;

  /** The largest value of the 15 bits the client's generator gives a draw. */
  static final int RANDOM_15_BITS = 0x7fff;

  private final Map<String, Actor3d> actors;

  private final Map<Integer, Track> tracks = new TreeMap<>();

  private final Set<String> modelless;

  /** @param actors the baked actors, by row name */
  Actors3d(Map<String, Actor3d> actors) {
    this(actors, Set.of());
  }

  /**
   * @param actors the baked actors, by row name
   * @param modelless the 3D rows whose prefab holds no model, of which the client draws nothing
   */
  Actors3d(Map<String, Actor3d> actors, Set<String> modelless) {
    this.actors = Map.copyOf(actors);
    this.modelless = Set.copyOf(modelless);
  }

  static Actors3d none() {
    return new Actors3d(Map.of());
  }

  /**
   * Whether an entity's row names a prefab with no model node (the hero Tombstone's building and its
   * passive monster): the client draws no body for it, so neither does the view, nor a stand-in
   * (docs/findings/3d-more-actors.md, "No model node").
   */
  boolean drawsNothing(EntityFrame entity) {
    return entity.kind() != EntityKind.PROJECTILE && modelless.contains(entity.name());
  }

  /**
   * Whether an entity is drawn as a 3D actor: a troop or building whose row the 3D bake baked (the
   * hero Tombstone's tomb and the hero Goblins' totem are characters the battle shows as buildings).
   */
  boolean draws(EntityFrame entity) {
    return (entity.kind() == EntityKind.TROOP || entity.kind() == EntityKind.BUILDING)
        && actors.containsKey(entity.name());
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
        // facing), and free to take the first heading told at once, as Facing.start leaves a 2D one.
        track.angle = CardPlays.angle(0, entity.side() == 0 ? 1 : -1);
        track.angleTick = frame.tick() - Facing.CHANGE_LIMIT_TICKS;
      }
      String action = Scene.Units.action(entity, actor.ingamePathfindVisible);
      if (!action.equals("dash1") && !action.equals("jump1")) {
        track.runVariant = -1;
      } else if (track.runVariant < 0) {
        int variants = runVariants(actor);
        track.runVariant =
            variants < 1 ? 0 : drawIndex(variants, track.random.nextInt(RANDOM_15_BITS + 1));
      }
      ForcedAnimationFrame forced = entity.forcedAnimation();
      if (forced.startTick() != track.forcedStart) {
        track.forcedStart = forced.startTick();
        track.forcedOver = false;
      }
      int custom = customSlot(forced);
      track.forcing = custom > 0 && !track.forcedOver;
      String asked = track.forcing ? slotState(actor, custom) : state(actor, entity, track.runVariant);
      String state = entered(actor, asked, entity);
      if (!state.equals(track.state)) {
        // The one ASM's Selector carries its entry's frame into the next; the EquipState ASMs,
        // apart, and any other change of state enter afresh.
        int carried =
            track.state != null && !track.forcing && asked.equals(track.asked) && carriesFrame(actor, asked)
                ? shown(actor, track, entity, shownState(actor, track, entity), frame.tick()).frame()
                : 0;
        track.state = state;
        track.stateTick = frame.tick();
        track.draws.clear();
        track.carriedFrame = carried;
      }
      track.asked = asked;
      if (track.forcing) {
        Actor3d.State shown = entry(actor, track.state, track.draws, track.random);
        track.forcedOver = forcedEnds(actor.clips.get(shown.clip()), forced, frame.tick());
      }
      int step = entity.attack().sequenceIndex();
      String token = Scene.Units.action(entity, actor.ingamePathfindVisible);
      if (!token.equals("attack1")) {
        track.shownStep = AttackClips.NO_STEP;
      } else if (step != track.shownStep
          && switchesStep(
              actor,
              entity,
              step,
              token,
              AttackTime.of(entity, actor.loadTimeMs, actor.hitSpeedMs, frame.tick() - track.stateTick))) {
        track.shownStep = step;
      }
      if (entity.headingX() != 0 || entity.headingY() != 0) {
        int angle = CardPlays.angle(entity.headingX(), entity.headingY());
        if (angle != track.angle && frame.tick() - track.angleTick >= Facing.CHANGE_LIMIT_TICKS) {
          track.angle = angle;
          track.angleTick = frame.tick();
        }
      }
      if (actor.holds()) {
        // Only for an actor with a held hide, so no other actor's draws move to another tick.
        String shownState = shownState(actor, track, entity);
        hold(track, shownState, shown(actor, track, entity, shownState, frame.tick()));
      }
      String given = givenState(actor, track, entity);
      for (int k = 0; k < actor.riders.size(); k++) {
        Actor3d rider = actor.riders.get(k).actor();
        if (track.riders.size() <= k) {
          // The rider's ASM starts in its default state, as every ASM does.
          RiderTrack made = new RiderTrack();
          made.state = rider.defaultState;
          made.stateTick = frame.tick();
          track.riders.add(made);
        }
        RiderTrack riding = track.riders.get(k);
        if (!given.equals(riding.given)) {
          riding.given = given;
          if (rider.states.containsKey(given)) {
            riding.state = given;
            riding.stateTick = frame.tick();
          }
        }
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
          // A moving unit with the battle's WARP tag shows Warp (16.402.20's FUN_00940d44, its status
          // bit at 0x01b660e0; the API's warping since 1.7). The client takes it in its run branch, after
          // the charge.
          case "run1" -> entity.state() == EntityState.MOVING && entity.warping() ? WARP_SLOT : 0;
          // A charge whose slot has no state takes slot 1 in the client, not the run.
          case Scene.Units.CHARGE -> has(actor, CHARGE_SLOT) ? CHARGE_SLOT : 1;
          case "dash1", "jump1" -> runVariantSlot(actor, action, runVariant);
          case "attack1" -> 2;
          case "deploy1" -> 5;
          case "ability1" -> 12;
          case "idle_ability1" -> 17;
          default -> 1;
        };
    return slotState(actor, slot);
  }

  /** The ASM state at an AnimState slot, through the remapping, or the default state where none. */
  static String slotState(Actor3d actor, int slot) {
    String name = actor.remap.get(slot);
    return name != null && actor.states.containsKey(name) ? name : actor.defaultState;
  }

  /** The warp's AnimState slot, {@code Warp} through the remapping. */
  static final int WARP_SLOT = 27;

  /** The charge's AnimState slot, {@code Charge} through the remapping. */
  static final int CHARGE_SLOT = 3;

  /** Whether an actor has a state for the charge's slot, which the client takes only where it does. */
  static boolean hasCharge(Actor3d actor) {
    return has(actor, CHARGE_SLOT);
  }

  /**
   * The AnimState slot a forced animation forces, or 0 for none, by client 16.402.20's character
   * graphics update ({@code FUN_00940d44}; docs/findings/3d-more-actors.md, "Forced animations and
   * the charge"): a forced custom state of 1 takes slot 24 ({@code Custom1}), 2 slot 26 ({@code
   * Custom2}) and any other above 0 slot 28 ({@code Custom3}), over every other slot. The client's
   * loader gives a row without {@code CustomStateNumber} 1 ({@code FUN_00fc7528}); the battle tells
   * such a row's 0, and no 16.635 row gives 0 itself, so a run told with 0 forces 1.
   */
  static int customSlot(ForcedAnimationFrame forced) {
    if (forced.action().isEmpty()) {
      return 0;
    }
    int custom = forced.customState() == 0 ? 1 : forced.customState();
    if (custom < 1) {
      return 0;
    }
    return custom == 1 ? 24 : custom == 2 ? 26 : 28;
  }

  /**
   * How long a forced state's clip takes to play, in milliseconds: the run's {@code
   * PlaybackDuration} when above 0, else the clip's own length (client 16.402.20, {@code
   * FUN_00940d44}: graphics {@code +0xc74}).
   */
  static int forcedPlayMs(Actor3d.Clip clip, ForcedAnimationFrame forced) {
    return forced.playbackDurationMs() > 0 ? forced.playbackDurationMs() : clip.frames() * 1000 / clip.fps();
  }

  /**
   * The frame a forced state's clip shows at a tick, by the client's rule: the time since the run,
   * times the clip's frames, over the play time ({@link #forcedPlayMs}), wrapping at the clip's
   * length; a run with no {@code ForcedDuration} holds its last frame on the update it ends.
   */
  static int forcedFrame(Actor3d.Clip clip, ForcedAnimationFrame forced, int tick) {
    int play = Math.max(1, forcedPlayMs(clip, forced));
    long elapsed = (long) Math.max(0, tick - forced.startTick()) * ClipClock.TICK_MS;
    int raw = (int) (elapsed * clip.frames() / play);
    if (forced.forcedDurationMs() < 1 && raw >= clip.frames()) {
      return clip.frames() - 1;
    }
    return raw % clip.frames();
  }

  /**
   * Whether the client ends a forced state on this tick's update, which still shows it: with no
   * {@code ForcedDuration}, once its clip has played through ({@link #forcedFrame} reaches the
   * clip's frame count); with one, once the battle ticks since the run reach {@code ForcedDuration}
   * over 50 (graphics {@code +0xc78}, {@code +0xc80}). It then clears the custom state, as an
   * {@code ActionStopForcedAnimation} does.
   */
  static boolean forcedEnds(Actor3d.Clip clip, ForcedAnimationFrame forced, int tick) {
    int ticks = tick - forced.startTick();
    if (forced.forcedDurationMs() >= 1) {
      return ticks >= forced.forcedDurationMs() / ClipClock.TICK_MS;
    }
    long elapsed = (long) Math.max(0, ticks) * ClipClock.TICK_MS;
    return elapsed * clip.frames() / Math.max(1, forcedPlayMs(clip, forced)) >= clip.frames();
  }

  /**
   * The state an ASM state shows a unit in: a {@code Selector} enters its entry for the value of
   * its parameter ({@link #parameterValue}). Any other state is itself.
   *
   * <p>On {@code EquipState}, the client builds, for a row with a shield, a second ASM whose {@code
   * EquipState} is 1 beside the first's 0, and each update shows the second while the unit's shield
   * is above 0 (read in client 16.402.20, so approximated; docs/findings/3d-more-actors.md,
   * "Selector"). The two are apart, so a change of value enters the other's state afresh, as a
   * change of state does. On {@code PropState}, the one ASM's {@code Selector} changes entry on the
   * update the value changes; the plugin enters it afresh too, which is not established (whether
   * the client's frame seek carries the time over is not read).
   */
  static String entered(Actor3d actor, String state, EntityFrame entity) {
    Actor3d.State asm = actor.states.get(state);
    return asm.isSelector() ? asm.entered(parameterValue(actor, asm.parameter(), entity)) : state;
  }

  /**
   * Whether a change of entry of a state carries the frame over: a {@code Selector} on a parameter
   * of the one ASM ({@code PropState}), whose update, when the value changes before its entry ends,
   * enters the new entry and sets its clip to the old entry's frame (client 16.402.20, {@code
   * FUN_0088dd68}, so approximated). A {@code Selector} on {@code EquipState} changes ASM, which
   * enters afresh.
   */
  static boolean carriesFrame(Actor3d actor, String state) {
    Actor3d.State asm = actor.states.get(state);
    return asm.isSelector() && !asm.parameter().equals(Actor3d.Parameter.EQUIP_STATE);
  }

  /**
   * Whether an entry is played looping: by its own {@code Loop}, or, as an entry that does not
   * loop, under a {@code Selector} with {@code Loop}, which enters again the entry its value picks
   * each time its entry ends (client 16.402.20, {@code FUN_0088dd68}, so approximated). Entered
   * again from its start frame, the clip shows its frames to the one before its last, which is
   * the wrap of a looping clip ({@link #frame}).
   *
   * @param asked the ASM state asked for, before a {@code Selector}'s entry
   */
  static boolean loops(Actor3d actor, String asked, Actor3d.State entry) {
    if (entry.loop()) {
      return true;
    }
    Actor3d.State asm = asked == null ? null : actor.states.get(asked);
    return asm != null
        && asm.isSelector()
        && asm.loop()
        && asm.selector().stream().anyMatch(each -> each.state().equals(entry.name()));
  }

  /**
   * The value of a {@code Selector}'s parameter for a unit: {@code EquipState} by its shield
   * ({@link #equipState}); any other the value the battle last set by {@code
   * ActionSetAnimationModifier}, which the presentation API tells ({@link
   * EntityFrame#animationParameters}), else, before the battle sets one, the parameter's {@code
   * DefaultValue}, which the client gives every parameter when it makes the actor (read in client
   * 16.402.20, so approximated; docs/findings/3d-more-actors.md, "Selector").
   */
  static int parameterValue(Actor3d actor, Actor3d.Parameter parameter, EntityFrame entity) {
    if (parameter.name().equals(Actor3d.Parameter.EQUIP_STATE.name())) {
      return equipState(actor, entity);
    }
    for (AnimationParameterFrame told : entity.animationParameters()) {
      if (told.name().equals(parameter.name())) {
        return told.value();
      }
    }
    return parameter.defaultValue();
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
   *
   * <p>A step whose clip state has no release marker (the hero Electro Wizard's ability attacks) is
   * never taken: the client times its clip with no label, which gives frame 0 within the cycle
   * (read in client 16.402.20's attack frame rule, so approximated; docs/findings/3d-more-actors.md,
   * "Attack sequences").
   */
  static boolean switchesStep(Actor3d actor, EntityFrame entity, int step, String token, AttackTime attack) {
    if (actor.attackSequence.isEmpty()
        || !token.equals("attack1")
        || attack.periodMs() <= 0
        || step < 0
        || step >= actor.attackSequence.size()) {
      return false;
    }
    Actor3d.State state = actor.states.get(entered(actor, actor.sequenceState(step), entity));
    if (!state.marked()) {
      return false;
    }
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
   * shows the state of the step shown ({@link #switchesStep}), a {@code Selector}'s through the
   * entry its parameter enters ({@link #entered}); any other, the battle state's own.
   */
  static String shownState(Actor3d actor, EntityFrame entity, String state, String token, int shownStep) {
    if (actor.attackSequence.isEmpty() || !token.equals("attack1")) {
      return state;
    }
    return entered(actor, actor.sequenceState(shownStep), entity);
  }

  /** A clip state and its frame, as a tick shows an ASM state. */
  record Shown(Actor3d.State state, int frame) {}

  /**
   * How a shown state was entered: the ASM state asked for, before a {@code Selector}'s entry
   * ({@link #loops}), or null, and the frame it was entered at ({@link Track#carriedFrame}).
   */
  record Entered(String asked, int carriedFrame) {

    /** A state entered by itself, at its first frame. */
    static final Entered FRESH = new Entered(null, 0);
  }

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
    return shown(actor, state, Entered.FRESH, token, ticksInState, attack, draws, random);
  }

  /** As {@link #shown(Actor3d, String, String, int, AttackTime, List, SplittableRandom)}, for a state entered as told. */
  static Shown shown(
      Actor3d actor,
      String state,
      Entered entered,
      String token,
      int ticksInState,
      AttackTime attack,
      List<String> draws,
      SplittableRandom random) {
    Actor3d.State asm = actor.states.get(state);
    if (!asm.isRandom()) {
      return new Shown(asm, frame(actor, asm, entered, token, ticksInState, attack));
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
          return new Shown(last, frame(actor, last, entered, token, ticksInState, attack));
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
    return new Shown(entry, frame(actor, entry, entered, token, ticksInState, attack));
  }

  private static int label(Actor3d actor, String state) {
    return actor.states.get(state).release();
  }

  /** The clip state an ASM state shows outside an attack: itself, or a {@code Random} state's first draw. */
  static Actor3d.State entry(Actor3d actor, String state, List<String> draws, SplittableRandom random) {
    Actor3d.State asm = actor.states.get(state);
    return asm.isRandom() ? drawn(actor, asm, 0, draws, random) : asm;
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
    return frame(actor, state, Entered.FRESH, token, ticksInState, attack);
  }

  /**
   * As {@link #frame(Actor3d, Actor3d.State, String, int, AttackTime)}, for a state entered as
   * told: outside an attack, counted on from the frame it was entered at, and looping by {@link
   * #loops}.
   */
  static int frame(
      Actor3d actor, Actor3d.State state, Entered entered, String token, int ticksInState, AttackTime attack) {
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
    long elapsed = entered.carriedFrame() + (long) ticksInState * ClipClock.TICK_MS * clip.fps() / 1000;
    if (loops(actor, entered.asked(), state) && clip.frames() > 1) {
      return (int) (elapsed % (clip.frames() - 1));
    }
    return (int) Math.min(elapsed, clip.frames() - 1);
  }

  /**
   * Keeps the parts a held hide hides (client 16.402.20, so approximated; docs/findings/3d-more-actors.md,
   * "Hidden meshes"): the client hides a part when its clip's frame reaches the event's frame, and
   * shows it again only when its player is set to another state. Entering the same state again, as
   * each hit of an attack does, keeps it hidden from that entry's first frame.
   *
   * @param state the ASM state shown, before a {@code Random} state's draw
   */
  static void hold(Track track, String state, Shown shown) {
    if (!state.equals(track.heldIn)) {
      track.held.clear();
      track.heldIn = state;
    }
    for (Actor3d.Hide hide : shown.state().hides()) {
      if (hide.held() && shown.frame() >= hide.from()) {
        track.held.add(hide.part());
      }
    }
  }

  /**
   * The ASM state a track shows for an entity, before a {@code Random} state's draw: a forced
   * custom state as it is, else the attack sequence's step where one is shown.
   */
  private static String shownState(Actor3d actor, Track track, EntityFrame entity) {
    if (track.forcing) {
      return track.state;
    }
    return shownState(
        actor,
        entity,
        track.state,
        Scene.Units.action(entity, actor.ingamePathfindVisible),
        drawnStep(actor, entity, track.shownStep, entity.attack().sequenceIndex()));
  }

  /**
   * The step an attack draws: the step held, or while none is held the battle's ({@link
   * AttackClips#drawnStep}), as the 2D roster draws it where the client's slot is not established.
   * A battle's step whose clip state has no release marker is never taken ({@link #switchesStep}),
   * so while none is held the first step is drawn in its place: the client's slot there comes from
   * its read outside the step list (docs/findings/attack-clips.md), not established, as the 2D
   * roster draws the first step's clip where the Mighty Miner's comes from it.
   */
  static int drawnStep(Actor3d actor, EntityFrame entity, int held, int battle) {
    int step = AttackClips.drawnStep(actor.attackSequence, held, battle);
    if (held == AttackClips.NO_STEP && step != 0 && !actor.attackSequence.isEmpty()) {
      Actor3d.State state = actor.states.get(entered(actor, actor.sequenceState(step), entity));
      if (!state.marked()) {
        return 0;
      }
    }
    return step;
  }

  private static Shown shown(Actor3d actor, Track track, EntityFrame entity, String shownState, int tick) {
    if (track.forcing) {
      Actor3d.State entry = entry(actor, shownState, track.draws, track.random);
      return new Shown(entry, forcedFrame(actor.clips.get(entry.clip()), entity.forcedAnimation(), tick));
    }
    String token = Scene.Units.action(entity, actor.ingamePathfindVisible);
    int ticksInState = tick - track.stateTick;
    return shown(
        actor,
        shownState,
        new Entered(track.asked, track.carriedFrame),
        token,
        ticksInState,
        AttackTime.of(entity, actor.loadTimeMs, actor.hitSpeedMs, ticksInState),
        track.draws,
        track.random);
  }

  /**
   * The ASM state name the carrier's controller gives its riders' ASMs: the state the carrier's
   * slot names, before a {@code Selector}'s entry, which each ASM enters by its own parameters
   * (client 16.402.20, {@code FUN_00e1333c}; docs/findings/3d-more-actors.md, "Mount points"). An
   * attack drawn by the row's attack sequence gives its step's.
   */
  private static String givenState(Actor3d actor, Track track, EntityFrame entity) {
    if (!track.forcing
        && !actor.attackSequence.isEmpty()
        && Scene.Units.action(entity, actor.ingamePathfindVisible).equals("attack1")) {
      return actor.sequenceState(drawnStep(actor, entity, track.shownStep, entity.attack().sequenceIndex()));
    }
    return track.asked;
  }

  /**
   * The battle states whose frame the client's character graphics give the actor's controller on
   * each update, which hands it to every rider (client 16.402.20, {@code FUN_00940d44} and {@code
   * FUN_00e1333c}; docs/findings/3d-more-actors.md, "Mount points"): an attack's from its timer, a
   * cast's from its time, a dash's or a jump's from the time since it began, and a forced
   * animation's. In any other the rider's own player runs its clip from the state's entry.
   */
  static boolean givesFrame(String token, boolean forcing) {
    return forcing
        || token.equals("attack1")
        || token.equals("ability1")
        || token.equals("dash1")
        || token.equals("jump1");
  }

  /**
   * A rider's frame: its carrier's, where the controller gives one ({@link #givesFrame}) and the
   * rider shows the state given, else its clip's time since it entered its state; looping by its
   * {@code Loop}, else held at its clip's last frame (client 16.402.20, {@code FUN_00e12f38}, which
   * seeks the rider's clip to the frame given; what its player does past its clip's end is
   * Believed to be what a clip of the carrier's does).
   */
  static int riderFrame(Actor3d.State state, Actor3d.Clip clip, boolean given, int carrierFrame, int ticksInState) {
    long frame = given ? carrierFrame : (long) ticksInState * ClipClock.TICK_MS * clip.fps() / 1000;
    if (state.loop() && clip.frames() > 1) {
      return (int) (frame % (clip.frames() - 1));
    }
    return (int) Math.min(frame, clip.frames() - 1);
  }

  /** An actor as a scene shows it, at a point, or null for an entity this does not draw. */
  Scene.Actor scene(EntityFrame entity, int tick, float x, float y, int bottomSide) {
    Track track = tracks.get(entity.id());
    if (track == null || !draws(entity)) {
      return null;
    }
    Actor3d actor = actors.get(entity.name());
    String shownState = shownState(actor, track, entity);
    Shown shown = shown(actor, track, entity, shownState, tick);
    Actor3d.State state = shown.state();
    int frame = shown.frame();
    float yaw = actor.turns ? Pose3d.yaw(track.angle, bottomSide) : 0;
    // At its height as the battle tells it, as a 2D character's (Scene.Units.lift).
    int lift = Projection.lift(entity.characterHeight());
    List<Scene.RiderPose> riders = new ArrayList<>();
    boolean gives = givesFrame(Scene.Units.action(entity, actor.ingamePathfindVisible), track.forcing);
    for (int k = 0; k < actor.riders.size(); k++) {
      Actor3d rider = actor.riders.get(k).actor();
      RiderTrack riding = track.riders.get(k);
      Actor3d.State shownRider = rider.states.get(riding.state);
      Actor3d.Clip clip = rider.clips.get(shownRider.clip());
      int riderFrame =
          riderFrame(shownRider, clip, gives && riding.state.equals(riding.given), frame, tick - riding.stateTick);
      riders.add(new Scene.RiderPose(shownRider.name(), shownRider.clip(), riderFrame));
    }
    return new Scene.Actor(
        entity.id(), entity.side(), entity.name(), state.name(), state.clip(), frame, yaw, x, y, lift,
        entity.hidden() ? HIDDEN_ALPHA : 1f,
        shownState.equals(track.heldIn) ? List.copyOf(track.held) : List.of(),
        riders);
  }

  /** The lift of an actor's health bar: as a 2D character's, its told height through the projection. */
  int lift(EntityFrame entity) {
    return Projection.lift(entity.characterHeight());
  }
}
