package crforgerender.audio;

import crforgerender.audio.AudioManifest.BuffHit;
import crforgerender.audio.AudioManifest.Choice;
import crforgerender.audio.AudioManifest.Event;
import crforgerender.audio.AudioManifest.MomentSound;
import crforgerender.audio.AudioManifest.Part;
import crforgerender.audio.AudioManifest.Row;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.crforge.presentation.AreaHitPassFrame;
import org.crforge.presentation.AttackFrame;
import org.crforge.presentation.CardPlayFrame;
import org.crforge.presentation.DashFrame;
import org.crforge.presentation.DeathCause;
import org.crforge.presentation.DeathFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.SideFrame;
import org.crforge.presentation.StatusFrame;
import org.crforge.presentation.StrikeFrame;
import org.crforge.presentation.TickFrame;

/**
 * Turns the ticks the host tells into cues: a pure function of the ticks and the manifest, with no
 * clock, no device and nothing shared. Each rule, its source and its game version are listed in
 * docs/provenance/audio.md; what no source establishes is left out and listed in docs/parity/audio.md.
 */
public final class CueRules {

  /** Milliseconds a battle tick covers. */
  public static final int TICK_MS = 50;

  /** The side whose view picks `player` over `enemy` sounds. The trace names no viewer. */
  static final int LISTENER_SIDE = 0;

  private static final long SEED = 0x63726167L;

  private static final int[] WARNINGS = {60, 30, 10, 9, 8, 7, 6, 5, 4, 3, 2, 1};

  private static final int[] MUSIC_TIMES = {180, 60, 30};

  private final AudioManifest manifest;

  private final Map<Integer, Track> tracks = new HashMap<>();

  /** Each side's last card played that was not a Mirror, as told: the card a Mirror repeats. */
  private final Map<Integer, String> lastCard = new HashMap<>();

  /** Sounds whose effect component starts later than the moment that fired it, by tick. */
  private final TreeMap<Integer, List<Due>> pending = new TreeMap<>();

  /** The columns of an area effect's row, each run from its first tick until it leaves. */
  private static final String[] AREA_MOMENTS = {"AEO.ScaledEffect", "AEO.LoopingEffect", "AEO.OneShotEffect"};

  /** A buff's columns held until it goes; its `Effect` plays once and is not held. */
  private static final String[] BUFF_LASTING = {
    "BUFF.PreContinuousEffect", "BUFF.ContinuousEffect", "BUFF.TopEffect"
  };

  /**
   * A sound still to come: once, or again every {@code repeatMs} from the moment's tick. A held
   * one belongs to its owner, an entity or one of its buffs, and plays only on a tick its owner is
   * told: the effect stops as its owner goes (docs/provenance/audio.md, audio-017 to audio-019).
   */
  private record Due(
      int startTick,
      int delayMs,
      int repeatMs,
      int count,
      String row,
      String moment,
      int side,
      int entity,
      String event,
      int ownerId,
      String ownerBuff) {

    int tick() {
      return startTick + Math.ceilDiv(delayMs + count * repeatMs, TICK_MS);
    }
  }

  private final int[] crowns = {-1, -1};

  private boolean told;

  /** The units whose SpawnEffect the picture holds on the tick being taken. */
  private HeldSpawns spawns = HeldSpawns.NONE;

  private boolean overtime;

  private boolean ended;

  private int secondsLeft;

  private int musicTime;

  /** What is known of an entity over the ticks it has lived. */
  private static final class Track {
    String name;
    EntityKind kind;
    int side;
    int attackTicks = -1;
    int attackTimerMs = -1;
    int runTicks = -1;
    boolean continuing;
    EntityState state;
    boolean charged;
    boolean dashing;
    /** The tick it was first told attacking, kept while it goes on attacking; -1 when it is not. */
    int attackingSince = -1;
    /** Whom its beam reaches, -1 for no beam, and the stage last sounded, 0 for none yet. */
    int beamVictim = -1;
    int beamStage;
    boolean died;
    List<String> buffs = List.of();
    final Map<String, Integer> buffSince = new HashMap<>();
    List<StatusFrame> statuses = List.of();
  }

  /** Rules over a manifest. */
  public CueRules(AudioManifest manifest) {
    this.manifest = manifest;
  }

  /**
   * Forgets everything: a new battle, or one told again from the tick shown, as after a step back.
   * The first tick told after it is what is already there, so it sounds no deploy, wind-up, shot,
   * impact, star, warning, overtime jingle or end horn: only the music for the state it shows.
   */
  public void reset() {
    tracks.clear();
    pending.clear();
    lastCard.clear();
    crowns[0] = -1;
    crowns[1] = -1;
    told = false;
    overtime = false;
    ended = false;
    secondsLeft = 0;
    musicTime = 0;
  }

  /** The cues of one tick, in an order that depends only on the tick. */
  public List<Cue> tick(TickFrame frame) {
    return tick(frame, List.of());
  }

