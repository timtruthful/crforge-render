package crforgerender.effects;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.crforge.presentation.AttackFrame;
import org.crforge.presentation.DashTimerFrame;
import org.crforge.presentation.DeathCause;
import org.crforge.presentation.DeathFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.ForcedAnimationFrame;
import org.crforge.presentation.MakerFrame;
import org.crforge.presentation.MakerKind;
import org.crforge.presentation.StatusFrame;
import org.crforge.presentation.StrikeFrame;
import org.crforge.presentation.TickFrame;
import org.junit.jupiter.api.Test;

/** The colour channel's rules: docs/findings/effects-colour.md. */
class ColourTest {

  private static final String TABLE =
      """
      {"ruins":[],
       "filterFile":"effects","cloneFilter":"filter_hologram_character",
       "rows":{
        "Knight":{"CHARACTER":{"columns":{"DeathEffect":"die","TargetedHitEffect":"beam"},"hitFilter":"filter_damage","deployFilter":"drop","useAnimator":true}},
        "Walker":{"CHARACTER":{"deployFilter":"drop"}},
        "Archer":{"CHARACTER":{"columns":{"SpawnEffect":"die"},"deployFilter":"drop","useAnimator":true}},
        "Hut":{"BUILDING":{"deployFilter":"drop"}},
        "Ghost":{"CHARACTER":{"cloneFilter":"custom"}},
        "Freeze":{"BUFF":{"filter":"effects:cold"}},
        "Rage":{"BUFF":{"filter":"effects:warm"}},
        "Balloon":{"CHARACTER":{"columns":{"DeathEffect":"die","KamikazeEffect":"boom"},"kamikaze":true}},
        "Spirit":{"CHARACTER":{"columns":{"DeathEffect":"die"},"kamikaze":true}},
        "Hog":{"CHARACTER":{"columns":{"LandingEffect":"land"}}},
        "Egg":{"CHARACTER":{"columns":{"DeathEffect":"die","DestroyAtLimitEffect":"limit"}}},
        "Inferno":{"BUILDING":{"columns":{"TargettedDamageEffect1":"b1","TargettedDamageEffect2":"b2","TargettedDamageEffect3":"b3"},
          "numbers":{"LoadTime":1200,"VariableDamageTime1":2000,"VariableDamageTime2":2000}}},
        "Tesla":{"BUILDING":{"columns":{"AttackStartEffect":"beam"}}},
        "Zapper":{"CHARACTER":{"columns":{"DamageEffect":"flash"}}},
        "Golem":{"CHARACTER":{"deployFilter":"drop","deathSpawnDeployFilter":"fall"}},
        "Hound":{"CHARACTER":{"deployFilter":"fall"}},
        "Pup":{"CHARACTER":{"deployFilter":"drop","useAnimator":true}},
        "Ram":{"CHARACTER":{"deployFilter":"drop","useAnimator":true,"spawnDeployFilter":"fall"}},
        "Yard":{"AEO":{"spawnDeployFilter":"fall"}},
        "Statue":{"CHARACTER":{"columns":{"SpawnEffect":"die"},"useAnimator":true}},
        "Spark":{"CHARACTER":{"deployFilter":"drop","useAnimator":true,"deployTime":300}},
        "Mole":{"CHARACTER":{"deployFilter":"drop","useAnimator":true,"deployTime":300,"tunnels":true}},
        "Phoenix":{"CHARACTER":{"deployTime":1000,"spawnWithDeploy":true}},
        "Leaper":{"CHARACTER":{"dashFilter":"tremble","dashCooldownMs":200}}},
       "makers":{
        "actionSpawns":{"Zap":{"useDeploy":true,"count":3,"deployTime":600},"Plain":{},"Slow":{"useDeploy":true,"count":3}},
        "deathSpawnDeployBuffs":{"Curse":{"deathSpawnCount":5}}},
       "effects":{
        "die":{"parts":[{"sc":"fx","export":"die","timeMs":0,"layer":"Object","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "land":{"parts":[{"sc":"fx","export":"land","timeMs":0,"layer":"Base","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "limit":{"parts":[{"sc":"fx","export":"limit","timeMs":0,"layer":"Object","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "boom":{"parts":[{"sc":"fx","export":"boom","timeMs":0,"layer":"Object","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "beam":{"parts":[{"sc":"fx","export":"beam","timeMs":0,"layer":"Above","scale":70,"flashWidth":80}],"scale":200,"loop":false,"forcedMs":0,"follow":false},
        "b1":{"parts":[{"sc":"fx","export":"b1","timeMs":0,"layer":"Above","scale":100,"flashWidth":170}],"scale":100,"loop":true,"forcedMs":0,"follow":false},
        "b2":{"parts":[{"sc":"fx","export":"b2","timeMs":0,"layer":"Above","scale":100,"flashWidth":170}],"scale":100,"loop":true,"forcedMs":0,"follow":false},
        "b3":{"parts":[{"sc":"fx","export":"b3","timeMs":0,"layer":"Above","scale":100,"flashWidth":170}],"scale":100,"loop":true,"forcedMs":0,"follow":false},
        "flash":{"parts":[{"filter":"effects:target","timeMs":0,"layer":"Base","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false}},
       "emitters":{},
       "filters":{
        "effects:cold":{"fps":20,"frames":[[255,255,255,250,0,50,160,1,0,0,1,0,0],[255,255,255,250,0,40,160,1,0,0,1,0,0]]},
        "effects:warm":{"fps":20,"frames":[[200,100,255,255,100,0,120,1,0,0,1,0,0]]},
        "effects:target":{"fps":20,"frames":[[255,255,255,255,90,0,0,1,0,0,1,0,0],[255,255,255,255,45,0,0,1,0,0,1,0,0]]},
        "effects:filter_hologram_character":{"fps":20,"frames":[[255,255,255,218,0,100,100,1,0,0,1,0,0]]},
        "effects:drop":{"fps":20,"frames":[[255,255,255,102,150,150,150,1,0,0,1.5,0,-10],[255,255,255,255,0,0,0,1,0,0,1,0,-5]]},
        "effects:tremble":{"fps":20,"frames":[[255,255,255,151,0,0,0,1,0,0,1,0.5,-0.2],[255,255,255,200,0,0,0,1,0,0,1,-0.5,0.2]]},
        "effects:custom":{"fps":20,"frames":[[255,255,255,128,0,0,0,1,0,0,1,0,0]]},
        "effects:fall":{"fps":20,"frames":[[255,255,255,128,0,0,0,1,0,0,1,0,-20]]},
        "effects:filter_damage_down":{"fps":20,"frames":[[255,255,255,255,17,8,0,1,0,0,1,0,4],[255,255,255,255,17,8,0,1,0,0,1,0,2],[255,255,255,255,17,8,0,1,0,0,1,0,1]]},
        "effects:filter_damage_left":{"fps":20,"frames":[[255,255,255,255,17,8,0,1,0,0,1,-4,0],[255,255,255,255,17,8,0,1,0,0,1,-2,0],[255,255,255,255,17,8,0,1,0,0,1,-1,0]]},
        "effects:filter_damage_up":{"fps":20,"frames":[[255,255,255,255,17,8,0,1,0,0,1,0,-4],[255,255,255,255,17,8,0,1,0,0,1,0,-2],[255,255,255,255,17,8,0,1,0,0,1,0,-1]]},
        "effects:filter_damage_right":{"fps":20,"frames":[[255,255,255,255,17,8,0,1,0,0,1,4,0],[255,255,255,255,17,8,0,1,0,0,1,2,0],[255,255,255,255,17,8,0,1,0,0,1,1,0]]}}}
      """;

