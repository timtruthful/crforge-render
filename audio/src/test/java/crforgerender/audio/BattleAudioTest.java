package crforgerender.audio;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.crforge.presentation.BattleStart;
import org.crforge.presentation.TickFrame;
import org.junit.jupiter.api.Test;

class BattleAudioTest {

  private static TickFrame frame(int tick) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(), false, 1, List.of(), 0, 180000 - tick * 50, 0, 0, 0,
        List.of(), List.of(), List.of(), List.of(), List.of());
  }

  @Test
  void withNoBakeTheBattleRunsSilentToItsCloseAndSaysWhy() throws IOException {
    assertThat(AudioManifest.baked()).isNull();
    List<Cue> heard = new ArrayList<>();
    ByteArrayOutputStream said = new ByteArrayOutputStream();
    PrintStream err = System.err;
    System.setErr(new PrintStream(said, true, StandardCharsets.UTF_8));
    try {
      for (BattleAudio audio : List.of(new BattleAudio(heard::add), new BattleAudio(null))) {
        audio.battleStarted(new BattleStart(18000, 32000, 0, List.of(), 0, false));
        for (int tick = 0; tick < 3; tick++) {
          audio.tick(frame(tick));
          audio.present();
        }
        audio.close();
      }
    } finally {
      System.setErr(err);
    }
    assertThat(heard).isEmpty();
    assertThat(said.toString(StandardCharsets.UTF_8))
        .contains("no baked audio, so the battle is silent (:audio:bake)");
  }

  @Test
  void withAManifestTheSameTicksAreHeard() throws Exception {
    AudioManifest manifest =
        AudioManifest.read(
            new StringReader(
                String.join(
                    "\n",
                    "version\ttest",
                    "global\tmusic:180\tb/m180",
                    "event\tb/m180\t1\tevent:/b/m180",
                    "choice\tb/m180\t0\t0\t100\t100\t-6\t0\ts/m180.wav\t1\t48000\t100\nmix\tb/m180\t0\t0\tbus:/Music")));
    List<Cue> heard = new ArrayList<>();
    BattleAudio audio = new BattleAudio(manifest, heard::add);
    audio.battleStarted(new BattleStart(18000, 32000, 0, List.of(), 0, false));
    audio.tick(frame(0));
    assertThat(heard).extracting(Cue::event).containsExactly("b/m180");
  }
}
