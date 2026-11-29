package crforgerender;

import crforgerender.audio.UiSound;
import crforgerender.effects.EffectTable;
import crforgerender.effects.MakerClips;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.crforge.presentation.CardPlayFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.TickFrame;

/**
 * The deploy timer the client shows where a troop card is played (docs/findings/deploy.md): its play
 * handler makes a {@code troopDeployTimer_player} or {@code _enemy} clip at the play's point, which
 * runs its frames up to its {@code end} label over the summoned row's DeployTime, then the rest at its
 * own rate, and goes.
 *
 * <p>The API tells each play with its side, card and form and its placed point (CardPlayFrame), so a
 * timer stands at the point the battle put the play down, for a card of any number of units.
 *
 * <p>Every play that makes a timer sounds it: a tick as it starts and again each quarter of the
 * deploy time after the last, and a ding as the deploy time is reached, the player's sounds for the
 * own side's handler and the enemy's for the other's (16.402.20's timer update; docs/parity/audio.md, audio-deploy-timer). The own side for the
 * sounds is the audio's fixed listener, side 0, not the view, so that the sound depends on the trace
 * alone (audio-listener-side).
 *
 * <p>16.402.20's batch maker makes the same timer at a unit it makes of a row with no hit points (the
 * bombs and bottles), over the deploy time its maker hands it ({@link MakerClips#timerMs}); its clip and
 * sounds by the unit's side as a play's by the play's.
 */
final class DeployTimers {

  static final String PLAYER = "troopDeployTimer_player";

  static final String ENEMY = "troopDeployTimer_enemy";

  /** A frame label the client looks up in the clip: where the deploy time's frames end. */
  static final String END = "end";

  /** The side whose plays sound the player's timer, as the audio's listener is (audio-listener-side). */
  static final int LISTENER_SIDE = 0;

  /** The facts of the timer's clip: its frames, its rate, and where its {@code end} label is. */
  record Clip(int frameCount, int fps, int end) {}

  /** One timer: the side that played, the point, the tick it started on and its length. */
  record Timer(int id, int side, float x, float y, int startTick, int deployMs) {}

  /** The name of a timer's tick, as the audio's cue rules know it, for the own side or the other. */
  static String tickSound(boolean own) {
    return own ? "deploy_timer_tick:player" : "deploy_timer_tick:enemy";
  }

  /** The name of a timer's ding, as the audio's cue rules know it, for the own side or the other. */
  static String dingSound(boolean own) {
    return own ? "deploy_timer_ding:player" : "deploy_timer_ding:enemy";
  }

  /**
   * A timer's sounds still to come: whether the own side's handler made it, the tick it started on,
   * its length, and the age its last tick sounded at, or -1 before the first.
   */
  private static final class Chime {
    final boolean own;
    final int side;
    final int startTick;
    final int deployMs;
    int lastTickMs = -1;

    Chime(boolean own, int side, int startTick, int deployMs) {
      this.own = own;
      this.side = side;
      this.startTick = startTick;
      this.deployMs = deployMs;
    }
  }

  private final List<Chime> chimes = new ArrayList<>();

  private final List<UiSound> sounds = new ArrayList<>();

  private final HudData data;

  private final List<Timer> timers = new ArrayList<>();

  private final CardPlays cardPlays;

  private List<CardPlays.Play> plays = List.of();

  /** The effects bake's table, for the units the battle makes; null for card plays alone. */
  private final EffectTable table;

  /** The entities told on the last tick taken, and whether a tick has been taken. */
  private Set<Integer> known = Set.of();

  private boolean first = true;

  DeployTimers(HudData data) {
    this(data, null);
  }

  /** As the other, with the effects bake's table, whose made units of a row with no hit points show one. */
  DeployTimers(HudData data, EffectTable table) {
    this.data = data;
    this.table = table;
    cardPlays = new CardPlays(data);
  }

  /**
   * Takes a tick: the plays the API tells for it start their timers (a battle's first frame tells
   * none), and timers that have run go.
   *
   * @param viewBottomSide the side at the bottom of the view: its plays take the own side's rule
   * @param clip a timer clip's facts by its export, or null for a clip not baked
   */
  void tick(TickFrame frame, int viewBottomSide, Function<String, Clip> clip) {
    plays = cardPlays.tick(frame);
    for (CardPlays.Play play : plays) {
      played(play, play.frame().side() == viewBottomSide, frame.tick());
    }
    if (table != null) {
      Set<Integer> now = new HashSet<>();
      for (EntityFrame entity : frame.entities()) {
        now.add(entity.id());
        if (!first && !known.contains(entity.id())) {
          made(entity, frame.tick());
        }
      }
      known = now;
    }
    first = false;
    chime(frame.tick());
    for (Iterator<Timer> each = timers.iterator(); each.hasNext(); ) {
      Timer timer = each.next();
      Clip facts = clip.apply(export(timer.side() == viewBottomSide));
      if (facts == null || frame(facts, timer.deployMs(), ageMs(timer, frame.tick())) < 0) {
        each.remove();
      }
    }
  }

