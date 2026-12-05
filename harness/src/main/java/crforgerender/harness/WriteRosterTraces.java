package crforgerender.harness;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import crforgerender.CrForgeRenderPlugin;
import crforgerender.GameVersion;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.crforge.core.battle.data.GameTables;
import org.crforge.core.battle.deploy.DeployCard;
import org.crforge.core.battle.match.MatchCard;
import org.crforge.core.battle.match.MatchSide;
import org.crforge.core.battle.replay.ScenarioWriter;
import org.crforge.core.battle.unit.Standard1v1Battle;
import org.crforge.core.battle.unit.TowerEntity;
import org.crforge.core.battle.unit.WorldEntity;
import org.crforge.desktop.battle.BattleAdapter;
import org.crforge.desktop.battle.BattleSession;
import org.crforge.desktop.battle.EntityView;

/**
 * Writes the fixed replays the roster's renders are made from: battles the battle core plays with a
 * fixed script, so they hold no recorded battle.
 *
 * <ul>
 *   <li>{@code roster-battle.json}, the one to look at: two mixed decks in one lane.
 *   <li>{@code sweep/}, the ones to check with: the same script, with decks chosen so that the
 *       battles together show as many of the roster's rows as playing can reach. Each deck takes
 *       the cards whose forms reach the most rows not yet seen, and both sides play it, so both
 *       sides' art shows. A card with an evolved form sits in an evolution slot.
 * </ul>
 *
 * <p>The script follows crforge's {@code
 * desktop/src/main/java/org/crforge/desktop/replay/ExampleReplay.java} @
 * a6bf6f4f4a54212dc10ed70ee4b3fa0b00c8085c: a card that may be placed in the other side's half is
 * aimed at the other side's tower nearest the lane, and any other in front of the side's own tower.
 * The battles take turns at saving for the hand's dearest card or playing the first it can, and a
 * champion's ability is used when it may be.
 *
 * <p>The forms new in data 17.456.261206 ({@link #NEW_FORMS}) are left out of the sweep's choice:
 * the captain chose to ignore new cards for now (docs/parity/README.md, {@code new-cards-17456}).
 * Their rows count toward no deck, and the Archer Queen plays in a plain slot, as before.
 */
public final class WriteRosterTraces {

  private static final String ARENA = "Arena1";

  private static final int LANE_OFFSET = 3000;

  private static final int DECK_SIZE = 8;

  private static final int FULL_ELIXIR = 10;

  /** The most sweep battles: more only repeats rows no play reaches. */
  private static final int MAX_BATTLES = 30;

  /** Battles in a row that show nothing new before the rest are left unreached. */
  private static final int GIVE_UP_AFTER = 4;

  private static final int SHOWCASE_TICKS = 1400;

  private static final int SWEEP_TICKS = 6000;

  /**
   * The forms new in data 17.456.261206, by their spell rows: the Barbarian King (a champion card)
   * and the Archer Queen's evolution (csv_logic/characters/barbarian_king_spell.toml and
   * archer_queen_ev1_spell.toml).
   */
  static final Set<String> NEW_FORMS = Set.of("BarbarianKing", "ArcherQueen_EV1");

  private static final List<String> SHOWCASE_BLUE =
      List.of("Knight", "Archer", "Giant", "BabyDragon", "Cannon", "Fireball", "SkeletonArmy", "Musketeer");

  private static final List<String> SHOWCASE_RED =
      List.of("Pekka", "Wizard", "Balloon", "Tesla", "Minions", "HogRider", "Arrows", "Valkyrie");

  private WriteRosterTraces() {
    // Utility class
  }

