package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.crforge.presentation.AttackFrame;
import org.crforge.presentation.CardForm;
import org.crforge.presentation.CardPlayFrame;
import org.crforge.presentation.DashTimerFrame;
import org.crforge.presentation.DeathFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.ForcedAnimationFrame;
import org.crforge.presentation.MakerFrame;
import org.crforge.presentation.StrikeFrame;
import org.crforge.presentation.TickFrame;
import org.junit.jupiter.api.Test;

/** The rows a play puts down and the angle mark of a card with a second character: docs/findings/deploy.md. */
class CardPlaysTest {

  private static final HudData DATA =
      HudData.parse(
          """
          {"bars":{},"units":{},"labels":{},"fonts":{},"holdsOverlay":[],"dragObjectAlpha":50,"replayFraming":{"height":1,"offset":0},
           "cards":{
            "Knight":{"sc":"s","export":"k","evolved":"Knight_EV1","hero":"Knight_hero",
              "deployTimer":{"player":{"row":"Knight","ms":1000},"enemy":{"row":"Knight","ms":1000},"units":1}},
            "Knight_EV1":{"sc":"s","export":"k",
              "deployTimer":{"player":{"row":"Knight_EV1","ms":1000},"enemy":{"row":"Knight_EV1","ms":1000},"units":1}},
            "Knight_hero":{"sc":"s","export":"k",
              "deployTimer":{"player":{"row":"KnightHero","ms":1200},"enemy":{"row":"KnightHero","ms":1200},"units":1}},
            "Gang":{"sc":"s","export":"g","summonDelayMs":100,
              "deployTimer":{"player":{"row":"Stab","ms":1000},"enemy":{"row":"Stab","ms":1000},"units":2,
                "mark":{"angle":true,"delayMs":400}}},
            "Pair":{"sc":"s","export":"p",
              "deployTimer":{"player":{"row":"Boy","ms":1000},"enemy":{"row":"Boy","ms":1000},"units":2,
                "mark":{"angle":true,"delayMs":400}}},
            "Mirror":{"sc":"s","export":"m","mirror":true,"evolved":"Mirror_EV1"},
            "Zap":{"sc":"s","export":"z"}}}
          """);

  private static CardPlayFrame play(int side, String card, CardForm form, int x, int y, Integer... units) {
    return new CardPlayFrame(side, card, form, x, y, List.of(units));
  }

