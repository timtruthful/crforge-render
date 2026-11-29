package crforgerender;

import crforgerender.audio.UiSound;
import crforgerender.effects.ClipFacts;
import crforgerender.effects.DropHolds;
import crforgerender.effects.EffectTable;
import crforgerender.effects.Effects;
import crforgerender.effects.Look;
import crforgerender.effects.Part;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.TickFrame;

/**
 * Where the effects package meets the scene: gives it ticks, tells it what only clip progress shows
 * (W-05: footsteps and wind-up), and paints what it returns.
 */
final class EffectsHook implements Scene.Overlay, ClipFacts {

  /** W-16's scene layers, lowest first: the order within a scene's paint group. */
  private static final List<String> LAYERS =
      List.of(
          "Background1", "Background2", "Background3", "Base", "Shadow", "ShadowGameObjects", "Reflection",
          "IllegalPlace", "Ground", "GroundAbility", "Object", "Above", "HealthBars", "Overlay");

  private final EffectTable table;

  private final Roster roster;

  private final ArtLibrary library;

  private final Scene.Units units;

  /** The 3D actors, whose clips an entity drawn by one shows instead of its roster row's. */
  private final Actors3d actors;

  private final Effects effects;

  private final Map<String, int[]> facts = new HashMap<>();

  private final Map<Integer, Scene.Sprite> poses = new HashMap<>();

  /** The deploy timers of card plays, or null for none: a scene with no HUD bake. */
  private final DeployTimers timers;

  /** The HUD bake's cards, for the marks a play hands its units; null for none. */
  private final HudData hud;

  private int timerTick;

  /** The side at the bottom of the view the tick being taken was told in: a side's art is its own. */
  private int tickBottomSide;

  /** The paint layer a deploy timer takes: with the bars (docs/parity/README.md, deploy-timer). */
  static final String TIMER_LAYER = "DeployTimer";

  /** Each attacking unit's attack timer on the last tick, for the wind-up's crossing. */
  private final Map<Integer, Integer> attackTimers = new HashMap<>();

  /** The attack timers of the tick being taken. */
  private final Map<Integer, Integer> nowAttackTimers = new HashMap<>();

  EffectsHook(EffectTable table, Roster roster, ArtLibrary library, Scene.Units units) {
    this(table, roster, library, units, null, Actors3d.none());
  }

  /**
   * As the other, with the HUD bake's cards, whose plays show a deploy timer, and the 3D actors, whose
   * art an entity drawn by one shows.
   */
  EffectsHook(
      EffectTable table, Roster roster, ArtLibrary library, Scene.Units units, HudData hud, Actors3d actors) {
    this.table = table;
    this.roster = roster;
    this.library = library;
    this.units = units;
    this.actors = actors;
    effects = new Effects(table, this, this::lift);
    timers = hud == null ? null : new DeployTimers(hud, table);
    this.hud = hud;
  }

  /**
   * How far above the ground an entity's body shows, as the scene draws it: a projectile, with art or
   * as a stand-in, at its height through the projection (main's projectile pose), at the tick, since
   * effects step on the tick clock; a flyer by its row; a stand-in otherwise on the ground. The
   * Bowler's bounce above its height is not followed (docs/parity/effects.md, effect-lift).
   */
  private int lift(EntityFrame entity) {
    if (entity.kind() == EntityKind.PROJECTILE) {
      return Projection.lift(entity.height());
    }
    return units.hasArt(entity) ? units.lift(entity) : 0;
  }

  /** Takes a tick, after the units have. */
  void tick(TickFrame frame, int viewBottomSide) {
    tickBottomSide = viewBottomSide;
    if (timers != null) {
      timers.tick(frame, viewBottomSide, this::timerClip);
      timerTick = frame.tick();
      effects.marks(CardPlays.marks(timers.plays(), frame, hud));
      effects.plays(spellPlays(timers.plays(), hud));
    }
    effects.tick(frame, viewBottomSide);
    Map<Integer, Scene.Sprite> nowPoses = new HashMap<>();
    for (EntityFrame entity : frame.entities()) {
      if (entity.kind() != EntityKind.TROOP && entity.kind() != EntityKind.BUILDING) {
        continue;
      }
      EffectTable.Row row = entityRow(entity);
      if (row == null
          || !row.columns().containsKey("MoveEffect") && !row.columns().containsKey("AttackStartEffect")) {
        continue;
      }
      if (AttackTime.told(entity)) {
        // The battle's timer, followed on every tick: a retarget it keeps the timer through is no
        // new attack.
        nowAttackTimers.put(entity.id(), entity.attack().timerMs());
      }
      Scene.Sprite pose = units.pose(entity, frame.tick());
      if (pose == null) {
        continue;
      }
      nowPoses.put(entity.id(), pose);
      moments(entity, row, pose, poses.get(entity.id()));
    }
    poses.clear();
    poses.putAll(nowPoses);
    attackTimers.clear();
    attackTimers.putAll(nowAttackTimers);
    nowAttackTimers.clear();
  }

