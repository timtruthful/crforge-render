package crforgerender.harness;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import org.crforge.conformance.SmokeObserver;
import org.crforge.conformance.SmokeSchema;
import org.crforge.desktop.replay.ReplayPlayer;

/**
 * One line of a battle's simulation trace: crforge's own conformance observation of the battle at
 * its current tick ({@link SmokeObserver}, terminal-aware schema {@link SmokeSchema#V2}), written as
 * crforge's conformance run writes it: one JSON value, every object's fields in key order, no
 * spaces.
 *
 * <p>The observation holds the tick, the battle stream's RNG state, the match's end state, every
 * live entity (id, side, position, and for a character its row, state and hit points) and each
 * side's elixir, hand, queue and refill cooldown. Two battles with equal lines on every tick are the
 * same battle in everything that schema reads; it is not every field the simulator holds.
 */
final class SimTrace {

  /** As crforge's {@code ReplaySmokeRun.OBSERVATION_WRITER}, which is package-private there. */
  private static final ObjectWriter WRITER =
      new ObjectMapper()
          .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
          .writer()
          .with(JsonNodeFeature.WRITE_PROPERTIES_SORTED);

  private SimTrace() {}

  /** The battle's observation at its current tick, as one line without its newline. */
  static String line(ReplayPlayer player) {
    try {
      return WRITER.writeValueAsString(
          SmokeObserver.observe(player.getSession().getBattle(), SmokeSchema.V2));
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("an observation could not be written", e);
    }
  }
}
