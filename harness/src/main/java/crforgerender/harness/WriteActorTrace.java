package crforgerender.harness;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.crforge.core.battle.data.GameTables;
import org.crforge.core.battle.match.MatchCard;
import org.crforge.core.battle.match.MatchSide;
import org.crforge.core.battle.replay.ScenarioWriter;
import org.crforge.core.battle.unit.Standard1v1Battle;
import org.crforge.desktop.battle.BattleSession;

/**
 * Writes the 3D actors' fixed replays: short Ladder battles the battle core plays with a fixed
 * script, each into its file under the folder named.
 *
 * <ul>
 *   <li>{@code minion-giant.json} (docs/findings/3d-first-actor.md): side 0 plays a MinionGiant in
 *       the left lane, which flies to side 1's princess tower; side 1 plays a Musketeer to meet it,
 *       so the tower's and the Musketeer's shots land on a flyer drawn in 3D, and it walks, attacks
 *       and, if it falls, dies.
 *   <li>{@code 3d-forms.json} (docs/findings/3d-more-actors.md): side 0 plays its ElectroGiant
 *       once, cycles four cards, among them its hero IceWizard, and plays the ElectroGiant again,
 *       now evolved; side 1 plays its hero Valkyrie and its hero Tombstone, whose skeletons are 3D.
 *   <li>{@code 3d-random.json} (docs/findings/3d-more-actors.md): side 0 plays a Ronin in the left
 *       lane and its hero Goblins in the right, both of whose attacks are ASM {@code Random} states,
 *       and both walk to side 1's princess towers and attack them; side 1 plays a Knight to meet the
 *       Ronin.
 *   <li>{@code 3d-sequences.json} (docs/findings/3d-more-actors.md): side 1 plays its hero Bowler
 *       and its hero Berserker in the right lane, whose attacks are picked by the battle's attack
 *       sequence index; it taps the Berserker's ability once it attacks the tower, for its bear
 *       form, and the Bowler's once it attacks with its plain roll, for its siege rolls, the close
 *       one at the Skeletons side 0 plays beside it and the far one at the tower.
 *   <li>{@code 3d-wings.json} (docs/findings/3d-more-actors.md): side 0 plays its hero Wizard at
 *       the back of the left lane, whose wings are effect materials; it walks, attacks side 1's
 *       Skeletons and the princess tower, and dies. Its ability is never tapped, so it stays on the
 *       ground.
 *   <li>{@code 3d-shield.json} (docs/findings/3d-more-actors.md): side 0 plays its hero Knight in
 *       the left lane, whose states are ASM {@code Selector}s on {@code EquipState}, shown with its
 *       shield while the shield is up. It deploys with none; its ability, tapped as it walks, gives
 *       it one. Side 1 plays a Musketeer to meet it, so the Musketeer's and the princess tower's
 *       shots break the shield, and it fights on without it.
 *   <li>{@code 3d-props.json} (docs/findings/3d-more-actors.md): side 0 plays its Angry Barbarians,
 *       cycles four cards, among them its hero Barbarian Barrel, whose barbarian holds a barrel,
 *       and plays the Angry Barbarians again, now evolved: each holds its spear, throws it, fights
 *       on without it and takes up another after its cooldown. Their states are ASM {@code Selector}s on {@code
 *       PropState}, the value the battle sets. Side 1 plays a Knight and a Musketeer to meet them.
 *       It ends before they take side 1's king tower.
 *   <li>{@code 3d-heroes.json} (docs/findings/3d-more-actors.md): side 0 plays its hero Electro
 *       Wizard in the left lane and its hero Elite Archer in the right, and taps the Electro
 *       Wizard's ability once it fights; side 1 plays its hero Mega Minion, a flyer, and a Knight
 *       in the left lane. The Mega Minion's ability is not tapped: the battle core refuses it with
 *       no champion found for its hand-over (docs/findings/3d-more-actors.md).
 *   <li>{@code 3d-darkprince.json} (docs/findings/3d-more-actors.md): side 0 plays its hero Dark
 *       Prince in the left lane, mounted, and taps its ability as it rides: the hero gets off, on
 *       foot without its shield, and its rhino is spawned where it stood. Side 1 plays a Musketeer
 *       and a Knight to meet them.
 * </ul>
 *
 * <p>A side's plays are given in order, each as soon as its tick has come, its card is in the hand
 * and the side can pay for it. The deal is the first, by the players' words counted from 0, under
 * which every play is given before the end. An ability tap is given, as a play is, once its tick
 * has come and the button of the champion slot that follows its card can be tapped. Built and
 * written as {@link WriteTrace} does, after crforge's {@code desktop/src/main/java/org/crforge/desktop/replay/ExampleReplay.java} @
 * a6bf6f4f4a54212dc10ed70ee4b3fa0b00c8085c.
 */
