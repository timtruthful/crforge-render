package crforgerender;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.crforge.presentation.CardPlayFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.TickFrame;

/**
 * The rows the API's card plays put down, and the marks their units take (docs/findings/deploy.md).
 *
 * <p>16.402.20's play routine and its play handler both take the played card through one resolver
 * ({@code FUN_00f80680}, the card row's virtual {@code +0x1f0}): a card's own row for the basic form,
 * the first of its EvolvedSpells of the form played otherwise. A Mirror's card names the card it
 * repeats, which the logic keeps as its side's last card played that is not a Mirror ({@code
 * FUN_0109ea68}). The API tells a Mirror's play with the Mirror and the form of the card it repeats, so
 * the repeated card is the side's last play told that was not a Mirror's.
 */
final class CardPlays {

  /**
   * A play as the client resolves it.
   *
   * @param frame the play the API told
   * @param row the row it put down, or null for a Mirror with no card told before it
   */
  record Play(CardPlayFrame frame, String row) {}

  /**
   * 16.402.20's arctangent table ({@code DAT_004432d8}, read from the binary): {@code round(atan(k /
   * 128))} in whole degrees for k from 0 to 128.
   */
  private static final int[] ATAN = {
    0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 8, 9, 9, 10, 10, 11, 11, 11, 12, 12, 13, 13, 14,
    14, 14, 15, 15, 16, 16, 17, 17, 17, 18, 18, 19, 19, 19, 20, 20, 21, 21, 21, 22, 22, 22, 23, 23, 24, 24, 24,
    25, 25, 25, 26, 26, 27, 27, 27, 28, 28, 28, 29, 29, 29, 30, 30, 30, 31, 31, 31, 32, 32, 32, 33, 33, 33, 34,
    34, 34, 35, 35, 35, 35, 36, 36, 36, 37, 37, 37, 37, 38, 38, 38, 39, 39, 39, 39, 40, 40, 40, 40, 41, 41, 41,
    41, 42, 42, 42, 42, 43, 43, 43, 43, 44, 44, 44, 44, 45, 45, 45, 45
  };

  private final HudData data;

  /** Each side's last card played that was not a Mirror. */
  private final Map<Integer, String> lastCard = new HashMap<>();

  CardPlays(HudData data) {
    this.data = data;
  }

  /** The plays a tick tells, in its order, each with the row it put down. */
  List<Play> tick(TickFrame frame) {
    List<Play> plays = new ArrayList<>();
    for (CardPlayFrame play : frame.plays()) {
      String card = play.card();
      if (data.mirror(card)) {
        card = lastCard.get(play.side());
      } else {
        lastCard.put(play.side(), card);
      }
      plays.add(new Play(play, card == null ? null : data.playedRow(card, play.form())));
    }
    return plays;
  }

  /**
   * The marks a tick's plays hand their units, by unit id, in milliseconds of deploy time run; a unit
   * with none takes 0. 16.402.20's card play construction ({@code FUN_00e423bc}) hands one to each unit
   * it makes, for a card whose first row does not tunnel in:
   *
   * <ul>
   *   <li>With no second character and a DeployTime, the k-th of n units (in the order the API tells)
   *       takes {@code (DeployDelay × k / n) mod DeployTime}.
   *   <li>With a second character, a unit takes {@code D × θ / 360}, θ the angle of its formation offset
   *       in whole degrees ({@link #angle}) for side 1 and {@code 360 − θ} for side 0, D the played card's
   *       own SummonDeployDelay when above 0, else the first row's DeployDelay. The offset is the unit's
   *       place on the play's tick less the placed point.
   * </ul>
   *
   * The graphics take a mark only for a unit deploying; one made waiting its turn drops as it begins
   * deploying, whatever its mark.
   */
  static Map<Integer, Integer> marks(List<Play> plays, TickFrame frame, HudData data) {
    Map<Integer, Integer> marks = new HashMap<>();
    if (data == null) {
      return marks;
    }
    Map<Integer, EntityFrame> entities = new HashMap<>();
    for (EntityFrame entity : frame.entities()) {
      entities.put(entity.id(), entity);
    }
    for (Play play : plays) {
      HudData.DeployTimer timer = play.row() == null ? null : data.deployTimer(play.row());
      if (timer == null) {
        continue;
      }
      List<Integer> ids = play.frame().unitIds();
      for (int k = 0; k < ids.size(); k++) {
        int mark;
        if (timer.angleMark()) {
          EntityFrame unit = entities.get(ids.get(k));
          if (unit == null) {
            continue;
          }
          int handDelay = data.summonDelayMs(play.frame().card());
          int delay = handDelay > 0 ? handDelay : timer.markDelayMs();
          int theta = angle(unit.x() - play.frame().x(), unit.y() - play.frame().y());
          int turned = play.frame().side() != 0 ? theta : 360 - theta;
          mark = delay * turned / 360;
        } else {
          mark = timer.markMs(k, ids.size());
        }
        if (mark > 0) {
          marks.put(ids.get(k), mark);
        }
      }
    }
    return marks;
  }

  /**
   * A vector's angle in whole degrees, 0 to 359, counter-clockwise from the width's axis towards the
   * length's, 0 for no vector: 16.402.20's {@code FUN_013946d4}, its integer branches and table.
   */
  static int angle(int x, int y) {
    if (x == 0 && y == 0) {
      return 0;
    }
    if (x > 0 && y >= 0) {
      return y < x ? ATAN[(y << 7) / x] : 90 - ATAN[(x << 7) / y];
    }
    int ax = Math.abs(x);
    if (x <= 0 && y > 0) {
      return ax < y ? ATAN[(ax << 7) / y] + 90 : 180 - ATAN[(y << 7) / ax];
    }
    int ay = Math.abs(y);
    if (x >= 0) {
      // y < 0 here.
      if (ax < ay) {
        return ATAN[(ax << 7) / ay] + 270;
      }
      int t = ATAN[(ay << 7) / ax];
      return t == 0 ? 0 : 360 - t;
    }
    // x < 0 and y <= 0.
    if (ay < ax) {
      return ATAN[(ay << 7) / ax] + 180;
    }
    return 270 - ATAN[(ax << 7) / ay];
  }
}
