package org.crforge.desktop.presentation;

import java.util.function.Consumer;
import org.crforge.desktop.battle.BattleAdapter;
import org.crforge.desktop.battle.BattleSession;
import org.crforge.presentation.TickFrame;

/**
 * The ticks the host would tell, for a harness with no window: {@link PresentationHost} is what tells
 * ticks, and it needs a renderer, and so a GL context. Its converter and event log are
 * package-private, so this class sits in their package. It is on the harness's classpath only and
 * never in the plugin.
 */
public final class HostTicks {

  private HostTicks() {}

  /**
   * Tells a session's present state, then each step, as {@link PresentationHost#follow} does: the
   * first frame carries no deaths, strikes or plays, and the log hears from the next step on; each
   * later frame carries the card plays run since the last. Clear the
   * session's step listener to stop; the log cannot be detached, and is left unread.
   */
  public static void follow(BattleSession session, Consumer<TickFrame> sink) {
    TickEventLog events = new TickEventLog();
    TickPlays plays = new TickPlays(session.getBattle());
    sink.accept(
        TickFrames.of(BattleAdapter.frame(session), events.drainDeaths(), events.drainStrikes(), plays.drain()));
    session.getBattle().getWorld().addObserver(events);
    session.setStepListener(
        () ->
            sink.accept(
                TickFrames.of(
                    BattleAdapter.frame(session), events.drainDeaths(), events.drainStrikes(), plays.drain())));
  }
}
