package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;

import crforgerender.audio.UiSound;
import crforgerender.effects.EffectTable;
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
import org.crforge.presentation.MakerKind;
import org.crforge.presentation.StrikeFrame;
import org.crforge.presentation.TickFrame;
import org.junit.jupiter.api.Test;

/** The deploy timer's rules, its sounds and a play's marks: docs/findings/deploy.md. */
class DeployTimersTest {

  /** As sc/ui.sc holds both timer clips: 324 frames at 30 a second, {@code end} on frame 299. */
  private static final DeployTimers.Clip CLIP = new DeployTimers.Clip(324, 30, 299);

  private static final HudData DATA =
      HudData.parse(
          """
          {"bars":{},"units":{},"labels":{},"fonts":{},"holdsOverlay":[],"dragObjectAlpha":50,"replayFraming":{"height":1,"offset":0},
           "cards":{
            "Knight":{"sc":"hud_ui_spells","export":"k","evolved":"Knight_EV1",
              "deployTimer":{"player":{"row":"Knight","ms":1000},"enemy":{"row":"Knight","ms":1000},"units":1}},
            "Knight_EV1":{"sc":"hud_ui_spells","export":"k",
              "deployTimer":{"player":{"row":"Knight_EV1","ms":1000},"enemy":{"row":"Knight_EV1","ms":1000},"units":1}},
            "Spears":{"sc":"hud_ui_spells","export":"s","deployTimer":{"player":{"row":"Spear","ms":1000},"units":1}},
            "Archers":{"sc":"hud_ui_spells","export":"a",
              "deployTimer":{"player":{"row":"Archer","ms":1000},"enemy":{"row":"Archer","ms":1000},"units":2,
                "mark":{"delayMs":400,"ms":1000}}},
            "Giant":{"sc":"hud_ui_spells","export":"g",
              "deployTimer":{"player":{"row":"Giant","ms":1100},"enemy":{"row":"Giant","ms":1100},"units":1}},
            "Zap":{"sc":"hud_ui_spells","export":"z"}}}
          """);

  private static CardPlayFrame play(int side, String card, CardForm form, int x, int y, Integer... units) {
    return new CardPlayFrame(side, card, form, x, y, List.of(units));
  }

