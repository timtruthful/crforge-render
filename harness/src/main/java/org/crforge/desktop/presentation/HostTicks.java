package org.crforge.desktop.presentation;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.crforge.desktop.battle.BattleAdapter;
import org.crforge.desktop.battle.BattleFrame;
import org.crforge.desktop.battle.BattleSession;
import org.crforge.desktop.battle.EntityView;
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
    sink.accept(frame(session, events, plays));
    session.getBattle().getWorld().addObserver(events);
    session.setStepListener(() -> sink.accept(frame(session, events, plays)));
  }

  /**
   * A tick as the host tells it for what the sound reads: the deaths, strikes and card plays, and
   * since the fork's API 1.5 and 1.6 the area effects' hit passes and each character's maker, as
   * {@code PresentationHost.tellTick} builds them. The deploy areas, dashes, forced animations and
   * animation parameters are left out, as before.
   */
  private static TickFrame frame(BattleSession session, TickEventLog events, TickPlays plays) {
    BattleFrame frame = BattleAdapter.frame(session);
    Set<Integer> present = new HashSet<>();
    for (EntityView view : frame.entities()) {
      present.add(view.id());
    }
    return TickFrames.of(
        frame,
        events.drainDeaths(),
        events.drainStrikes(),
        plays.drain(),
        List.of(),
        List.of(),
        Map.of(),
        Map.of(),
        events.drainAreaHitPasses(),
        events.makers(frame.tick(), present));
  }
}