public final class WriteActorTrace {

  /**
   * A card a side plays at a point, no earlier than a tick; or, as an {@link #ability}, the tap of
   * the button of the champion slot that follows the card, no earlier than a tick.
   */
  record Play(int side, String card, int tick, int x, int y, boolean tap) {

    Play(int side, String card, int tick, int x, int y) {
      this(side, card, tick, x, y, false);
    }

    /** The tap of the ability button of the slot that follows a side's card. */
    static Play ability(int side, String card, int tick) {
      return new Play(side, card, tick, 0, 0, true);
    }
  }

  /** A battle to write: the decks and their slot flags, the plays, and the tick it ends on. */
  record Script(
      String file,
      List<String> deck0,
      int[] slots0,
      List<String> deck1,
      int[] slots1,
      List<Play> plays,
      int endTick) {}

  private static final int LEFT_LANE_X = 3500;

  private static final int RIGHT_LANE_X = 14500;

  private static final List<String> MINION_GIANT_DECK =
      List.of("MinionGiant", "Musketeer", "Knight", "Archer", "Arrows", "Fireball", "Giant", "Goblins");

  static final Script MINION_GIANT =
      new Script(
          "minion-giant.json",
          MINION_GIANT_DECK,
          new int[MINION_GIANT_DECK.size()],
          MINION_GIANT_DECK,
          new int[MINION_GIANT_DECK.size()],
          List.of(
              new Play(0, "MinionGiant", 170, LEFT_LANE_X, 11500),
              new Play(1, "Musketeer", 330, LEFT_LANE_X, 23500)),
          800);

  /** Side 0: the ElectroGiant in the evolution slot, the IceWizard in the hero slot. */
  private static final List<String> FORMS_DECK_0 =
      List.of("ElectroGiant", "IceWizard", "Skeletons", "IceSpirits", "Bats", "Knight", "Arrows", "Fireball");

  private static final int[] FORMS_SLOTS_0 = {
    MatchSide.EVOLUTION_SLOT, MatchSide.HERO_SLOT, 0, 0, 0, 0, 0, 0
  };

  /** Side 1: the Valkyrie and the Tombstone in the hero slots. */
  private static final List<String> FORMS_DECK_1 =
      List.of("Valkyrie", "Tombstone", "Skeletons", "IceSpirits", "Knight", "Archer", "Arrows", "Zap");

  private static final int[] FORMS_SLOTS_1 = {
    MatchSide.HERO_SLOT, MatchSide.HERO_SLOT, 0, 0, 0, 0, 0, 0
  };

  static final Script FORMS =
      new Script(
          "3d-forms.json",
          FORMS_DECK_0,
          FORMS_SLOTS_0,
          FORMS_DECK_1,
          FORMS_SLOTS_1,
          List.of(
              // The first ElectroGiant counts the evolution slot to its DarkElixirCost, 1, at the
              // back of side 0's half, so it walks the left lane.
              new Play(0, "ElectroGiant", 0, LEFT_LANE_X, 2500),
              new Play(0, "Skeletons", 0, RIGHT_LANE_X, 9000),
              new Play(0, "IceSpirits", 0, RIGHT_LANE_X, 9000),
              new Play(0, "IceWizard", 0, RIGHT_LANE_X, 8000),
              new Play(0, "Bats", 0, RIGHT_LANE_X, 8000),
              // Back in the hand after four plays, and evolved.
              new Play(0, "ElectroGiant", 0, RIGHT_LANE_X, 2500),
              new Play(1, "Valkyrie", 300, LEFT_LANE_X, 22000),
              new Play(1, "Tombstone", 300, RIGHT_LANE_X, 23000)),
          2400);

  /** Side 0: the Ronin, and the Goblins in a hero slot. */
  private static final List<String> RANDOM_DECK_0 =
      List.of("Ronin", "Goblins", "Skeletons", "IceSpirits", "Knight", "Archer", "Arrows", "Fireball");

  private static final int[] RANDOM_SLOTS_0 = {0, MatchSide.HERO_SLOT, 0, 0, 0, 0, 0, 0};

  private static final List<String> RANDOM_DECK_1 =
      List.of("Knight", "Archer", "Skeletons", "IceSpirits", "Musketeer", "Arrows", "Zap", "Fireball");