  private static final ClipFacts CLIPS =
      new ClipFacts() {
        @Override
        public boolean directional(EntityFrame entity) {
          return !entity.name().equals("Hut");
        }

        @Override
        public int frames(String sc, String export) {
          return 10;
        }

        @Override
        public int fps(String sc, String export) {
          return 20;
        }
      };

  private static Effects effects() {
    return new Effects(EffectTable.parse(TABLE), CLIPS, entity -> 0);
  }

  private static EntityFrame unit(
      int id, EntityKind kind, int side, String name, int x, int y, EntityState state, List<StatusFrame> statuses,
      boolean clone, boolean hasTarget, int targetX, int targetY) {
    return new EntityFrame(
        id, kind, side, name, x, y, 500, 100, 100, 0, 0, false, false, state, false, false, hasTarget, targetX, targetY,
        0, 1, 0, 0, 0, statuses, clone, EntityFrame.NO_LEVEL, AttackFrame.NONE,
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  private static EntityFrame troop(int id, int side, String name, int x, int y) {
    return unit(id, EntityKind.TROOP, side, name, x, y, EntityState.MOVING, List.of(), false, false, 0, 0);
  }

  private static EntityFrame buffed(int id, String name, String... buffs) {
    List<StatusFrame> statuses = new ArrayList<>();
    for (String buff : buffs) {
      statuses.add(new StatusFrame(buff, 1000, 2000, 1));
    }
    return unit(id, EntityKind.TROOP, 0, name, 5000, 5000, EntityState.MOVING, statuses, false, false, 0, 0);
  }

  private static TickFrame tick(int tick, EntityFrame... entities) {
    return new TickFrame(tick, tick * 50, false, -1, List.of(entities), false, 1, List.of(), 0, 0, 0, 0, 0,
        List.of(), List.of(), List.of(), List.of(), List.of());
  }

  private static TickFrame events(int tick, List<DeathFrame> deaths, List<StrikeFrame> strikes, EntityFrame... entities) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(entities), false, 1, List.of(), 0, 0, 0, 0, 0, deaths, strikes,
        List.of(), List.of(), List.of());
  }

  private static List<String> clips(Effects effects) {
    List<String> names = new ArrayList<>();
    effects.parts(0, 0).forEach(part -> names.add(part.clip()));
    return names;
  }

