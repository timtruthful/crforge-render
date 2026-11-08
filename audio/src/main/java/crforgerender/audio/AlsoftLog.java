package crforgerender.audio;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which backend OpenAL Soft played through, read from its own log: its API does not say. The log is
 * written when {@code ALSOFT_LOGFILE} names a file and {@code ALSOFT_LOGLEVEL} is 3, as the Gradle
 * tasks that open a window set them; otherwise there is nothing to read and the backend goes unnamed.
 */
final class AlsoftLog {

  private static final Pattern LOAD_FAILED = Pattern.compile("Failed to load (\\S+)");

  private static final Pattern INIT_FAILED =
      Pattern.compile("Failed to initialize backend \"([^\"]+)\"");

  private static final Pattern PLAYBACK = Pattern.compile("Added \"([^\"]+)\" for playback");

  private static final Pattern OPEN_FAILED = Pattern.compile("Failed to open playback device: (.*)");

  private AlsoftLog() {}

  /** The backend summary from the log {@code ALSOFT_LOGFILE} names, or null. */
  static String fromEnvironment() {
    String file = System.getenv("ALSOFT_LOGFILE");
    if (file == null || file.isBlank()) {
      return null;
    }
    try {
      return backend(Files.readAllLines(Path.of(file), StandardCharsets.UTF_8));
    } catch (IOException | RuntimeException e) {
      return null;
    }
  }

  /**
   * Says which backend OpenAL Soft chose for playback, which it could not start and why, and why it
   * could not open the device if it could not; null when the log says none of that.
   */
  static String backend(List<String> lines) {
    Map<String, String> unavailable = new LinkedHashMap<>();
    String playback = null;
    String openFailed = null;
    String missing = null;
    for (String line : lines) {
      Matcher m;
      if ((m = LOAD_FAILED.matcher(line)).find()) {
        missing = m.group(1);
      } else if ((m = INIT_FAILED.matcher(line)).find()) {
        unavailable.put(m.group(1), missing);
        missing = null;
      } else if (playback == null && (m = PLAYBACK.matcher(line)).find()) {
        playback = m.group(1);
      } else if ((m = OPEN_FAILED.matcher(line)).find()) {
        openFailed = m.group(1).strip();
      }
    }
    List<String> parts = new ArrayList<>();
    if (playback != null) {
      parts.add("OpenAL Soft backend \"" + playback + "\"");
    } else if (!unavailable.isEmpty()) {
      parts.add("OpenAL Soft found no backend");
    }
    if (!unavailable.isEmpty()) {
      List<String> why = new ArrayList<>();
      unavailable.forEach(
          (name, library) -> why.add(name + (library == null ? "" : " (no " + library + ")")));
      parts.add("unavailable: " + String.join(", ", why));
    }
    if (openFailed != null) {
      parts.add((playback == null ? "" : playback + " ") + "could not open: " + openFailed);
    }
    return parts.isEmpty() ? null : String.join("; ", parts);
  }
}