  /**
   * As {@link #tick(TickFrame)}, with the interface's sounds the picture worked out for the tick,
   * each a global of the manifest, cued after the match's own in the order given; a name the
   * manifest has no global for sounds nothing.
   */
  public List<Cue> tick(TickFrame frame, List<UiSound> interfaceSounds) {
    return tick(frame, interfaceSounds, HeldSpawns.NONE);
  }

  /**
   * As {@link #tick(TickFrame, List)}, with the units whose SpawnEffect the picture holds to their
   * mark: a held unit sounds it on its release, not as it appears.
   */
  public List<Cue> tick(TickFrame frame, List<UiSound> interfaceSounds, HeldSpawns spawns) {
    this.spawns = spawns;
    List<Cue> cues = new ArrayList<>();
    List<Due> due = pending.remove(frame.tick());
    while (!pending.isEmpty() && pending.firstKey() < frame.tick()) {
      pending.pollFirstEntry();
    }
    List<EntityFrame> entities = new ArrayList<>(frame.entities());
    entities.sort(Comparator.comparingInt(EntityFrame::id));
    if (due != null) {
      Map<Integer, EntityFrame> told = new HashMap<>();
      for (EntityFrame entity : entities) {
        told.put(entity.id(), entity);
      }
      for (Due sound : due) {
        play(sound, told, cues);
      }
    }
    match(frame, cues);
    plays(frame, cues);
    if (told) {
      dashes(frame, entities, cues);
    }
    for (UiSound sound : interfaceSounds) {
      global(frame.tick(), sound.name(), sound.side(), Cue.Kind.SOUND, cues);
    }
    Set<Integer> dying = new HashSet<>();
    for (DeathFrame death : frame.deaths()) {
      dying.add(death.id());
    }
    Map<Integer, Track> alive = new HashMap<>();
    for (EntityFrame entity : entities) {
      Track track = tracks.get(entity.id());
      boolean first = track == null;
      if (first) {
        track = new Track();
        track.name = entity.name();
        track.kind = entity.kind();
        track.side = entity.side();
      }
      alive.put(entity.id(), track);
      unit(frame.tick(), entity, track, first, cues);
      if (first && told && entity.kind() == EntityKind.AREA_EFFECT) {
        for (String moment : AREA_MOMENTS) {
          held(frame.tick(), entity.name(), moment, entity.side(), entity.id(), null, cues);
        }
      }
      continuous(frame.tick(), entity, track, cues);
      buffMoments(frame.tick(), entity, track, dying.contains(entity.id()), cues);
      buffs(frame.tick(), entity, track, cues);
      if (first && told && entity.kind() == EntityKind.PROJECTILE) {
        launch(frame.tick(), entity, entities, cues);
      }
    }
    areaHits(frame, alive, cues);
    if (told) {
      impacts(frame.tick(), alive, cues);
    }
    strikes(frame, alive, cues);
    beams(frame.tick(), entities, alive, cues);
    deaths(frame, alive, cues);
    if (told) {
      limits(frame.tick(), alive, cues);
    }
    tracks.clear();
    tracks.putAll(alive);
    told = true;
    return cues;
  }

  /**
   * Each area effect's hit pass the API tells (fork API 1.5, `TickFrame.areaHitPasses`), in its order:
   * the area row's `HitEffect`, which 16.402.20's area update plays on the area's own graphics once per
   * pass, hit or not (audio-037). The pass carries the row's name; its side is the area's as told this
   * tick, else as told the tick before, as an area whose life ends with its pass may be gone. A pass of
   * an area never told sounds nothing.
   */
  private void areaHits(TickFrame frame, Map<Integer, Track> alive, List<Cue> cues) {
    for (AreaHitPassFrame pass : frame.areaHitPasses()) {
      Track track = alive.containsKey(pass.id()) ? alive.get(pass.id()) : tracks.get(pass.id());
      if (track != null) {
        sounds(frame.tick(), pass.name(), "AEO.HitEffect", track.side, pass.id(), cues);
      }
    }
  }

  /**
   * Each card play the API tells, in its order: the played spell row's `CastSound`, then its
   * `Effect`, on the play's tick (audio-030). In 16.402.20 the logic's play routine calls the battle
   * graphics' play handler, which plays the row's `CastSound`, and then spawns the row's `Effect` at
   * the placed point with no owner. The row is the card's in the form played, as the client's
   * resolver picks it.
   *
   * <p>A Mirror's play (audio-036) is the play of the card it repeats, its side's last card played
   * that was not a Mirror, in the form the API tells, as the effects plugin resolves it (`CardPlays`):
   * that row's `CastSound` and `Effect`. Then the Mirror's own row's `Effect`, which 16.402.20's play
   * caller spawns after the play; nothing plays the Mirror row's `CastSound`. With no card told before
   * it, only the Mirror's `Effect` sounds.
   */
  private void plays(TickFrame frame, List<Cue> cues) {
    for (CardPlayFrame play : frame.plays()) {
      boolean mirror = manifest.mirror(play.card());
      String card = mirror ? lastCard.get(play.side()) : play.card();
      if (!mirror) {
        lastCard.put(play.side(), card);
      }
      String row = card == null ? null : manifest.playRow(card, play.form().name());
      if (row != null) {
        sounds(frame.tick(), row, "SPELL.CastSound", play.side(), -1, cues);
        sounds(frame.tick(), row, "SPELL.Effect", play.side(), -1, cues);
      }
      if (mirror) {
        sounds(frame.tick(), play.card(), "SPELL.Effect", play.side(), -1, cues);
      }
    }
  }