  @Test
  void a_buff_s_filter_recolours_its_unit_looping_from_its_first_frame_until_it_goes() {
    Effects effects = effects();
    effects.tick(tick(0, buffed(1, "Knight", "Freeze")), 0);
    assertThat(effects.look(1, 0)).isEqualTo(new Look(255, 255, 255, 250, 0, 50, 160, 1, 0, 0, 1, 0, 0));
    effects.tick(tick(1, buffed(1, "Knight", "Freeze")), 0);
    assertThat(effects.look(1, 0).addG()).isEqualTo(40);
    // Its length is 100 ms: the clock wraps to its first frame.
    effects.tick(tick(2, buffed(1, "Knight", "Freeze")), 0);
    assertThat(effects.look(1, 0).addG()).isEqualTo(50);
    effects.tick(tick(3, buffed(1, "Knight")), 0);
    assertThat(effects.look(1, 0)).isNull();
  }

  @Test
  void two_filters_multiply_their_multiplies_and_add_their_adds_held_to_255() {
    Effects effects = effects();
    effects.tick(tick(0, buffed(1, "Knight", "Freeze", "Rage")), 0);
    Look look = effects.look(1, 0);
    assertThat(List.of(look.mulR(), look.mulG(), look.mulB(), look.mulA())).containsExactly(200, 100, 255, 250);
    assertThat(List.of(look.addR(), look.addG(), look.addB())).containsExactly(100, 50, 255);
  }

  private static EntityFrame deploying(int id, String name) {
    return unit(id, EntityKind.TROOP, 0, name, 1, 1, EntityState.DEPLOYING, List.of(), false, false, 0, 0);
  }

  /** A unit as told with the maker the API names for it. */
  private static EntityFrame made(EntityFrame e, MakerKind kind, String maker) {
    return made(e, new MakerFrame(99, maker, kind, 0, 1, ""));
  }

  /** A unit as told with a maker that ran a row, its index and its batch's count. */
  private static EntityFrame made(EntityFrame e, MakerKind kind, String maker, String row, int index, int count) {
    return made(e, new MakerFrame(99, maker, kind, index, count, row));
  }

  private static EntityFrame made(EntityFrame e, MakerFrame maker) {
    return new EntityFrame(
        e.id(), e.kind(), e.side(), e.name(), e.x(), e.y(), e.radius(), e.hitPoints(), e.maxHitPoints(), e.shield(),
        e.maxShield(), e.air(), e.king(), e.state(), e.deploying(), e.hidden(), e.hasTarget(), e.targetX(),
        e.targetY(), e.headingX(), e.headingY(), e.aimX(), e.aimY(), e.height(), e.statuses(), e.isClone(), e.level(),
        e.attack(), e.chargeProgress(), e.charging(), e.forcedAnimation(), e.carrierId(), e.animationParameters(),
        maker, false, 0, DashTimerFrame.NONE);
  }

  private static final Look DROP = new Look(255, 255, 255, 255, 0, 0, 0, 1, 0, 0, 1.5f, 0, -10);

  private static final Look CUSTOM = new Look(255, 255, 255, 255, 0, 0, 0, 1, 0, 0, 1, 0, -20);

  @Test
  void a_death_spawn_drops_its_units_with_the_dying_row_s_death_spawn_clip_else_its_own_drop_clip() {
    Effects effects = effects();
    effects.tick(tick(0), 0);
    effects.tick(
        tick(
            1,
            made(deploying(1, "Pup"), MakerKind.DEATH_SPAWN, "Golem"),
            made(deploying(2, "Pup"), MakerKind.DEATH_SPAWN, "Hound"),
            made(deploying(3, "Pup"), MakerKind.DEATH_SPAWN, "Knight")),
        0);
    // Golem names its DeathSpawnDeployBaseAnim; Hound has none and names its own drop clip.
    assertThat(effects.look(1, 0)).isEqualTo(CUSTOM);
    assertThat(effects.look(2, 0)).isEqualTo(CUSTOM);
    assertThat(effects.look(3, 0)).isEqualTo(DROP);
  }

  @Test
  void a_made_row_s_own_spawn_clip_comes_first_and_an_area_s_spawner_names_its_own() {
    Effects effects = effects();
    effects.tick(tick(0), 0);
    effects.tick(
        tick(
            1,
            made(deploying(1, "Ram"), MakerKind.DEATH_SPAWN, "Golem"),
            made(deploying(2, "Ram"), MakerKind.SPAWN, "Knight"),
            made(deploying(3, "Pup"), MakerKind.SPAWN, "Yard"),
            made(deploying(4, "Ram"), MakerKind.RIDER, "Knight"),
            made(deploying(5, "Pup"), MakerKind.ACTION, "Golem"),
            made(deploying(6, "Ram"), MakerKind.ACTION, "Golem", "Plain", 0, 1),
            made(deploying(7, "Ram"), MakerKind.ACTION, "Golem", "Yard_Spawn", 0, 1),
            made(deploying(8, "Ram"), MakerKind.BUFF_SPAWN, "Knight"),
            made(deploying(9, "Ram"), MakerKind.IMPACT, "Knight")),
        0);
    assertThat(effects.look(1, 0)).isEqualTo(CUSTOM);
    assertThat(effects.look(2, 0)).isEqualTo(CUSTOM);
    assertThat(effects.look(3, 0)).isEqualTo(CUSTOM);
    // A rider, an ActionSpawn row's unit and a buff's spawn go through the batch maker, which names the
    // made row's own SpawnDeployBaseAnim.
    assertThat(effects.look(4, 0)).isEqualTo(CUSTOM);
    assertThat(effects.look(6, 0)).isEqualTo(CUSTOM);
    assertThat(effects.look(8, 0)).isEqualTo(CUSTOM);
    // An action that names no ActionSpawn row, and a maker whose routine was not read, leave the unit its
    // own row's clip.
    assertThat(effects.look(5, 0)).isEqualTo(DROP);
    assertThat(effects.look(7, 0)).isEqualTo(DROP);
    assertThat(effects.look(9, 0)).isEqualTo(DROP);
  }

