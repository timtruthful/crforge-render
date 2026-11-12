package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.crforge.presentation.AbilityFrame;
import org.crforge.presentation.CardFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.SideFrame;
import org.crforge.presentation.TickFrame;
import org.junit.jupiter.api.Test;

/** The deploy timer's rules: docs/findings/deploy.md. */
class DeployTimersTest {

  /** As sc/ui.sc holds both timer clips: 324 frames at 30 a second, {@code end} on frame 299. */
  private static final DeployTimers.Clip CLIP = new DeployTimers.Clip(324, 30, 299);

  private static final HudData DATA =
      HudData.parse(
          """
          {"bars":{},"units":{},"labels":{},"fonts":{},"replayFraming":{"height":1,"offset":0},
           "cards":{
            "Knight":{"sc":"hud_ui_spells","export":"k","evolved":"Knight_EV1",
              "deployTimer":{"player":{"row":"Knight","ms":1000},"enemy":{"row":"Knight","ms":1000},"units":1}},
            "Knight_EV1":{"sc":"hud_ui_spells","export":"k",
              "deployTimer":{"player":{"row":"Knight_EV1","ms":1000},"enemy":{"row":"Knight_EV1","ms":1000},"units":1}},
            "Spears":{"sc":"hud_ui_spells","export":"s","deployTimer":{"player":{"row":"Spear","ms":1000},"units":1}},
            "Archers":{"sc":"hud_ui_spells","export":"a",
              "deployTimer":{"player":{"row":"Archer","ms":1000},"enemy":{"row":"Archer","ms":1000},"units":2}},
            "Zap":{"sc":"hud_ui_spells","export":"z"}}}
          """);

  private static CardFrame card(String name, boolean evolved) {
    return new CardFrame(name, 3, 11, false, true, 0, 0, evolved);
  }

  private static SideFrame side(int side, CardFrame... hand) {
    return new SideFrame(side, 50_000, 5, 0, List.of(hand), CardFrame.NONE, List.<AbilityFrame>of(), 0);
  }

  private static EntityFrame unit(int id, int side, String name, int x, int y) {
    return new EntityFrame(
        id, EntityKind.TROOP, side, name, x, y, 500, 100, 100, 0, 0, false, false, EntityState.DEPLOYING, true, false,
        false, 0, 0, 0, 1, 0, 0, 0, List.of(), false);
  }

  private static TickFrame frame(int tick, List<SideFrame> sides, EntityFrame... entities) {
    return new TickFrame(tick, tick * 50, false, -1, List.of(entities), false, 1, sides, 0, 0, 0, 0, 0);
  }

  private static DeployTimers.Clip clip(String export) {
    return CLIP;
  }

  @Test
  void theDeployTimesFramesRunToEndThenTheRestAtTheClipsRateThenItGoes() {
    assertThat(DeployTimers.frame(CLIP, 1000, 0)).isZero();
    // 500 of 1000 ms: half of 299, rounded.
    assertThat(DeployTimers.frame(CLIP, 1000, 500)).isEqualTo(150);
    assertThat(DeployTimers.frame(CLIP, 1000, 950)).isEqualTo(284);
    // Then 24 frames at 30 a second: 800 ms.
    assertThat(DeployTimers.frame(CLIP, 1000, 1000)).isEqualTo(299);
    assertThat(DeployTimers.frame(CLIP, 1000, 1400)).isEqualTo(311);
    assertThat(DeployTimers.frame(CLIP, 1000, 1750)).isEqualTo(322);
    assertThat(DeployTimers.frame(CLIP, 1000, 1800)).isEqualTo(-1);
  }

  @Test
  void aDeployTimeOfNoLengthShowsOnlyTheRest() {
    assertThat(DeployTimers.frame(CLIP, 0, 0)).isEqualTo(299);
  }

  @Test
  void aCardLeavingTheHandShowsATimerAtItsOneUnitUntilItHasRun() {
    DeployTimers timers = new DeployTimers(DATA);
    timers.tick(frame(10, List.of(side(0, card("Knight", false)), side(1))), 0, DeployTimersTest::clip);
    timers.tick(
        frame(11, List.of(side(0, card("Zap", false)), side(1)), unit(5, 0, "Knight", 3500, 9500)),
        0,
        DeployTimersTest::clip);
    assertThat(timers.timers()).containsExactly(new DeployTimers.Timer(5, 0, 3500, 9500, 11, 1000));
    // 1000 ms of deploy and 800 of the rest: gone on the 36th tick after it started.
    for (int tick = 12; tick <= 46; tick++) {
      timers.tick(frame(tick, List.of(side(0, card("Zap", false)), side(1))), 0, DeployTimersTest::clip);
    }
    assertThat(timers.timers()).hasSize(1);
    timers.tick(frame(47, List.of(side(0, card("Zap", false)), side(1))), 0, DeployTimersTest::clip);
    assertThat(timers.timers()).isEmpty();
  }

  @Test
  void aCardOfSeveralUnitsASpellOrAFirstTickShowNone() {
    DeployTimers timers = new DeployTimers(DATA);
    timers.tick(
        frame(1, List.of(side(0, card("Archers", false), card("Zap", false)), side(1)), unit(1, 0, "Archer", 1, 1)),
        0,
        DeployTimersTest::clip);
    timers.tick(
        frame(2, List.of(side(0), side(1)), unit(2, 0, "Archer", 3000, 9500), unit(3, 0, "Archer", 4000, 9500)),
        0,
        DeployTimersTest::clip);
    assertThat(timers.timers()).isEmpty();
  }

  @Test
  void theOtherSidesPlayReadsItsSummonCharacterAlone() {
    DeployTimers timers = new DeployTimers(DATA);
    timers.tick(frame(1, List.of(side(0), side(1, card("Spears", false)))), 0, DeployTimersTest::clip);
    timers.tick(frame(2, List.of(side(0), side(1)), unit(4, 1, "Spear", 3500, 22500)), 0, DeployTimersTest::clip);
    assertThat(timers.timers()).isEmpty();
    // Seen from side 1, the same play is the viewer's own.
    DeployTimers own = new DeployTimers(DATA);
    own.tick(frame(1, List.of(side(0), side(1, card("Spears", false)))), 1, DeployTimersTest::clip);
    own.tick(frame(2, List.of(side(0), side(1)), unit(4, 1, "Spear", 3500, 22500)), 1, DeployTimersTest::clip);
    assertThat(own.timers()).hasSize(1);
  }

  @Test
  void anEvolvedPlayReadsItsEvolvedCardsRow() {
    DeployTimers timers = new DeployTimers(DATA);
    timers.tick(frame(1, List.of(side(0, card("Knight", true)), side(1))), 0, DeployTimersTest::clip);
    timers.tick(frame(2, List.of(side(0), side(1)), unit(6, 0, "Knight_EV1", 3500, 9500)), 0, DeployTimersTest::clip);
    assertThat(timers.timers()).extracting(DeployTimers.Timer::id).containsExactly(6);
  }
}
