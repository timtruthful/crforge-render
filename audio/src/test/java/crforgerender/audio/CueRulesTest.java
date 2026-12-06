package crforgerender.audio;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import org.crforge.presentation.AttackFrame;
import org.crforge.presentation.CardForm;
import org.crforge.presentation.AreaHitPassFrame;
import org.crforge.presentation.CardFrame;
import org.crforge.presentation.CardPlayFrame;
import org.crforge.presentation.DashFrame;
import org.crforge.presentation.DashMoment;
import org.crforge.presentation.DashTimerFrame;
import org.crforge.presentation.DeathCause;
import org.crforge.presentation.DeathFrame;
import org.crforge.presentation.DeployArea;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.ForcedAnimationFrame;
import org.crforge.presentation.MakerFrame;
import org.crforge.presentation.SideFrame;
import org.crforge.presentation.StrikeFrame;
import org.crforge.presentation.TickFrame;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CueRulesTest {

  /** The Archer's and Pekka's real numbers (W-05), and a small sound table. */
  private static final String MANIFEST =
      String.join(
          "\n",
          "version\ttest",
          "row\tArcher\tCHARACTER\t900\t400\t1000\t24,14,24\t16,5,13,24\t0\tArcherArrow",
          "row\tPekka\tCHARACTER\t1800\t1300\t1000\t21,12,24\t-\t0\t-",
          "row\tMusketeer\tCHARACTER\t1000\t300\t1000\t30,14,30\t-\t0\tArcherArrow",
          "row\tLooper\tCHARACTER\t900\t400\t1000\t-\t16,5,13,24\t1\t-",
          "moment\tArcher\tProjectileEffect\t0\t0\tb/shot_archer",
          "moment\tMusketeer\tProjectileEffect\t0\t0\tb/shot_musketeer",
          "moment\tArcherArrow\tProjectileImpact\t0\t0\tb/impact",
          "moment\tArcherArrow\tProjectileImpact\t1\t0\tb/impact",
          "moment\tPekka\tDamageEffect\t0\t0\tb/hit",
          "moment\tPekka\tDamageEffectSpecial\t0\t0\tb/hit_special",
          "moment\tMusketeer\tDamageEffect\t0\t0\tb/hit",
          "moment\tArcher\tDeathEffect\t0\t0\tb/die",
          "moment\tArcher\tDeathEffect\t1\t0\tb/die_enemy",
          "moment\tArcher\tSpawnEffect\t0\t0\tb/deploy",
          "moment\tArcher\tSpawnEffect\t1\t0\tb/deploy_enemy",
          "moment\tArcher\tSpawnEffect\t0\t120\tb/late",
          "moment\tArcher\tAttackStartEffect\t0\t0\tb/start",
          "moment\tArcher\tAttackStartEffect\t1\t0\tb/start",
          "moment\tMusketeer\tAttackStartEffect\t0\t0\tb/start",
          "moment\tPekka\tAttackStartEffect\t0\t0\tb/start",
          "moment\tArcher\tMoveEffect\t0\t0\tb/step",
          "moment\tLooper\tMoveEffect\t0\t0\tb/step",
          "row\tHog\tCHARACTER\t1600\t0\t1000\t-\t-\t0\t-",
          "moment\tHog\tLandingEffect\t0\t0\tb/land",
          "row\tKnightly\tCHARACTER\t1700\t0\t1000\t-\t-\t0\t-",
          "moment\tKnightly\tDashStartEffect\t0\t0\tb/dash_start",
          "moment\tKnightly\tLandingEffect\t0\t0\tb/dash_end",
          "moment\tLove\tAEO.HitEffect\t0\t0\tb/love_hit",
          "moment\tLove\tAEO.HitEffect\t1\t0\tb/love_hit_enemy",
          "row\tCharger\tCHARACTER\t1400\t0\t1000\t-\t-\t0\t-",
          "moment\tCharger\tChargeEffect\t0\t0\tb/charge",
          "row\tEgg\tCHARACTER\t-1\t0\t1000\t-\t-\t0\t-",
          "moment\tEgg\tDestroyAtLimitEffect\t0\t0\tb/limit",
          "kamikaze\tBalloon",
          "moment\tBalloon\tKamikazeEffect\t0\t0\tb/boom",
          "moment\tBalloon\tDeathEffect\t0\t0\tb/die",
          "kamikaze\tSpirit",
          "moment\tSpirit\tDeathEffect\t0\t0\tb/die",
          "play\tKnight\tBASIC\tKnight",
          "play\tKnight\tHERO\tKnight_hero",
          "play\tFireball\tBASIC\tFireball",
          "moment\tKnight\tSPELL.Effect\t0\t0\tb/card_deploy",
          "moment\tKnight\tSPELL.Effect\t1\t0\tb/card_deploy",
          "moment\tKnight_hero\tSPELL.Effect\t0\t0\tb/hero_deploy",
          "moment\tFireball\tSPELL.CastSound\t0\t0\tb/cast",
          "moment\tFireball\tSPELL.CastSound\t1\t0\tb/cast",
          "moment\tFireball\tSPELL.Effect\t0\t0\tb/fireball_effect",
          "mirror\tMirror",
          "moment\tMirror\tSPELL.Effect\t0\t0\tb/mirror_glass",
          "moment\tMirror\tSPELL.Effect\t1\t0\tb/mirror_glass",
          "global\twarn:60\tb/w60",
          "global\twarn:10\tb/w10",
          "global\tmusic:180\tb/m180",
          "global\tmusic:60\tb/m60",
          "global\tmusic:30\tb/m30",
          "global\tstar:player\tb/star_p",
          "global\tstar:enemy\tb/star_e",
          "global\tend_horn\tb/horn",
          "global\textra_time\tb/extra",
          "global\tmusic:extra_time\tb/mx",
          "global\tdeploy_timer_tick:player\tb/tick_p",
          "global\tdeploy_timer_ding:enemy\tb/ding_e",
          "global\tselect_spell\tb/select",
          "global\tselect_spell:Legendary\tb/select_legendary",
          "global\tcard_fly_in\tb/fly_in",
          event("b/deploy"),
          event("b/deploy_enemy"),
          event("b/late"),
          event("b/start"),
          event("b/step"),
          event("b/w60"),
          event("b/w10"),
          event("b/m180"),
          event("b/m60"),
          event("b/m30"),
          event("b/star_p"),
          event("b/star_e"),
          event("b/horn"),
          event("b/extra"),
          event("b/mx"),
          event("b/tick_p"),
          event("b/ding_e"),
          event("b/select"),
          event("b/select_legendary"),
          event("b/fly_in"),
          event("b/shot_archer"),
          event("b/shot_musketeer"),
          event("b/impact"),
          event("b/hit"),
          event("b/hit_special"),
          event("b/die"),
          event("b/die_enemy"),
          event("b/boom"),
          event("b/land"),
          event("b/dash_start"),
          event("b/dash_end"),
          event("b/love_hit"),
          event("b/love_hit_enemy"),
          event("b/charge"),
          event("b/card_deploy"),
          event("b/hero_deploy"),
          event("b/cast"),
          event("b/fireball_effect"),
          event("b/mirror_glass"),
          event("b/limit"));

  private static String event(String key) {
    return "event\t" + key + "\t0\tevent:/" + key + "\nchoice\t" + key + "\t0\t0\t100\t100\t-6\t0\ts/" + key + ".wav\t1\t48000\t100\nmix\t" + key + "\t0\t0\tbus:/SFX";
  }

  private static AudioManifest manifest() throws IOException {
    return AudioManifest.read(new StringReader(MANIFEST));
  }

  private static EntityFrame unit(int id, int side, String name, EntityState state) {
    return new EntityFrame(
        id, EntityKind.TROOP, side, name, 0, 0, 0, 1, 1, 0, 0, false, false, state, false, false, false,
        0, 0, 0, 0, 0, 0, 0, List.of(), false, EntityFrame.NO_LEVEL, AttackFrame.NONE,
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  private static EntityFrame at(int id, EntityKind kind, int side, String name, int x, int y, EntityState state) {
    return new EntityFrame(
        id, kind, side, name, x, y, 0, 1, 1, 0, 0, false, false, state, false, false, false, 0, 0, 0, 0, 0,
        0, 0, List.of(), false, EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE,
        false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false,
        0, DashTimerFrame.NONE);
  }

  private static TickFrame told(int tick, List<DeathFrame> deaths, List<StrikeFrame> strikes, EntityFrame... units) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(units), false, 1, List.of(side(0, 0), side(1, 0)), 0, 100000, 0, 0,
        0, deaths, strikes, List.of(), List.of(), List.of());
  }

  private static SideFrame side(int number, int crowns) {
    return new SideFrame(number, 0, 0, crowns, List.of(), CardFrame.NONE, List.of(), 0,
        DeployArea.NONE);
  }

  private static TickFrame frame(int tick, int leftMs, boolean overtime, boolean ended, int crowns0, int crowns1, EntityFrame... units) {
    return new TickFrame(
        tick, tick * 50, ended, -1, List.of(units), overtime, 1, List.of(side(0, crowns0), side(1, crowns1)),
        overtime ? 1 : 0, leftMs, 0, 0, 0, List.of(), List.of(), List.of(), List.of(), List.of());
  }

  private static List<String> events(List<Cue> cues) {
    return cues.stream().map(Cue::event).toList();
  }

  @Test
  void aUnitSoundsOnItsFirstTickOnlyAndALaterComponentWaits() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(frame(9, 100050, false, false, 0, 0));
    EntityFrame archer = unit(7, 0, "Archer", EntityState.DEPLOYING);
    List<Cue> first = rules.tick(frame(10, 100000, false, false, 0, 0, archer));
    assertThat(events(first)).contains("b/deploy");
    assertThat(events(first)).doesNotContain("b/late");
    assertThat(events(rules.tick(frame(11, 99950, false, false, 0, 0, archer)))).isEmpty();
    assertThat(events(rules.tick(frame(12, 99900, false, false, 0, 0, archer)))).isEmpty();
    // 120 ms on a 50 ms clock starts on the third tick after, the first at or past it.
    List<Cue> late = rules.tick(frame(13, 99850, false, false, 0, 0, archer));
    assertThat(events(late)).containsExactly("b/late");
    assertThat(late.get(0).tick()).isEqualTo(13);
  }

  @Test
  void aUnitWhoseDropIsHeldSoundsItsSpawnEffectOnItsReleaseNotAsItAppears() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(frame(9, 100050, false, false, 0, 0));
    EntityFrame archer = unit(7, 0, "Archer", EntityState.DEPLOYING);
    List<Cue> first =
        rules.tick(
            frame(10, 100000, false, false, 0, 0, archer), List.of(), new HeldSpawns(java.util.Set.of(7), java.util.Set.of()));
    assertThat(events(first)).doesNotContain("b/deploy");
    assertThat(events(rules.tick(frame(11, 99950, false, false, 0, 0, archer)))).isEmpty();
    List<Cue> released =
        rules.tick(
            frame(12, 99900, false, false, 0, 0, archer), List.of(), new HeldSpawns(java.util.Set.of(), java.util.Set.of(7)));
    assertThat(events(released)).contains("b/deploy");
    assertThat(released.get(0).tick()).isEqualTo(12);
  }

  @Test
  void theEnemySideTakesTheEffectsEnemyVersion() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(frame(0, 100000, false, false, 0, 0));
    List<Cue> cues = rules.tick(frame(1, 99950, false, false, 0, 0, unit(1, 1, "Archer", EntityState.DEPLOYING)));
    assertThat(events(cues)).contains("b/deploy_enemy");
    assertThat(events(cues)).doesNotContain("b/deploy");
  }

  @Test
  void theLeadsAreThoseOfW05() throws IOException {
    AudioManifest manifest = manifest();
    assertThat(CueRules.lead(manifest.row("Archer"))).isEqualTo(525);
    assertThat(CueRules.lead(manifest.row("Pekka"))).isEqualTo(500);
    assertThat(CueRules.lead(manifest.row("Musketeer"))).isEqualTo(466);
  }

  @Test
  void anAttackWindsUpOnceACycleWhereTheTimerReachesTheLead() throws IOException {
    CueRules rules = new CueRules(manifest());
    // A Musketeer's timer is 350 after its first tick attacking, the load time credited and the
    // tick's step taken, and the wind-up begins at 534: the fifth tick of attacking, tick 4.
    List<Integer> ticks = new ArrayList<>();
    EntityFrame musketeer = unit(1, 0, "Musketeer", EntityState.ATTACKING);
    for (int t = 0; t < 60; t++) {
      for (Cue cue : rules.tick(frame(t, 100000, false, false, 0, 0, musketeer))) {
        if (cue.event().equals("b/start")) {
          ticks.add(cue.tick());
        }
      }
    }
    assertThat(ticks).containsExactly(4, 24, 44);
  }

  /** A unit as the battle tells it, with its attack timer. */
  private static EntityFrame told(int id, String name, EntityState state, int timerMs, int hitSpeedMs) {
    return new EntityFrame(
        id, EntityKind.TROOP, 0, name, 0, 0, 0, 1, 1, 0, 0, false, false, state, false, false, false, 0, 0, 0, 0,
        0, 0, 0, List.of(), false, 1, new AttackFrame(timerMs, 0, 0, hitSpeedMs, 300, 0),
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  private static List<Integer> windUps(List<EntityFrame> told) throws IOException {
    CueRules rules = new CueRules(manifest());
    List<Integer> ticks = new ArrayList<>();
    for (int t = 0; t < told.size(); t++) {
      for (Cue cue : rules.tick(frame(t, 100000, false, false, 0, 0, told.get(t)))) {
        if (cue.event().equals("b/start")) {
          ticks.add(cue.tick());
        }
      }
    }
    return ticks;
  }

  @Test
  void underASpeedBuffTheWindUpFollowsTheBattlesTimer() throws IOException {
    // A Musketeer's timer stepping 70 ms a tick from 370: the stretch from 534 into each 1000 ms
    // cycle is entered at 580 (tick 3), 1560 (tick 17) and 2540 (tick 31).
    List<EntityFrame> told = new ArrayList<>();
    for (int t = 0; t < 40; t++) {
      told.add(told(1, "Musketeer", EntityState.ATTACKING, 370 + 70 * t, 1000));
    }
    assertThat(windUps(told)).containsExactly(3, 17, 31);
  }

  @Test
  void throughARetargetTheWindUpFollowsTheTimerTheBattleKept() throws IOException {
    // Attacking to tick 9 (800 ms), a tick retargeting, then attacking with the timer the battle kept,
    // 850: still in the stretch it wound up for, so no second wind-up there; the next is at 1550.
    List<EntityFrame> told = new ArrayList<>();
    for (int t = 0; t <= 26; t++) {
      EntityState state = t == 10 ? EntityState.STANDING : EntityState.ATTACKING;
      int timer = t < 10 ? 350 + 50 * t : t == 10 ? 800 : 850 + 50 * (t - 11);
      told.add(told(1, "Musketeer", state, timer, 1000));
    }
    assertThat(windUps(told)).containsExactly(4, 25);
  }

  @Test
  void anAttackThatStartsPastTheLeadWindsUpAtOnce() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(frame(0, 100000, false, false, 0, 0));
    EntityFrame archer = unit(1, 0, "Archer", EntityState.ATTACKING);
    assertThat(events(rules.tick(frame(1, 100000, false, false, 0, 0, archer)))).contains("b/start");
  }

  @Test
  void aBattleToldAgainFromTheTickShownSoundsNoDeployOrWindUpForWhatIsAlreadyThere() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(frame(0, 100000, false, false, 0, 0));
    EntityFrame archer = unit(7, 0, "Archer", EntityState.ATTACKING);
    EntityFrame enemy = unit(8, 1, "Archer", EntityState.DEPLOYING);
    rules.tick(frame(1, 99950, false, false, 0, 0, archer, enemy));
    // A step back: the host starts the battle at the tick shown and tells that one tick.
    rules.reset();
    assertThat(events(rules.tick(frame(400, 80000, false, false, 0, 0, archer, enemy))))
        .doesNotContain("b/deploy", "b/deploy_enemy", "b/start");
    EntityFrame newcomer = unit(9, 0, "Archer", EntityState.DEPLOYING);
    assertThat(events(rules.tick(frame(401, 79950, false, false, 0, 0, archer, enemy, newcomer))))
        .containsExactly("b/deploy");
  }

  @Test
  void leavingTheStateStartsTheTimerAgain() throws IOException {
    CueRules rules = new CueRules(manifest());
    EntityFrame attacking = unit(1, 0, "Archer", EntityState.ATTACKING);
    rules.tick(frame(0, 100000, false, false, 0, 0, attacking));
    rules.tick(frame(1, 100000, false, false, 0, 0, unit(1, 0, "Archer", EntityState.STANDING)));
    assertThat(events(rules.tick(frame(2, 100000, false, false, 0, 0, attacking)))).contains("b/start");
  }

  @Test
  void aRunClipStepsOnItsTwoLabels() throws IOException {
    CueRules rules = new CueRules(manifest());
    EntityFrame archer = unit(1, 0, "Archer", EntityState.MOVING);
    List<Integer> ticks = new ArrayList<>();
    for (int t = 0; t < 14; t++) {
      for (Cue cue : rules.tick(frame(t, 100000, false, false, 0, 0, archer))) {
        if (cue.event().equals("b/step")) {
          ticks.add(cue.tick());
        }
      }
    }
    // 24 fps is 1.2 frames a tick: frame 5 at tick 5 (6.0 passes it at 5), frame 13 at tick 11.
    assertThat(ticks).containsExactly(5, 11);
  }

  /** The ticks of the first 14 the Archer steps on, told in one state throughout. */
  private static List<Integer> stepTicks(AudioManifest manifest, EntityState state) {
    CueRules rules = new CueRules(manifest);
    EntityFrame archer = unit(1, 0, "Archer", state);
    List<Integer> ticks = new ArrayList<>();
    for (int t = 0; t < 14; t++) {
      for (Cue cue : rules.tick(frame(t, 100000, false, false, 0, 0, archer))) {
        if (cue.event().equals("b/step")) {
          ticks.add(cue.tick());
        }
      }
    }
    return ticks;
  }

  @Test
  void onlyTheStatesThatShowTheRunStep() throws IOException {
    // The client shows idle in these (docs/findings/state-clips.md), so its run's labels pass none.
    for (EntityState state :
        List.of(EntityState.SPAWN_PATHFIND, EntityState.INGAME_PATHFIND, EntityState.ROUTE_FOLLOWING_ALTERNATE)) {
      assertThat(stepTicks(manifest(), state)).as(state.name()).isEmpty();
    }
    // A row with IngamePathfindVisible runs, and steps, while it pathfinds in game.
    AudioManifest visible = AudioManifest.read(new StringReader(MANIFEST + "\npathfindvisible\tArcher"));
    assertThat(stepTicks(visible, EntityState.INGAME_PATHFIND)).containsExactly(5, 11);
    assertThat(stepTicks(visible, EntityState.SPAWN_PATHFIND)).isEmpty();
  }

  @Test
  void aLoopingMoveEffectFiresNoSteps() throws IOException {
    CueRules rules = new CueRules(manifest());
    EntityFrame looper = unit(1, 0, "Looper", EntityState.MOVING);
    for (int t = 0; t < 30; t++) {
      assertThat(events(rules.tick(frame(t, 100000, false, false, 0, 0, looper)))).doesNotContain("b/step");
    }
  }

  @Test
  void aCrownPlaysTheStarOfItsSide() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(frame(0, 100000, false, false, 0, 0));
    assertThat(events(rules.tick(frame(1, 100000, false, false, 1, 0)))).containsExactly("b/star_p");
    assertThat(events(rules.tick(frame(2, 100000, false, false, 1, 2)))).containsExactly("b/star_e", "b/star_e");
    assertThat(events(rules.tick(frame(3, 100000, false, false, 1, 2)))).isEmpty();
  }

  @Test
  void theInterfacesSoundsArePlayedAsTheirGlobalsInTheOrderGivenAndAnUnknownOneIsSilent() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(frame(0, 100000, false, false, 0, 0));
    List<Cue> cues =
        rules.tick(
            frame(1, 100000, false, false, 0, 0),
            List.of(
                new UiSound("deploy_timer_ding:enemy", 1),
                new UiSound("deploy_timer_tick:player", 0),
                new UiSound("deploy_timer_tick:enemy", 1)));
    assertThat(events(cues)).containsExactly("b/ding_e", "b/tick_p");
    assertThat(cues).extracting(Cue::side).containsExactly(1, 0);
    assertThat(cues).extracting(Cue::source).containsExactly("deploy_timer_ding:enemy", "deploy_timer_tick:player");
  }

  @Test
  @DisplayName("input's interface sounds cue their globals on the tick shown, in order, and an unknown one sounds nothing")
  void inputSoundsCueTheirGlobals() throws IOException {
    CueRules rules = new CueRules(manifest());
    List<Cue> cues =
        rules.input(
            12,
            List.of(
                new UiSound("select_spell:Legendary", 0),
                new UiSound("select_spell", 0),
                new UiSound("select_spell:Common", 0)));
    assertThat(events(cues)).containsExactly("b/select_legendary", "b/select");
    assertThat(cues).extracting(Cue::tick).containsOnly(12);
    assertThat(cues).extracting(Cue::source).containsExactly("select_spell:Legendary", "select_spell");
  }

  @Test
  @DisplayName("a card's arrival in a hand slot cues card_fly_in with the tick's own cues")
  void anArrivalCuesItsSound() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(frame(0, 100000, false, false, 0, 0));
    List<Cue> cues = rules.tick(frame(1, 99950, false, false, 0, 0), List.of(new UiSound("card_fly_in", 1)));
    assertThat(events(cues)).containsExactly("b/fly_in");
    assertThat(cues).extracting(Cue::side).containsExactly(1);
  }

  @Test
  void theClockWarnsOnACrossingAndNotOnAStartPastIt() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(frame(0, 60000, false, false, 0, 0));
    assertThat(events(rules.tick(frame(1, 59950, false, false, 0, 0)))).isEmpty();
    rules = new CueRules(manifest());
    rules.tick(frame(0, 60050, false, false, 0, 0));
    assertThat(events(rules.tick(frame(1, 60000, false, false, 0, 0)))).contains("b/w60");
    assertThat(events(rules.tick(frame(2, 59950, false, false, 0, 0)))).isEmpty();
  }

  @Test
  void theMusicFollowsTheClock() throws IOException {
    CueRules rules = new CueRules(manifest());
    List<Cue> start = rules.tick(frame(0, 180000, false, false, 0, 0));
    assertThat(events(start)).containsExactly("b/m180");
    assertThat(start.get(0).kind()).isEqualTo(Cue.Kind.MUSIC);
    assertThat(events(rules.tick(frame(1, 100000, false, false, 0, 0)))).isEmpty();
    assertThat(events(rules.tick(frame(2, 60000, false, false, 0, 0)))).containsExactly("b/w60", "b/m60");
    assertThat(events(rules.tick(frame(3, 30000, false, false, 0, 0)))).containsExactly("b/m30");
  }

  @Test
  void overtimeAndTheEndHaveTheirSounds() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(frame(0, 180000, false, false, 0, 0));
    assertThat(events(rules.tick(frame(1, 120000, true, false, 0, 0)))).containsExactly("b/extra", "b/mx");
    List<Cue> end = rules.tick(frame(2, 110000, true, true, 0, 0));
    assertThat(events(end)).containsExactly("b/horn", "-");
    assertThat(end.get(1).kind()).isEqualTo(Cue.Kind.MUSIC_STOP);
    assertThat(events(rules.tick(frame(3, 110000, true, true, 0, 0)))).isEmpty();
  }

  @Test
  void aBattleToldFirstInOvertimePlaysItsMusicAndNoJingle() throws IOException {
    CueRules rules = new CueRules(manifest());
    List<Cue> cues = rules.tick(frame(400, 50000, true, false, 0, 0));
    assertThat(events(cues)).containsExactly("b/mx");
    assertThat(cues.get(0).kind()).isEqualTo(Cue.Kind.MUSIC);
  }

  @Test
  void aBattleToldFirstOnceEndedStopsTheMusicWithNoHorn() throws IOException {
    CueRules rules = new CueRules(manifest());
    List<Cue> cues = rules.tick(frame(640, 0, true, true, 1, 0));
    assertThat(events(cues)).containsExactly("-");
    assertThat(cues.get(0).kind()).isEqualTo(Cue.Kind.MUSIC_STOP);
  }

  @Test
  void aNewProjectileSoundsItsNearestSourceRowAttackersFirst() throws IOException {
    CueRules rules = new CueRules(manifest());
    EntityFrame archer = at(1, EntityKind.TROOP, 0, "Archer", 100, 0, EntityState.STANDING);
    EntityFrame musketeer = at(2, EntityKind.TROOP, 0, "Musketeer", 900, 0, EntityState.ATTACKING);
    EntityFrame foe = at(3, EntityKind.TROOP, 1, "Archer", 0, 0, EntityState.ATTACKING);
    rules.tick(told(0, List.of(), List.of(), archer, musketeer, foe));
    EntityFrame arrow = at(9, EntityKind.PROJECTILE, 0, "ArcherArrow", 120, 0, EntityState.STANDING);
    // The Archer is nearer, but the Musketeer attacks; the enemy Archer is on the other side.
    assertThat(events(rules.tick(told(1, List.of(), List.of(), archer, musketeer, foe, arrow))))
        .containsExactly("b/shot_musketeer");
    assertThat(events(rules.tick(told(2, List.of(), List.of(), archer, musketeer, foe, arrow)))).isEmpty();
  }

  @Test
  void aProjectileSoundsItsImpactAsItLeavesAndNotOnTheFirstTickTold() throws IOException {
    CueRules rules = new CueRules(manifest());
    EntityFrame arrow = at(9, EntityKind.PROJECTILE, 1, "ArcherArrow", 0, 0, EntityState.STANDING);
    assertThat(events(rules.tick(told(0, List.of(), List.of(), arrow)))).doesNotContain("b/impact");
    List<Cue> gone = rules.tick(told(1, List.of(), List.of()));
    assertThat(events(gone)).containsExactly("b/impact");
    assertThat(gone.get(0).entity()).isEqualTo(9);
    assertThat(events(rules.tick(told(2, List.of(), List.of())))).isEmpty();
  }

  @Test
  void aStrikeSoundsTheAttackersDamageEffectAndASpecialOneWhereTheRowHasIt() throws IOException {
    CueRules rules = new CueRules(manifest());
    EntityFrame pekka = at(1, EntityKind.TROOP, 0, "Pekka", 0, 0, EntityState.ATTACKING);
    EntityFrame musketeer = at(2, EntityKind.TROOP, 0, "Musketeer", 0, 0, EntityState.ATTACKING);
    rules.tick(told(0, List.of(), List.of(), pekka, musketeer));
    List<Cue> cues =
        rules.tick(
            told(
                1,
                List.of(),
                List.of(new StrikeFrame(1, 5, false), new StrikeFrame(1, 6, true), new StrikeFrame(2, 5, true)),
                pekka,
                musketeer));
    assertThat(events(cues)).containsExactly("b/hit", "b/hit_special", "b/hit");
    assertThat(cues.get(1).entity()).isEqualTo(6);
  }

  @Test
  void aDeathSoundsItsRowsDeathEffectForItsSide() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(told(0, List.of(), List.of()));
    List<Cue> cues =
        rules.tick(
            told(
                1,
                List.of(
                    new DeathFrame(4, "Archer", 0, 0, 0, DeathCause.KILLED),
                    new DeathFrame(5, "Archer", 1, 0, 0, DeathCause.DECAY),
                    new DeathFrame(6, "Pekka", 1, 0, 0, DeathCause.KILLED)),
                List.of()));
    assertThat(events(cues)).containsExactly("b/die", "b/die_enemy");
  }

  @Test
  void aKamikazesEndSoundsItsKamikazeEffectAndNoDeathEffect() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(told(0, List.of(), List.of()));
    List<Cue> cues =
        rules.tick(
            told(
                1,
                List.of(
                    new DeathFrame(4, "Balloon", 0, 0, 0, DeathCause.KAMIKAZE),
                    new DeathFrame(5, "Spirit", 0, 0, 0, DeathCause.KAMIKAZE),
                    new DeathFrame(6, "Balloon", 0, 0, 0, DeathCause.KILLED),
                    new DeathFrame(7, "Archer", 0, 0, 0, DeathCause.KAMIKAZE)),
                List.of()));
    assertThat(events(cues)).containsExactly("b/boom", "b/die", "b/die");
    assertThat(cues.get(0).source()).isEqualTo("KamikazeEffect:Balloon");
    assertThat(cues.get(1).entity()).isEqualTo(6);
  }

  @Test
  void aUnitLandsAsItLeavesJumping() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(told(0, List.of(), List.of()));
    rules.tick(told(1, List.of(), List.of(), unit(2, 0, "Hog", EntityState.MOVING)));
    assertThat(rules.tick(told(2, List.of(), List.of(), unit(2, 0, "Hog", EntityState.JUMPING)))).isEmpty();
    assertThat(rules.tick(told(3, List.of(), List.of(), unit(2, 0, "Hog", EntityState.JUMPING)))).isEmpty();
    List<Cue> cues = rules.tick(told(4, List.of(), List.of(), unit(2, 0, "Hog", EntityState.MOVING)));
    assertThat(events(cues)).containsExactly("b/land");
    assertThat(cues.get(0).source()).isEqualTo("LandingEffect:Hog");
    assertThat(rules.tick(told(5, List.of(), List.of(), unit(2, 0, "Hog", EntityState.MOVING)))).isEmpty();
  }

  @Test
  void aUnitAlreadyJumpingWhenFirstToldStillLandsButADashDoesNot() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(told(0, List.of(), List.of(), unit(2, 0, "Hog", EntityState.JUMPING), unit(3, 0, "Hog", EntityState.DASHING)));
    List<Cue> cues =
        rules.tick(
            told(1, List.of(), List.of(), unit(2, 0, "Hog", EntityState.MOVING), unit(3, 0, "Hog", EntityState.MOVING)));
    assertThat(events(cues)).containsExactly("b/land");
    assertThat(cues.get(0).entity()).isEqualTo(2);
  }

  /** The sounds among cues: a battle's first tick also starts its music. */
  private static List<Cue> sounds(List<Cue> cues) {
    return cues.stream().filter(cue -> cue.kind() == Cue.Kind.SOUND).toList();
  }

  private static TickFrame dashed(int tick, List<DashFrame> dashes, EntityFrame... units) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(units), false, 1, List.of(side(0, 0), side(1, 0)), 0, 100000, 0, 0,
        0, List.of(), List.of(), List.of(), dashes, List.of());
  }

  private static TickFrame passed(int tick, List<AreaHitPassFrame> passes, EntityFrame... units) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(units), false, 1, List.of(side(0, 0), side(1, 0)), 0, 100000, 0, 0,
        0, List.of(), List.of(), List.of(), List.of(), passes);
  }

  @Test
  void anAreaSoundsItsHitEffectOnEachHitPassToldByItsSideEvenAsItLeaves() throws IOException {
    CueRules rules = new CueRules(manifest());
    EntityFrame love = at(3, EntityKind.AREA_EFFECT, 1, "Love", 4000, 4000, EntityState.NONE);
    rules.tick(passed(0, List.of(), love));
    assertThat(sounds(rules.tick(passed(1, List.of(), love)))).isEmpty();
    List<Cue> cues = rules.tick(passed(2, List.of(new AreaHitPassFrame(3, "Love", 4000, 4000)), love));
    assertThat(cues).extracting(Cue::source).containsExactly("AEO.HitEffect:Love");
    assertThat(events(cues)).containsExactly("b/love_hit_enemy");
    // Its life ended with its pass: the area is gone from the frame, its side is as last told.
    cues = rules.tick(passed(3, List.of(new AreaHitPassFrame(3, "Love", 4000, 4000))));
    assertThat(events(cues)).containsExactly("b/love_hit_enemy");
    // A pass of an area never told sounds nothing.
    assertThat(rules.tick(passed(4, List.of(new AreaHitPassFrame(9, "Love", 0, 0))))).isEmpty();
  }

  @Test
  void aDashSoundsItsStartEffectAsItsWindUpStartsAndItsLandingEffectAsItLands() throws IOException {
    CueRules rules = new CueRules(manifest());
    EntityFrame knight = unit(4, 0, "Knightly", EntityState.MOVING);
    rules.tick(dashed(0, List.of(), knight));
    List<Cue> cues = rules.tick(dashed(1, List.of(new DashFrame(4, DashMoment.WINDUP_STARTED)), knight));
    assertThat(cues).extracting(Cue::source).containsExactly("DashStartEffect:Knightly");
    assertThat(cues).extracting(Cue::entity).containsExactly(4);
    // The dash's start sounds nothing; it is DASHING, not leaving a jump.
    assertThat(rules.tick(dashed(2, List.of(new DashFrame(4, DashMoment.STARTED)), unit(4, 0, "Knightly", EntityState.DASHING))))
        .isEmpty();
    // A landing sounds while the unit is still DASHING, as a row with a landing hold stays.
    cues = rules.tick(dashed(3, List.of(new DashFrame(4, DashMoment.LANDED)), unit(4, 0, "Knightly", EntityState.DASHING)));
    assertThat(cues).extracting(Cue::source).containsExactly("LandingEffect:Knightly");
    assertThat(events(cues)).containsExactly("b/dash_end");
    assertThat(rules.tick(dashed(4, List.of(), knight))).isEmpty();
  }

  @Test
  void aDashMomentOnTheFirstTickToldOrOfAnEntityNeverToldSoundsNothing() throws IOException {
    CueRules rules = new CueRules(manifest());
    EntityFrame knight = unit(4, 0, "Knightly", EntityState.MOVING);
    assertThat(sounds(rules.tick(dashed(7, List.of(new DashFrame(4, DashMoment.WINDUP_STARTED)), knight)))).isEmpty();
    assertThat(rules.tick(dashed(8, List.of(new DashFrame(9, DashMoment.LANDED)), knight))).isEmpty();
    // A landing of a unit gone this tick takes its row from the tick before.
    assertThat(rules.tick(dashed(9, List.of(new DashFrame(4, DashMoment.LANDED)))))
        .extracting(Cue::source)
        .containsExactly("LandingEffect:Knightly");
  }

  private static EntityFrame charging(int id, EntityState state, int progress) {
    return new EntityFrame(
        id, EntityKind.TROOP, 0, "Charger", 0, 0, 0, 1, 1, 0, 0, false, false, state, false, false, false, 0, 0,
        0, 0, 0, 0, 0, List.of(), false, 1, AttackFrame.NONE, progress, progress >= 10000, ForcedAnimationFrame.NONE,
        EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  @Test
  void aChargeSoundsOnceAsAMovingUnitsChargeCompletesAndAgainAfterItStops() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(told(0, List.of(), List.of()));
    assertThat(rules.tick(told(1, List.of(), List.of(), charging(5, EntityState.MOVING, 0)))).isEmpty();
    assertThat(rules.tick(told(2, List.of(), List.of(), charging(5, EntityState.MOVING, 9999)))).isEmpty();
    List<Cue> cues = rules.tick(told(3, List.of(), List.of(), charging(5, EntityState.MOVING, 10000)));
    assertThat(cues).extracting(Cue::source).containsExactly("ChargeEffect:Charger");
    assertThat(events(cues)).containsExactly("b/charge");
    assertThat(rules.tick(told(4, List.of(), List.of(), charging(5, EntityState.MOVING, 10000)))).isEmpty();
    // Attacking takes another slot; walking on with the charge still complete takes the charge's again.
    assertThat(rules.tick(told(5, List.of(), List.of(), charging(5, EntityState.ATTACKING, 10000)))).isEmpty();
    assertThat(rules.tick(told(6, List.of(), List.of(), charging(5, EntityState.MOVING, 10000))))
        .extracting(Cue::source)
        .containsExactly("ChargeEffect:Charger");
  }

  @Test
  void aChargeAlreadyCompleteOnTheFirstTickToldSoundsNothingButANewUnitsDoes() throws IOException {
    CueRules rules = new CueRules(manifest());
    assertThat(sounds(rules.tick(told(0, List.of(), List.of(), charging(5, EntityState.MOVING, 10000))))).isEmpty();
    assertThat(rules.tick(told(1, List.of(), List.of(), charging(5, EntityState.MOVING, 10000)))).isEmpty();
    // A unit made with its charge complete takes the charge's slot on its graphics' first update.
    assertThat(rules.tick(told(2, List.of(), List.of(), charging(6, EntityState.MOVING, 10000))))
        .extracting(Cue::entity)
        .containsExactly(6);
  }

  @Test
  void aLimitRowGoneWithNoDeathToldSoundsItsDestroyAtLimitEffect() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(told(0, List.of(), List.of()));
    rules.tick(told(1, List.of(), List.of(), unit(3, 0, "Egg", EntityState.STANDING), unit(4, 0, "Egg", EntityState.STANDING)));
    List<Cue> cues = rules.tick(told(2, List.of(), List.of(), unit(4, 0, "Egg", EntityState.STANDING)));
    assertThat(events(cues)).containsExactly("b/limit");
    assertThat(cues.get(0).entity()).isEqualTo(3);
    assertThat(
            rules.tick(
                told(3, List.of(new DeathFrame(4, "Egg", 0, 0, 0, DeathCause.KILLED)), List.of(), unit(4, 0, "Egg", EntityState.STANDING))))
        .isEmpty();
    assertThat(rules.tick(told(4, List.of(), List.of()))).isEmpty();
  }

  @Test
  void aChoiceDependsOnWhatItIsForAndNothingElse() {
    assertThat(CueRules.draw(5, 7, "b/x", 0)).isEqualTo(CueRules.draw(5, 7, "b/x", 0));
    assertThat(CueRules.draw(5, 7, "b/x", 0)).isNotEqualTo(CueRules.draw(6, 7, "b/x", 0));
    List<AudioManifest.Choice> choices =
        List.of(
            new AudioManifest.Choice(25, 0, 0, "a", 1, 48000, 1),
            new AudioManifest.Choice(75, 0, 0, "b", 1, 48000, 1));
    assertThat(CueRules.pick(choices, 0.2).file()).isEqualTo("a");
    assertThat(CueRules.pick(choices, 0.25).file()).isEqualTo("b");
    assertThat(CueRules.pick(choices, 0.99).file()).isEqualTo("b");
  }

  private static TickFrame played(int tick, CardPlayFrame... plays) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(), false, 1, List.of(side(0, 0), side(1, 0)), 0, 100000, 0, 0, 0,
        List.of(), List.of(), List.of(plays), List.of(), List.of());
  }

  private static CardPlayFrame play(int side, String card, CardForm form) {
    return new CardPlayFrame(side, card, form, 9000, 10000, List.of());
  }

  @Test
  void aCardPlaySoundsItsRowsCastSoundThenItsEffectOnItsTick() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(played(1));
    List<Cue> cues = rules.tick(played(2, play(0, "Fireball", CardForm.BASIC), play(1, "Knight", CardForm.BASIC)));
    assertThat(cues)
        .extracting(Cue::source)
        .containsExactly("SPELL.CastSound:Fireball", "SPELL.Effect:Fireball", "SPELL.Effect:Knight");
    assertThat(cues).extracting(Cue::tick).containsOnly(2);
    assertThat(cues).extracting(Cue::side).containsExactly(0, 0, 1);
    assertThat(cues).extracting(Cue::entity).containsOnly(-1);
    assertThat(events(cues)).containsExactly("b/cast", "b/fireball_effect", "b/card_deploy");
    // The other side's play takes its view's sounds: the Fireball's effect has none for it.
    assertThat(rules.tick(played(3, play(1, "Fireball", CardForm.BASIC))))
        .extracting(Cue::source)
        .containsExactly("SPELL.CastSound:Fireball");
  }

  @Test
  void aPlaysFormPicksItsRowAndAFormWithoutOneTakesTheCardsOwn() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(played(1));
    assertThat(rules.tick(played(2, play(0, "Knight", CardForm.HERO))))
        .extracting(Cue::source)
        .containsExactly("SPELL.Effect:Knight_hero");
    assertThat(rules.tick(played(3, play(0, "Knight", CardForm.EVOLVED))))
        .extracting(Cue::source)
        .containsExactly("SPELL.Effect:Knight");
  }

  @Test
  void aCardTheBakeNamesNoRowForSoundsNothing() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(played(1));
    assertThat(rules.tick(played(2, play(0, "Nothing", CardForm.BASIC)))).isEmpty();
  }

  @Test
  void aMirrorSoundsItsSidesLastCardsPlayThenItsOwnEffectAndNeverItsCastSound() throws IOException {
    CueRules rules = new CueRules(manifest());
    rules.tick(played(1));
    // With no card told before it, only the Mirror's own Effect.
    assertThat(rules.tick(played(2, play(0, "Mirror", CardForm.BASIC))))
        .extracting(Cue::source)
        .containsExactly("SPELL.Effect:Mirror");
    rules.tick(played(3, play(0, "Fireball", CardForm.BASIC), play(1, "Knight", CardForm.BASIC)));
    // Side 0 repeats its Fireball, side 1 its Knight; a Mirror is never the card repeated.
    List<Cue> cues =
        rules.tick(
            played(4, play(0, "Mirror", CardForm.BASIC), play(1, "Mirror", CardForm.BASIC), play(0, "Mirror", CardForm.BASIC)));
    assertThat(cues)
        .extracting(Cue::source)
        .containsExactly(
            "SPELL.CastSound:Fireball",
            "SPELL.Effect:Fireball",
            "SPELL.Effect:Mirror",
            "SPELL.Effect:Knight",
            "SPELL.Effect:Mirror",
            "SPELL.CastSound:Fireball",
            "SPELL.Effect:Fireball",
            "SPELL.Effect:Mirror");
    assertThat(cues).extracting(Cue::side).containsExactly(0, 0, 0, 1, 1, 0, 0, 0);
    // A reset forgets the last cards.
    rules.reset();
    rules.tick(played(5));
    assertThat(rules.tick(played(6, play(0, "Mirror", CardForm.BASIC))))
        .extracting(Cue::source)
        .containsExactly("SPELL.Effect:Mirror");
  }

  @Test
  void aRunGivesTheSameLogTwiceAndAfterAReset() throws IOException {
    CueRules rules = new CueRules(manifest());
    String one = run(rules);
    rules.reset();
    assertThat(run(rules)).isEqualTo(one).isNotEmpty();
    assertThat(run(new CueRules(manifest()))).isEqualTo(one);
  }

  private static String run(CueRules rules) {
    CueLog log = new CueLog();
    EntityFrame archer = unit(1, 0, "Archer", EntityState.MOVING);
    EntityFrame enemy = unit(2, 1, "Archer", EntityState.ATTACKING);
    for (int t = 0; t < 100; t++) {
      rules.tick(frame(t, 180000 - t * 50, false, false, 0, t / 90, archer, enemy)).forEach(log::add);
    }
    return log.text();
  }

  /** The wind-up sounds' ticks of a unit told attacking with a timer stepping 50 ms a tick. */
  private static List<Integer> windUpTicks(AudioManifest manifest, String name, int hitSpeedMs, int ticks) {
    CueRules rules = new CueRules(manifest);
    List<Integer> found = new ArrayList<>();
    for (int t = 0; t < ticks; t++) {
      EntityFrame unit = told(1, name, EntityState.ATTACKING, 50 + 50 * t, hitSpeedMs);
      for (Cue cue : rules.tick(frame(t, 100000, false, false, 0, 0, unit))) {
        if (cue.event().equals("b/start")) {
          found.add(cue.tick());
        }
      }
    }
    return found;
  }

  @Test
  void aVisualHitSpeedInAModeSoundsNoWindUpExceptTheEvolvedInfernoDragonsFirst() throws IOException {
    String inferno =
        "\nrow\tInfernoDragon_EV1\tCHARACTER\t400\t1200\t1000\t30,14,30\t-\t0\t-"
            + "\nmoment\tInfernoDragon_EV1\tAttackStartEffect\t0\t0\tb/start"
            + "\nattacktiming\tInfernoDragon_EV1\t1200\t1";
    // On its hit speed, 400, the Musketeer's clip winds up every cycle.
    assertThat(windUpTicks(manifest(), "Musketeer", 400, 60)).hasSizeGreaterThan(5);
    // Linear over its VisualHitSpeed: never.
    AudioManifest linear = AudioManifest.read(new StringReader(MANIFEST + "\nattacktiming\tMusketeer\t1200\t1"));
    assertThat(windUpTicks(linear, "Musketeer", 400, 60)).isEmpty();
    // On the schedule over 1200 in its first cycle only.
    AudioManifest evolved = AudioManifest.read(new StringReader(MANIFEST + inferno));
    assertThat(windUpTicks(evolved, "InfernoDragon_EV1", 400, 60)).hasSize(1);
  }

  @Test
  void aDashSoundsItsDashEffectAsItFirstShowsDashing() throws IOException {
    AudioManifest manifest =
        AudioManifest.read(
            new StringReader(
                MANIFEST + "\nmoment\tKnightly\tDashEffect\t0\t0\tb/dashing\n" + event("b/dashing")));
    CueRules rules = new CueRules(manifest);
    rules.tick(dashed(0, List.of(), unit(4, 0, "Knightly", EntityState.MOVING)));
    List<Cue> cues =
        rules.tick(dashed(1, List.of(new DashFrame(4, DashMoment.STARTED)), unit(4, 0, "Knightly", EntityState.DASHING)));
    assertThat(events(cues)).containsExactly("b/dashing");
    assertThat(rules.tick(dashed(2, List.of(), unit(4, 0, "Knightly", EntityState.DASHING)))).isEmpty();
    rules.tick(dashed(3, List.of(), unit(4, 0, "Knightly", EntityState.MOVING)));
    assertThat(events(rules.tick(dashed(4, List.of(), unit(4, 0, "Knightly", EntityState.DASHING)))))
        .containsExactly("b/dashing");
  }

  @Test
  void noFootstepsSoundWhileAToldDashWindUpRuns() throws IOException {
    CueRules rules = new CueRules(manifest());
    EntityFrame archer = unit(1, 0, "Archer", EntityState.MOVING);
    List<Integer> steps = new ArrayList<>();
    for (int t = 0; t < 40; t++) {
      // The battle's wind-up timer runs from 2 to 18: 850 down to 50.
      int windupMs = t >= 2 && t <= 18 ? 850 - 50 * (t - 2) : 0;
      for (Cue cue : rules.tick(dashed(t, List.of(), leap(archer, 0, new DashTimerFrame(windupMs, 0, 0))))) {
        if (cue.event().equals("b/step")) {
          steps.add(cue.tick());
        }
      }
    }
    assertThat(steps).isNotEmpty().noneMatch(t -> t >= 2 && t <= 18);
    assertThat(steps).anyMatch(t -> t > 18);
  }

  private static final String BEAMS =
      String.join(
          "\n",
          "row\tInferno\tCHARACTER\t400\t1200\t1000\t-\t-\t0\t-",
          "beam\tInferno\t2000\t2000",
          "moment\tInferno\tTargettedDamageEffect1\t0\t0\tb/beam1\t0",
          "moment\tInferno\tTargettedDamageEffect2\t0\t0\tb/beam2\t0",
          "moment\tInferno\tTargettedDamageEffect3\t0\t0\tb/beam3\t0",
          event("b/beam1"),
          event("b/beam2"),
          event("b/beam3"));

  @Test
  void aBeamSoundsEachStageAsItsAttackTimerReachesIt() throws IOException {
    CueRules rules = new CueRules(AudioManifest.read(new StringReader(MANIFEST + "\n" + BEAMS)));
    EntityFrame pekka = unit(5, 1, "Pekka", EntityState.STANDING);
    EntityFrame knight = unit(6, 1, "Pekka", EntityState.STANDING);
    rules.tick(told(0, List.of(), List.of(), told(4, "Inferno", EntityState.MOVING, 0, 400), pekka, knight));
    // The first strike starts the beam at stage 1; each stage sounds once as the timer reaches it.
    assertThat(beamEvents(rules.tick(told(1, List.of(), List.of(new StrikeFrame(4, 5, false)),
        told(4, "Inferno", EntityState.ATTACKING, 400, 400), pekka, knight)))).containsExactly("b/beam1");
    assertThat(beamEvents(rules.tick(told(2, List.of(), List.of(new StrikeFrame(4, 5, false)),
        told(4, "Inferno", EntityState.ATTACKING, 1950, 400), pekka, knight)))).isEmpty();
    assertThat(beamEvents(rules.tick(told(3, List.of(), List.of(),
        told(4, "Inferno", EntityState.ATTACKING, 2000, 400), pekka, knight)))).containsExactly("b/beam2");
    assertThat(beamEvents(rules.tick(told(4, List.of(), List.of(),
        told(4, "Inferno", EntityState.ATTACKING, 4000, 400), pekka, knight)))).containsExactly("b/beam3");
    // A strike on another restarts it at stage 1, by the battle's timer.
    assertThat(beamEvents(rules.tick(told(5, List.of(), List.of(new StrikeFrame(4, 6, false)),
        told(4, "Inferno", EntityState.ATTACKING, 400, 400), pekka, knight)))).containsExactly("b/beam1");
    // It ends as the attacker stops attacking; a later attack's first strike starts it again.
    assertThat(beamEvents(rules.tick(told(6, List.of(), List.of(),
        told(4, "Inferno", EntityState.MOVING, 0, 400), pekka, knight)))).isEmpty();
    assertThat(beamEvents(rules.tick(told(7, List.of(), List.of(),
        told(4, "Inferno", EntityState.ATTACKING, 2400, 400), pekka, knight)))).isEmpty();
    List<Cue> cues = rules.tick(told(8, List.of(), List.of(new StrikeFrame(4, 6, false)),
        told(4, "Inferno", EntityState.ATTACKING, 2450, 400), pekka, knight));
    assertThat(beamEvents(cues)).containsExactly("b/beam2");
    assertThat(cues.stream().filter(cue -> cue.event().startsWith("b/beam")).findFirst().orElseThrow().entity())
        .isEqualTo(4);
  }

  private static List<String> beamEvents(List<Cue> cues) {
    return events(cues).stream().filter(event -> event.startsWith("b/beam")).toList();
  }

  /** The entity as told, with a character height and dash timers (fork PR #23). */
  private static EntityFrame leap(EntityFrame e, int characterHeight, DashTimerFrame timers) {
    return new EntityFrame(
        e.id(), e.kind(), e.side(), e.name(), e.x(), e.y(), e.radius(), e.hitPoints(), e.maxHitPoints(),
        e.shield(), e.maxShield(), e.air(), e.king(), e.state(), e.deploying(), e.hidden(), e.hasTarget(),
        e.targetX(), e.targetY(), e.headingX(), e.headingY(), e.aimX(), e.aimY(), e.height(), e.statuses(),
        e.isClone(), e.level(), e.attack(), e.chargeProgress(), e.charging(), e.forcedAnimation(),
        e.carrierId(), e.animationParameters(), e.maker(), e.warping(), characterHeight, timers);
  }
}