  @Test
  void the_batch_maker_marks_a_unit_by_its_index_when_its_caller_sets_the_flag() {
    EffectTable table = EffectTable.parse(TABLE);
    // An ActionSpawn row with UseDeploy hands its DeployTime: (600 × 1 / 3) mod 600.
    assertThat(MakerMarks.mark(table, made(deploying(1, "Spark"), MakerKind.ACTION, "Golem", "Zap", 1, 3)))
        .isEqualTo(200);
    // With no DeployTime of its own, the made row's: (300 × 2 / 3) mod 300.
    assertThat(MakerMarks.mark(table, made(deploying(1, "Spark"), MakerKind.ACTION, "Golem", "Slow", 2, 3)))
        .isEqualTo(200);
    // A buff with DeathSpawnDeployDelay hands the made row's: (300 × 3 / 5) mod 300.
    assertThat(MakerMarks.mark(table, made(deploying(1, "Spark"), MakerKind.BUFF_DEATH_SPAWN, "Golem", "Curse", 3, 5)))
        .isEqualTo(180);
    // A spawner with SpawnCharacterWithDeploy: (300 × 1 / 2) mod 300.
    assertThat(MakerMarks.mark(table, made(deploying(1, "Spark"), MakerKind.SPAWN, "Phoenix", "", 1, 2)))
        .isEqualTo(150);
    // No flag: an action without UseDeploy, a buff without the delay, a spawner without the column.
    assertThat(MakerMarks.mark(table, made(deploying(1, "Spark"), MakerKind.ACTION, "Golem", "Plain", 1, 3)))
        .isZero();
    assertThat(MakerMarks.mark(table, made(deploying(1, "Spark"), MakerKind.BUFF_DEATH_SPAWN, "Golem", "Rage", 1, 3)))
        .isZero();
    assertThat(MakerMarks.mark(table, made(deploying(1, "Spark"), MakerKind.SPAWN, "Knight", "", 1, 3))).isZero();
    // A row that tunnels takes none; nor does the death spawn, which never sets the flag.
    assertThat(MakerMarks.mark(table, made(deploying(1, "Mole"), MakerKind.ACTION, "Golem", "Zap", 1, 3))).isZero();
    assertThat(MakerMarks.mark(table, made(deploying(1, "Spark"), MakerKind.DEATH_SPAWN, "Golem", "", 1, 3)))
        .isZero();
  }

  @Test
  void a_made_unit_s_mark_holds_its_drop_as_a_play_s_does() {
    Effects effects = effects();
    effects.tick(tick(0), 0);
    effects.tick(tick(1, made(deploying(1, "Spark"), MakerKind.ACTION, "Golem", "Zap", 1, 3)), 0);
    // Held to 200 ms of deploy time run: released on the fourth tick after.
    assertThat(effects.drops().started()).containsExactly(1);
    assertThat(effects.drops().holding(1)).isTrue();
    for (int tick = 2; tick <= 4; tick++) {
      effects.tick(tick(tick, made(deploying(1, "Spark"), MakerKind.ACTION, "Golem", "Zap", 1, 3)), 0);
      assertThat(effects.drops().holding(1)).isTrue();
    }
    effects.tick(tick(5, made(deploying(1, "Spark"), MakerKind.ACTION, "Golem", "Zap", 1, 3)), 0);
    assertThat(effects.drops().released()).containsExactly(new DropHolds.Release(1, "drop"));
  }

  @Test
  void a_use_animator_row_with_no_drop_clip_holds_its_spawn_effect_to_its_mark_and_drops_nothing() {
    Effects effects = effects();
    effects.tick(tick(0), 0);
    effects.marks(java.util.Map.of(1, 100));
    effects.tick(tick(1, deploying(1, "Statue")), 0);
    effects.marks(java.util.Map.of());
    assertThat(effects.drops().started()).containsExactly(1);
    assertThat(clips(effects)).isEmpty();
    effects.tick(tick(2, deploying(1, "Statue")), 0);
    effects.tick(tick(3, deploying(1, "Statue")), 0);
    assertThat(effects.drops().released()).containsExactly(new DropHolds.Release(1, ""));
    assertThat(clips(effects)).containsExactly("die");
    assertThat(effects.look(1, 0)).isNull();
  }

