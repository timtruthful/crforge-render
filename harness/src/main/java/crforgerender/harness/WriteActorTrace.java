package crforgerender.harness;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.crforge.core.battle.data.GameTables;
import org.crforge.core.battle.match.MatchCard;
import org.crforge.core.battle.replay.ScenarioWriter;
import org.crforge.core.battle.unit.Standard1v1Battle;
import org.crforge.desktop.battle.BattleSession;

/**
 * Writes the first 3D actor's fixed replay (docs/findings/3d-first-actor.md): a short Ladder battle
 * the battle core plays with a fixed script. Side 0 plays a MinionGiant in the left lane, which
 * flies to side 1's princess tower; side 1 plays a Musketeer to meet it, so the tower's and the
 * Musketeer's shots land on a flyer drawn in 3D, and it walks, attacks and, if it falls, dies.
 *
 * <p>Built and written as {@link WriteTrace} does, after crforge's {@code
 * desktop/src/main/java/org/crforge/desktop/replay/ExampleReplay.java} @
 * a6bf6f4f4a54212dc10ed70ee4b3fa0b00c8085c.
 */
public final class WriteActorTrace {

  private static final String ACTOR = "MinionGiant";

  private static final String DEFENDER = "Musketeer";

  private static final List<String> DECK =
      List.of(ACTOR, DEFENDER, "Knight", "Archer", "Arrows", "Fireball", "Giant", "Goblins");

  private static final int SIDE_0_PLAYS_AT = 170;

  private static final int SIDE_1_PLAYS_AT = 330;

  private static final int END_TICK = 800;

  private static final int LANE_X = 3500;

  private static final int SIDE_0_Y = 11500;

  private static final int SIDE_1_Y = 23500;

  private static final String ARENA = "Arena1";

  private static final int MAX_DEALS = 1000;

  private WriteActorTrace() {
    // Utility class
  }

  public static void main(String[] args) throws IOException {
    GameTables tables = GameTables.loadConfigured();
    BattleSession session = dealt(tables);
    while (session.tick() < END_TICK) {
      if (session.tick() == SIDE_0_PLAYS_AT) {
        play(session, 0, ACTOR, SIDE_0_Y);
      }
      if (session.tick() == SIDE_1_PLAYS_AT) {
        play(session, 1, DEFENDER, SIDE_1_Y);
      }
      if (!session.step()) {
        throw new IllegalStateException(
            "the battle stopped on tick " + session.tick() + ": " + session.getHalted());
      }
    }
    ScenarioWriter writer = new ScenarioWriter(tables);
    var document =
        writer.write(
            writer.plan(session.getBattle(), BattleSession.LEVEL, List.of(ARENA, ARENA)),
            session.tick());
    Path file = Path.of(args[0]);
    Files.createDirectories(file.toAbsolutePath().getParent());
    Files.writeString(
        file, new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(document) + "\n");
    System.out.println("Wrote " + file + " on data version " + tables.version());
  }

  /** The first deal, by the players' words counted from 0, with each side's card in its hand. */
  private static BattleSession dealt(GameTables tables) {
    for (int word = 0; word < MAX_DEALS; word++) {
      Standard1v1Battle battle = new Standard1v1Battle(tables, BattleSession.LEVEL);
      battle.addPlayerData(1);
      battle.addPlayerData(1);
      battle.startLadderMatch(DECK, DECK, word, word, new int[DECK.size()], new int[DECK.size()]);
      BattleSession session = BattleSession.of(battle, Map.of());
      if (slot(session, 0, ACTOR) >= 0 && slot(session, 1, DEFENDER) >= 0) {
        return session;
      }
    }
    throw new IllegalStateException("no deal holds " + ACTOR + " and " + DEFENDER + " in the hands");
  }

  private static int slot(BattleSession session, int side, String name) {
    for (int slot = 0; slot < 4; slot++) {
      MatchCard card = session.handCard(side, slot);
      if (card != null && name.equals(card.name())) {
        return slot;
      }
    }
    return -1;
  }

  private static void play(BattleSession session, int side, String name, int y) {
    int slot = slot(session, side, name);
    if (slot < 0 || !session.play(side, slot, LANE_X, y)) {
      throw new IllegalStateException(
          "side " + side + " could not play its " + name + ": " + session.messages());
    }
  }
}