  /**
   * The spell effects a tick's plays spawn, as 16.402.20's play and its caller do (docs/findings/effects.md,
   * "A card play"): the row the play put down, then, for a Mirror's hand card, the Mirror's own row.
   */
  static List<Effects.Play> spellPlays(List<CardPlays.Play> plays, HudData hud) {
    List<Effects.Play> out = new ArrayList<>();
    for (CardPlays.Play play : plays) {
      List<String> rows = new ArrayList<>();
      rows.add(play.row());
      if (hud.mirror(play.frame().card())) {
        rows.add(play.frame().card());
      }
      out.add(new Effects.Play(rows, play.frame().side(), play.frame().x(), play.frame().y()));
    }
    return out;
  }

  /** Takes a change of view with no tick told, after the units have. */
  void flipView(int viewBottomSide) {
    effects.flipView(viewBottomSide);
  }

  private void moments(EntityFrame entity, EffectTable.Row row, Scene.Sprite pose, Scene.Sprite last) {
    ScArt.Clip clip = library.art(pose.sc()).export(pose.clip());
    if (clip == null) {
      return;
    }
    if (pose.clip().contains("_run")) {
      if (!row.loopMove()
          && last != null
          && last.clip().contains("_run")
          && pose.timeMs() == last.timeMs() + ClipClock.TICK_MS) {
        int from = ClipClock.loopFrame(last.timeMs() / ClipClock.TICK_MS, clip.fps(), clip.frameCount());
        footsteps(entity, clip, from, pose.frame());
      }
    } else if (pose.clip().contains("_attack")) {
      attack(entity, pose, clip);
    }
  }

  /** A footstep fires as the walk passes either label (W-05), within one run of its clip's clock. */
  private void footsteps(EntityFrame entity, ScArt.Clip clip, int from, int to) {
    for (String label : new String[] {"action_frame1", "action_frame2"}) {
      int at = clip.label(label);
      if (at >= 0 && passed(from, to, at)) {
        effects.fire("MoveEffect", entity);
      }
    }
  }

  /** Whether a looping clip going from a frame to another passed one, the last excluded. */
  static boolean passed(int from, int to, int at) {
    if (from == to) {
      return false;
    }
    return from < to ? from < at && at <= to : at > from || at <= to;
  }

  /**
   * The wind-up fires as the attack rule enters its stretch (W-05) from the tick before. The timer
   * is the battle's ({@link AttackTime}), followed on every tick whatever the state, so the stretch
   * follows a retarget and a speed buff; on a unit's first tick told, or a derived timer's first
   * tick attacking, it fires if the timer is already in it, as no tick came before. Strikes are the
   * battle's.
   */
  private void attack(EntityFrame entity, Scene.Sprite pose, ScArt.Clip clip) {
    Roster.Row row = roster.row(entity.name());
    int label = clip.label("action_frame");
    label = label >= 0 ? label : clip.label("action_frame1");
    if (row == null || label <= 0) {
      return;
    }
    int inState = pose.timeMs() / ClipClock.TICK_MS;
    AttackTime attack = AttackTime.of(entity, row.loadTimeMs(), row.hitSpeedMs(), inState);
    if (attack.periodMs() <= 0) {
      return;
    }
    nowAttackTimers.put(entity.id(), attack.timerMs());
    // The wind-up flag is the schedule's: a row timed linearly never raises it, and one timed without
    // the wrap only in its first cycle (AttackClips.timing; docs/findings/attack-clips.md).
    AttackClips.Timing timing = AttackClips.timing(row);
    int period = AttackClips.periodMs(row, attack.periodMs());
    if (timing == AttackClips.Timing.LINEAR
        || timing == AttackClips.Timing.SCHEDULE_UNWRAPPED && attack.timerMs() >= period) {
      return;
    }
    AttackTime scheduled = new AttackTime(attack.timerMs(), period);
    int window = Math.min(period, clip.durationMs());
    int lead = Math.max(1, window * label / clip.frameCount());
    int was = inState == 0 && !AttackTime.told(entity) ? -1 : attackTimers.getOrDefault(entity.id(), -1);
    if (scheduled.windsUp(was, lead)) {
      effects.fire("AttackStartEffect", entity);
    }
  }

  private EffectTable.Row entityRow(EntityFrame entity) {
    EffectTable.Row row = table.row(entity.name(), "CHARACTER");
    return row != null ? row : table.row(entity.name(), "BUILDING");
  }

