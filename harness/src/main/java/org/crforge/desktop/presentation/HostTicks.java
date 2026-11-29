package org.crforge.desktop.presentation;

import java.util.HashSet;
import java.util.List;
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
   * first frame carries no deaths, strikes, plays or dash moments, and the log hears from the next
   * step on; each later frame carries the card plays run since the last, each side's deploy area,
   * the tick's dash moments, the forced animations and the animation parameters, as the host's own
   * tell does. Clear the session's step listener to stop; the log cannot be detached, and is left
   * unread.
   */
  public static void follow(BattleSession session, Consumer<TickFrame> sink) {
    TickEventLog events = new TickEventLog();
    TickPlays plays = new TickPlays(session.getBattle());
    DeployAreas areas = new DeployAreas(session.getBattle());
    sink.accept(tell(session, events, plays, areas));
    session.getBattle().getWorld().addObserver(events);
    session.setStepListener(() -> sink.accept(tell(session, events, plays, areas)));
  }

  /** One tick's frame, as {@code PresentationHost.tellTick} builds it. */
  private static TickFrame tell(
      BattleSession session, TickEventLog events, TickPlays plays, DeployAreas areas) {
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
        session.match() == null ? List.of() : areas.sides(),
        events.drainDashes(),
        events.forcedAnimations(frame.tick(), present),
        events.animationParameters(present),
        events.drainAreaHitPasses(),
        events.makers(frame.tick(), present));
  }
}