  /**
   * Each dash moment the API tells, in its order (audio-032): a wind-up's start sounds the row's
   * `DashStartEffect`, as 16.402.20's targeting update plays it on loading the wind-up timer from a
   * timer at or under 0; a landing sounds its `LandingEffect`, as the movement update's dashing
   * branch plays it with the landing's damage. A dash's start sounds nothing. The row is the
   * entity's as told this tick, or last tick if it is not told now.
   */
  private void dashes(TickFrame frame, List<EntityFrame> entities, List<Cue> cues) {
    for (DashFrame dash : frame.dashes()) {
      String moment =
          switch (dash.moment()) {
            case WINDUP_STARTED -> "DashStartEffect";
            case LANDED -> "LandingEffect";
            case STARTED -> null;
          };
      if (moment == null) {
        continue;
      }
      String name = null;
      int side = -1;
      for (EntityFrame entity : entities) {
        if (entity.id() == dash.id()) {
          name = entity.name();
          side = entity.side();
          break;
        }
      }
      if (name == null && tracks.containsKey(dash.id())) {
        name = tracks.get(dash.id()).name;
        side = tracks.get(dash.id()).side;
      }
      if (name != null) {
        sounds(frame.tick(), name, moment, side, dash.id(), cues);
      }
    }
  }

  /**
   * `ProjectileEffect` as a projectile first appears: the client fires it in the attack's fire
   * routine as the projectile is made (W-05 G6, closed on 16.402.20). The API does not tell whose
   * projectile it is, so the row is the nearest of its side's entities whose row fires this
   * projectile, attackers first: only the row picks the sound.
   */
  private void launch(int tick, EntityFrame projectile, List<EntityFrame> entities, List<Cue> cues) {
    EntityFrame source = null;
    long best = Long.MAX_VALUE;
    for (EntityFrame entity : entities) {
      Row row = manifest.row(entity.name());
      if (entity.side() != projectile.side()
          || entity.kind() == EntityKind.PROJECTILE
          || row == null
          || !projectile.name().equals(row.projectile())) {
        continue;
      }
      long dx = entity.x() - projectile.x();
      long dy = entity.y() - projectile.y();
      long rank = dx * dx + dy * dy + (entity.state() == EntityState.ATTACKING ? 0 : 1L << 50);
      if (rank < best) {
        best = rank;
        source = entity;
      }
    }
    if (source != null) {
      sounds(tick, source.name(), "ProjectileEffect", source.side(), source.id(), cues);
    }
  }

  /** A projectile's impact sound as it leaves, in id order (W-05 G6, closed on 16.402.20). */
  private void impacts(int tick, Map<Integer, Track> alive, List<Cue> cues) {
    List<Integer> gone = new ArrayList<>();
    for (Map.Entry<Integer, Track> entry : tracks.entrySet()) {
      if (entry.getValue().kind == EntityKind.PROJECTILE && !alive.containsKey(entry.getKey())) {
        gone.add(entry.getKey());
      }
    }
    gone.sort(null);
    for (int id : gone) {
      Track track = tracks.get(id);
      sounds(tick, track.name, "ProjectileImpact", track.side, id, cues);
    }
  }

  /**
   * The attacker's `DamageEffect` on each hit the API tells, or `DamageEffectSpecial` for a special
   * hit where the row has one: the client's damage packet (W-05 G6, closed on 16.402.20). The draw
   * takes the victim, so that an area hit's victims each choose.
   */
  private void strikes(TickFrame frame, Map<Integer, Track> alive, List<Cue> cues) {
    for (StrikeFrame strike : frame.strikes()) {
      Track attacker = alive.get(strike.attackerId());
      if (attacker == null) {
        attacker = tracks.get(strike.attackerId());
      }
      if (attacker == null) {
        continue;
      }
      String moment = "DamageEffect";
      int view = attacker.side == LISTENER_SIDE ? 0 : 1;
      if (strike.special() && !manifest.moment(attacker.name, "DamageEffectSpecial", view).isEmpty()) {
        moment = "DamageEffectSpecial";
      }
      sounds(frame.tick(), attacker.name, moment, attacker.side, strike.victimId(), cues);
      if (manifest.beamTimesMs(attacker.name) != null && attacker.beamVictim != strike.victimId()) {
        attacker.beamVictim = strike.victimId();
        attacker.beamStage = 0;
      }
    }
  }

