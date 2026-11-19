package crforgerender.audio;

import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.crforge.presentation.BattleStart;
import org.crforge.presentation.TickFrame;

/**
 * The plugin's one door to sound: told the battle, its ticks and its refreshes, it reads the ticks
 * and writes nothing back, so the battle with it attached is the battle without it.
 *
 * <p>With no bake on the classpath it says so once and stays silent. The cue gate fails on that, and
 * the picture is unaffected. Playing on the device, it says once which device that is, or that sound
 * is off and why, and stays silent when it is (AudioOutput).
 */
public final class BattleAudio {

  private final Consumer<Cue> listener;

  private final CueRules rules;

  private final LiveOut live;

  private final Supplier<AudioOutput> probe;

  private final Consumer<String> say;

  private AudioOutput output;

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
    this(manifest, listener, AudioOutput::probe, System.err::println);
  }

  /** As above, asking {@code probe} where the sound goes and telling {@code say} the answer. */
  BattleAudio(
      AudioManifest manifest,
      Consumer<Cue> listener,
      Supplier<AudioOutput> probe,
      Consumer<String> say) {
    this.listener = listener;
    this.probe = probe;
    this.say = say;
    rules = manifest == null ? null : new CueRules(manifest);
    live = manifest == null || listener != null ? null : new LiveOut();
  }

  /**
   * Whether the device plays. Asked once, on the first tick or refresh, when the host's audio has
   * opened, and the answer is logged.
   */
  private boolean playing() {
    if (live == null) {
      return false;
    }
    if (output == null) {
      output = probe.get();
      say.accept(output.line());
    }
    return output.plays();
  }

  /** Where the sound goes, once a tick or refresh has asked; null before that or with no device. */
  public AudioOutput output() {
    return output;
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
    tick(frame, List.of());
  }

  /**
   * The battle moved one tick, and the picture worked out the interface's sounds of that tick, which
   * the ticks do not tell (the deploy timer's).
   */
  public void tick(TickFrame frame, List<UiSound> interfaceSounds) {
    tick(frame, interfaceSounds, HeldSpawns.NONE);
  }

  /**
   * As the other, with the units whose SpawnEffect the picture holds to their mark (HeldSpawns): it
   * sounds as their drop starts, not as they appear.
   */
  public void tick(TickFrame frame, List<UiSound> interfaceSounds, HeldSpawns spawns) {
    if (rules == null) {
      return;
    }
    List<Cue> cues = rules.tick(frame, interfaceSounds, spawns);
    if (listener != null) {
      cues.forEach(listener);
    } else if (playing()) {
      live.ticked(cues);
    }
  }

  /**
   * The viewer's input asked for interface sounds between ticks, such as a hand card's select sound,
   * which no tick tells: cued on the tick shown and played at the next refresh.
   *
   * @param tick the tick shown
   * @param interfaceSounds the sounds, each a global of the manifest
   */
  public void input(int tick, List<UiSound> interfaceSounds) {
    if (rules == null || interfaceSounds.isEmpty()) {
      return;
    }
    List<Cue> cues = rules.input(tick, interfaceSounds);
    if (listener != null) {
      cues.forEach(listener);
    } else if (playing()) {
      live.ticked(cues);
    }
  }

  /** The screen refreshed. */
  public void present() {
    if (playing()) {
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
