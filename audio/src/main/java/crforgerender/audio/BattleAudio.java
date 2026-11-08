package crforgerender.audio;

import com.badlogic.gdx.Gdx;
import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;
import org.crforge.presentation.BattleStart;
import org.crforge.presentation.TickFrame;

/**
 * The plugin's one door to sound: told the battle, its ticks and its refreshes, it reads the ticks
 * and writes nothing back, so the battle with it attached is the battle without it.
 *
 * <p>With no bake on the classpath it says so once and stays silent. The cue gate fails on that, and
 * the picture is unaffected.
 */
public final class BattleAudio {

  private final Consumer<Cue> listener;

  private final CueRules rules;

  private final LiveOut live;

  /**
   * Over the baked manifest, for the plugin.
   *
   * @param listener what hears each cue, or null for the device
   */
  public BattleAudio(Consumer<Cue> listener) {
    this(baked(), listener);
  }

  /** Over a manifest, telling each cue to a listener, and playing only with no listener. */
  public BattleAudio(AudioManifest manifest, Consumer<Cue> listener) {
    this.listener = listener;
    rules = manifest == null ? null : new CueRules(manifest);
    live = manifest == null || listener != null ? null : new LiveOut();
  }

  private static AudioManifest baked() {
    try {
      AudioManifest manifest = AudioManifest.baked();
      if (manifest == null) {
        System.err.println("crforge-render: no baked audio, so the battle is silent (:audio:bake)");
      }
      return manifest;
    } catch (IOException e) {
      System.err.println("crforge-render: the baked audio could not be read: " + e);
      return null;
    }
  }

  /** A battle starts, or is told again from the tick shown, as after a step back. */
  public void battleStarted(BattleStart battle) {
    if (rules != null) {
      rules.reset();
    }
    if (live != null) {
      live.reset();
    }
  }

  /** The battle moved one tick. */
  public void tick(TickFrame frame) {
    if (rules == null) {
      return;
    }
    List<Cue> cues = rules.tick(frame);
    if (listener != null) {
      cues.forEach(listener);
    } else if (live != null && Gdx.audio != null) {
      live.ticked(cues);
    }
  }

  /** The screen refreshed. */
  public void present() {
    if (live != null && Gdx.audio != null) {
      live.refreshed();
    }
  }

  /** The presentation ends. */
  public void close() {
    if (live != null) {
      live.close();
    }
  }
}
