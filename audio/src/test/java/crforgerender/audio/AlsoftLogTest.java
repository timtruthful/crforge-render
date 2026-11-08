package crforgerender.audio;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class AlsoftLogTest {

  /** OpenAL Soft 1.23.1's log on a WSL with neither libpulse nor libasound, as it was observed. */
  private static final List<String> NO_SOUND_LIBRARY =
      List.of(
          "[ALSOFT] (II) Initializing library v1.23.1- ",
          "[ALSOFT] (II) Supported backends: pipewire, pulse, alsa, oss, jack, port, null, wave",
          "[ALSOFT] (WW) Failed to load libpipewire-0.3.so.0",
          "[ALSOFT] (WW) Failed to initialize backend \"pipewire\"",
          "[ALSOFT] (WW) Failed to load libpulse.so.0",
          "[ALSOFT] (WW) Failed to initialize backend \"pulse\"",
          "[ALSOFT] (WW) Failed to load libasound.so.2",
          "[ALSOFT] (WW) Failed to initialize backend \"alsa\"",
          "[ALSOFT] (II) Initialized backend \"oss\"",
          "[ALSOFT] (II) Added \"oss\" for playback",
          "[ALSOFT] (II) Added \"oss\" for capture",
          "[ALSOFT] (II) Opening default playback device",
          "[ALSOFT] (WW) Failed to open playback device: Could not open /dev/dsp: No such file or"
              + " directory",
          "[ALSOFT] (WW) Error generated on device (nil), code 0xa004");

  @Test
  void namesTheBackendWhatWasMissingAndWhyTheDeviceDidNotOpen() {
    assertThat(AlsoftLog.backend(NO_SOUND_LIBRARY))
        .isEqualTo(
            "OpenAL Soft backend \"oss\"; unavailable: pipewire (no libpipewire-0.3.so.0), pulse"
                + " (no libpulse.so.0), alsa (no libasound.so.2); oss could not open: Could not"
                + " open /dev/dsp: No such file or directory");
  }

  @Test
  void aBackendThatStartedIsNamedAlone() {
    assertThat(
            AlsoftLog.backend(
                List.of(
                    "[ALSOFT] (WW) Failed to load libpipewire-0.3.so.0",
                    "[ALSOFT] (WW) Failed to initialize backend \"pipewire\"",
                    "[ALSOFT] (II) Initialized backend \"pulse\"",
                    "[ALSOFT] (II) Added \"pulse\" for playback",
                    "[ALSOFT] (II) Added \"pulse\" for capture",
                    "[ALSOFT] (II) Opening default playback device")))
        .isEqualTo(
            "OpenAL Soft backend \"pulse\"; unavailable: pipewire (no libpipewire-0.3.so.0)");
  }

  @Test
  void aLogWithNothingAboutBackendsSaysNothing() {
    assertThat(AlsoftLog.backend(List.of("[ALSOFT] (II) Key drivers not found"))).isNull();
    assertThat(AlsoftLog.backend(List.of())).isNull();
  }

  @Test
  void theBackendJoinsTheLine() {
    AudioOutput off =
        AudioOutput.judge(null, null, null, true).withBackend(AlsoftLog.backend(NO_SOUND_LIBRARY));

    assertThat(off.line())
        .startsWith("crforge-render: sound is off, and the battle plays on silent: OpenAL opened no")
        .contains("libpulse0")
        .endsWith(
            "(OpenAL Soft backend \"oss\"; unavailable: pipewire (no libpipewire-0.3.so.0),"
                + " pulse (no libpulse.so.0), alsa (no libasound.so.2); oss could not open: Could"
                + " not open /dev/dsp: No such file or directory)");
  }
}