  /**
   * Each lasting beam's stage sounds (audio-beams): a row with a `TargettedDamageEffect1` holds a beam
   * from its first strike on a victim until it stops attacking, either leaves or it strikes another,
   * and plays the stage effect its attack timer has reached, switching as the stage does, as the
   * effects plugin draws it (docs/parity/effects.md, beam-stages). Each stage's effect sounds as it
   * starts, held by the attacker. The stage effects are `Loop` effects without `ForcedLength`, so each
   * sound starts once; their data sets no `KillLoopingSoundsOnEnd`, so 16.402.20's effect run stop
   * releases none of them as the next stage starts (docs/findings/audio-bake.md).
   */
  private void beams(int tick, List<EntityFrame> entities, Map<Integer, Track> alive, List<Cue> cues) {
    Map<Integer, EntityFrame> now = new HashMap<>();
    for (EntityFrame entity : entities) {
      now.put(entity.id(), entity);
    }
    for (EntityFrame attacker : entities) {
      Track track = alive.get(attacker.id());
      if (attacker.state() == EntityState.ATTACKING) {
        track.attackingSince = track.attackingSince < 0 ? tick : track.attackingSince;
      } else {
        track.attackingSince = -1;
      }
      if (track.beamVictim < 0) {
        continue;
      }
      int[] times = manifest.beamTimesMs(attacker.name());
      if (times == null || track.attackingSince < 0 || !now.containsKey(track.beamVictim)) {
        track.beamVictim = -1;
        track.beamStage = 0;
        continue;
      }
      int stage = stage(times, attackTimerMs(attacker, track, tick));
      if (stage != track.beamStage) {
        track.beamStage = stage;
        held(tick, attacker.name(), "TargettedDamageEffect" + stage, attacker.side(), attacker.id(), null, cues);
      }
    }
  }

  /**
   * An attacker's attack timer: the battle's own, told on its frame; else, for a frame built without
   * attack timing, derived from the tick it began attacking with the load time credited, as the
   * effects plugin derives it.
   */
  private int attackTimerMs(EntityFrame attacker, Track track, int tick) {
    if (attacker.attack().hitSpeedMs() > 0) {
      return attacker.attack().timerMs();
    }
    Row row = manifest.row(attacker.name());
    int load = row == null ? 0 : row.loadTimeMs();
    return load + (tick - track.attackingSince + 1) * TICK_MS;
  }

  /**
   * The stage an attack timer has reached: the battle's window walk, each stage's
   * `VariableDamageTime` taken off the timer in turn, the third holding (crforge
   * AttackSequence.windowAt), as the effects plugin's.
   */
  static int stage(int[] times, int timerMs) {
    if (times[0] <= 0) {
      return 1;
    }
    int left = timerMs - times[0];
    if (left < 0) {
      return 1;
    }
    return left - times[1] < 0 ? 2 : 3;
  }

  /**
   * `DeathEffect` on each death the API tells (W-05 G6, closed on 16.402.20), or the first held
   * buff's `DeathEffectOverride` where one has it: the client's accessor takes a buff's value before
   * the row's (audio-020). The buffs are those last told on the dying entity. A kamikaze's end, a
   * death told with cause KAMIKAZE of a `Kamikaze` row, sounds its `KamikazeEffect` instead and no
   * death effect: the 16.402.20 fire routine hands that effect over and marks the object, and the
   * death effect getter then returns nothing, before any buff's override (audio-024).
   */
  private void deaths(TickFrame frame, Map<Integer, Track> alive, List<Cue> cues) {
    for (DeathFrame death : frame.deaths()) {
      Track dying = alive.containsKey(death.id()) ? alive.get(death.id()) : tracks.get(death.id());
      if (dying != null) {
        dying.died = true;
      }
      if (death.cause() == DeathCause.KAMIKAZE && manifest.kamikaze(death.name())) {
        sounds(frame.tick(), death.name(), "KamikazeEffect", death.side(), death.id(), cues);
        continue;
      }
      Track track = alive.get(death.id());
      if (track == null) {
        track = tracks.get(death.id());
      }
      String buff = null;
      if (track != null) {
        for (String held : track.buffs) {
          if (manifest.overridesDeath(held)) {
            buff = held;
            break;
          }
        }
      }
      if (buff != null) {
        sounds(frame.tick(), buff, "BUFF.DeathEffectOverride", death.side(), death.id(), cues);
      } else {
        sounds(frame.tick(), death.name(), "DeathEffect", death.side(), death.id(), cues);
      }
    }
  }

  /**
   * `DestroyAtLimitEffect` as a unit leaves without a death told: the 16.402.20 spawn routine, once
   * a `DestroyAtLimit` row has spawned its `SpawnLimit`, marks the object to go and spawns that
   * effect at it (audio-025). The API tells a spawner's leaving at its limit as no death, so a row
   * the bake keeps the moment for, gone with no death told, is taken as that leave. In id order.
   */
  private void limits(int tick, Map<Integer, Track> alive, List<Cue> cues) {
    List<Integer> gone = new ArrayList<>();
    for (Map.Entry<Integer, Track> entry : tracks.entrySet()) {
      if (!alive.containsKey(entry.getKey()) && !entry.getValue().died) {
        gone.add(entry.getKey());
      }
    }
    gone.sort(null);
    for (int id : gone) {
      Track track = tracks.get(id);
      sounds(tick, track.name, "DestroyAtLimitEffect", track.side, id, cues);
    }
  }