  private static TickFrame frame(int tick, CardPlayFrame... plays) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(), false, 1, List.of(), 0, 0, 0, 0, 0, List.<DeathFrame>of(),
        List.<StrikeFrame>of(), List.of(plays), List.of(), List.of());
  }

  /** The effects bake's rows a made unit's timer reads: bombs with no hit points, and their makers. */
  private static final EffectTable TABLE =
      EffectTable.parse(
          """
          {"ruins":[],"effects":{},"emitters":{},
           "rows":{
            "Bomb":{"BUILDING":{"deployTime":3000,"madeTimer":true}},
            "Bottle":{"BUILDING":{"deployTime":500,"madeTimer":true}},
            "Balloon":{"CHARACTER":{"deployTime":1000}},
            "Skeleton":{"CHARACTER":{"deployTime":1000,"deathSpawnDeployTime":700}},
            "Ram":{"CHARACTER":{"deployTime":1200}},
            "Knight":{"CHARACTER":{"deployTime":1000}}},
           "makers":{"actionSpawns":{"Throw":{"deployTime":2000},"Drop":{}},"deathSpawnDeployBuffs":{}}}
          """);

  private static EntityFrame made(int id, int side, String name, MakerKind kind, String maker, String row) {
    EntityFrame e =
        new EntityFrame(
            id, EntityKind.BUILDING, side, name, 4000, 12000, 500, 0, 0, 0, 0, false, false, EntityState.DEPLOYING,
            true, false, false, 0, 0, 0, 1, 0, 0, 0, List.of(), false, EntityFrame.NO_LEVEL,
            AttackFrame.NONE, EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE,
            EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
    return new EntityFrame(
        e.id(), e.kind(), e.side(), e.name(), e.x(), e.y(), e.radius(), e.hitPoints(), e.maxHitPoints(), e.shield(),
        e.maxShield(), e.air(), e.king(), e.state(), e.deploying(), e.hidden(), e.hasTarget(), e.targetX(),
        e.targetY(), e.headingX(), e.headingY(), e.aimX(), e.aimY(), e.height(), e.statuses(), e.isClone(), e.level(),
        e.attack(), e.chargeProgress(), e.charging(), e.forcedAnimation(), e.carrierId(), e.animationParameters(),
        new MakerFrame(99, maker, kind, 0, 1, row), false, 0, DashTimerFrame.NONE);
  }

  private static TickFrame entities(int tick, EntityFrame... entities) {
    return new TickFrame(tick, tick * 50, false, -1, List.of(entities), false, 1, List.of(), 0, 0, 0, 0, 0,
        List.of(), List.of(), List.of(), List.of(), List.of());
  }

  @Test
  void aBombTheBattleMakesShowsATimerAtItsPlaceOverTheDeployTimeItsMakerHands() {
    DeployTimers timers = new DeployTimers(DATA, TABLE);
    timers.tick(entities(10), 0, DeployTimersTest::clip);
    timers.tick(
        entities(
            11,
            made(1, 0, "Bomb", MakerKind.DEATH_SPAWN, "Balloon", ""),
            made(2, 1, "Bomb", MakerKind.DEATH_SPAWN, "Skeleton", ""),
            made(3, 0, "Bottle", MakerKind.ACTION, "Knight", "Throw"),
            made(4, 0, "Bottle", MakerKind.ACTION, "Knight", "Drop"),
            made(5, 0, "Bomb", MakerKind.RIDER, "Ram", ""),
            made(6, 0, "Knight", MakerKind.DEATH_SPAWN, "Balloon", ""),
            made(7, 0, "Bomb", MakerKind.IMPACT, "Knight", ""),
            made(8, 0, "Bomb", MakerKind.ACTION, "Knight", "Area_Summon")),
        0,
        DeployTimersTest::clip);
    // The dying row's DeathSpawnDeployTime when set, else the bomb's own; an ActionSpawn's DeployTime when
    // set, else the made row's; a rider's carrier's DeployTime.
    assertThat(timers.timers())
        .containsExactly(
            new DeployTimers.Timer(1, 0, 4000, 12000, 11, 3000),
            new DeployTimers.Timer(2, 1, 4000, 12000, 11, 700),
            new DeployTimers.Timer(3, 0, 4000, 12000, 11, 2000),
            new DeployTimers.Timer(4, 0, 4000, 12000, 11, 500),
            new DeployTimers.Timer(5, 0, 4000, 12000, 11, 1200));
    // Its sounds by the listener's side, as a play's.
    assertThat(timers.sounds())
        .containsExactly(
            new UiSound("deploy_timer_tick:player", 0),
            new UiSound("deploy_timer_tick:enemy", 1),
            new UiSound("deploy_timer_tick:player", 0),
            new UiSound("deploy_timer_tick:player", 0),
            new UiSound("deploy_timer_tick:player", 0));
  }

  @Test
  void aMadeUnitAlreadyThereOnTheFirstTickOrToldAgainMakesNone() {
    DeployTimers timers = new DeployTimers(DATA, TABLE);
    timers.tick(entities(10, made(1, 0, "Bomb", MakerKind.DEATH_SPAWN, "Balloon", "")), 0, DeployTimersTest::clip);
    timers.tick(entities(11, made(1, 0, "Bomb", MakerKind.DEATH_SPAWN, "Balloon", "")), 0, DeployTimersTest::clip);
    assertThat(timers.timers()).isEmpty();
    DeployTimers plays = new DeployTimers(DATA);
    plays.tick(entities(10), 0, DeployTimersTest::clip);
    plays.tick(entities(11, made(1, 0, "Bomb", MakerKind.DEATH_SPAWN, "Balloon", "")), 0, DeployTimersTest::clip);
    assertThat(plays.timers()).isEmpty();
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
  void aPlayShowsATimerAtItsPlacedPointUntilItHasRun() {
    DeployTimers timers = new DeployTimers(DATA);
    timers.tick(frame(11, play(0, "Knight", CardForm.BASIC, 3500, 9500, 5)), 0, DeployTimersTest::clip);
    assertThat(timers.timers()).containsExactly(new DeployTimers.Timer(5, 0, 3500, 9500, 11, 1000));
    // 1000 ms of deploy and 800 of the rest: gone on the 36th tick after it started.
    for (int tick = 12; tick <= 46; tick++) {
      timers.tick(frame(tick), 0, DeployTimersTest::clip);
    }
    assertThat(timers.timers()).hasSize(1);
    timers.tick(frame(47), 0, DeployTimersTest::clip);
    assertThat(timers.timers()).isEmpty();
  }

  @Test
  void aCardOfSeveralUnitsShowsItsTimerAtThePlacedPointNotAtAUnit() {
    DeployTimers timers = new DeployTimers(DATA);
    timers.tick(frame(2, play(0, "Archers", CardForm.BASIC, 3500, 9500, 2, 3)), 0, DeployTimersTest::clip);
    assertThat(timers.timers()).containsExactly(new DeployTimers.Timer(2, 0, 3500, 9500, 2, 1000));
  }

  @Test
  void aSpellShowsNone() {
    DeployTimers timers = new DeployTimers(DATA);
    timers.tick(frame(2, play(0, "Zap", CardForm.BASIC, 3500, 9500)), 0, DeployTimersTest::clip);
    assertThat(timers.timers()).isEmpty();
    assertThat(timers.sounds()).isEmpty();
  }

  @Test
  void theOtherSidesPlayReadsItsSummonCharacterAlone() {
    DeployTimers timers = new DeployTimers(DATA);
    timers.tick(frame(2, play(1, "Spears", CardForm.BASIC, 3500, 22500, 4)), 0, DeployTimersTest::clip);
    assertThat(timers.timers()).isEmpty();
    // Seen from side 1, the same play is the viewer's own.
    DeployTimers own = new DeployTimers(DATA);
    own.tick(frame(2, play(1, "Spears", CardForm.BASIC, 3500, 22500, 4)), 1, DeployTimersTest::clip);
    assertThat(own.timers()).hasSize(1);
  }

  @Test
  void anEvolvedPlayReadsItsEvolvedCardsRow() {
    DeployTimers timers = new DeployTimers(DATA);
    timers.tick(frame(2, play(0, "Knight", CardForm.EVOLVED, 3500, 9500, 6)), 0, DeployTimersTest::clip);
    assertThat(timers.timers()).extracting(DeployTimers.Timer::id).containsExactly(6);
  }

  /** The sounds of each tick from {@code from} to {@code to} with no play, by tick. */
  private static List<String> run(DeployTimers timers, int from, int to, int view) {
    List<String> heard = new ArrayList<>();
    for (int tick = from; tick <= to; tick++) {
      timers.tick(frame(tick), view, DeployTimersTest::clip);
      for (UiSound sound : timers.sounds()) {
        heard.add(tick + " " + sound.name() + " " + sound.side());
      }
    }
    return heard;
  }

  @Test
  void aTimerTicksAsItStartsAndEachQuarterOfItsDeployTimeThenDingsAsItEnds() {
    DeployTimers timers = new DeployTimers(DATA);
    timers.tick(frame(11, play(0, "Knight", CardForm.BASIC, 3500, 9500, 5)), 0, DeployTimersTest::clip);
    assertThat(timers.sounds()).containsExactly(new UiSound("deploy_timer_tick:player", 0));
    // 1000 ms: a quarter is 250 ms, five ticks; the ding as 1000 ms is reached, and nothing after.
    assertThat(run(timers, 12, 60, 0))
        .containsExactly(
            "16 deploy_timer_tick:player 0",
            "21 deploy_timer_tick:player 0",
            "26 deploy_timer_tick:player 0",
            "31 deploy_timer_ding:player 0");
  }

  @Test
  void aQuarterThatIsNoWholeTickSoundsOnTheFirstTickAtOrPastItCountedFromTheLastTick() {
    DeployTimers timers = new DeployTimers(DATA);
    timers.tick(frame(2, play(0, "Giant", CardForm.BASIC, 3500, 9500, 5)), 0, DeployTimersTest::clip);
    // 1100 ms: each quarter of 275 ms runs to the sixth tick after the last tick sounded (300 ms).
    assertThat(run(timers, 3, 40, 0))
        .containsExactly(
            "8 deploy_timer_tick:player 0",
            "14 deploy_timer_tick:player 0",
            "20 deploy_timer_tick:player 0",
            "24 deploy_timer_ding:player 0");
  }

  @Test
  void theOtherSidesPlaySoundsTheEnemysTimer() {
    DeployTimers timers = new DeployTimers(DATA);
    timers.tick(frame(2, play(1, "Archers", CardForm.BASIC, 3500, 22500, 2, 3)), 0, DeployTimersTest::clip);
    assertThat(timers.sounds()).containsExactly(new UiSound("deploy_timer_tick:enemy", 1));
  }

  @Test
  void theSoundsTakeTheAudiosListenerSideNotTheView() {
    DeployTimers timers = new DeployTimers(DATA);
    timers.tick(frame(2, play(0, "Knight", CardForm.BASIC, 3500, 9500, 5)), 1, DeployTimersTest::clip);
    // Seen from side 1 the timer drawn is the enemy's; its sound is still side 0's, the player's.
    assertThat(timers.timers()).hasSize(1);
    assertThat(timers.sounds()).containsExactly(new UiSound("deploy_timer_tick:player", 0));
  }

  private static Map<Integer, Integer> marks(TickFrame frame, HudData data) {
    return CardPlays.marks(new CardPlays(DATA).tick(frame), frame, data);
  }

  @Test
  void aPlaysUnitsTakeMarksEvenlyAcrossTheDeployDelayInFormationOrder() {
    // Archers: DeployDelay 400 over 2 units, the second at 200 ms; the first's 0 is no mark.
    assertThat(marks(frame(2, play(0, "Archers", CardForm.BASIC, 0, 0, 7, 8)), DATA)).isEqualTo(Map.of(8, 200));
    // A card with no mark, and a spell, mark nothing.
    assertThat(marks(frame(2, play(0, "Knight", CardForm.BASIC, 0, 0, 9)), DATA)).isEmpty();
    assertThat(marks(frame(2, play(0, "Zap", CardForm.BASIC, 0, 0)), DATA)).isEmpty();
    assertThat(marks(frame(2), null)).isEmpty();
  }

  @Test
  void theMarkIsTheDelayTimesTheIndexOverTheCountModuloTheDeployTime() {
    HudData.DeployTimer timer = new HudData.DeployTimer("B", 1000, "B", 1000, 5, 400, 1000);
    assertThat(List.of(timer.markMs(0, 5), timer.markMs(1, 5), timer.markMs(2, 5), timer.markMs(4, 5)))
        .containsExactly(0, 80, 160, 320);
    // Over the deploy time, the client's modulo wraps it.
    assertThat(new HudData.DeployTimer("B", 300, "B", 300, 2, 1000, 300).markMs(1, 2)).isEqualTo(200);
    assertThat(new HudData.DeployTimer("B", 1000, "B", 1000, 1).markMs(1, 2)).isZero();
  }
}
