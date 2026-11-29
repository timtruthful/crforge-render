package crforgerender;

import crforgerender.audio.HeldSpawns;
import crforgerender.audio.UiSound;
import crforgerender.effects.ClipFacts;
import crforgerender.effects.DropHolds;
import crforgerender.effects.EffectTable;
import crforgerender.effects.MakerMarks;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.TickFrame;

/**
 * The interface's sounds the ticks do not tell, with no picture: what the plugin hands its audio each
 * tick, for a caller that plays the sound without the plugin, as the sound cue gate does (harness
 * AudioReplay). They are the deploy timers' (DeployTimers), then a card's arrival in a hand slot
 * (Hud.Tracker), in that order, as the plugin's. The timers' clips are not read, so no timer is drawn;
 * the sounds need none. With them, the units whose SpawnEffect is held to their mark (DropHolds), by
 * the same rule as the plugin's effects, the art read as from the audio's listener side.
 */
public final class InterfaceSounds {

  private final HudData data;

  private final DeployTimers timers;

  private final Hud.Tracker huds = new Hud.Tracker(clip -> 0);

  private final DropHolds drops = new DropHolds();

  private final java.util.function.Function<EntityFrame, String> holder;

  private final EffectTable table;

  private InterfaceSounds(HudData data, EffectTable table, Roster roster) {
    this.data = data;
    this.table = table;
    timers = new DeployTimers(data, table);
    holder =
        DropHolds.holder(
            table,
            new ClipFacts() {
              @Override
              public int frames(String sc, String export) {
                return 1;
              }

              @Override
              public int fps(String sc, String export) {
                return 0;
              }

              @Override
              public boolean directional(EntityFrame entity) {
                return EffectsHook.directional(roster, entity, DeployTimers.LISTENER_SIDE);
              }
            });
  }

  /** Over the bakes' cards, effects and roster. Throws as the plugin does when a bake is not on the classpath. */
  public static InterfaceSounds baked() {
    return new InterfaceSounds(ArtLibrary.Baked.hud(), ArtLibrary.Baked.effects(), ArtLibrary.Baked.roster());
  }

  /** Takes a tick and gives the interface's sounds on it, as the plugin's whatever its view. */
  public List<UiSound> tick(TickFrame frame) {
    timers.tick(frame, DeployTimers.LISTENER_SIDE, export -> null);
    drops.tick(frame, MakerMarks.with(CardPlays.marks(timers.plays(), frame, data), frame, table), holder);
    List<UiSound> sounds = new ArrayList<>(timers.sounds());
    huds.of(frame, DeployTimers.LISTENER_SIDE);
    sounds.addAll(huds.arrivalSounds());
    return List.copyOf(sounds);
  }

  /** The units whose SpawnEffect is held to their mark, as of the last tick taken. */
  public HeldSpawns spawns() {
    return spawns(drops);
  }

  /** The SpawnEffects a picture's held drops hold, for the audio. */
  static HeldSpawns spawns(DropHolds drops) {
    Set<Integer> released = new HashSet<>();
    for (DropHolds.Release release : drops.released()) {
      released.add(release.id());
    }
    return new HeldSpawns(drops.started(), released);
  }
}
