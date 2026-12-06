package crforgerender.harness;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import crforgerender.audio.AudioOutput;
import crforgerender.audio.BattleAudio;
import java.nio.file.Path;
import java.util.List;
import org.crforge.core.battle.data.GameTables;
import org.crforge.desktop.battle.BattleSession;
import org.crforge.desktop.presentation.HostTicks;
import org.crforge.desktop.replay.ReplayFile;
import org.crforge.desktop.replay.ReplayPlayer;
import org.crforge.presentation.BattleStart;

/**
 * Plays a replay's sound on the machine's audio device, at the battle's rate, with a hidden window
 * and no picture: the live path, which no gate covers. It names the OpenAL device that opened, and
 * fails when none did or when it reaches no speaker (OpenAL Soft's "No Output"), with the reason,
 * as it does on any failure of that path. It cannot say that the sound was right: that takes a
 * listener.
 */
public final class AudioDeviceCheck extends ApplicationAdapter {

  private final Path replayPath;

  private final int lastTick;

  private ReplayPlayer player;

  private BattleAudio audio;

  private long startedNanos;

  private int ticks;

  private Throwable failure;

  private AudioDeviceCheck(Path replayPath, int lastTick) {
    this.replayPath = replayPath;
    this.lastTick = lastTick;
  }

  /** Args: the replay, and the tick to stop at. */
  public static void main(String[] args) throws Exception {
    AudioDeviceCheck run = new AudioDeviceCheck(Path.of(args[0]), Integer.parseInt(args[1]));
    Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
    config.setInitialVisible(false);
    config.setWindowedMode(64, 64);
    config.setTitle("crforge-render audio check");
    new Lwjgl3Application(run, config);
    if (run.failure != null) {
      throw new IllegalStateException(
          "the live audio path failed: " + run.failure.getMessage(), run.failure);
    }
    System.out.println(
        "live audio path ran to tick " + run.ticks + " on a real output device, with no failure");
  }

  @Override
  public void create() {
    try {
      GameTables tables = GameTables.loadConfigured();
      ReplayFile replay = ReplayFile.read(replayPath, tables);
      player = new ReplayPlayer(replay, tables);
      BattleSession session = player.getSession();
      AudioOutput output = AudioOutput.probe();
      System.out.println("audio device: " + output.line());
      if (!output.plays()) {
        failure = new IllegalStateException("sound is off: " + output.why());
        Gdx.app.exit();
        return;
      }
      audio = new BattleAudio(null);
      audio.battleStarted(new BattleStart(0, 0, session.tick(), List.of(), 0, false));
      HostTicks.follow(session, audio::tick);
      startedNanos = System.nanoTime();
    } catch (Throwable t) {
      failure = t;
      Gdx.app.exit();
    }
  }

  @Override
  public void render() {
    if (failure != null || player == null) {
      return;
    }
    try {
      long wanted = (System.nanoTime() - startedNanos) / 50_000_000L;
      while (ticks < wanted && ticks < lastTick && player.stepOnce()) {
        ticks++;
      }
      audio.present();
      if (ticks >= lastTick || player.finished()) {
        audio.close();
        Gdx.app.exit();
      }
    } catch (Throwable t) {
      failure = t;
      Gdx.app.exit();
    }
  }
}
