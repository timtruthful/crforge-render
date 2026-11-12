package crforgerender;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.crforge.presentation.CardFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.SideFrame;
import org.crforge.presentation.TickFrame;

/**
 * The deploy timer the client shows where a troop card is played (docs/findings/deploy.md): its play
 * handler makes a {@code troopDeployTimer_player} or {@code _enemy} clip at the play's point, which
 * runs its frames up to its {@code end} label over the summoned row's DeployTime, then the rest at its
 * own rate, and goes.
 *
 * <p>The API tells neither a play nor its point. A play is taken from the hand: a card that leaves its
 * side's hand was played on that tick, as its units appear on the same tick. Its point is taken from
 * its unit, so only a card of one unit, whose unit the battle creates on the placed point, shows a
 * timer; a card of several does not (docs/parity/README.md, deploy-timer).
 */
final class DeployTimers {

  static final String PLAYER = "troopDeployTimer_player";

  static final String ENEMY = "troopDeployTimer_enemy";

  /** A frame label the client looks up in the clip: where the deploy time's frames end. */
  static final String END = "end";

  /** The facts of the timer's clip: its frames, its rate, and where its {@code end} label is. */
  record Clip(int frameCount, int fps, int end) {}

  /** One timer: the side that played, the point, the tick it started on and its length. */
  record Timer(int id, int side, float x, float y, int startTick, int deployMs) {}

  private final HudData data;

  private final List<Timer> timers = new ArrayList<>();

  /** Each side's hand last tick, or none before a first tick. */
  private final Map<Integer, List<CardFrame>> hands = new HashMap<>();

  private final Set<Integer> known = new HashSet<>();

  private boolean first = true;

  DeployTimers(HudData data) {
    this.data = data;
  }

  /**
   * Takes a tick. At a battle's first tick told nothing has just been played, as a step back's first
   * tick may be far into the battle.
   *
   * @param viewBottomSide the side at the bottom of the view: its plays take the own side's rule
   * @param clip a timer clip's facts by its export, or null for a clip not baked
   */
  void tick(TickFrame frame, int viewBottomSide, Function<String, Clip> clip) {
    Set<Integer> now = new HashSet<>();
    List<EntityFrame> fresh = new ArrayList<>();
    for (EntityFrame entity : frame.entities()) {
      now.add(entity.id());
      if (!known.contains(entity.id())) {
        fresh.add(entity);
      }
    }
    for (SideFrame side : frame.sides()) {
      List<CardFrame> before = hands.get(side.side());
      if (!first && before != null) {
        for (CardFrame card : before) {
          if (!card.name().isEmpty() && !inHand(card.name(), side.hand())) {
            played(card, side.side(), side.side() == viewBottomSide, fresh, frame.tick());
          }
        }
      }
      hands.put(side.side(), List.copyOf(side.hand()));
    }
    known.clear();
    known.addAll(now);
    first = false;
    for (Iterator<Timer> each = timers.iterator(); each.hasNext(); ) {
      Timer timer = each.next();
      Clip facts = clip.apply(export(timer.side() == viewBottomSide));
      if (facts == null || frame(facts, timer.deployMs(), ageMs(timer, frame.tick())) < 0) {
        each.remove();
      }
    }
  }

  private static boolean inHand(String name, List<CardFrame> hand) {
    for (CardFrame card : hand) {
      if (card.name().equals(name)) {
        return true;
      }
    }
    return false;
  }

  /**
   * A card left a hand: the client's handler makes a timer for a card whose first summoned row does not
   * tunnel in, over that row's DeployTime. The other side's handler reads the card's SummonCharacter
   * alone. Placed at the card's one unit as it appears.
   */
  private void played(CardFrame card, int side, boolean own, List<EntityFrame> fresh, int tick) {
    HudData.DeployTimer timer = data.deployTimer(card.name(), card.evolved());
    if (timer == null || timer.units() != 1) {
      return;
    }
    String row = own ? timer.player() : timer.enemy();
    int ms = own ? timer.playerMs() : timer.enemyMs();
    if (row == null) {
      return;
    }
    for (EntityFrame entity : fresh) {
      if (entity.side() == side && entity.name().equals(row)) {
        timers.add(new Timer(entity.id(), side, entity.x(), entity.y(), tick, ms));
        return;
      }
    }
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