  /**
   * A unit's `ContinuousEffect`, from its first tick out of deploying until it leaves, as the
   * 16.402.20 character graphics routine spawns it with the unit as owner (audio-018). On the first
   * tick told it is already running, so it sounds nothing then.
   */
  private void continuous(int tick, EntityFrame entity, Track track, List<Cue> cues) {
    if (track.continuing || entity.deploying()) {
      return;
    }
    if (entity.kind() != EntityKind.TROOP && entity.kind() != EntityKind.BUILDING) {
      return;
    }
    track.continuing = true;
    if (told) {
      held(tick, entity.name(), "ContinuousEffect", entity.side(), entity.id(), null, cues);
    }
  }

  /**
   * The buffs told on an entity: as one appears, its `Effect` once and its held columns until it
   * goes, as the 16.402.20 buff graphics object plays them (audio-019). Two of one name are one.
   * Those already on at the first tick told sound nothing.
   */
  private void buffs(int tick, EntityFrame entity, Track track, List<Cue> cues) {
    List<String> now = new ArrayList<>();
    for (StatusFrame status : entity.statuses()) {
      if (!now.contains(status.name())) {
        now.add(status.name());
      }
    }
    if (told) {
      for (String buff : now) {
        if (track.buffs.contains(buff)) {
          continue;
        }
        track.buffSince.put(buff, tick);
        sounds(tick, buff, "BUFF.Effect", entity.side(), entity.id(), cues);
        for (String moment : BUFF_LASTING) {
          held(tick, buff, moment, entity.side(), entity.id(), buff, cues);
        }
      }
    }
    track.buffSince.keySet().retainAll(now);
    track.buffs = List.copyOf(now);
  }

  /**
   * A buff's logic moments (audio-028), as the effects plugin draws them (`buff-hit-effect`,
   * `buff-remove-effect`; docs/findings/effects.md, "A buff's moments"), read in 16.402.20's logic
   * buff: its `HitEffect` on each hit of its damage over time, and its `RemoveEffect` as an instance
   * is removed, unless the carrier's death is told this tick. The API tells neither: a hit is derived
   * from an instance's time, and a removal is an instance told last tick and not now, once per
   * instance. An instance last told with one visit left, gone now, hits as it goes. Neither sounds on
   * the first tick told.
   */
  private void buffMoments(int tick, EntityFrame entity, Track track, boolean dying, List<Cue> cues) {
    List<StatusFrame> before = track.statuses;
    track.statuses = entity.statuses();
    if (!told) {
      return;
    }
    Map<String, Integer> gone = new TreeMap<>();
    for (StatusFrame status : before) {
      gone.merge(status.name(), 1, Integer::sum);
    }
    for (StatusFrame status : entity.statuses()) {
      gone.merge(status.name(), -1, Integer::sum);
      if (hitDue(manifest.buffHit(status.name()), entity.kind(), status, 0)) {
        sounds(tick, status.name(), "BUFF.HitEffect", entity.side(), entity.id(), cues);
      }
    }
    if (dying) {
      return;
    }
    for (Map.Entry<String, Integer> name : gone.entrySet()) {
      if (name.getValue() <= 0) {
        continue;
      }
      BuffHit hit = manifest.buffHit(name.getKey());
      int spent = 0;
      for (StatusFrame last : before) {
        if (last.name().equals(name.getKey())
            && last.remainingMs() > 0
            && last.remainingMs() <= TICK_MS
            && hitDue(hit, entity.kind(), last, 1)) {
          spent++;
        }
      }
      for (int i = 0; i < Math.min(spent, name.getValue()); i++) {
        sounds(tick, name.getKey(), "BUFF.HitEffect", entity.side(), entity.id(), cues);
      }
      for (int i = 0; i < name.getValue(); i++) {
        sounds(tick, name.getKey(), "BUFF.RemoveEffect", entity.side(), entity.id(), cues);
      }
    }
  }

  /**
   * Whether a buff instance hits on the visit {@code ahead} visits after the one told, by 16.402.20's
   * buff tick, the effects plugin's rule: the visits are the instance's whole time less its time
   * left over 50 ms, and a hit comes each `HitFrequency` over 50 visits, or on the first visit alone
   * for a negative one, for a row with damage. A row whose hits follow their source, or an instance
   * that never runs out, is not timed and sounds no hit.
   */
  static boolean hitDue(BuffHit hit, EntityKind kind, StatusFrame status, int ahead) {
    if (hit == null || hit.tickFromSource() != 0 || status.totalMs() < 0) {
      return false;
    }
    boolean damage = hit.damagePerSecond() > 0 || (kind == EntityKind.TOWER && hit.towerDamagePerHit() > 0);
    int visit = (status.totalMs() - status.remainingMs()) / TICK_MS + ahead;
    if (!damage || visit < 1 || hit.frequency() == 0) {
      return false;
    }
    if (hit.frequency() < 0) {
      return visit == 1;
    }
    return visit % Math.max(hit.frequency() / TICK_MS, 1) == 0;
  }