  static final Script RANDOM =
      new Script(
          "3d-random.json",
          RANDOM_DECK_0,
          RANDOM_SLOTS_0,
          RANDOM_DECK_1,
          new int[RANDOM_DECK_1.size()],
          List.of(
              new Play(0, "Ronin", 0, LEFT_LANE_X, 9000),
              new Play(0, "Goblins", 0, RIGHT_LANE_X, 9000),
              new Play(1, "Knight", 300, LEFT_LANE_X, 22000)),
          2000);

  /**
   * Side 0 meets the heroes with Skeletons only. The Giant is not in its evolution slot: when this
   * trace was first written, crforge refused the evolved Giant's row and halted the battle
   * (docs/findings/3d-more-actors.md, "The attack sequences' trace"). crforge plays it since the
   * fork's upstream merge (data 17.456.261206); adding it to a trace is #114's.
   * The cards past Skeletons are filler that side 0 never plays; they stay so the deal, and the
   * committed trace, do not change.
   */
  private static final List<String> SEQUENCES_DECK_0 =
      List.of("Skeletons", "IceSpirits", "Bats", "Knight", "Archer", "Giant", "Arrows", "Fireball");

  /** Side 1: the Berserker and the Bowler in the hero slots. */
  private static final List<String> SEQUENCES_DECK_1 =
      List.of("Berserker", "Bowler", "Skeletons", "IceSpirits", "Knight", "Archer", "Arrows", "Zap");

  private static final int[] SEQUENCES_SLOTS_1 = {
    MatchSide.HERO_SLOT, MatchSide.HERO_SLOT, 0, 0, 0, 0, 0, 0
  };

  static final Script SEQUENCES =
      new Script(
          "3d-sequences.json",
          SEQUENCES_DECK_0,
          new int[SEQUENCES_DECK_0.size()],
          SEQUENCES_DECK_1,
          SEQUENCES_SLOTS_1,
          List.of(
              new Play(1, "Bowler", 200, RIGHT_LANE_X, 24000),
              new Play(1, "Berserker", 200, RIGHT_LANE_X, 22000),
              // Once the Berserker attacks side 0's tower: its bear form, under its buff.
              Play.ability(1, "Berserker", 400),
              // Once the Bowler attacks the tower with its plain roll: its siege, which picks the
              // close roll for the Skeletons beside it and the far roll for the tower after them.
              Play.ability(1, "Bowler", 500),
              new Play(0, "Skeletons", 500, RIGHT_LANE_X, 10000)),
          1000);

  /** Side 0: the Wizard in a hero slot. */
  private static final List<String> WINGS_DECK_0 =
      List.of("Wizard", "Skeletons", "IceSpirits", "Bats", "Knight", "Archer", "Arrows", "Fireball");

  private static final int[] WINGS_SLOTS_0 = {MatchSide.HERO_SLOT, 0, 0, 0, 0, 0, 0, 0};

  private static final List<String> WINGS_DECK_1 =
      List.of("Knight", "Archer", "Skeletons", "IceSpirits", "Musketeer", "Arrows", "Zap", "Fireball");

  static final Script WINGS =
      new Script(
          "3d-wings.json",
          WINGS_DECK_0,
          WINGS_SLOTS_0,
          WINGS_DECK_1,
          new int[WINGS_DECK_1.size()],
          List.of(
              // Its ability is never tapped, so it stays on the ground as WizardHero, never
              // WizardHero_air, which is still a stand-in (#66).
              new Play(0, "Wizard", 0, LEFT_LANE_X, 2500),
              new Play(1, "Skeletons", 300, LEFT_LANE_X, 19000)),
          700);

  /** Side 0: the Knight in a hero slot. */
  private static final List<String> SHIELD_DECK_0 =
      List.of("Knight", "Skeletons", "IceSpirits", "Bats", "Archer", "Giant", "Arrows", "Fireball");

  private static final int[] SHIELD_SLOTS_0 = {MatchSide.HERO_SLOT, 0, 0, 0, 0, 0, 0, 0};

  private static final List<String> SHIELD_DECK_1 =
      List.of("Musketeer", "Knight", "Archer", "Skeletons", "IceSpirits", "Arrows", "Zap", "Fireball");

  static final Script SHIELD =
      new Script(
          "3d-shield.json",
          SHIELD_DECK_0,
          SHIELD_SLOTS_0,
          SHIELD_DECK_1,
          new int[SHIELD_DECK_1.size()],
          List.of(
              new Play(0, "Knight", 0, LEFT_LANE_X, 9000),
              // As it walks: its ability, which gives it its shield (it deploys with none).
              Play.ability(0, "Knight", 200),
              new Play(1, "Musketeer", 300, LEFT_LANE_X, 23500)),
          1000);

