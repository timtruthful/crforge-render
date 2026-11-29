package crforgerender.effects;

import crforgerender.effects.EffectTable.Row;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.MakerFrame;

/**
 * The drop clip a unit's maker names for it (docs/findings/deploy.md, "Who names a made unit's clip").
 *
 * <p>16.402.20's makers hand the clip to the unit's graphics as they make it (their slot {@code +0x140},
 * {@code FUN_00946e6c}, which replaces the clip the graphics made from the unit's own row while it
 * deploys). The batch maker ({@code FUN_0108aac8}) names the made row's own {@code SpawnDeployBaseAnim}
 * when set, else the clip its caller passes, if any. Of its callers read, only the death spawn ({@code
 * FUN_01083990}) passes one: the dying row's {@code DeathSpawnDeployBaseAnim}, else its own {@code
 * DeployBaseAnimExportName}. An area effect's own spawner ({@code FUN_0107a34c}) names the area row's
 * {@code SpawnDeployBaseAnim} on each unit it makes, and nothing else.
 *
 * <p>The API tells a made unit's maker (fork API 1.6, {@code EntityFrame.maker}) and, since API 1.8,
 * the action row an {@code ACTION} making ran ({@code MakerFrame.row}). The kinds followed are those whose
 * client routine was read: a character's or building's spawner and an area's own spawner ({@code
 * SPAWN}), a death spawn ({@code DEATH_SPAWN}), a buff's death spawn ({@code BUFF_DEATH_SPAWN}), a buff's
 * spawner ({@code BUFF_SPAWN}, the buff's update {@code FUN_01086668}), a rider its carrier's row attaches
 * ({@code RIDER}, made through the batch maker by the state setter {@code FUN_0107f2c8}) and an {@code
 * ActionSpawn} row's spawn ({@code ACTION} with such a row): all but the death spawn and the area pass the
 * batch maker no clip. The others keep their own row's clip ({@code deploy}).
 */
public final class MakerClips {

  private MakerClips() {}

  /**
   * The drop clip a unit's maker names for it, an export of the client's filter file, or null when the
   * unit drops with its own row's.
   *
   * @param table the effects bake's table
   * @param unit the unit, as first told
   * @return the clip's export, or null
   */
  public static String named(EffectTable table, EntityFrame unit) {
    MakerFrame maker = unit.maker();
    Row own = unitRow(table, unit.name());
    String ownSpawn = own == null ? null : own.spawnDeployFilter();
    return switch (maker.kind()) {
      case DEATH_SPAWN -> {
        if (ownSpawn != null) {
          yield ownSpawn;
        }
        Row dying = unitRow(table, maker.name());
        if (dying == null) {
          yield null;
        }
        yield dying.deathSpawnDeployFilter() != null ? dying.deathSpawnDeployFilter() : dying.deployFilter();
      }
      case SPAWN -> {
        Row area = table.row(maker.name(), "AEO");
        yield area != null ? area.spawnDeployFilter() : ownSpawn;
      }
      case BUFF_DEATH_SPAWN, BUFF_SPAWN, RIDER -> ownSpawn;
      case ACTION -> table.actionSpawn(maker.row()) != null ? ownSpawn : null;
      default -> null;
    };
  }

  /**
   * Whether 16.402.20 made the unit through its batch maker ({@code FUN_0108aac8}), as far as its
   * callers were read: a character's or building's spawner, a death spawn, a buff's death spawn or spawner,
   * a rider and an {@code ActionSpawn} row. An area's own spawner makes its units itself; the other kinds'
   * routines were not read.
   *
   * @param table the effects bake's table
   * @param maker the unit's maker, as the API tells it
   */
  public static boolean batch(EffectTable table, MakerFrame maker) {
    return switch (maker.kind()) {
      case SPAWN -> table.row(maker.name(), "AEO") == null
          && (unitRow(table, maker.name()) != null || !table.made(maker.name()).equals(EffectTable.Made.NONE));
      case DEATH_SPAWN, BUFF_DEATH_SPAWN, BUFF_SPAWN, RIDER -> true;
      case ACTION -> table.actionSpawn(maker.row()) != null;
      default -> false;
    };
  }

  private static Row unitRow(EffectTable table, String name) {
    Row row = table.row(name, "CHARACTER");
    return row != null ? row : table.row(name, "BUILDING");
  }

  /**
   * The deploy timer 16.402.20's batch maker makes for a unit it makes (docs/findings/deploy.md, "A made
   * unit's deploy timer"), as its length in ms, or 0 for none. The maker calls the graphics' {@code +0x148}
   * ({@code FUN_0094f638}), which makes the play handlers' timer at the unit's place, for a unit whose row
   * has no hit points, does not tunnel in and lists no BoostItems ({@link EffectTable.Made#madeTimer}),
   * when the deploy time {@code a} is 1 to 9999 ms, whether or not its caller set the mark's flag. {@code a}
   * is the deploy time the caller hands when 1 or more, else the made row's DeployTime: a death spawn hands
   * the dying row's DeathSpawnDeployTime, an {@code ActionSpawn} row its DeployTime and a rider's state
   * setter its carrier's DeployTime; a spawner and a buff's spawner hand none, and a buff's death spawn the
   * made row's.
   *
   * @param table the effects bake's table
   * @param unit the unit, as first told
   */
  public static int timerMs(EffectTable table, EntityFrame unit) {
    MakerFrame maker = unit.maker();
    EffectTable.Made made = table.made(unit.name());
    if (!made.madeTimer() || !batch(table, maker)) {
      return 0;
    }
    int handed =
        switch (maker.kind()) {
          case DEATH_SPAWN -> table.made(maker.name()).deathSpawnDeployTimeMs();
          case ACTION -> table.actionSpawn(maker.row()).deployTimeMs();
          case RIDER -> table.made(maker.name()).deployTimeMs();
          default -> 0;
        };
    int a = handed >= 1 ? handed : made.deployTimeMs();
    return a >= 1 && a <= MADE_TIMER_MAX_MS ? a : 0;
  }

  /** The longest deploy time the batch maker makes a timer for, in ms. */
  static final int MADE_TIMER_MAX_MS = 9999;
}