  @Test
  void a_unit_starting_to_deploy_plays_its_row_s_deploy_clip_as_a_matrix_alone_then_drops_it() {
    Effects effects = effects();
    effects.tick(tick(0), 0);
    effects.tick(tick(1, deploying(1, "Knight")), 0);
    // The clip's matrix moves the body; its alpha and add are not applied, as a hit's are not.
    assertThat(effects.look(1, 0)).isEqualTo(new Look(255, 255, 255, 255, 0, 0, 0, 1, 0, 0, 1.5f, 0, -10));
    effects.tick(tick(2, deploying(1, "Knight")), 0);
    assertThat(effects.look(1, 0).ty()).isEqualTo(-5);
    // Two frames at 20 a second: past its last, the slot is empty, though the unit still deploys.
    effects.tick(tick(3, deploying(1, "Knight")), 0);
    assertThat(effects.look(1, 0)).isNull();
  }

  @Test
  void a_unit_already_deploying_at_the_first_tick_told_or_with_no_deploy_clip_shows_none() {
    Effects effects = effects();
    effects.tick(tick(0, deploying(1, "Knight")), 0);
    assertThat(effects.look(1, 0)).isNull();
    effects.tick(tick(1, deploying(1, "Knight"), deploying(2, "Ghost")), 0);
    assertThat(effects.look(1, 0)).isNull();
    assertThat(effects.look(2, 0)).isNull();
  }

  @Test
  void a_marked_unit_holds_its_drop_and_spawn_effect_until_its_deploy_time_run_reaches_the_mark() {
    Effects effects = effects();
    effects.tick(tick(0), 0);
    effects.marks(java.util.Map.of(2, 100));
    effects.tick(tick(1, deploying(1, "Archer"), deploying(2, "Archer")), 0);
    effects.marks(java.util.Map.of());
    // The first unit drops and spawns at once; the second waits 100 ms of its deploy.
    assertThat(effects.look(1, 0).ty()).isEqualTo(-10);
    assertThat(effects.look(2, 0)).isNull();
    assertThat(clips(effects)).containsExactly("die");
    // The held unit is the one the drops hold: it shows at the drag alpha until its release.
    assertThat(effects.drops().started()).containsExactly(2);
    assertThat(effects.drops().holding(1)).isFalse();
    assertThat(effects.drops().holding(2)).isTrue();
    effects.tick(tick(2, deploying(1, "Archer"), deploying(2, "Archer")), 0);
    assertThat(effects.look(2, 0)).isNull();
    assertThat(effects.drops().started()).isEmpty();
    assertThat(effects.drops().released()).isEmpty();
    effects.tick(tick(3, deploying(1, "Archer"), deploying(2, "Archer")), 0);
    assertThat(effects.look(2, 0).ty()).isEqualTo(-10);
    assertThat(clips(effects)).containsExactly("die", "die");
    assertThat(effects.drops().released()).containsExactly(new DropHolds.Release(2, "drop"));
    assertThat(effects.drops().holding(2)).isFalse();
  }

  @Test
  void a_held_unit_that_stops_deploying_before_its_mark_is_let_go_unreleased() {
    Effects effects = effects();
    effects.tick(tick(0), 0);
    effects.marks(java.util.Map.of(2, 300));
    effects.tick(tick(1, deploying(2, "Archer")), 0);
    effects.marks(java.util.Map.of());
    assertThat(effects.drops().holding(2)).isTrue();
    effects.tick(tick(2, troop(2, 0, "Archer", 1, 1)), 0);
    assertThat(effects.drops().holding(2)).isFalse();
    assertThat(effects.drops().released()).isEmpty();
    assertThat(effects.look(2, 0)).isNull();
    assertThat(clips(effects)).isEmpty();
  }

  @Test
  void a_unit_that_waited_its_turn_drops_as_it_begins_deploying_whatever_its_mark() {
    Effects effects = effects();
    effects.tick(tick(0), 0);
    EntityFrame waiting =
        unit(1, EntityKind.TROOP, 0, "Archer", 1, 1, EntityState.WAITING_TO_DEPLOY, List.of(), false, false, 0, 0);
    effects.tick(tick(1, waiting), 0);
    effects.marks(java.util.Map.of(1, 300));
    effects.tick(tick(2, deploying(1, "Archer")), 0);
    assertThat(effects.look(1, 0).ty()).isEqualTo(-10);
  }

  @Test
  void a_unit_with_directional_clips_drops_in_only_with_use_animator_and_a_timeline_row_always() {
    Effects effects = effects();
    effects.tick(tick(0), 0);
    EntityFrame hut = unit(3, EntityKind.BUILDING, 0, "Hut", 1, 1, EntityState.DEPLOYING, List.of(), false, false, 0, 0);
    effects.tick(tick(1, deploying(2, "Walker"), hut), 0);
    assertThat(effects.look(2, 0)).isNull();
    assertThat(effects.look(3, 0).ty()).isEqualTo(-10);
  }