  /** Side 0: the Angry Barbarians in the evolution slot, the Barbarian Barrel in a hero slot. */
  private static final List<String> PROPS_DECK_0 =
      List.of("AngryBarbarians", "BarbLog", "Skeletons", "IceSpirits", "Bats", "Knight", "Arrows", "Fireball");

  private static final int[] PROPS_SLOTS_0 = {
    MatchSide.EVOLUTION_SLOT, MatchSide.HERO_SLOT, 0, 0, 0, 0, 0, 0
  };

  private static final List<String> PROPS_DECK_1 =
      List.of("Knight", "Archer", "Skeletons", "IceSpirits", "Musketeer", "Arrows", "Zap", "Fireball");

  static final Script PROPS =
      new Script(
          "3d-props.json",
          PROPS_DECK_0,
          PROPS_SLOTS_0,
          PROPS_DECK_1,
          new int[PROPS_DECK_1.size()],
          List.of(
              // The first Angry Barbarians count the evolution slot, at the back of side 0's half.
              new Play(0, "AngryBarbarians", 0, LEFT_LANE_X, 2500),
              new Play(0, "Skeletons", 0, RIGHT_LANE_X, 9000),
              // Its barbarian comes out of the barrel holding another. Its ability, which throws it,
              // is not tapped: crforge did not offer it when this trace was first written. It does
              // since the fork's upstream merge (data 17.456.261206); tapping it is #167's.
              new Play(0, "BarbLog", 0, RIGHT_LANE_X, 9000),
              new Play(0, "IceSpirits", 0, RIGHT_LANE_X, 9000),
              new Play(0, "Bats", 0, RIGHT_LANE_X, 8000),
              // Back in the hand after four plays, and evolved: each holds its spear, throws it as its
              // attack sequence's second step, and fights on without it.
              new Play(0, "AngryBarbarians", 0, LEFT_LANE_X, 9000),
              new Play(1, "Knight", 300, LEFT_LANE_X, 22000),
              new Play(1, "Musketeer", 300, RIGHT_LANE_X, 23500)),
          // Before the evolved Angry Barbarians take side 1's king tower, which ends the match.
          1040);

  /** Side 0: the Electro Wizard and the Elite Archer in the hero slots. */
  private static final List<String> HEROES_DECK_0 =
      List.of("ElectroWizard", "EliteArcher", "Skeletons", "IceSpirits", "Bats", "Knight", "Arrows", "Fireball");

  private static final int[] HEROES_SLOTS_0 = {
    MatchSide.HERO_SLOT, MatchSide.HERO_SLOT, 0, 0, 0, 0, 0, 0
  };

  /** Side 1: the Mega Minion in a hero slot. */
  private static final List<String> HEROES_DECK_1 =
      List.of("MegaMinion", "Knight", "Archer", "Skeletons", "IceSpirits", "Musketeer", "Arrows", "Zap");

  private static final int[] HEROES_SLOTS_1 = {MatchSide.HERO_SLOT, 0, 0, 0, 0, 0, 0, 0};

  static final Script HEROES =
      new Script(
          "3d-heroes.json",
          HEROES_DECK_0,
          HEROES_SLOTS_0,
          HEROES_DECK_1,
          HEROES_SLOTS_1,
          List.of(
              new Play(0, "ElectroWizard", 0, LEFT_LANE_X, 6000),
              new Play(0, "EliteArcher", 0, RIGHT_LANE_X, 6000),
              new Play(1, "MegaMinion", 0, LEFT_LANE_X, 24000),
              new Play(1, "Knight", 300, LEFT_LANE_X, 22000),
              // Once the Electro Wizard fights: its ability, whose attacks are its sequence's steps
              // 1 and 2, which the client never switches to (docs/findings/3d-more-actors.md).
              Play.ability(0, "ElectroWizard", 400)),
          1000);

  /** Side 0: the Dark Prince in a hero slot. */
  private static final List<String> DARK_PRINCE_DECK_0 =
      List.of("DarkPrince", "Archer", "Skeletons", "IceSpirits", "Bats", "Knight", "Arrows", "Fireball");

  private static final int[] DARK_PRINCE_SLOTS_0 = {MatchSide.HERO_SLOT, 0, 0, 0, 0, 0, 0, 0};

  private static final List<String> DARK_PRINCE_DECK_1 =
      List.of("Knight", "Archer", "Skeletons", "IceSpirits", "Musketeer", "Arrows", "Zap", "Fireball");

