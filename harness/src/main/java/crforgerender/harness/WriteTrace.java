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
 * Writes the fixed replay the renders are made from: a short Ladder battle the battle core plays
 * with a fixed script, so it holds no recorded battle. Side 0 plays Archers in the left lane, and
 * later side 1 plays Archers to meet them, so both art variants walk, shoot and die.
 *
 * <p>The way a battle is built and written follows crforge's {@code
 * desktop/src/main/java/org/crforge/desktop/replay/ExampleReplay.java} @
 * a6bf6f4f4a54212dc10ed70ee4b3fa0b00c8085c.
 */
public final class WriteTrace {

  private static final List<String> DECK =
      List.of("Archer", "Knight", "Giant", "Minions", "Arrows", "Fireball", "Miner", "Goblins");

  private static final int SIDE_0_PLAYS_AT = 170;

  private static final int SIDE_1_PLAYS_AT = 300;

  private static final int END_TICK = 640;

  private static final int LANE_X = 3500;

  private static final int SIDE_0_Y = 11500;

  private static final int SIDE_1_Y = 20500;

  private static final String ARENA = "Arena1";

  private static final int MAX_DEALS = 1000;

  private WriteTrace() {
    // Utility class
  }

  public static void main(String[] args) throws IOException {
    GameTables tables = GameTables.loadConfigured();
    BattleSession session = dealtArchers(tables);
    while (session.tick() < END_TICK) {
      if (session.tick() == SIDE_0_PLAYS_AT) {
        playArchers(session, 0, SIDE_0_Y);
      }
      if (session.tick() == SIDE_1_PLAYS_AT) {
        playArchers(session, 1, SIDE_1_Y);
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

  /** The first deal, by the players' words counted from 0, with Archers in both starting hands. */
  private static BattleSession dealtArchers(GameTables tables) {
    for (int word = 0; word < MAX_DEALS; word++) {
      Standard1v1Battle battle = new Standard1v1Battle(tables, BattleSession.LEVEL);
      battle.addPlayerData(1);
      battle.addPlayerData(1);
      battle.startLadderMatch(DECK, DECK, word, word, new int[DECK.size()], new int[DECK.size()]);
      BattleSession session = BattleSession.of(battle, Map.of());
      if (archersSlot(session, 0) >= 0 && archersSlot(session, 1) >= 0) {
        return session;
      }
    }
    throw new IllegalStateException("no deal holds Archers in both hands");
  }

  private static int archersSlot(BattleSession session, int side) {
    for (int slot = 0; slot < 4; slot++) {
      MatchCard card = session.handCard(side, slot);
      if (card != null && "Archer".equals(card.name())) {
        return slot;
      }
    }
    return -1;
  }

  private static void playArchers(BattleSession session, int side, int y) {
    int slot = archersSlot(session, side);
    if (slot < 0 || !session.play(side, slot, LANE_X, y)) {
      throw new IllegalStateException(
          "side " + side + " could not play its Archers: " + session.messages());
    }
  }
}