  @Test
  void a_hit_replaces_the_deploy_clip_in_its_one_slot() {
    Effects effects = effects();
    EntityFrame hitter = troop(9, 1, "Zapper", 1, 2000);
    effects.tick(tick(0, hitter), 0);
    effects.tick(tick(1, hitter, deploying(1, "Knight")), 0);
    assertThat(effects.look(1, 0).ty()).isEqualTo(-10);
    effects.tick(
        events(2, List.of(), List.of(new StrikeFrame(9, 1, false)), hitter, deploying(1, "Knight")), 0);
    // The hit's first frame, pushed one of four ways by 4, in place of the deploy clip's second.
    Look look = effects.look(1, 0);
    assertThat(Math.abs(look.tx()) + Math.abs(look.ty())).isEqualTo(4);
  }

  @Test
  void a_clone_shows_the_hologram_unless_its_row_names_its_own() {
    Effects effects = effects();
    EntityFrame knight = unit(1, EntityKind.TROOP, 0, "Knight", 1, 1, EntityState.MOVING, List.of(), true, false, 0, 0);
    EntityFrame ghost = unit(2, EntityKind.TROOP, 0, "Ghost", 1, 1, EntityState.MOVING, List.of(), true, false, 0, 0);
    EntityFrame plain = troop(3, 0, "Knight", 1, 1);
    effects.tick(tick(0, knight, ghost, plain), 0);
    assertThat(effects.look(1, 0).mulA()).isEqualTo(218);
    assertThat(effects.look(1, 0).addB()).isEqualTo(100);
    assertThat(effects.look(2, 0).mulA()).isEqualTo(128);
    assertThat(effects.look(3, 0)).isNull();
    effects.tick(tick(1, knight, ghost, plain), 0);
    assertThat(effects.look(1, 0).mulA()).isEqualTo(218);
  }

  @Test
  void a_hit_nudges_its_victim_away_from_the_hitter_on_screen_for_its_clip_s_frames_and_no_colour() {
    Effects effects = effects();
    EntityFrame hitter = troop(1, 1, "Spirit", 5000, 5000);
    EntityFrame victim = troop(2, 0, "Knight", 5000, 8000);
    effects.tick(tick(0, hitter, victim), 0);
    effects.tick(events(1, List.of(), List.of(new StrikeFrame(1, 2, false)), hitter, victim), 0);
    // Further up the arena than its hitter: pushed up the screen in side 0's view, down it in side 1's.
    assertThat(effects.look(2, 0)).isEqualTo(new Look(255, 255, 255, 255, 0, 0, 0, 1, 0, 0, 1, 0, -4));
    assertThat(effects.look(2, 1).ty()).isEqualTo(4f);
    effects.tick(tick(2, hitter, victim), 0);
    assertThat(effects.look(2, 0).ty()).isEqualTo(-2f);
    effects.tick(tick(3, hitter, victim), 0);
    effects.tick(tick(4, hitter, victim), 0);
    assertThat(effects.look(2, 0)).isNull();
  }

  @Test
  void a_push_takes_the_quarter_of_the_screen_it_points_into() {
    assertThat(Looks.way(1000, 0, 0)).isEqualTo(3);
    assertThat(Looks.way(0, -1000, 0)).isEqualTo(0);
    assertThat(Looks.way(-1000, 0, 0)).isEqualTo(1);
    assertThat(Looks.way(0, 1000, 0)).isEqualTo(2);
    assertThat(Looks.way(1000, 900, 0)).isEqualTo(3);
    assertThat(Looks.way(1000, 1100, 0)).isEqualTo(2);
    assertThat(Looks.way(1000, 0, 1)).isEqualTo(1);
  }

  @Test
  void a_kamikaze_end_plays_its_kamikaze_effect_and_no_death_effect() {
    Effects effects = effects();
    effects.tick(tick(0, troop(1, 0, "Balloon", 1, 1), troop(2, 0, "Spirit", 1, 1), troop(3, 0, "Balloon", 1, 1)), 0);
    effects.tick(
        events(
            1,
            List.of(
                new DeathFrame(1, "Balloon", 0, 1, 1, DeathCause.KAMIKAZE),
                new DeathFrame(2, "Spirit", 0, 1, 1, DeathCause.KAMIKAZE),
                new DeathFrame(3, "Balloon", 0, 1, 1, DeathCause.KILLED)),
            List.of()),
        0);
    assertThat(clips(effects)).containsExactly("boom", "die");
  }

  @Test
  void a_jump_lands_on_the_first_tick_told_out_of_jumping() {
    Effects effects = effects();
    EntityFrame running = troop(1, 0, "Hog", 1000, 1000);
    EntityFrame jumping = unit(1, EntityKind.TROOP, 0, "Hog", 1000, 1000, EntityState.JUMPING, List.of(), false, false, 0, 0);
    effects.tick(tick(0, running), 0);
    effects.tick(tick(1, jumping), 0);
    effects.tick(tick(2, jumping), 0);
    assertThat(clips(effects)).isEmpty();
    effects.tick(tick(3, troop(1, 0, "Hog", 1000, 2000)), 0);
    List<Part> parts = effects.parts(0, 0);
    assertThat(parts).extracting(Part::clip).containsExactly("land");
    assertThat(parts.get(0).y()).isEqualTo(2000f);
  }

