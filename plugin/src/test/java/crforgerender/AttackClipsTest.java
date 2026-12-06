package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.crforge.presentation.AttackFrame;
import org.crforge.presentation.DashTimerFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.ForcedAnimationFrame;
import org.crforge.presentation.MakerFrame;
import org.crforge.presentation.TickFrame;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The client's choice of a 2D attack clip (docs/findings/attack-clips.md). */
class AttackClipsTest {

  /**
   * One file: {@code attack1} is 24 frames at 24 fps with its action_frame at 14, {@code attack2}
   * the same length with its action_frame at 7, so its wind-up is shorter.
   */
  private static final String SC =
      """
      {"exports":{"u_idle1_1":1,"u_run1_1":1,"u_attack1_1":2,"u_attack2_1":3},
       "matrices":[1,0,0,1,0,0],"colors":[255,255,255,255,0,0,0],
       "atlases":{"0":{"file":"a.png","width":8,"height":8}},
       "shapes":{},
       "clips":{
        "1":{"fps":24,"labels":{},"children":[],"blend":[],"frames":[[]]},
        "2":{"fps":24,"labels":{"action_frame":14},"children":[],"blend":[],"frames":%s},
        "3":{"fps":24,"labels":{"action_frame":7},"children":[],"blend":[],"frames":%s}}}
      """
          .formatted(frames(24), frames(24));

  private static String frames(int count) {
    return "[" + String.join(",", java.util.Collections.nCopies(count, "[]")) + "]";
  }

  private static final String CLIPS =
      "\"blueClips\":{\"tokens\":{\"idle1\":[1],\"run1\":[1],\"attack1\":[1],\"attack2\":[1]}},"
          + "\"redClips\":{\"tokens\":{\"idle1\":[1],\"run1\":[1],\"attack1\":[1],\"attack2\":[1]}}";

  /** A row of each rule, all on the same art. */
  private static final String ROSTER =
      """
      {"rows":{
        "Evo":{"kind":"CHARACTER","sc":"s","blue":"u","red":"u","hitSpeedMs":900,"loadTimeMs":400,
          "attack":{"sequence":[0,1],"sequenceMode":0},%1$s},
        "Plain":{"kind":"CHARACTER","sc":"s","blue":"u","red":"u","hitSpeedMs":900,"loadTimeMs":400,%1$s},
        "Brawler":{"kind":"CHARACTER","sc":"s","blue":"u","red":"u","hitSpeedMs":1100,"loadTimeMs":900,
          "attack":{"stateCount":2,"finishTimeMs":500},%1$s},
        "Prince":{"kind":"CHARACTER","sc":"s","blue":"u","red":"u","hitSpeedMs":1200,"loadTimeMs":800,
          "attack":{"sequence":[0,1,2],"sequenceMode":0,"resetHitTimerWhenNoTarget":true},%1$s},
        "Ranked":{"kind":"CHARACTER","sc":"s","blue":"u","red":"u","hitSpeedMs":1200,"loadTimeMs":800,
          "attack":{"sequence":[0,1,2],"sequenceMode":0},%1$s},
        "Miner":{"kind":"CHARACTER","sc":"s","blue":"u","red":"u","hitSpeedMs":900,"loadTimeMs":400,
          "attack":{"sequence":[0,1,2],"sequenceMode":3,"visualHitSpeedMs":450},%1$s}}}
      """
          .formatted(CLIPS);

  private static Roster.ClipSet clips(String... tokens) {
    Map<String, int[]> found = new HashMap<>();
    for (String token : tokens) {
      found.put(token, new int[] {1});
    }
    return new Roster.ClipSet(null, found);
  }

  private static Scene.Units units() {
    ScArt art = ScArt.parse(SC);
    return new Scene.Units(
        Roster.parse(ROSTER),
        new ArtLibrary() {
          @Override
          public ScArt art(String sc) {
            return art;
          }

          @Override
          public byte[] atlas(String file) {
            throw new UnsupportedOperationException();
          }
        });
  }

  /** A unit at a step of its sequence, telling no attack timer: it is derived from the state's start. */
  private static EntityFrame unit(String row, EntityState state, int step) {
    return told(row, state, step, new AttackFrame(0, 0, 0, 0, 0, step));
  }