  private void match(TickFrame frame, List<Cue> cues) {
    int tick = frame.tick();
    for (SideFrame side : frame.sides()) {
      if (side.side() < 0 || side.side() > 1) {
        continue;
      }
      if (crowns[side.side()] >= 0) {
        for (int i = crowns[side.side()]; i < side.crowns(); i++) {
          String star = side.side() == LISTENER_SIDE ? "star:player" : "star:enemy";
          global(tick, star, side.side(), Cue.Kind.SOUND, cues);
        }
      }
      crowns[side.side()] = side.crowns();
    }
    if (frame.ended() && !ended) {
      ended = true;
      if (told) {
        global(tick, "end_horn", -1, Cue.Kind.SOUND, cues);
      }
      cues.add(new Cue(tick, Cue.Kind.MUSIC_STOP, "music_stop", -1, -1, "-", false, List.of()));
    }
    if (ended || frame.elixirRate() == 0) {
      return;
    }
    if (frame.overtime() && !overtime) {
      overtime = true;
      if (told) {
        global(tick, "extra_time", -1, Cue.Kind.SOUND, cues);
      }
      global(tick, "music:extra_time", -1, Cue.Kind.MUSIC, cues);
    }
    int seconds = Math.ceilDiv(frame.sectionLeftMs(), 1000);
    if (told) {
      for (int warning : WARNINGS) {
        if (secondsLeft > warning && seconds <= warning) {
          global(tick, "warn:" + warning, -1, Cue.Kind.SOUND, cues);
        }
      }
    }
    secondsLeft = seconds;
    if (frame.section() == 0 && !frame.overtime()) {
      int wanted = 0;
      for (int time : MUSIC_TIMES) {
        if (seconds <= time) {
          wanted = time;
        }
      }
      if (wanted != 0 && wanted != musicTime) {
        musicTime = wanted;
        global(tick, "music:" + wanted, -1, Cue.Kind.MUSIC, cues);
      }
    }
  }

  private void unit(int tick, EntityFrame entity, Track track, boolean first, List<Cue> cues) {
    Row row = manifest.row(entity.name());
    if (row == null) {
      return;
    }
    if (first && told && (entity.kind() == EntityKind.TROOP || entity.kind() == EntityKind.BUILDING)
        && !spawns.held().contains(entity.id())) {
      moment(tick, entity, "SpawnEffect", cues);
    }
    // A unit whose drop was held to its mark spawns its SpawnEffect with the drop (16.402.20's
    // character graphics update; docs/findings/deploy.md).
    if (!first && spawns.released().contains(entity.id())) {
      moment(tick, entity, "SpawnEffect", cues);
    }
    // `LandingEffect` as a unit leaves logic state 5, JUMPING: the 16.402.20 state setter plays it
    // through the unit's graphics then (audio-026).
    if (!first && track.state == EntityState.JUMPING && entity.state() != EntityState.JUMPING) {
      moment(tick, entity, "LandingEffect", cues);
    }
    track.state = entity.state();
    // `ChargeEffect` as the unit's charge shows: the 16.402.20 graphics update plays it once as it
    // takes the charge's slot, a MOVING unit whose charge is complete, from another (audio-032): a new
    // unit's graphics start in no slot, so one made charging sounds too. The bake keeps the moment
    // only for a row with a charge clip, the slot's condition.
    boolean charged = entity.state() == EntityState.MOVING && entity.chargeProgress() >= EntityFrame.CHARGE_COMPLETE;
    if (charged && !track.charged && told) {
      moment(tick, entity, "ChargeEffect", cues);
    }
    track.charged = charged;
    // `DashEffect` as the unit is first shown dashing: 16.402.20's character graphics update spawns it
    // while the logic state is 3 (DASHING) and stops it as the state is not, for a row that is not a
    // building (docs/findings/dash-leap.md). Held by the unit: a sound due after it has gone does not
    // play. Whether stopping the effect cuts a sound still playing was not read.
    boolean dashing = entity.state() == EntityState.DASHING && entity.kind() == EntityKind.TROOP;
    if (dashing && !track.dashing && told) {
      held(tick, entity.name(), "DashEffect", entity.side(), entity.id(), null, cues);
    }
    track.dashing = dashing;
    if (entity.state() == EntityState.ATTACKING) {
      track.attackTicks++;
      if (windUp(
              row,
              track,
              entity,
              manifest.visualHitSpeedMs(entity.name()),
              manifest.attackModeSet(entity.name()))
          && told) {
        moment(tick, entity, "AttackStartEffect", cues);
      }
    } else {
      track.attackTicks = -1;
      // The battle's timer is followed on every tick, so a retarget it keeps the timer through is
      // no new attack; a derived one starts again.
      track.attackTimerMs = entity.attack().hitSpeedMs() > 0 ? entity.attack().timerMs() : -1;
    }
    // While the battle's dash wind-up timer runs the client shows the run variant or idle, not the
    // run, so no footsteps sound (docs/findings/dash-leap.md); the timer is told (fork PR #23).
    boolean windingUp = entity.state() == EntityState.MOVING && entity.dashTimers().windupMs() > 0;
    if (!windingUp && isRunning(entity.state(), manifest.ingamePathfindVisible(entity.name()))) {
      track.runTicks++;
      if (!row.loopMove()) {
        int steps = footsteps(row, track.runTicks);
        for (int i = 0; i < steps; i++) {
          moment(tick, entity, "MoveEffect", cues);
        }
      }
    } else {
      track.runTicks = -1;
    }
  }

