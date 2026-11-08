package crforgerender.audio;

import com.badlogic.gdx.Audio;
import com.badlogic.gdx.Gdx;
import java.util.Locale;
import java.util.Set;

/**
 * Where the live sound goes: the OpenAL output device that opened, or why there is none. libGDX
 * carries on without complaint when OpenAL opens no device, or only OpenAL Soft's null device, so
 * the window would look as if it played sound while nothing was heard. This says which it is.
 *
 * @param device the ALC device specifier of the device that opened, or null when sound is off
 * @param renderer the OpenAL implementation and its version, such as "OpenAL Soft 1.1 ALSOFT
 *     1.23.1", or null
 * @param backend which OpenAL Soft backend played, and which could not, from its log, or null when
 *     there is no log to read (AlsoftLog)
 * @param off why no sound is heard, or null when it plays
 */
public record AudioOutput(String device, String renderer, String backend, String off) {

  /** libGDX's audio over OpenAL on the desktop. Any other class opened no device. */
  static final String OPENAL_AUDIO = "com.badlogic.gdx.backends.lwjgl3.audio.OpenALLwjgl3Audio";

  /**
   * OpenAL Soft's devices that reach no speaker: its null backend, which it falls back to when no
   * sound system answers, and its wave-file writer.
   */
  static final Set<String> NO_OUTPUT = Set.of("No Output", "Wave File Writer");

  /** Whether sound reaches a real output device. */
  public boolean plays() {
    return off == null;
  }

  /** The one line the log gets. */
  public String line() {
    if (!plays()) {
      return "crforge-render: sound is off, and the battle plays on silent: " + why();
    }
    String details = details();
    return "crforge-render: sound plays on OpenAL device \""
        + device
        + "\""
        + (details.isEmpty() ? "" : " (" + details + ")");
  }

  /** Why sound is off, with what OpenAL said of itself; null when it plays. */
  public String why() {
    if (plays()) {
      return null;
    }
    String details = details();
    return off + (details.isEmpty() ? "" : " (" + details + ")");
  }

  private String details() {
    StringBuilder out = new StringBuilder();
    for (String part : new String[] {renderer, backend}) {
      if (part != null) {
        out.append(out.isEmpty() ? "" : "; ").append(part);
      }
    }
    return out.toString();
  }

  /** The same, with the backend OpenAL Soft's log names. */
  AudioOutput withBackend(String backend) {
    return new AudioOutput(device, renderer, backend, off);
  }

  /** Asks the running libGDX application which device its audio opened. */
  public static AudioOutput probe() {
    Audio audio = Gdx.audio;
    if (audio == null) {
      return new AudioOutput(null, null, null, "libGDX has no audio (no application is running)");
    }
    if (!audio.getClass().getName().equals(OPENAL_AUDIO)) {
      return new AudioOutput(
          null,
          null,
          null,
          "libGDX's audio is "
              + audio.getClass().getSimpleName()
              + ", not OpenAL, so no device opened (audio disabled, or OpenAL failed to start)");
    }
    try {
      return Alc.ask().withBackend(AlsoftLog.fromEnvironment());
    } catch (LinkageError | RuntimeException e) {
      return new AudioOutput(
          null, null, null, "OpenAL could not be asked which device opened: " + e);
    }
  }

  /**
   * Judges what OpenAL reported.
   *
   * @param device the current context's ALC device specifier, or null when there is no context
   * @param connected whether the device is still connected, or null when OpenAL cannot say
   * @param renderer the OpenAL implementation and its version, or null
   * @param linux whether this is Linux, where a missing sound library is the usual cause
   */
  static AudioOutput judge(String device, Boolean connected, String renderer, boolean linux) {
    String hint =
        linux
            ? ". On Linux and WSL, OpenAL Soft needs the PulseAudio client library (Ubuntu"
                + " package libpulse0) to reach PulseAudio, or WSLg's sound"
            : "";
    if (device == null) {
      return new AudioOutput(null, renderer, null, "OpenAL opened no output device" + hint);
    }
    if (NO_OUTPUT.contains(device)) {
      return new AudioOutput(
          null,
          renderer,
          null,
          "OpenAL opened only \"" + device + "\", which reaches no speaker" + hint);
    }
    if (Boolean.FALSE.equals(connected)) {
      return new AudioOutput(
          null, renderer, null, "OpenAL's device \"" + device + "\" is disconnected");
    }
    return new AudioOutput(device, renderer, null, null);
  }

  static boolean linux() {
    return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("linux");
  }
}
