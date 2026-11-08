package crforgerender.audio;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Plays cues on the machine's audio device as the window runs. Wall-clock output, never part of a
 * gate: when a cue starts within its tick depends on the display, and the device does the mixing.
 * A refresh plays every sound of the ticks since the last, however many, and the last music they
 * asked for, which goes on playing if it is already on (docs/parity/audio.md).
 */
final class LiveOut {

  private final List<Cue> waiting = new ArrayList<>();

  private final Map<String, Sound> sounds = new HashMap<>();

  private Music music;

  private String musicEvent = "";

  /** Takes a tick's cues. */
  void ticked(List<Cue> cues) {
    waiting.addAll(cues);
  }

  /** Plays what the ticks since the last refresh asked for. */
  void refreshed() {
    Cue lastMusic = null;
    for (Cue cue : waiting) {
      if (cue.kind() == Cue.Kind.SOUND) {
        sound(cue);
      } else {
        lastMusic = cue;
      }
    }
    if (lastMusic != null) {
      music(lastMusic);
    }
    waiting.clear();
  }

  private void sound(Cue cue) {
    for (Cue.Placed part : cue.parts()) {
      if (part.start() != 0) {
        // The device starts a sound now: a timeline's later instrument would need a timer.
        continue;
      }
      Sound sound =
          sounds.computeIfAbsent(
              part.file(), file -> Gdx.audio.newSound(Gdx.files.classpath(AudioManifest.ROOT + file)));
      sound.play(volume(part), (float) StrictMath.pow(2, part.semitones() / 12), 0);
    }
  }

  private void music(Cue cue) {
    if (cue.event().equals(musicEvent)) {
      return;
    }
    stopMusic();
    musicEvent = cue.event();
    if (cue.kind() == Cue.Kind.MUSIC && !cue.parts().isEmpty()) {
      Cue.Placed part = cue.parts().get(0);
      music = Gdx.audio.newMusic(Gdx.files.classpath(AudioManifest.ROOT + part.file()));
      music.setLooping(cue.loops());
      music.setVolume(volume(part));
      music.play();
    }
  }

  private static float volume(Cue.Placed part) {
    return (float) Math.min(1, StrictMath.pow(10, part.gainDb() / 20));
  }

  private void stopMusic() {
    if (music != null) {
      music.stop();
      music.dispose();
      music = null;
    }
    musicEvent = "";
  }

  /** Forgets a battle's cues, as a new one starts. */
  void reset() {
    waiting.clear();
  }

  /** Lets go of the device's buffers. */
  void close() {
    reset();
    stopMusic();
    sounds.values().forEach(Sound::dispose);
    sounds.clear();
  }
}
