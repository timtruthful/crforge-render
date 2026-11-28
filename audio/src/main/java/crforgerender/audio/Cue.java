package crforgerender.audio;

import java.util.List;
import java.util.Locale;

/**
 * One thing the audio does, on a tick: what the regression gate holds, and all that any output plays.
 *
 * @param tick the battle tick it belongs to
 * @param kind what kind of thing it is
 * @param source the rule that made it, and the row for a unit's rule
 * @param entity the entity it belongs to, or -1 for the match's
 * @param side the entity's side, or -1 for the match's
 * @param event the event, in the manifest's bank/name form, or "-" for {@link Kind#MUSIC_STOP}
 * @param loops whether its timeline repeats
 * @param parts the samples chosen
 */
public record Cue(
    int tick, Kind kind, String source, int entity, int side, String event, boolean loops, List<Placed> parts) {

  /** What a cue does. */
  public enum Kind {
    /** Plays once, over whatever else is playing. */
    SOUND,
    /** Takes the one music channel. */
    MUSIC,
    /** Empties the music channel. */
    MUSIC_STOP
  }

  /**
   * A chosen sample, its place on the event's timeline at 48 kHz, and how long the place lasts. Its
   * gain is the instrument's and its entry's volume plus the static bus gain on its way to the master
   * bus ({@link AudioManifest.Part#busDb()}).
   */
  public record Placed(
      int start, int length, String file, double gainDb, double semitones, int channels, int rate, int frames) {}

  /** The cue as one line of the log. Only values that come from the trace and the bake. */
  public String line() {
    StringBuilder text = new StringBuilder();
    text.append(tick).append(' ').append(kind).append(' ').append(source).append(' ').append(entity);
    text.append(' ').append(side).append(' ').append(event).append(loops ? " loop" : " once");
    for (Placed part : parts) {
      text.append(" | ").append(part.start()).append(' ').append(part.length()).append(' ').append(part.file());
      text.append(String.format(Locale.ROOT, " %.4f %.4f", part.gainDb(), part.semitones()));
    }
    return text.append('\n').toString();
  }
}