  /** Args: the folder of traces. */
  public static void main(String[] args) throws IOException {
    GameTables tables = GameTables.loadConfigured();
    Path traces = Path.of(args[0]);
    Path sweep = traces.resolve("sweep");
    Files.createDirectories(sweep);
    try (var old = Files.list(sweep)) {
      for (Path file : old.toList()) {
        Files.delete(file);
      }
    }
    Battle showcase = play(tables, SHOWCASE_BLUE, new int[DECK_SIZE], SHOWCASE_RED, new int[DECK_SIZE], SHOWCASE_TICKS, true);
    write(tables, showcase, traces.resolve("roster-battle.json"));

    JsonNode roster;
    try (InputStream in = CrForgeRenderPlugin.class.getResourceAsStream("/crforge-render/" + GameVersion.DATA_VERSION + "/roster.json")) {
      if (in == null) {
        throw new IllegalStateException("no baked roster: run the bake first");
      }
      roster = new ObjectMapper().readTree(in);
    }
    Map<String, String> cardOfForm = new HashMap<>();
    Set<String> evolved = new HashSet<>();
    roster.get("forms").forEach(
        form -> {
          if (NEW_FORMS.contains(form.get("row").asText())) {
            return;
          }
          cardOfForm.put(form.get("row").asText(), form.get("card").asText());
          if (form.get("form").asText().equals("evo")) {
            evolved.add(form.get("card").asText());
          }
        });
    // Rows with art to be seen, and which cards reach each.
    Map<String, Set<String>> cardsOfRow = new TreeMap<>();
    roster.get("rows").properties().forEach(
        row -> {
          Set<String> cards = new LinkedHashSet<>();
          row.getValue().get("forms").forEach(form -> {
            String card = cardOfForm.get(form.asText());
            if (card != null) {
              cards.add(card);
            }
          });
          cardsOfRow.put(row.getKey(), cards);
        });

    Set<String> seen = new HashSet<>(showcase.rows);
    Map<String, Integer> plays = new HashMap<>();
    Set<String> benched = new HashSet<>();
    int idle = 0;
    for (int battle = 1; battle <= MAX_BATTLES; battle++) {
      Map<String, Integer> gain = new HashMap<>();
      cardsOfRow.forEach(
          (row, cards) -> {
            if (!seen.contains(row)) {
              cards.forEach(card -> gain.merge(card, 1, Integer::sum));
            }
          });
      // A card already in many battles without showing its rows gives way to others.
      List<String> deck =
          gain.keySet().stream()
              .filter(card -> !benched.contains(card))
              .sorted(
                  Comparator.comparingInt((String card) -> plays.getOrDefault(card, 0))
                      .thenComparing(card -> -gain.get(card))
                      .thenComparing(card -> card))
              .limit(DECK_SIZE)
              .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
      if (deck.isEmpty()) {
        break;
      }
      String lastChosen = deck.get(deck.size() - 1);
      for (String filler : SHOWCASE_BLUE) {
        if (deck.size() < DECK_SIZE && !deck.contains(filler)) {
          deck.add(filler);
        }
      }
      int[] slots = new int[DECK_SIZE];
      for (int i = 0; i < DECK_SIZE; i++) {
        slots[i] = evolved.contains(deck.get(i)) ? MatchSide.EVOLUTION_SLOT : 0;
      }
      Battle played;
      try {
        played = play(tables, deck, slots, deck, slots.clone(), SWEEP_TICKS, battle % 2 == 1);
      } catch (UnsupportedOperationException tooManyChampions) {
        // A deck may hold two champion cards. The last chosen waits for a later deck.
        benched.add(lastChosen);
        battle--;
        continue;
      }
      benched.clear();
      deck.forEach(card -> plays.merge(card, 1, Integer::sum));
      Set<String> fresh = new HashSet<>(played.rows);
      fresh.removeAll(seen);
      System.out.println("battle " + battle + " " + deck + " ticks " + played.session.tick() + " new rows " + fresh.size());
      seen.addAll(played.rows);
      if (fresh.isEmpty()) {
        idle++;
        if (idle == GIVE_UP_AFTER) {
          break;
        }
      } else {
        idle = 0;
        write(tables, played, sweep.resolve(String.format("sweep-%02d.json", battle)));
      }
    }
    Set<String> never = new java.util.TreeSet<>(cardsOfRow.keySet());
    never.removeAll(seen);
    System.out.println("rows never reached by a play: " + never.size() + " " + never);
  }

  private record Battle(BattleSession session, Set<String> rows) {}

