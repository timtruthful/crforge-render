package crforgerender.audio;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** The cues of a run as text, and their hash: the sound's regression gate, which needs no device. */
public final class CueLog {

  private final StringBuilder text = new StringBuilder();

  /** Adds a cue. */
  public void add(Cue cue) {
    text.append(cue.line());
  }

  /** The log so far. */
  public String text() {
    return text.toString();
  }

  /** The hash of the log so far. */
  public String sha256() {
    return sha256(text());
  }

  /** The hash of a log's text. */
  public static String sha256(String text) {
    try {
      return HexFormat.of()
          .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
