package crforgerender.harness;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.crforge.core.battle.data.GameTables;

/**
 * Writes the card plays' fixed replay, {@code card-plays.json} (docs/findings/effects.md, "A card
 * play"): a short Ladder battle the battle core plays with a fixed script, in which both sides play
 * Lightning and side 0 plays a Mirror after its Lightning, so a play's spell effect is drawn in both
 * sides' versions and a Mirror's two spawns are drawn.
 *
 * <ul>
 *   <li>Side 0 plays a Knight in the left lane, then its Lightning on side 1's left princess tower,
 *       then its Mirror on the same tower, which repeats the Lightning: the repeated Lightning's
 *       {@code spell_lightning_deploy} spawns, then the Mirror's own {@code deploy_mirror}.
 *   <li>Side 1 plays its Lightning on side 0's left princess tower: the spawn of the other side,
 *       drawn in its {@code EnemyVersion}.
 * </ul>
 *
 * <p>Plays are given as {@link WriteActorTrace} gives them, and the replay is written as it writes
 * its own.
 */
public final class WriteCardPlayTrace {

  private static final int LEFT_LANE_X = 3500;

  /** Side 1's left princess tower, the target of side 0's Lightning and Mirror. */
  private static final int SIDE_1_TOWER_Y = 25500;

  /** Side 0's left princess tower, the target of side 1's Lightning. */
  private static final int SIDE_0_TOWER_Y = 6500;

  private static final List<String> DECK =
      List.of("Lightning", "Mirror", "Knight", "Archer", "Skeletons", "IceSpirits", "Arrows", "Zap");

  static final WriteActorTrace.Script CARD_PLAYS =
      new WriteActorTrace.Script(
          "card-plays.json",
          DECK,
          new int[DECK.size()],
          DECK,
          new int[DECK.size()],
          List.of(
              new WriteActorTrace.Play(0, "Knight", 100, LEFT_LANE_X, 11500),
              new WriteActorTrace.Play(0, "Lightning", 200, LEFT_LANE_X, SIDE_1_TOWER_Y),
              new WriteActorTrace.Play(0, "Mirror", 300, LEFT_LANE_X, SIDE_1_TOWER_Y),
              new WriteActorTrace.Play(1, "Lightning", 250, LEFT_LANE_X, SIDE_0_TOWER_Y)),
          900);

  private WriteCardPlayTrace() {
    // Utility class
  }

  /** Args: the folder of traces. */
  public static void main(String[] args) throws IOException {
    WriteActorTrace.write(
        GameTables.loadConfigured(), CARD_PLAYS, Path.of(args[0]).resolve(CARD_PLAYS.file()));
  }
}