  private static EntityFrame told(String row, EntityState state, int step, AttackFrame attack) {
    return new EntityFrame(
        7, EntityKind.TROOP, 0, row, 0, 0, 500, 50, 100, 0, 0, false, false, state, false, false, false, 0,
        0, 0, 1, 0, 0, 0, List.of(), false, 0, attack, EntityFrame.NO_CHARGE, false,
        ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
        DashTimerFrame.NONE);
  }

  private static TickFrame tick(int tick, EntityFrame entity) {
    return new TickFrame(tick, tick * 50, false, -1, List.of(entity), false, 0, List.of(), 0, 0, 0, 0, 0,
        List.of(), List.of(), List.of(), List.of(), List.of());
  }

  /** The clip a unit shows on a tick, after the units take it. */
  private static String shows(Scene.Units units, int tick, EntityFrame entity) {
    TickFrame frame = tick(tick, entity);
    units.tick(frame, 0);
    return Scene.of(null, frame, 1f, units, 0).items().get(0).sprite().clip();
  }

  @Test
  @DisplayName("a rule needs two attack clips; then AttackStateCount goes before the sequence")
  void rules() {
    Roster.Attack sequence = new Roster.Attack(List.of(0, 1), 0, 0, 0, false, 0);
    assertThat(AttackClips.rule(sequence, 1)).isEqualTo(AttackClips.Rule.ONE);
    assertThat(AttackClips.rule(sequence, 2)).isEqualTo(AttackClips.Rule.SEQUENCE);
    assertThat(AttackClips.rule(new Roster.Attack(List.of(0, 1), 0, 0, 0, true, 0), 3))
        .isEqualTo(AttackClips.Rule.SEQUENCE_RESET);
    assertThat(AttackClips.rule(new Roster.Attack(List.of(0, 1), 0, 2, 500, true, 0), 2))
        .isEqualTo(AttackClips.Rule.CYCLE);
    assertThat(AttackClips.rule(new Roster.Attack(List.of(), 0, 1, 500, false, 0), 2))
        .isEqualTo(AttackClips.Rule.ONE);
    assertThat(AttackClips.rule(Roster.Attack.NONE, 3)).isEqualTo(AttackClips.Rule.ONE);
    // attack4 is not counted.
    assertThat(AttackClips.count(clips("attack1", "attack2", "attack4"))).isEqualTo(2);
    assertThat(AttackClips.count(clips("attack1", "attack3"))).isEqualTo(2);
  }

  @Test
  @DisplayName("each slot of the attacking branch, and its token")
  void slots() {
    assertThat(List.of(0, 1, 2, 3, 4).stream().map(AttackClips::stepSlot)).containsExactly(2, 6, 7, 8, 2);
    assertThat(List.of(0, 1, 2, 3).stream().map(AttackClips::switchSlot)).containsExactly(2, 6, 7, 2);
    assertThat(List.of(2, 6, 7, 8).stream().map(AttackClips::token))
        .containsExactly("attack1", "attack2", "attack3", "attack4");
    // AttackFinishTime 500, HitSpeed 1100, two clips: the second from 1600 to 2700, then the first.
    assertThat(AttackClips.cycleSlot(1599, 1100, 500, 2)).isEqualTo(2);
    assertThat(AttackClips.cycleSlot(1600, 1100, 500, 2)).isEqualTo(6);
    assertThat(AttackClips.cycleSlot(2700, 1100, 500, 2)).isEqualTo(2);
    assertThat(AttackClips.cycleSlot(2200 + 500, 1100, 500, 3)).isEqualTo(7);
    // A timer short of the finish time counts no hit.
    assertThat(AttackClips.cycleSlot(100, 1100, 500, 2)).isEqualTo(2);
  }

  @Test
  @DisplayName("while no step is held the battle's is drawn; a clip has played out once it goes back from its last frame")
  void heldSteps() {
    List<Integer> sequence = List.of(0, 1);
    assertThat(AttackClips.drawnStep(sequence, 1, 0)).isEqualTo(1);
    assertThat(AttackClips.drawnStep(sequence, AttackClips.NO_STEP, 1)).isEqualTo(1);
    assertThat(AttackClips.drawnStep(sequence, AttackClips.NO_STEP, 2)).isZero();
    assertThat(AttackClips.playedOut(0, 23, 24)).isTrue();
    assertThat(AttackClips.playedOut(0, 22, 24)).isFalse();
    assertThat(AttackClips.playedOut(23, 23, 24)).isFalse();
    assertThat(AttackClips.playedOut(0, -1, 24)).isFalse();
  }