  private static Battle play(
      GameTables tables,
      List<String> blue,
      int[] blueSlots,
      List<String> red,
      int[] redSlots,
      int ticks,
      boolean saving) {
    Standard1v1Battle battle = new Standard1v1Battle(tables, BattleSession.LEVEL);
    battle.addPlayerData(1);
    battle.addPlayerData(1);
    battle.startLadderMatch(blue, red, 0, 0, blueSlots, redSlots);
    BattleSession session = BattleSession.of(battle, Map.of());
    Set<String> rows = new HashSet<>();
    while (session.tick() < ticks && !session.isOver()) {
      for (int side = 0; side < 2; side++) {
        useAbilities(session, side);
        playOne(session, side, saving);
      }
      if (!session.step()) {
        throw new IllegalStateException(
            "the battle stopped on tick " + session.tick() + ": " + session.getHalted());
      }
      for (EntityView view : BattleAdapter.frame(session).entities()) {
        rows.add(view.name());
      }
    }
    return new Battle(session, rows);
  }

  /**
   * Plays a card of the hand. A saving side plays its dearest card as soon as it may and waits for
   * it until then, since one that played whatever it could afford would never save for that card;
   * the other sort plays the first it can, since a saving side never reaches its cheapest.
   */
  private static void playOne(BattleSession session, int side, boolean saving) {
    int dearest = -1;
    for (int slot = 0; slot < 4; slot++) {
      MatchCard card = session.handCard(side, slot);
      if (card != null
          && (dearest < 0 || card.cost() > session.handCard(side, dearest).cost())) {
        dearest = slot;
      }
    }
    if (dearest < 0) {
      return;
    }
    if (saving && session.cardUnavailableReason(side, dearest) == null) {
      int[] point = point(session, side, session.handCard(side, dearest));
      if (point != null && session.play(side, dearest, point[0], point[1])) {
        return;
      }
    }
    // At full elixir the dearest card is refused for another reason: any other may go instead.
    if (!saving || session.match().side(side).wholeElixir() >= FULL_ELIXIR) {
      for (int slot = 0; slot < 4; slot++) {
        if (session.cardUnavailableReason(side, slot) == null) {
          int[] point = point(session, side, session.handCard(side, slot));
          if (point != null && session.play(side, slot, point[0], point[1])) {
            return;
          }
        }
      }
    }
  }

  private static void useAbilities(BattleSession session, int side) {
    for (int slot = 0; slot < BattleSession.ABILITY_SLOTS; slot++) {
      if (session.abilityUnavailableReason(side, slot) == null) {
        session.useAbility(side, slot);
      }
    }
  }

  private static int[] point(BattleSession session, int side, MatchCard card) {
    List<TowerEntity> towers =
        session.getBattle().getWorld().present().stream()
            .filter(TowerEntity.class::isInstance)
            .map(TowerEntity.class::cast)
            .toList();
    TowerEntity own =
        towers.stream()
            .filter(tower -> tower.side() == side)
            .min(Comparator.comparingInt(WorldEntity::x))
            .orElse(null);
    if (own == null) {
      return null;
    }
    int forward = side == 0 ? LANE_OFFSET : -LANE_OFFSET;
    int[] lane = {own.x(), own.y() + forward};
    DeployCard row = session.deployCard(card);
    if (row == null || !row.canDeployOnEnemySide()) {
      return lane;
    }
    return towers.stream()
        .filter(tower -> tower.side() != side)
        .min(Comparator.comparingLong(tower -> squaredDistance(tower, lane)))
        .map(tower -> new int[] {tower.x(), tower.y()})
        .orElse(lane);
  }

  private static long squaredDistance(WorldEntity entity, int[] point) {
    long dx = entity.x() - point[0];
    long dy = entity.y() - point[1];
    return dx * dx + dy * dy;
  }

  private static void write(GameTables tables, Battle battle, Path file) throws IOException {
    ScenarioWriter writer = new ScenarioWriter(tables);
    var document =
        writer.write(
            writer.plan(battle.session.getBattle(), BattleSession.LEVEL, List.of(ARENA, ARENA)),
            battle.session.tick());
    Files.createDirectories(file.toAbsolutePath().getParent());
    Files.writeString(
        file, new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(document) + "\n");
    System.out.println("Wrote " + file);
  }
}