  @Test
  void a_limit_row_gone_with_no_death_told_plays_its_limit_effect_where_it_was() {
    Effects effects = effects();
    effects.tick(tick(0, troop(1, 0, "Egg", 1000, 1000), troop(2, 0, "Egg", 3000, 3000)), 0);
    effects.tick(tick(1, troop(1, 0, "Egg", 1000, 1000), troop(2, 0, "Egg", 3000, 3000)), 0);
    // Egg 2 is told dead, then leaves: its death effect, not its limit's. Egg 1 leaves with none told.
    effects.tick(
        events(2, List.of(new DeathFrame(2, "Egg", 0, 3000, 3000, DeathCause.KILLED)), List.of(), troop(1, 0, "Egg", 1000, 1000)),
        0);
    effects.tick(tick(3), 0);
    List<Part> parts = effects.parts(0, 0);
    assertThat(parts).extracting(Part::clip).containsExactly("die", "limit");
    assertThat(parts.get(1).x()).isEqualTo(1000f);
  }

  @Test
  void a_targeted_hit_is_a_beam_turned_to_the_victim_and_stretched_to_reach_it() {
    Effects effects = effects();
    EntityFrame knight = troop(1, 0, "Knight", 1000, 1000);
    EntityFrame victim = troop(2, 1, "Zapper", 1000, 7400);
    effects.tick(tick(0, knight, victim), 0);
    effects.tick(events(1, List.of(), List.of(new StrikeFrame(1, 2, false)), knight, victim), 0);
    Part beam = effects.parts(0, 0).stream().filter(part -> part.clip().equals("beam")).findFirst().orElseThrow();
    assertThat(beam.x()).isEqualTo(1000f);
    assertThat(beam.y()).isEqualTo(1000f);
    // Up the screen, with its width; its own scales go, as the painter turns and stretches it.
    assertThat(beam.reach()).isEqualTo(new Reach(0, -6400, 80));
    assertThat(beam.scale()).isEqualTo(1f);
    assertThat(beam.angle()).isZero();
    // In the other view it points down the screen.
    Part other = effects.parts(0, 1).stream().filter(part -> part.clip().equals("beam")).findFirst().orElseThrow();
    assertThat(other.reach()).isEqualTo(new Reach(0, 6400, 80));
  }

  @Test
  void a_wind_up_beam_turns_to_what_its_unit_targets() {
    Effects effects = effects();
    EntityFrame victim = troop(2, 1, "Knight", 5000, 1000);
    EntityFrame tesla =
        unit(1, EntityKind.BUILDING, 0, "Tesla", 1000, 1000, EntityState.ATTACKING, List.of(), false, true, 5000, 1000);
    effects.tick(tick(0, tesla, victim), 0);
    effects.fire("AttackStartEffect", tesla);
    Part beam = effects.parts(0, 0).get(0);
    assertThat(beam.reach()).isEqualTo(new Reach(4000, 0, 80));
  }

  @Test
  void an_inferno_s_beam_steps_through_its_stages_by_its_attack_timer_and_stops_with_its_attack() {
    Effects effects = effects();
    EntityFrame victim = troop(2, 1, "Knight", 1000, 5000);
    EntityFrame inferno =
        unit(1, EntityKind.BUILDING, 0, "Inferno", 1000, 1000, EntityState.ATTACKING, List.of(), false, true, 1000, 5000);
    effects.tick(tick(0, inferno, victim), 0);
    effects.tick(events(1, List.of(), List.of(new StrikeFrame(1, 2, false)), inferno, victim), 0);
    assertThat(clips(effects)).containsExactly("b1");
    // The timer starts at the load time, 1200 ms, and stage 2 opens at 2000 ms: 16 ticks after tick 0.
    for (int t = 2; t <= 14; t++) {
      effects.tick(tick(t, inferno, victim), 0);
    }
    assertThat(clips(effects)).containsExactly("b1");
    effects.tick(tick(15, inferno, victim), 0);
    assertThat(clips(effects)).containsExactly("b2");
    for (int t = 16; t <= 55; t++) {
      effects.tick(tick(t, inferno, victim), 0);
    }
    assertThat(clips(effects)).containsExactly("b3");
    EntityFrame idle =
        unit(1, EntityKind.BUILDING, 0, "Inferno", 1000, 1000, EntityState.STANDING, List.of(), false, false, 0, 0);
    effects.tick(tick(56, idle, victim), 0);
    assertThat(clips(effects)).isEmpty();
  }

