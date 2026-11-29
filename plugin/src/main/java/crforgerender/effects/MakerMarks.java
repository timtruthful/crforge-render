package crforgerender.effects;

import java.util.HashMap;
import java.util.Map;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.MakerFrame;
import org.crforge.presentation.TickFrame;

/**
 * The marks 16.402.20's batch maker hands the units it makes (docs/findings/deploy.md, "Other makers'
 * marks"): with its caller's flag set, the unit of index {@code k} of {@code c} takes {@code (a × k / c)
 * mod a} ms of deploy time run, through the graphics' {@code +0x138}, when its row does not tunnel in and
 * {@code a} is above 0. {@code a} is the deploy time the caller hands when 1 or more, else the made row's
 * DeployTime.
 *
 * <p>Three callers set the flag from a column, each read here by the maker the API tells: a character's or
 * building's spawner from its row's SpawnCharacterWithDeploy, handing no deploy time; an {@code
 * ActionSpawn} row from its UseDeploy, handing its DeployTime; a buff's death spawn from the buff's
 * DeathSpawnDeployDelay, handing the made row's DeployTime. {@code k} and {@code c} are the unit's index
 * and its batch's count as the API tells them (the client's count is the caller's: SpawnNumber, Count,
 * DeathSpawnCount).
 */
public final class MakerMarks {

  private MakerMarks() {}

  /**
   * The marks of a tick's made units, by unit id, added to the card plays' marks: a unit with none keeps
   * the play's, if any. Only units first told deploying take one (DropHolds).
   *
   * @param plays the marks the tick's card plays hand their units
   * @param frame the tick
   * @param table the effects bake's table, or null for none
   * @return the marks
   */
  public static Map<Integer, Integer> with(Map<Integer, Integer> plays, TickFrame frame, EffectTable table) {
    Map<Integer, Integer> marks = new HashMap<>(plays);
    if (table == null) {
      return marks;
    }
    for (EntityFrame entity : frame.entities()) {
      int mark = mark(table, entity);
      if (mark > 0) {
        marks.put(entity.id(), mark);
      }
    }
    return marks;
  }

  /** A made unit's mark by the batch maker's rule, or 0 for none. */
  static int mark(EffectTable table, EntityFrame unit) {
    MakerFrame maker = unit.maker();
    EffectTable.Made made = table.made(unit.name());
    int handed;
    switch (maker.kind()) {
      case SPAWN -> {
        if (!MakerClips.batch(table, maker) || !table.made(maker.name()).spawnWithDeploy()) {
          return 0;
        }
        handed = 0;
      }
      case ACTION -> {
        EffectTable.ActionSpawn action = table.actionSpawn(maker.row());
        if (action == null || !action.useDeploy()) {
          return 0;
        }
        handed = action.deployTimeMs();
      }
      case BUFF_DEATH_SPAWN -> {
        if (table.deathSpawnDeployCount(maker.row()) < 0) {
          return 0;
        }
        handed = 0;
      }
      default -> {
        return 0;
      }
    }
    int a = handed >= 1 ? handed : made.deployTimeMs();
    int c = maker.count();
    if (made.tunnels() || a <= 0 || c <= 0) {
      return 0;
    }
    return (int) ((long) a * maker.index() / c % a);
  }
}