  /**
   * A card was played: the client's handler makes a timer at the play's point for a card whose first
   * summoned row does not tunnel in, over that row's DeployTime. The other side's handler reads the
   * card's SummonCharacter alone. The handler reads the row the play put down, as the play routine
   * does (CardPlays): an evolved or hero play its form's row, a Mirror's the card it repeats.
   */
  private void played(CardPlays.Play resolved, boolean own, int tick) {
    CardPlayFrame play = resolved.frame();
    HudData.DeployTimer timer = resolved.row() == null ? null : data.deployTimer(resolved.row());
    if (timer == null) {
      return;
    }
    int side = play.side();
    boolean heard = side == LISTENER_SIDE;
    if ((heard ? timer.player() : timer.enemy()) != null) {
      chimes.add(new Chime(heard, side, tick, heard ? timer.playerMs() : timer.enemyMs()));
    }
    String row = own ? timer.player() : timer.enemy();
    int ms = own ? timer.playerMs() : timer.enemyMs();
    if (row == null) {
      return;
    }
    int id = play.unitIds().isEmpty() ? -1 : play.unitIds().get(0);
    timers.add(new Timer(id, side, play.x(), play.y(), tick, ms));
  }

  /**
   * A unit the battle made, first told on this tick: the batch maker's timer at its place, when its row
   * and maker make one ({@link MakerClips#timerMs}). Its clip is picked as it paints, by the unit's side
   * against the view's bottom ({@code FUN_0094ddcc} compares the unit's team with the viewer's); its
   * sounds by the listener's side.
   */
  private void made(EntityFrame unit, int tick) {
    int ms = MakerClips.timerMs(table, unit);
    if (ms <= 0) {
      return;
    }
    int side = unit.side();
    chimes.add(new Chime(side == LISTENER_SIDE, side, tick, ms));
    timers.add(new Timer(unit.id(), side, unit.x(), unit.y(), tick, ms));
  }

  /**
   * The sounds the timers make on a tick, on the battle's tick clock (16.402.20's timer update, which
   * runs on the client's frames): while a timer's age is under its deploy time, a tick on its first
   * tick and on each tick a quarter of the deploy time or more after the last; as its age reaches the
   * deploy time, a ding, and no sound after.
   */
  private void chime(int tick) {
    sounds.clear();
    for (Iterator<Chime> each = chimes.iterator(); each.hasNext(); ) {
      Chime chime = each.next();
      int age = (tick - chime.startTick) * ClipClock.TICK_MS;
      if (age < chime.deployMs) {
        if (chime.lastTickMs < 0 || (age - chime.lastTickMs) * 4 >= chime.deployMs) {
          chime.lastTickMs = age;
          sounds.add(new UiSound(tickSound(chime.own), chime.side));
        }
      } else {
        sounds.add(new UiSound(dingSound(chime.own), chime.side));
        each.remove();
      }
    }
  }

  /** The plays of the last tick taken, each with the row it put down. */
  List<CardPlays.Play> plays() {
    return plays;
  }

  /** The sounds the timers made on the last tick taken, in the order their plays were taken. */
  List<UiSound> sounds() {
    return List.copyOf(sounds);
  }

  /** The timer clip for a play of the side at the bottom of the view, or of the other. */
  static String export(boolean own) {
    return own ? PLAYER : ENEMY;
  }

  /** How long a timer has run at a tick, on the battle's tick clock. */
  static int ageMs(Timer timer, int tick) {
    return (tick - timer.startTick()) * ClipClock.TICK_MS;
  }

  /**
   * The timer clip's frame at an age, or -1 once it has gone (16.402.20's timer update): up to the
   * deploy time, its frames 0 to {@code end} in proportion, rounded; after it, its frames from {@code end}
   * to its last at its own rate, the time the deploy time ran over dropped as the client drops it; then
   * it is removed.
   *
   * @param clip the clip's facts
   * @param deployMs the summoned row's DeployTime
   * @param ageMs how long the timer has run
   */
  static int frame(Clip clip, int deployMs, int ageMs) {
    int end = clip.end();
    if (ageMs < deployMs) {
      return (int) ((double) ageMs * end / deployMs + 0.5);
    }
    int rest = clip.frameCount() - 1 - end;
    if (rest <= 0 || clip.fps() <= 0) {
      return -1;
    }
    double outMs = rest * 1000.0 / clip.fps();
    double after = ageMs - deployMs;
    if (after >= outMs) {
      return -1;
    }
    return end + (int) (after * rest / outMs + 0.5);
  }

  /** The timers showing at a tick. */
  List<Timer> timers() {
    return List.copyOf(timers);
  }
}
