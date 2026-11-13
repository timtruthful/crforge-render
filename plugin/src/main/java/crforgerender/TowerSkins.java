package crforgerender;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.crforge.presentation.BattleStart;
import org.crforge.presentation.TowerSkinFrame;

/**
 * Which tower skin set each side's towers are drawn in, by client 16.402.20's rule for a replay
 * (docs/provenance/hud.md, hud-021 and hud-028).
 *
 * <p>The client loads a replay's {@code battle.hbd[i].sk} as player {@code i}'s holder: {@code ats}
 * is the selected set (none when no set has that id). As the player is set, it takes the entry of
 * {@code ss} the home's random picks, or {@code Default}'s id when {@code ss} is empty, and makes that
 * the selected set only when {@code os} holds it. A building then asks the selected set for its names
 * only when that set is not {@code Default}. The arena's {@code FixedTowerSkinSet} and the game mode's
 * {@code SkinSet} are not followed: the API tells no arena, the one arena baked names none, and no
 * game mode crforge plays names one (hud-021).
 *
 * <p>Which entry the home's random picks from an {@code ss} of more than one is not established
 * (hud-028), so a side whose outcome depends on it is {@link Choice#UNKNOWN}, drawn in its rows' own
 * art: a tracked gap (docs/parity/README.md, {@code tower-skins}).
 */
final class TowerSkins {

  /** The {@code Default} set's id, which the client never asks for names. */
  static final int DEFAULT = 87000001;

  /** How a side's set came out. */
  enum Choice {
    /** No set to ask: the replay gives none, or its selected set is {@code Default} or no set. */
    NONE,
    /** A set other than {@code Default}, in {@link Side#set}. */
    SET,
    /**
     * The selected set's id names no row of the table, so the client has no set to ask either: the
     * bake keeps every row but {@code Default}.
     */
    NO_ROW,
    /** The selected set depends on the home's random pick from a longer {@code ss}, not followed. */
    UNKNOWN
  }

  /**
   * One side's outcome.
   *
   * @param choice how it came out
   * @param id the selected set's id, 0 when none is known
   * @param set the set the side's towers ask, or null
   */
  record Side(Choice choice, int id, Arena.SkinSet set) {

    static final Side NONE = new Side(Choice.NONE, 0, null);
  }

  private TowerSkins() {}

  /**
   * The id a player's selected set has once the player is set, or null when it depends on which
   * entry of a longer {@code ss} the home's random picks. 0 when the replay names none.
   */
  static Integer selectedId(TowerSkinFrame skin) {
    List<Integer> candidates = skin.ss().isEmpty() ? List.of(DEFAULT) : skin.ss();
    Set<Integer> outcomes = new HashSet<>();
    for (int candidate : candidates) {
      outcomes.add(candidate != 0 && skin.os().contains(candidate) ? candidate : skin.ats());
    }
    return outcomes.size() == 1 ? outcomes.iterator().next() : null;
  }

  /** A side's outcome from its player's skin data, against the baked sets. */
  static Side of(TowerSkinFrame skin, Map<Integer, Arena.SkinSet> sets) {
    Integer id = selectedId(skin);
    if (id == null) {
      return new Side(Choice.UNKNOWN, 0, null);
    }
    if (id == DEFAULT || id == 0) {
      return Side.NONE;
    }
    Arena.SkinSet set = sets.get(id);
    return set == null ? new Side(Choice.NO_ROW, id, null) : new Side(Choice.SET, id, set);
  }

  /** Each side's outcome for a battle start: side {@code i} is player {@code i}. */
  static Side[] of(BattleStart battle, Map<Integer, Arena.SkinSet> sets) {
    Side[] sides = {Side.NONE, Side.NONE};
    if (!battle.replay()) {
      return sides;
    }
    for (TowerSkinFrame skin : battle.towerSkins()) {
      if (skin.player() >= 0 && skin.player() < sides.length) {
        sides[skin.player()] = of(skin, sets);
      }
    }
    return sides;
  }
}