  /**
   * Whether a state shows the run, whose clip's labels sound the footsteps: client 16.402.20 takes
   * the run's slot in MOVING, and in INGAME_PATHFIND only for a row with IngamePathfindVisible;
   * SPAWN_PATHFIND and ROUTE_FOLLOWING_ALTERNATE show idle (docs/findings/state-clips.md).
   */
  static boolean isRunning(EntityState state, boolean ingamePathfindVisible) {
    return state == EntityState.MOVING || state == EntityState.INGAME_PATHFIND && ingamePathfindVisible;
  }

  /**
   * Whether a wind-up starts on this tick: W-05's `t >= P - u`, once a cycle, where the timer enters
   * that stretch from the tick before, or on the entity's first tick told if it is already in it.
   * The timer and the period are the battle's own, told on the entity's frame after the tick
   * (docs/parity/README.md, attack-timer), so the stretch follows a retarget and a speed buff as the
   * battle's hits do. Only a frame built without attack timing has the timer derived, from the
   * state's start with the load time credited and the tick's step taken, as the battle does for an
   * attack that starts afresh, and winds up on an attack's first tick if it is in the stretch.
   */
  static boolean windUp(Row row, Track track, EntityFrame entity, int visualHitSpeedMs, boolean modeSet) {
    int previous = track.attackTimerMs;
    track.attackTimerMs = -1;
    AttackFrame attack = entity.attack();
    boolean toldTimer = attack.hitSpeedMs() > 0;
    int period = toldTimer ? attack.hitSpeedMs() : row.hitSpeedMs();
    if (row.attackFrames() <= 0 || period <= 0 || row.attackFps() <= 0) {
      return false;
    }
    int timer = toldTimer ? attack.timerMs() : row.loadTimeMs() + (track.attackTicks + 1) * TICK_MS;
    track.attackTimerMs = timer;
    // A first-step VisualHitSpeed times the clip, and so its wind-up flag, on it: in a mode other than
    // None the clip runs linearly and never raises the flag, except for the row named
    // InfernoDragon_EV1, whose schedule raises it in its first cycle only (16.402.20's frame
    // routine; docs/findings/attack-clips.md, attack-clips-009).
    if (visualHitSpeedMs > 0) {
      period = visualHitSpeedMs;
      if (modeSet) {
        if (!row.name().equals(SCHEDULED_BY_NAME) || timer >= period) {
          return false;
        }
      }
    }
    int start = period - lead(row, period);
    if (timer % period < start) {
      return false;
    }
    return previous < 0 || previous % period < start || previous / period != timer / period;
  }

  /** The row the client's frame routine names: it keeps the schedule with a VisualHitSpeed. */
  static final String SCHEDULED_BY_NAME = "InfernoDragon_EV1";

  /** W-05's `u` at the row's hit speed. */
  static int lead(Row row) {
    return lead(row, row.hitSpeedMs());
  }

  /** W-05's `u`: the time from the clip's start to its action frame, the clip squeezed into P. */
  static int lead(Row row, int periodMs) {
    int duration = row.attackFrames() * 1000 / row.attackFps();
    int window = Math.min(periodMs, duration);
    return Math.max(1, window * row.attackLabel() / row.attackFrames());
  }

  /** How many footstep labels the run clip passes on this tick, at the clip's own rate. */
  static int footsteps(Row row, int runTicks) {
    if (row.runFrames() <= 0 || row.runFps() <= 0 || runTicks <= 0) {
      return 0;
    }
    long from = position(row, runTicks - 1);
    long to = position(row, runTicks);
    int steps = 0;
    for (long frame = from + 1; frame <= to; frame++) {
      int inClip = (int) (frame % row.runFrames());
      if (inClip == row.runLabel1() || inClip == row.runLabel2()) {
        steps++;
      }
    }
    return steps;
  }

  private static long position(Row row, int ticks) {
    return (long) ticks * TICK_MS * row.runFps() / 1000;
  }

  private void moment(int tick, EntityFrame entity, String moment, List<Cue> cues) {
    sounds(tick, entity.name(), moment, entity.side(), entity.id(), cues);
  }

  /** A moment's sounds, each once: they belong to no owner, as a death's outlive the dead. */
  private void sounds(int tick, String row, String moment, int side, int entity, List<Cue> cues) {
    schedule(tick, row, moment, side, entity, -1, null, cues);
  }

  /** A moment's sounds held by an entity, or by one of its buffs: none plays once it has gone. */
  private void held(int tick, String row, String moment, int side, int entity, String buff, List<Cue> cues) {
    schedule(tick, row, moment, side, entity, entity, buff, cues);
  }

