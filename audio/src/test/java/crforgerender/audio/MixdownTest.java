package crforgerender.audio;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

class MixdownTest {

  private static final short[] STEADY = {1000, 1000, 1000, 1000, 1000, 1000, 1000, 1000};

  private static Cue cue(int tick, Cue.Kind kind, boolean loops, double gainDb) {
    Cue.Placed part = new Cue.Placed(0, 4, "s", gainDb, 0, 1, Mixdown.RATE, STEADY.length);
    return new Cue(tick, kind, "test", -1, -1, "b/s", loops, List.of(part));
  }

  @Test
  void aCueStartsExactlyOnItsTick() throws IOException {
    short[] mix = Mixdown.mix(List.of(cue(2, Cue.Kind.SOUND, false, 0)), 0, 3, file -> STEADY);
    assertThat(mix[2 * Mixdown.FRAMES_A_TICK * 2 - 2]).isZero();
    assertThat(mix[2 * Mixdown.FRAMES_A_TICK * 2]).isEqualTo((short) 1000);
    assertThat(mix[2 * Mixdown.FRAMES_A_TICK * 2 + 1]).isEqualTo((short) 1000);
  }

  @Test
  void gainIsInDecibels() throws IOException {
    short[] mix = Mixdown.mix(List.of(cue(0, Cue.Kind.SOUND, false, -20)), 0, 1, file -> STEADY);
    assertThat(mix[0]).isEqualTo((short) 100);
  }

  @Test
  void aSumIsClampedAndNotWrapped() throws IOException {
    short[] loud = {32000, 32000, 32000, 32000};
    short[] mix =
        Mixdown.mix(
            List.of(cue(0, Cue.Kind.SOUND, false, 0), cue(0, Cue.Kind.SOUND, false, 0)), 0, 1, file -> loud);
    assertThat(mix[0]).isEqualTo((short) 32767);
  }

  @Test
  void musicLoopsUntilTheNextMusicCue() throws IOException {
    List<Cue> cues =
        List.of(
            cue(0, Cue.Kind.MUSIC, true, 0),
            new Cue(2, Cue.Kind.MUSIC_STOP, "stop", -1, -1, "-", false, List.of()));
    short[] mix = Mixdown.mix(cues, 0, 4, file -> STEADY);
    assertThat(mix[(2 * Mixdown.FRAMES_A_TICK - 1) * 2]).isEqualTo((short) 1000);
    assertThat(mix[2 * Mixdown.FRAMES_A_TICK * 2]).isZero();
  }

  @Test
  void aWavRoundTrips() throws IOException {
    short[] values = {1, -2, 3, -4};
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    Mixdown.writeWav(values, out);
    assertThat(Mixdown.wavSamples(out.toByteArray())).containsExactly(values);
    assertThat(out.size()).isEqualTo(44 + 8);
  }
}