  /** An attacking Inferno as the battle tells it, with its attack timer. */
  private static EntityFrame inferno(int timerMs) {
    return new EntityFrame(
        1, EntityKind.BUILDING, 0, "Inferno", 1000, 1000, 500, 100, 100, 0, 0, false, false, EntityState.ATTACKING,
        false, false, true, 1000, 5000, 0, 1, 0, 0, 0, List.of(), false, 1, new AttackFrame(timerMs, 0, 0, 400, 1200, 0),
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  @Test
  void an_inferno_s_beam_steps_by_the_attack_timer_the_battle_tells_not_by_the_ticks_it_has_attacked() {
    Effects effects = effects();
    EntityFrame victim = troop(2, 1, "Knight", 1000, 5000);
    effects.tick(tick(0, inferno(1250), victim), 0);
    effects.tick(events(1, List.of(), List.of(new StrikeFrame(1, 2, false)), inferno(1300), victim), 0);
    assertThat(clips(effects)).containsExactly("b1");
    // Slowed, the battle's timer is still short of 2000 ms on tick 20, where 50 ms a tick would
    // have opened stage 2 on tick 15.
    for (int t = 2; t <= 20; t++) {
      effects.tick(tick(t, inferno(1300 + 25 * (t - 1)), victim), 0);
    }
    assertThat(clips(effects)).containsExactly("b1");
    effects.tick(tick(21, inferno(2000), victim), 0);
    assertThat(clips(effects)).containsExactly("b2");
  }

  @Test
  void a_stage_is_the_battle_s_window_walk() {
    EffectTable table = EffectTable.parse(TABLE);
    EffectTable.Row row = table.row("Inferno", "BUILDING");
    assertThat(Effects.stage(row, 1999)).isEqualTo(1);
    assertThat(Effects.stage(row, 2000)).isEqualTo(2);
    assertThat(Effects.stage(row, 3999)).isEqualTo(2);
    assertThat(Effects.stage(row, 4000)).isEqualTo(3);
    assertThat(Effects.stage(row, 90000)).isEqualTo(3);
    assertThat(Effects.stage(table.row("Tesla", "BUILDING"), 90000)).isEqualTo(1);
  }

  @Test
  void an_effect_s_filter_recolours_the_unit_it_is_at_and_ends_with_its_clip() {
    Effects effects = effects();
    EntityFrame zapper = troop(1, 0, "Zapper", 1000, 1000);
    EntityFrame victim = troop(2, 1, "Ghost", 1000, 3000);
    effects.tick(tick(0, zapper, victim), 0);
    effects.tick(events(1, List.of(), List.of(new StrikeFrame(1, 2, false)), zapper, victim), 0);
    assertThat(effects.look(2, 0).addR()).isEqualTo(90);
    assertThat(effects.look(1, 0)).isNull();
    effects.tick(tick(2, zapper, victim), 0);
    assertThat(effects.look(2, 0).addR()).isEqualTo(45);
    effects.tick(tick(3, zapper, victim), 0);
    assertThat(effects.look(2, 0)).isNull();
  }

  @Test
  void a_filter_s_frame_is_its_share_of_its_length_and_one_that_does_not_loop_ends_at_it() {
    EffectTable table = EffectTable.parse(TABLE);
    Looks.Running running = new Looks.Running(table.filter("effects:filter_damage_up"), false);
    assertThat(running.filter.durationMs()).isEqualTo(150);
    assertThat(running.frame()).isZero();
    running.step(50);
    assertThat(running.frame()).isEqualTo(1);
    running.step(50);
    assertThat(running.frame()).isEqualTo(2);
    assertThat(running.done).isFalse();
    running.step(50);
    assertThat(running.done).isTrue();
  }

  @Test
  void a_look_composes_a_matrix_in_the_clip_s_own_space() {
    Look stretched = Look.stretch(2);
    Look moved = stretched.withMatrix(new float[] {1, 0, 0, 1, 3, 4}, 0);
    assertThat(List.of(moved.a(), moved.d(), moved.tx(), moved.ty())).containsExactly(2f, 1f, 6f, 4f);
    assertThat(Look.NONE.none()).isTrue();
    assertThat(stretched.none()).isFalse();
  }

  private static TickFrame dashed(int tick, int windupMs, EntityFrame entity) {
    EntityFrame told = leap(entity, 0, new DashTimerFrame(windupMs, 0, 0));
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(told), false, 1, List.of(), 0, 0, 0, 0, 0, List.of(), List.of(),
        List.of(), List.of(), List.of());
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

  @Test
  void a_dash_wind_up_loops_the_rows_dash_filter_colour_and_matrix_while_its_told_timer_runs() {
    Effects effects = effects();
    EntityFrame leaper = troop(4, 0, "Leaper", 1000, 1000);
    effects.tick(dashed(0, 0, leaper), 0);
    assertThat(effects.look(4, 0)).isNull();
    effects.tick(dashed(1, 150, leaper), 0);
    Look look = effects.look(4, 0);
    assertThat(look.mulA()).isEqualTo(151);
    assertThat(look.tx()).isEqualTo(0.5f);
    effects.tick(dashed(2, 100, leaper), 0);
    assertThat(effects.look(4, 0).mulA()).isEqualTo(200);
    effects.tick(dashed(3, 0, leaper), 0);
    assertThat(effects.look(4, 0)).isNull();
  }

  @Test
  void a_dash_wind_up_timer_the_dash_s_start_reloads_keeps_the_filter_until_it_is_cleared() {
    Effects effects = effects();
    EntityFrame leaper = troop(4, 0, "Leaper", 1000, 1000);
    effects.tick(dashed(0, 0, leaper), 0);
    effects.tick(dashed(1, 150, leaper), 0);
    effects.tick(dashed(4, 200, leaper), 0);
    assertThat(effects.look(4, 0)).isNotNull();
    effects.tick(dashed(5, 0, leaper), 0);
    assertThat(effects.look(4, 0)).isNull();
  }
}