  private void schedule(
      int tick, String row, String moment, int side, int entity, int ownerId, String ownerBuff, List<Cue> cues) {
    int view = side == LISTENER_SIDE ? 0 : 1;
    for (MomentSound sound : manifest.moment(row, moment, view)) {
      int repeat = ownerId < 0 ? 0 : sound.repeatMs();
      Due due =
          new Due(tick, sound.delayMs(), repeat, 0, row, moment, side, entity, sound.event(), ownerId, ownerBuff);
      if (due.tick() == tick) {
        emit(due, cues);
      } else {
        pending.computeIfAbsent(due.tick(), k -> new ArrayList<>()).add(due);
      }
    }
  }

  /** A sound come due: played if it has no owner or its owner is told, then put back if it repeats. */
  private void play(Due due, Map<Integer, EntityFrame> told, List<Cue> cues) {
    if (due.ownerId() >= 0) {
      EntityFrame owner = told.get(due.ownerId());
      if (owner == null || (due.ownerBuff() != null && !holds(owner, due.ownerBuff()))) {
        return;
      }
      if (due.ownerBuff() != null) {
        Track track = tracks.get(due.ownerId());
        if (track == null || !Integer.valueOf(due.startTick()).equals(track.buffSince.get(due.ownerBuff()))) {
          return;
        }
      }
    }
    emit(due, cues);
  }

  private void emit(Due due, List<Cue> cues) {
    int at = due.tick();
    Cue cue = cue(at, Cue.Kind.SOUND, due.moment() + ":" + due.row(), due.entity(), due.side(), due.event());
    if (cue != null) {
      cues.add(cue);
    }
    if (due.repeatMs() > 0) {
      Due next =
          new Due(
              due.startTick(),
              due.delayMs(),
              due.repeatMs(),
              due.count() + 1,
              due.row(),
              due.moment(),
              due.side(),
              due.entity(),
              due.event(),
              due.ownerId(),
              due.ownerBuff());
      if (next.tick() == at) {
        emit(next, cues);
      } else {
        pending.computeIfAbsent(next.tick(), k -> new ArrayList<>()).add(next);
      }
    }
  }

  private static boolean holds(EntityFrame entity, String buff) {
    for (StatusFrame status : entity.statuses()) {
      if (status.name().equals(buff)) {
        return true;
      }
    }
    return false;
  }

  /**
   * The cues of interface sounds the viewer's input asked for between ticks, such as a hand card's
   * select sound: each a global of the manifest, cued on the tick shown, in the order given; a name
   * the manifest has no global for sounds nothing. They leave the ticks' own cues as they were.
   *
   * @param tick the tick shown
   * @param interfaceSounds the sounds
   */
  public List<Cue> input(int tick, List<UiSound> interfaceSounds) {
    List<Cue> cues = new ArrayList<>();
    for (UiSound sound : interfaceSounds) {
      global(tick, sound.name(), sound.side(), Cue.Kind.SOUND, cues);
    }
    return cues;
  }

  private void global(int tick, String name, int side, Cue.Kind kind, List<Cue> cues) {
    String event = manifest.global(name);
    if (event == null) {
      return;
    }
    Cue cue = cue(tick, kind, name, -1, side, event);
    if (cue != null) {
      cues.add(cue);
    }
  }

  private Cue cue(int tick, Cue.Kind kind, String source, int entity, int side, String key) {
    Event event = manifest.event(key);
    if (event == null) {
      return null;
    }
    List<Cue.Placed> parts = new ArrayList<>();
    int index = 0;
    for (Part part : event.parts()) {
      Choice choice = pick(part.choices(), draw(tick, entity, key, index));
      parts.add(
          new Cue.Placed(
              part.start(),
              part.length(),
              choice.file(),
              choice.gainDb() + part.busDb(),
              choice.semitones(),
              choice.channels(),
              choice.rate(),
              choice.frames()));
      index++;
    }
    return new Cue(tick, kind, source, entity, side, key, event.loops(), List.copyOf(parts));
  }

  /**
   * A value in [0, 1) that depends on what the choice is for and nothing else, so that it needs no
   * order of calls: the same tick, entity and event always choose the same sample.
   */
  static double draw(int tick, int entity, String key, int part) {
    long mixed = SEED;
    mixed = mix(mixed ^ tick);
    mixed = mix(mixed ^ entity);
    mixed = mix(mixed ^ key.hashCode());
    mixed = mix(mixed ^ part);
    return (mixed >>> 11) * 0x1.0p-53;
  }

  private static long mix(long value) {
    long z = value + 0x9E3779B97F4A7C15L;
    z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
    z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
    return z ^ (z >>> 31);
  }

  /** The weighted choice a draw falls on. */
  static Choice pick(List<Choice> choices, double draw) {
    double total = 0;
    for (Choice choice : choices) {
      total += choice.weight();
    }
    double at = draw * total;
    for (Choice choice : choices) {
      at -= choice.weight();
      if (at < 0) {
        return choice;
      }
    }
    return choices.get(choices.size() - 1);
  }
}
