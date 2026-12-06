package crforgerender.audio;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Audio;
import com.badlogic.gdx.Gdx;
import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.crforge.presentation.BattleStart;
import org.crforge.presentation.TickFrame;
import org.junit.jupiter.api.Test;

/** The device report, and the battle's silence when there is no device: none of it needs one. */
class AudioOutputTest {

  @Test
  void aRealDeviceIsNamedWithItsRenderer() {
    AudioOutput output = AudioOutput.judge("Speakers (Realtek)", true, "OpenAL Soft 1.1", false);

    assertThat(output.plays()).isTrue();
    assertThat(output.device()).isEqualTo("Speakers (Realtek)");
    assertThat(output.line())
        .isEqualTo(
            "crforge-render: sound plays on OpenAL device \"Speakers (Realtek)\" (OpenAL Soft 1.1)");
  }

  @Test
  void aDeviceThatCannotSayWhetherItIsConnectedStillPlays() {
    assertThat(AudioOutput.judge("WSLg sink", null, null, true).line())
        .isEqualTo("crforge-render: sound plays on OpenAL device \"WSLg sink\"");
  }

  @Test
  void openAlSoftsNullDeviceIsSoundOffAndOnLinuxNamesTheMissingLibrary() {
    AudioOutput output = AudioOutput.judge("No Output", true, "OpenAL Soft 1.1", true);

    assertThat(output.plays()).isFalse();
    assertThat(output.device()).isNull();
    assertThat(output.line())
        .startsWith("crforge-render: sound is off, and the battle plays on silent: ")
        .contains("OpenAL opened only \"No Output\", which reaches no speaker")
        .contains("libpulse0");
  }

  @Test
  void theWaveWriterIsNoSpeakerEither() {
    assertThat(AudioOutput.judge("Wave File Writer", true, null, false).plays()).isFalse();
  }

  @Test
  void noDeviceAtAllIsSoundOffAndOffLinuxGivesNoLinuxHint() {
    AudioOutput output = AudioOutput.judge(null, null, null, false);

    assertThat(output.plays()).isFalse();
    assertThat(output.off()).isEqualTo("OpenAL opened no output device");
  }

  @Test
  void aDisconnectedDeviceIsSoundOff() {
    assertThat(AudioOutput.judge("Headphones", false, null, false).off())
        .isEqualTo("OpenAL's device \"Headphones\" is disconnected");
  }

  @Test
  void withNoApplicationOrAnotherAudioNoDeviceOpened() {
    Audio before = Gdx.audio;
    try {
      Gdx.audio = null;
      assertThat(AudioOutput.probe().off()).contains("libGDX has no audio");

      Gdx.audio = refusing();
      AudioOutput other = AudioOutput.probe();
      assertThat(other.plays()).isFalse();
      assertThat(other.off()).contains("not OpenAL, so no device opened");
    } finally {
      Gdx.audio = before;
    }
  }

  @Test
  void withSoundOffTheBattleSaysSoOnceAndNeverTouchesTheDevice() throws Exception {
    Audio before = Gdx.audio;
    Gdx.audio = refusing();
    List<String> said = new ArrayList<>();
    int[] asked = {0};
    try {
      BattleAudio audio =
          new BattleAudio(
              musicManifest(),
              null,
              () -> {
                asked[0]++;
                return AudioOutput.judge("No Output", true, null, true);
              },
              said::add);
      audio.battleStarted(new BattleStart(18000, 32000, 0, List.of(), 0, false));
      for (int tick = 0; tick < 4; tick++) {
        audio.tick(frame(tick));
        audio.present();
      }
      audio.close();

      assertThat(asked[0]).isEqualTo(1);
      assertThat(said).hasSize(1);
      assertThat(said.get(0)).startsWith("crforge-render: sound is off");
      assertThat(audio.output().plays()).isFalse();
    } finally {
      Gdx.audio = before;
    }
  }

  @Test
  void aBattleToldToAListenerNeverAsksForADevice() throws Exception {
    List<String> said = new ArrayList<>();
    List<Cue> heard = new ArrayList<>();
    BattleAudio audio =
        new BattleAudio(
            musicManifest(),
            heard::add,
            () -> {
              throw new AssertionError("asked for a device");
            },
            said::add);
    audio.battleStarted(new BattleStart(18000, 32000, 0, List.of(), 0, false));
    audio.tick(frame(0));
    audio.present();

    assertThat(heard).isNotEmpty();
    assertThat(said).isEmpty();
    assertThat(audio.output()).isNull();
  }

  /** An Audio that fails the test on any use. */
  private static Audio refusing() {
    return (Audio)
        Proxy.newProxyInstance(
            Audio.class.getClassLoader(),
            new Class<?>[] {Audio.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "hashCode":
                  return 0;
                case "equals":
                  return proxy == args[0];
                case "toString":
                  return "refusing";
                default:
                  break;
              }
              throw new AssertionError("the device was used: " + method.getName());
            });
  }

  private static AudioManifest musicManifest() throws Exception {
    return AudioManifest.read(
        new StringReader(
            String.join(
                "\n",
                "version\ttest",
                "global\tmusic:180\tb/m180",
                "event\tb/m180\t1\tevent:/b/m180",
                "choice\tb/m180\t0\t0\t100\t100\t-6\t0\ts/m180.wav\t1\t48000\t100\nmix\tb/m180\t0\t0\tbus:/Music")));
  }

  private static TickFrame frame(int tick) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(), false, 1, List.of(), 0, 180000 - tick * 50, 0, 0, 0,
        List.of(), List.of(), List.of(), List.of(), List.of());
  }
}
