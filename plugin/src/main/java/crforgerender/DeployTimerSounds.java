package crforgerender;

import crforgerender.audio.UiSound;
import java.util.List;
import org.crforge.presentation.TickFrame;

/**
 * The deploy timers' sounds alone, with no picture: what the plugin hands its audio each tick, for a
 * caller that plays the sound without the plugin, as the sound cue gate does (harness AudioReplay).
 * The timers' clips are not read, so no timer is drawn; the sounds need none (DeployTimers).
 */
public final class DeployTimerSounds {

  private final DeployTimers timers;

  private DeployTimerSounds(HudData data) {
    timers = new DeployTimers(data);
  }

  /** Over the HUD bake's cards. Throws as the plugin does when the bake is not on the classpath. */
  public static DeployTimerSounds baked() {
    return new DeployTimerSounds(ArtLibrary.Baked.hud());
  }

  /** Takes a tick and gives the sounds the timers make on it, as the plugin's whatever its view. */
  public List<UiSound> tick(TickFrame frame) {
    timers.tick(frame, DeployTimers.LISTENER_SIDE, export -> null);
    return timers.sounds();
  }
}
