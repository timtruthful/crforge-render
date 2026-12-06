package crforgerender.audio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import org.crforge.presentation.BattleStart;
import org.crforge.presentation.TickFrame;
import org.junit.jupiter.api.Test;

/** A part's static bus gain, read from the bake's `mix` lines (audio-033). */
class BusGainTest {

  private static TickFrame frame(int tick) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(), false, 1, List.of(), 0, 180000 - tick * 50, 0, 0, 0,
        List.of(), List.of(), List.of(), List.of(), List.of());
  }

  private static AudioManifest manifest(String... mix) throws IOException {
    List<String> lines = new ArrayList<>(
        List.of(
            "version\ttest",
            "global\tmusic:180\tb/m180",
            "event\tb/m180\t1\tevent:/b/m180",
            "choice\tb/m180\t0\t0\t100\t100\t-6\t0.5\ts/m180.wav\t1\t48000\t100"));
    lines.addAll(List.of(mix));
    return AudioManifest.read(new StringReader(String.join("\n", lines)));
  }

  @Test
  void aPartsBusGainAddsToItsInstrumentsVolumeInTheCue() throws Exception {
    AudioManifest manifest = manifest("mix\tb/m180\t0\t-5\tbus:/Music/Arena/m180");
    AudioManifest.Part part = manifest.event("b/m180").parts().get(0);
    assertThat(part.busDb()).isEqualTo(-5.0);
    assertThat(part.group()).isEqualTo("bus:/Music/Arena/m180");
    List<Cue> heard = new ArrayList<>();
    BattleAudio audio = new BattleAudio(manifest, heard::add);
    audio.battleStarted(new BattleStart(18000, 32000, 0, List.of(), 0, false));
    audio.tick(frame(0));
    // The instrument's -6 dB and the buses' -5 dB: the cue holds their sum, the pitch is untouched.
    assertThat(heard.get(0).parts().get(0).gainDb()).isEqualTo(-11.0);
    assertThat(heard.get(0).parts().get(0).semitones()).isEqualTo(0.5);
    assertThat(heard.get(0).line()).contains(" -11.0000 0.5000");
  }

  @Test
  void aPartWithNoMixLineIsRefused() {
    assertThatThrownBy(() -> manifest()).isInstanceOf(IOException.class).hasMessageContaining("no mix line");
  }
}
