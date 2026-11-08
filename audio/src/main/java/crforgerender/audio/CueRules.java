package crforgerender.audio;

import crforgerender.audio.AudioManifest.Choice;
import crforgerender.audio.AudioManifest.Event;
import crforgerender.audio.AudioManifest.MomentSound;
import crforgerender.audio.AudioManifest.Part;
import crforgerender.audio.AudioManifest.Row;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.crforge.presentation.DeathFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.SideFrame;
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

  /** Sounds whose effect component starts later than the moment that fired it, by tick. */
  private final TreeMap<Integer, List<Cue>> pending = new TreeMap<>();

  private final int[] crowns = {-1, -1};

  private boolean told;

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
    int lastWindUpCycle = -1;
    int runTicks = -1;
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
    List<Cue> cues = new ArrayList<>();
    List<Cue> due = pending.remove(frame.tick());
    while (!pending.isEmpty() && pending.firstKey() < frame.tick()) {
      pending.pollFirstEntry();
    }
    if (due != null) {
      cues.addAll(due);
    }
    match(frame, cues);
    List<EntityFrame> entities = new ArrayList<>(frame.entities());
    entities.sort(Comparator.comparingInt(EntityFrame::id));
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
      if (first && told && entity.kind() == EntityKind.PROJECTILE) {
        launch(frame.tick(), entity, entities, cues);
      }
    }
    if (told) {
      impacts(frame.tick(), alive, cues);
    }
    strikes(frame, alive, cues);
    deaths(frame, cues);
    tracks.clear();
    tracks.putAll(alive);
    told = true;
    return cues;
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
    }
  }

  /** `DeathEffect` on each death the API tells, whatever its cause (W-05 G6, closed on 16.402.20). */
  private void deaths(TickFrame frame, List<Cue> cues) {
    for (DeathFrame death : frame.deaths()) {
      sounds(frame.tick(), death.name(), "DeathEffect", death.side(), death.id(), cues);
    }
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
    if (first && told && (entity.kind() == EntityKind.TROOP || entity.kind() == EntityKind.BUILDING)) {
      moment(tick, entity, "SpawnEffect", cues);
    }
    if (entity.state() == EntityState.ATTACKING) {
      track.attackTicks++;
      if (windUp(row, track) && told) {
        moment(tick, entity, "AttackStartEffect", cues);
      }
    } else {
      track.attackTicks = -1;
      track.lastWindUpCycle = -1;
    }
    if (isRunning(entity.state())) {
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

  private static boolean isRunning(EntityState state) {
    return switch (state) {
      case MOVING, SPAWN_PATHFIND, INGAME_PATHFIND, ROUTE_FOLLOWING_ALTERNATE -> true;
      default -> false;
    };
  }

  /**
   * Whether a wind-up starts on this tick: W-05's `t >= P - u`, once a cycle. The timer is derived
   * from the state's start with the load time credited, since the API tells no timer.
   */
  static boolean windUp(Row row, Track track) {
    if (row.attackFrames() <= 0 || row.hitSpeedMs() <= 0 || row.attackFps() <= 0) {
      return false;
    }
    int timer = row.loadTimeMs() + track.attackTicks * TICK_MS;
    int period = row.hitSpeedMs();
    int cycle = timer / period;
    if (cycle == track.lastWindUpCycle || timer % period < period - lead(row)) {
      return false;
    }
    track.lastWindUpCycle = cycle;
    return true;
  }

  /** W-05's `u`: the time from the clip's start to its action frame, the clip squeezed into P. */
  static int lead(Row row) {
    int duration = row.attackFrames() * 1000 / row.attackFps();
    int window = Math.min(row.hitSpeedMs(), duration);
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

  private void sounds(int tick, String row, String moment, int side, int entity, List<Cue> cues) {
    int view = side == LISTENER_SIDE ? 0 : 1;
    for (MomentSound sound : manifest.moment(row, moment, view)) {
      int at = tick + Math.ceilDiv(sound.delayMs(), TICK_MS);
      Cue cue = cue(at, Cue.Kind.SOUND, moment + ":" + row, entity, side, sound.event());
      if (cue == null) {
        continue;
      }
      if (at == tick) {
        cues.add(cue);
      } else {
        pending.computeIfAbsent(at, k -> new ArrayList<>()).add(cue);
      }
    }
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
              choice.gainDb(),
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
