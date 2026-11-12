package crforgerender;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * How far each hand card stands raised towards the arena, by the client's rule for a selected card
 * (a code read of 16.402.20, docs/findings/hud.md, "Playing from the drawn hand"). When a card is
 * selected it moves 17 of its parent's units towards the arena over 0.24 s, reaching 5 units past and
 * swinging back ({@link Hud#move}); when it is let go it moves back the same way.
 *
 * <p>The client times the move by its frames, so a window's run times it by the wall clock. A card
 * is first seen at rest, and a new card in a slot starts at rest: the client starts it so at the end
 * of the new card's own arrival, which the renderer does not draw.
 */
final class CardRaise {

  /** How far a selected card stands raised, in its parent's units (16.402.20: 17). */
  static final float DISTANCE = 17;

  /** How long the move takes, in seconds (16.402.20: 0.24). */
  static final float SECONDS = 0.24f;

  /** The share of the move spent reaching past its end (16.402.20: 0.2). */
  private static final float REACH = 0.2f;

  /** How far past its end the move reaches, in the parent's units (16.402.20: 5). */
  private static final float OVERSHOOT = 5;

  /** The share of the move spent swinging back (16.402.20: 0.8). */
  private static final float SWING = 0.8f;

  /** At rest: no move under way. */
  private static final long SETTLED = Long.MIN_VALUE;

  private final LongSupplier nanos;

  /** Each hand slot's card, by side and slot. */
  private final Map<Long, State> states = new HashMap<>();

  /** @param nanos a monotonic clock in nanoseconds */
  CardRaise(LongSupplier nanos) {
    this.nanos = nanos;
  }

  /**
   * How far the card in a hand slot is raised towards the arena now, in its parent's units.
   *
   * @param side the side whose hand it is
   * @param slot the hand slot
   * @param card the card's name in the slot, which starts a new card at rest when it changes
   * @param selected whether it is the selected card
   */
  float raise(int side, int slot, String card, boolean selected) {
    long now = nanos.getAsLong();
    long key = ((long) side << 32) | (slot & 0xffffffffL);
    State state = states.get(key);
    if (state == null || !state.card.equals(card)) {
      state = new State(card, selected, SETTLED);
      states.put(key, state);
    } else if (state.selected != selected) {
      state.selected = selected;
      state.changed = now;
    }
    float to = selected ? DISTANCE : 0;
    if (state.changed == SETTLED) {
      return to;
    }
    float progress = (now - state.changed) / 1e9f / SECONDS;
    if (progress >= 1) {
      state.changed = SETTLED;
      return to;
    }
    return Hud.move(selected ? 0 : DISTANCE, to, progress, REACH, OVERSHOOT, SWING);
  }

  private static final class State {
    final String card;
    boolean selected;
    long changed;

    State(String card, boolean selected, long changed) {
      this.card = card;
      this.selected = selected;
      this.changed = changed;
    }
  }
}