  private static EntityFrame unit(int id, int side, int x, int y) {
    return new EntityFrame(
        id, EntityKind.TROOP, side, "Stab", x, y, 500, 100, 100, 0, 0, false, false, EntityState.DEPLOYING, true, false,
        false, 0, 0, 0, 1, 0, 0, 0, List.of(), false, EntityFrame.NO_LEVEL, AttackFrame.NONE,
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  private static TickFrame frame(int tick, List<EntityFrame> entities, CardPlayFrame... plays) {
    return new TickFrame(
        tick, tick * 50, false, -1, entities, false, 1, List.of(), 0, 0, 0, 0, 0, List.<DeathFrame>of(),
        List.<StrikeFrame>of(), List.of(plays), List.of(), List.of());
  }

  private static List<String> rows(CardPlays plays, TickFrame frame) {
    List<String> rows = new ArrayList<>();
    plays.tick(frame).forEach(play -> rows.add(play.row()));
    return rows;
  }

  @Test
  void a_play_spawns_its_rows_effect_and_a_mirror_its_own_after_the_card_it_repeats() {
    CardPlays plays = new CardPlays(DATA);
    List<CardPlays.Play> told =
        plays.tick(
            frame(
                1, List.of(), play(0, "Knight", CardForm.EVOLVED, 100, 200), play(0, "Mirror", CardForm.EVOLVED, 300, 400),
                play(1, "Mirror", CardForm.BASIC, 500, 600)));
    assertThat(EffectsHook.spellPlays(told, DATA))
        .extracting(
            crforgerender.effects.Effects.Play::rows, crforgerender.effects.Effects.Play::side,
            crforgerender.effects.Effects.Play::x, crforgerender.effects.Effects.Play::y)
        .containsExactly(
            org.assertj.core.api.Assertions.tuple(List.of("Knight_EV1"), 0, 100f, 200f),
            org.assertj.core.api.Assertions.tuple(List.of("Knight_EV1", "Mirror"), 0, 300f, 400f),
            org.assertj.core.api.Assertions.tuple(java.util.Arrays.asList(null, "Mirror"), 1, 500f, 600f));
  }

  @Test
  void aPlayPutsDownItsFormsRowOrTheCardsOwn() {
    CardPlays plays = new CardPlays(DATA);
    assertThat(
            rows(
                plays,
                frame(
                    1,
                    List.of(),
                    play(0, "Knight", CardForm.BASIC, 0, 0),
                    play(0, "Knight", CardForm.EVOLVED, 0, 0),
                    play(0, "Knight", CardForm.HERO, 0, 0),
                    play(0, "Zap", CardForm.HERO, 0, 0))))
        .containsExactly("Knight", "Knight_EV1", "Knight_hero", "Zap");
  }

  @Test
  void aHeroPlaysTimerRunsOverItsHeroRow() {
    DeployTimers timers = new DeployTimers(DATA);
    timers.tick(frame(1, List.of(), play(0, "Knight", CardForm.HERO, 3500, 9500, 5)), 0, export -> null);
    assertThat(timers.plays()).hasSize(1);
    assertThat(DATA.deployTimer(timers.plays().get(0).row()).playerMs()).isEqualTo(1200);
  }

  @Test
  void aMirrorRepeatsItsSidesLastCardThatWasNotAMirrorInTheFormTold() {
    CardPlays plays = new CardPlays(DATA);
    // Nothing played before it: no card to repeat, no row.
    assertThat(rows(plays, frame(1, List.of(), play(0, "Mirror", CardForm.BASIC, 0, 0))))
        .containsExactly((String) null);
    rows(plays, frame(2, List.of(), play(0, "Knight", CardForm.BASIC, 0, 0), play(1, "Gang", CardForm.BASIC, 0, 0)));
    // Each side's own last card; a Mirror does not become the last card.
    assertThat(
            rows(
                plays,
                frame(
                    3,
                    List.of(),
                    play(0, "Mirror", CardForm.EVOLVED, 0, 0),
                    play(1, "Mirror", CardForm.BASIC, 0, 0),
                    play(0, "Mirror", CardForm.BASIC, 0, 0))))
        .containsExactly("Knight_EV1", "Gang", "Knight");
  }

  @Test
  void theAngleIsTheClientsWholeDegreesCounterClockwiseFromTheWidth() {
    assertThat(CardPlays.angle(0, 0)).isZero();
    assertThat(CardPlays.angle(1000, 0)).isZero();
    assertThat(CardPlays.angle(1000, 1000)).isEqualTo(45);
    assertThat(CardPlays.angle(0, 1000)).isEqualTo(90);
    assertThat(CardPlays.angle(-1000, 1000)).isEqualTo(135);
    assertThat(CardPlays.angle(-1000, 0)).isEqualTo(180);
    assertThat(CardPlays.angle(-1000, -1000)).isEqualTo(225);
    assertThat(CardPlays.angle(0, -1000)).isEqualTo(270);
    assertThat(CardPlays.angle(1000, -1000)).isEqualTo(315);
    // The table's whole degrees: atan(500 / 1000) is 26.57, its entry 27.
    assertThat(CardPlays.angle(1000, 500)).isEqualTo(27);
    assertThat(CardPlays.angle(500, 1000)).isEqualTo(63);
    assertThat(CardPlays.angle(1000, -500)).isEqualTo(333);
    // Just under the width's axis the table rounds to 0, and 360 - 0 is taken as 0.
    assertThat(CardPlays.angle(1000, -1)).isZero();
  }

  @Test
  void aCardWithASecondCharacterMarksEachUnitByItsOffsetsAngle() {
    // Pair: no SummonDeployDelay of its own, so D is its first row's DeployDelay, 400.
    List<EntityFrame> side1 = List.of(unit(7, 1, 4000, 10000), unit(8, 1, 3000, 11000));
    // Side 1 takes the angle as it is: unit 7 at 0 degrees (no mark), unit 8 at 90, 400 × 90 / 360.
    assertThat(marks(frame(1, side1, play(1, "Pair", CardForm.BASIC, 3000, 10000, 7, 8))))
        .isEqualTo(Map.of(8, 100));
    // Side 0 takes 360 less it: unit 7 a whole D, unit 8 400 × 270 / 360.
    List<EntityFrame> side0 = List.of(unit(7, 0, 4000, 10000), unit(8, 0, 3000, 11000));
    assertThat(marks(frame(1, side0, play(0, "Pair", CardForm.BASIC, 3000, 10000, 7, 8))))
        .isEqualTo(Map.of(7, 400, 8, 300));
  }

  @Test
  void thePlayedCardsOwnSummonDeployDelayIsTheAngleMarksDelayWhenSet() {
    // Gang's own SummonDeployDelay, 100, replaces its first row's DeployDelay.
    List<EntityFrame> units = List.of(unit(7, 1, 3000, 11000));
    assertThat(marks(frame(1, units, play(1, "Gang", CardForm.BASIC, 3000, 10000, 7)))).isEqualTo(Map.of(7, 25));
  }

  private static Map<Integer, Integer> marks(TickFrame frame) {
    return CardPlays.marks(new CardPlays(DATA).tick(frame), frame, DATA);
  }
}