  @Override
  public void paint(float alpha, int bottomSide, BiConsumer<String, Scene.Sprite> add) {
    List<Part> parts = new ArrayList<>(effects.parts(alpha, bottomSide));
    parts.sort(Comparator.comparingInt(part -> LAYERS.indexOf(part.layer())));
    for (Part part : parts) {
      add.accept(
          part.layer(),
          new Scene.Sprite(
              part.id(), part.side(), part.source(), part.sc(), part.clip(), part.frame(), false, part.x(), part.y(),
              part.lift(), part.scale() * Scene.Units.GAME_UNITS_PER_CLIP_UNIT, part.angle(), part.timeMs(),
              part.alpha(), false, null, part.reach()));
    }
    paintTimers(bottomSide, add);
  }

  /** A deploy timer clip's facts, or null for one the HUD bake has not. */
  private DeployTimers.Clip timerClip(String export) {
    ScArt.Clip clip = library.art(HudPainter.UI).export(export);
    if (clip == null || clip.frameCount() == 0 || clip.label(DeployTimers.END) < 0) {
      return null;
    }
    return new DeployTimers.Clip(clip.frameCount(), clip.fps(), clip.label(DeployTimers.END));
  }

  /**
   * The deploy timers at the last tick, as sprites of the HUD's clips at their play's point: the
   * renderer draws a HUD clip at the HUD's scale, as it draws a bar.
   */
  private void paintTimers(int bottomSide, BiConsumer<String, Scene.Sprite> add) {
    if (timers == null) {
      return;
    }
    for (DeployTimers.Timer timer : timers.timers()) {
      String export = DeployTimers.export(timer.side() == bottomSide);
      DeployTimers.Clip clip = timerClip(export);
      int age = DeployTimers.ageMs(timer, timerTick);
      int frame = clip == null ? -1 : DeployTimers.frame(clip, timer.deployMs(), age);
      if (frame >= 0) {
        add.accept(
            TIMER_LAYER,
            new Scene.Sprite(
                timer.id(), timer.side(), "", HudPainter.UI, export, frame, false, timer.x(), timer.y(), 0, 1, 0,
                age, 1f, false));
      }
    }
  }

  /** The deploy timers' sounds on the last tick taken (DeployTimers): none with no HUD bake. */
  List<UiSound> interfaceSounds() {
    return timers == null ? List.of() : timers.sounds();
  }

  @Override
  public Look look(int id, int bottomSide) {
    return effects.look(id, bottomSide);
  }

  /**
   * A unit's body alpha: while its drop is held to its mark, client_globals' SPELL_DRAG_OBJECT_ALPHA
   * times 0.01, as 16.402.20's graphics set it ({@code FUN_00946b2c}; docs/findings/deploy.md).
   */
  @Override
  public float alpha(int id) {
    return hud != null && effects.drops().holding(id) ? hud.dragObjectAlpha() : 1f;
  }

  /** The drops held to a mark, as of the last tick taken: the sound holds their SpawnEffect too. */
  DropHolds drops() {
    return effects.drops();
  }

  @Override
  public boolean drawsArea(EntityFrame entity) {
    return effects.drawsArea(entity);
  }

  private int[] fact(String sc, String export) {
    return facts.computeIfAbsent(
        sc + "/" + export,
        key -> {
          ScArt.Clip clip = library.art(sc).export(export);
          return clip == null ? new int[] {1, 0} : new int[] {Math.max(1, clip.frameCount()), clip.fps()};
        });
  }

  @Override
  public boolean directional(EntityFrame entity) {
    return directional(roster, entity, tickBottomSide);
  }

  /** Whether an entity's art, seen with a side at the bottom, is a set of directional clips. */
  static boolean directional(Roster roster, EntityFrame entity, int bottomSide) {
    Roster.Row row = roster.row(entity.name());
    if (row == null) {
      return false;
    }
    Roster.ClipSet clips = entity.side() == bottomSide ? row.blueClips() : row.redClips();
    return clips != null && !clips.tokens().isEmpty();
  }

  /**
   * Whether the art an entity shows has a clip for the charge's slot: a 3D actor's {@code Charge}
   * state through its remapping, else the {@code charge1} clip of its row's art as drawn (W-05's
   * {@code _charge1_}, Believed).
   */
  @Override
  public boolean chargeClip(EntityFrame entity) {
    if (actors.draws(entity)) {
      return Actors3d.hasCharge(actors.actor(entity.name()));
    }
    return units.hasClip(entity, Scene.Units.CHARGE);
  }

  @Override
  public int frames(String sc, String export) {
    return fact(sc, export)[0];
  }

  @Override
  public int fps(String sc, String export) {
    return fact(sc, export)[1];
  }
}