  @Test
  @DisplayName("a sequence row shows the battle's step once its clip winds up, the step before until then")
  void sequenceSwitchesAtTheWindUp() {
    Scene.Units units = units();
    // HitSpeed 900, timer 400 + (ticks + 1) * 50: the first hit at tick 9, after which the battle
    // steps on. attack2's lead is 900 * 7 / 24 = 262 ms; within the next cycle its frame passes 0
    // from 676 ms, a timer of 1576, so on tick 23 (1600).
    for (int tick = 0; tick <= 30; tick++) {
      String clip = shows(units, tick, unit("Evo", EntityState.ATTACKING, tick <= 9 ? 0 : 1));
      assertThat(clip).as("tick %d", tick).isEqualTo(tick < 23 ? "u_attack1_1" : "u_attack2_1");
    }
    // A row with no sequence shows attack1 whatever the step.
    Scene.Units plain = units();
    for (int tick = 0; tick <= 30; tick++) {
      assertThat(shows(plain, tick, unit("Plain", EntityState.ATTACKING, 1))).isEqualTo("u_attack1_1");
    }
  }

  @Test
  @DisplayName("leaving the attack lets go of the step held, and a step past the sequence keeps it")
  void theStepIsLetGoOutsideAnAttack() {
    Scene.Units units = units();
    for (int tick = 0; tick <= 30; tick++) {
      shows(units, tick, unit("Evo", EntityState.ATTACKING, 1));
    }
    assertThat(shows(units, 31, unit("Evo", EntityState.ATTACKING, AttackFrame.NO_SEQUENCE_STEP)))
        .isEqualTo("u_attack2_1");
    assertThat(shows(units, 32, unit("Evo", EntityState.MOVING, 1))).isEqualTo("u_run1_1");
    // A new attack at step 0: it is taken at its wind-up, the battle's step drawn before it.
    for (int tick = 33; tick <= 40; tick++) {
      assertThat(shows(units, tick, unit("Evo", EntityState.ATTACKING, 0))).isEqualTo("u_attack1_1");
    }
  }

  @Test
  @DisplayName("an AttackStateCount row takes its clips in turn, each from AttackFinishTime past a hit")
  void cycleTakesTheClipsInTurn() {
    Scene.Units units = units();
    // HitSpeed 1100, LoadTime 900, AttackFinishTime 500: attack2 from a timer of 1600 (tick 13) to
    // 2700 (tick 35), whatever the battle's step.
    for (int tick = 0; tick <= 40; tick++) {
      String clip = shows(units, tick, unit("Brawler", EntityState.ATTACKING, 0));
      assertThat(clip).as("tick %d", tick).isEqualTo(tick >= 13 && tick < 35 ? "u_attack2_1" : "u_attack1_1");
    }
  }

  @Test
  @DisplayName("the battle's told attack timer counts the hits, not the ticks in the state")
  void theToldTimerCountsTheHits() {
    Scene.Units units = units();
    // Told 1650 on the attack's first tick: a hit is past AttackFinishTime already, so attack2.
    assertThat(shows(units, 0, told("Brawler", EntityState.ATTACKING, 0, new AttackFrame(1650, 0, 0, 1100, 900, 0))))
        .isEqualTo("u_attack2_1");
    assertThat(shows(units, 1, told("Brawler", EntityState.ATTACKING, 0, new AttackFrame(2750, 0, 0, 1100, 900, 0))))
        .isEqualTo("u_attack1_1");
  }

  @Test
  @DisplayName("ResetHitTimerWhenNoTarget also takes the battle's step once the clip held plays out")
  void resetTakesTheStepOnceTheClipHeldEnds() {
    // HitSpeed 1200, LoadTime 800: attack1 (window 1000, lead 583) hits at tick 7; its follow-through
    // reaches its last frame, 23, at a timer of 1600 (tick 15), and the rest frame on tick 16.
    // attack2 would not wind up until the next cycle's last 291 ms.
    Scene.Units reset = units();
    Scene.Units ranked = units();
    for (int tick = 0; tick <= 16; tick++) {
      int step = tick <= 7 ? 0 : 1;
      String expected = tick < 16 ? "u_attack1_1" : "u_attack2_1";
      assertThat(shows(reset, tick, unit("Prince", EntityState.ATTACKING, step))).as("tick %d", tick).isEqualTo(expected);
      assertThat(shows(ranked, tick, unit("Ranked", EntityState.ATTACKING, step))).isEqualTo("u_attack1_1");
    }
  }