  static final Script DARK_PRINCE =
      new Script(
          "3d-darkprince.json",
          DARK_PRINCE_DECK_0,
          DARK_PRINCE_SLOTS_0,
          DARK_PRINCE_DECK_1,
          new int[DARK_PRINCE_DECK_1.size()],
          List.of(
              new Play(0, "DarkPrince", 0, LEFT_LANE_X, 9000),
              new Play(1, "Musketeer", 200, LEFT_LANE_X, 23500),
              // As it rides: its ability, which gets the hero off on foot, without its shield, and
              // spawns its rhino where it stood (docs/findings/3d-more-actors.md).
              Play.ability(0, "DarkPrince", 300),
              new Play(1, "Knight", 400, LEFT_LANE_X, 22000)),
          1000);

  static final List<Script> SCRIPTS =
      List.of(MINION_GIANT, FORMS, RANDOM, SEQUENCES, WINGS, SHIELD, PROPS, HEROES, DARK_PRINCE);

  private static final String ARENA = "Arena1";

  private static final int MAX_DEALS = 1000;

  private WriteActorTrace() {
    // Utility class
  }

  public static void main(String[] args) throws IOException {
    GameTables tables = GameTables.loadConfigured();
    Path folder = Path.of(args[0]);
    for (Script script : SCRIPTS) {
      write(tables, script, folder.resolve(script.file()));
    }
  }

  static void write(GameTables tables, Script script, Path file) throws IOException {
    BattleSession session = null;
    for (int word = 0; word < MAX_DEALS && session == null; word++) {
      session = played(tables, script, word);
    }
    if (session == null) {
      throw new IllegalStateException("no deal gives every play of " + script.file());
    }
    ScenarioWriter writer = new ScenarioWriter(tables);
    var document =
        writer.write(
            writer.plan(session.getBattle(), BattleSession.LEVEL, List.of(ARENA, ARENA)),
            session.tick());
    Files.createDirectories(file.toAbsolutePath().getParent());
    Files.writeString(
        file, new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(document) + "\n");
    System.out.println("Wrote " + file + " on data version " + tables.version());
  }

  /** The battle a deal plays to the end, or null when a play is not given before it. */
  private static BattleSession played(GameTables tables, Script script, int word) {
    Standard1v1Battle battle = new Standard1v1Battle(tables, BattleSession.LEVEL);
    battle.addPlayerData(1);
    battle.addPlayerData(1);
    battle.startLadderMatch(
        script.deck0(), script.deck1(), word, word, script.slots0().clone(), script.slots1().clone());
    BattleSession session = BattleSession.of(battle, Map.of());
    List<List<Play>> pending = List.of(new ArrayList<>(), new ArrayList<>());
    for (Play play : script.plays()) {
      pending.get(play.side()).add(play);
    }
    while (session.tick() < script.endTick()) {
      for (int side = 0; side < 2; side++) {
        List<Play> plays = pending.get(side);
        if (!plays.isEmpty() && give(session, plays.get(0))) {
          plays.remove(0);
        }
      }
      if (!session.step()) {
        throw new IllegalStateException(
            "the battle stopped on tick " + session.tick() + ": " + session.getHalted());
      }
    }
    return pending.get(0).isEmpty() && pending.get(1).isEmpty() ? session : null;
  }

  /** Gives a play when its tick has come, its card is in the hand and the side can pay. */
  private static boolean give(BattleSession session, Play play) {
    if (session.tick() < play.tick()) {
      return false;
    }
    if (play.tap()) {
      return tap(session, play);
    }
    int slot = slot(session, play.side(), play.card());
    if (slot < 0 || session.cardUnavailableReason(play.side(), slot) != null) {
      return false;
    }
    if (!session.play(play.side(), slot, play.x(), play.y())) {
      throw new IllegalStateException(
          "side " + play.side() + " could not play its " + play.card() + ": " + session.messages());
    }
    return true;
  }

  /** Taps the ability button of the champion slot that follows the play's card, when it can be. */
  private static boolean tap(BattleSession session, Play play) {
    for (int slot = 0; slot < BattleSession.ABILITY_SLOTS; slot++) {
      var view = session.abilityView(play.side(), slot);
      if (view == null || !play.card().equals(view.champion())) {
        continue;
      }
      if (session.abilityUnavailableReason(play.side(), slot) != null) {
        return false;
      }
      if (!session.useAbility(play.side(), slot)) {
        throw new IllegalStateException(
            "side " + play.side() + " could not tap its " + play.card() + "'s ability: "
                + session.messages());
      }
      return true;
    }
    return false;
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
}
