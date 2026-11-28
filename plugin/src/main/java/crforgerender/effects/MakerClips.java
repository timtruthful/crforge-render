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
 * <p>The API tells a made unit's maker (fork API 1.6, {@code EntityFrame.maker}). The kinds followed
 * are those whose client routine was read: a character's or building's spawner and an area's own
 * spawner ({@code SPAWN}), a death spawn ({@code DEATH_SPAWN}) and a buff's death spawn ({@code
 * BUFF_DEATH_SPAWN}). The others keep their own row's clip ({@code deploy}).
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
      case BUFF_DEATH_SPAWN -> ownSpawn;
      default -> null;
    };
  }

  private static Row unitRow(EffectTable table, String name) {
    Row row = table.row(name, "CHARACTER");
    return row != null ? row : table.row(name, "BUILDING");
  }
}