  @Test
  @DisplayName("on the committed roster, each row with attack2 takes its rule; the evolved Baby Dragon's is attack1")
  void committedRosterRules() throws java.io.IOException {
    // The committed bake, read from the project (the unit tests' classpath does not carry it); a
    // clone that skipped the LFS download holds only its pointer.
    java.nio.file.Path committed =
        java.nio.file.Path.of("baked/roster" + ArtLibrary.Baked.ROOT + "roster.json");
    org.junit.jupiter.api.Assumptions.assumeTrue(java.nio.file.Files.isRegularFile(committed));
    String json = java.nio.file.Files.readString(committed);
    org.junit.jupiter.api.Assumptions.assumeTrue(json.startsWith("{"));
    Roster roster = Roster.parse(json);
    Map<String, AttackClips.Rule> expected = new HashMap<>();
    for (String row :
        List.of(
            "Archer_EV1",
            "Berserker",
            "MegaKnight_EV1",
            "Monk",
            "Musketeer_EV1",
            "ThreeMusketeer_Rework_Character_1",
            "ThreeMusketeer_Rework_Character_2",
            "ThreeMusketeer_Rework_Character_3",
            "MightyMiner")) {
      expected.put(row, AttackClips.Rule.SEQUENCE);
    }
    for (String row : List.of("GoblinBrawler", "GoblinCage_EV1_GoblinBrawler", "GoblinMachine")) {
      expected.put(row, AttackClips.Rule.CYCLE);
    }
    expected.put("LittlePrince", AttackClips.Rule.SEQUENCE_RESET);
    // One step and no AttackStateCount: no path of the client's update reaches slot 6, and its
    // row's actions start no forced animation (docs/findings/attack-clips.md).
    expected.put("BabyDragon_EV1", AttackClips.Rule.ONE);
    for (Map.Entry<String, AttackClips.Rule> entry : expected.entrySet()) {
      Roster.Row row = roster.row(entry.getKey());
      assertThat(row).as(entry.getKey()).isNotNull();
      assertThat(row.blueClips().has("attack2")).as(entry.getKey()).isTrue();
      assertThat(AttackClips.rule(row.attack(), AttackClips.count(row.blueClips())))
          .as(entry.getKey())
          .isEqualTo(entry.getValue());
    }
    // The Mighty Miner's first step has a VisualHitSpeed, so it is left on attack1.
    assertThat(roster.row("MightyMiner").attack().visualHitSpeedMs()).isPositive();
  }

  @Test
  @DisplayName("a sequence whose first step has a VisualHitSpeed is not drawn by it: attack1")
  void visualHitSpeedIsNotDrawn() {
    Scene.Units units = units();
    for (int tick = 0; tick <= 30; tick++) {
      assertThat(shows(units, tick, unit("Miner", EntityState.ATTACKING, 1))).isEqualTo("u_attack1_1");
    }
  }

  private static Roster.Row timed(String name, int visualHitSpeedMs, int mode) {
    String roster =
        "{\"rows\":{\"" + name + "\":{\"kind\":\"CHARACTER\",\"hitSpeedMs\":400,"
            + "\"attack\":{\"sequence\":[0,1,2],\"sequenceMode\":" + mode
            + (visualHitSpeedMs > 0 ? ",\"visualHitSpeedMs\":" + visualHitSpeedMs : "") + "}}}}";
    return Roster.parse(roster).row(name);
  }

  @Test
  @DisplayName("a first-step VisualHitSpeed times the clip on it: linearly in a mode, except the evolved Inferno Dragon")
  void visualHitSpeedTiming() {
    assertThat(AttackClips.timing(timed("InfernoDragon", 1200, 3))).isEqualTo(AttackClips.Timing.LINEAR);
    assertThat(AttackClips.timing(timed("InfernoDragon_EV1", 1200, 4)))
        .isEqualTo(AttackClips.Timing.SCHEDULE_UNWRAPPED);
    assertThat(AttackClips.timing(timed("Other", 1200, 0))).isEqualTo(AttackClips.Timing.SCHEDULE);
    assertThat(AttackClips.timing(timed("Monk", 0, 1))).isEqualTo(AttackClips.Timing.SCHEDULE);
    assertThat(AttackClips.periodMs(timed("InfernoDragon", 1200, 3), 400)).isEqualTo(1200);
    assertThat(AttackClips.periodMs(timed("Monk", 0, 1), 800)).isEqualTo(800);
  }
}
