package crforgerender.effects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.crforge.presentation.AttackFrame;
import org.crforge.presentation.AreaHitPassFrame;
import org.crforge.presentation.DashFrame;
import org.crforge.presentation.DashMoment;
import org.crforge.presentation.DashTimerFrame;
import org.crforge.presentation.DeathCause;
import org.crforge.presentation.DeathFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.ForcedAnimationFrame;
import org.crforge.presentation.MakerFrame;
import org.crforge.presentation.StatusFrame;
import org.crforge.presentation.StrikeFrame;
import org.crforge.presentation.TickFrame;
import org.junit.jupiter.api.Test;

class EffectsTest {

  private static final String TABLE =
      """
      {"ruins":["ruin"],
       "rows":{
        "Knight":{"CHARACTER":{"columns":{"DeathEffect":"die","SpawnEffect":"spawn","DamageEffect":"hit","DamageEffectSpecial":"muzzle"}}},
        "Rage":{"BUFF":{"columns":{"Effect":"hit","PreContinuousEffect":"muzzle","ContinuousEffect":"trail","TopEffect":"die"},"numbers":{"ContinuousEffectScale":50,"PreContinuousEffectExclusiveTime":100,"TopEffectVerticalOffset":30}}},
        "Curse":{"BUFF":{"columns":{"DeathEffectOverride":"muzzle"}}},
        "Snare":{"BUFF":{"columns":{"HitEffect":"hit","RemoveEffect":"muzzle","MarkEffect":"die"},"numbers":{"HitFrequency":100,"DamagePerSecond":60,"RemoveEffectScale":70}}},
        "Sting":{"BUFF":{"columns":{"HitEffect":"hit"},"numbers":{"HitFrequency":-1,"DamagePerSecond":60}}},
        "Quake":{"BUFF":{"columns":{"HitEffect":"hit"},"numbers":{"HitFrequency":100,"DamagePerSecond":60,"HitTickFromSource":1}}},
        "Harmless":{"BUFF":{"columns":{"HitEffect":"hit"},"numbers":{"HitFrequency":100}}},
        "TowerBite":{"BUFF":{"columns":{"HitEffect":"hit"},"numbers":{"HitFrequency":100,"CrownTowerDamagePerHit":14}}},
        "Vine":{"BUFF":{"columns":{"HitEffect":"hit"},"numbers":{"HitFrequency":100,"BaseDamage":60,"TowerDamage":14}}},
        "VineTower":{"BUFF":{"columns":{"HitEffect":"hit"},"numbers":{"HitFrequency":100,"TowerDamage":14}}},
        "Archer":{"CHARACTER":{"columns":{"ProjectileEffect":"muzzle"},"projectile":"Arrow"}},
        "Arrow":{"PROJECTILE":{"columns":{"HitEffect":"hit","TrailEffect":"trail"}}},
        "Log":{"PROJECTILE":{"columns":{"HitEffect":"hit","DeathEffect":"die"},"flyingBody":true}},
        "Zap":{"AEO":{"columns":{"OneShotEffect":"both"}}},
        "PrincessTower":{"BUILDING":{"columns":{"DeathEffect":"explode"}}},
        "Bandit":{"CHARACTER":{"columns":{"DamageEffect":"cling"}}},
        "Musketeer":{"CHARACTER":{"columns":{"ProjectileEffect":"cling"},"projectile":"Bullet"}},
        "Bomber":{"CHARACTER":{"columns":{"DeathEffect":"blast"}}},
        "Haste":{"BUFF":{"columns":{"ContinuousEffect":"pulse"},"numbers":{"LoopContinuousEffect":1}}},
        "Heal":{"AEO":{"columns":{"OneShotEffect":"glow"}}},
        "Love":{"AEO":{"columns":{"HitEffect":"hit"}}},
        "Nester":{"CHARACTER":{"columns":{"DeathEffect":"nest"}}},
        "Golem":{"CHARACTER":{"columns":{"DeathEffect":"crumble","DamageEffect":"shatter"}}},
        "Walker":{"CHARACTER":{"columns":{"ContinuousEffect":"aura"}}},
        "Ball":{"PROJECTILE":{"columns":{"TrailEffect":"smoke"}}},
        "Dasher":{"CHARACTER":{"columns":{"DashStartEffect":"dashStart","LandingEffect":"dashEnd"}}},
        "Flyer":{"CHARACTER":{"columns":{"DashEffect":"trail"}}},
        "Charger":{"CHARACTER":{"columns":{"ChargeEffect":"charge"}}},
        "Clipless":{"CHARACTER":{"columns":{"ChargeEffect":"charge"}}},
        "Bolt":{"SPELL":{"columns":{"Effect":"die"}}},
        "Copy":{"SPELL":{"columns":{"Effect":"hit"}}}},
       "effects":{
        "die":{"parts":[{"sc":"fx","export":"die","timeMs":0,"layer":"Object","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false,"enemy":"dieRed"},
        "dieRed":{"parts":[{"sc":"fx","export":"dieRed","timeMs":0,"layer":"Object","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "spawn":{"parts":[{"sc":"fx","export":"late","timeMs":100,"layer":"Ground","scale":50}],"scale":200,"loop":false,"forcedMs":0,"follow":false},
        "hit":{"parts":[{"sc":"fx","export":"hit","timeMs":0,"layer":"Above","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "muzzle":{"parts":[{"sc":"fx","export":"muzzle","timeMs":0,"layer":"Above","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "trail":{"parts":[{"sc":"fx","export":"trail","timeMs":0,"layer":"Object","scale":100}],"scale":100,"loop":true,"forcedMs":0,"follow":true},
        "steps":{"parts":[{"emitter":"puff","timeMs":0,"layer":"Ground","scale":100}],"scale":100,"loop":true,"forcedMs":0,"follow":false},
        "both":{"parts":[{"sc":"fx","export":"swf","timeMs":0,"layer":"Ground","scale":100},{"emitter":"puff","timeMs":0,"layer":"Above","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "explode":{"parts":[{"emitter":"puff","timeMs":0,"layer":"Above","scale":100},{"emitter":"ruin","timeMs":0,"layer":"Ground","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "cling":{"parts":[{"sc":"fx","export":"cling","timeMs":0,"layer":"Above","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":true},
        "blast":{"parts":[{"sc":"fx","export":"blast","timeMs":0,"layer":"Object","scale":100},{"emitter":"spark","timeMs":0,"layer":"Above","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false,"enemy":"blastRed"},
        "blastRed":{"parts":[{"sc":"fx","export":"blastRed","timeMs":0,"layer":"Object","scale":100},{"emitter":"spark","timeMs":0,"layer":"Above","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "pulse":{"parts":[{"effect":"hit","timeMs":0,"layer":"Above","scale":100}],"scale":100,"loop":false,"forcedMs":600,"follow":false},
        "glow":{"parts":[{"emitter":"still","timeMs":0,"layer":"Ground","scale":100}],"scale":200,"loop":false,"forcedMs":0,"follow":false},
        "nest":{"parts":[{"effect":"inA","timeMs":0,"layer":"Object","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false,"enemy":"nestRed"},
        "nestRed":{"parts":[{"effect":"inB","timeMs":0,"layer":"Object","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "inA":{"parts":[{"sc":"fx","export":"a","timeMs":0,"layer":"Object","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "inB":{"parts":[{"sc":"fx","export":"b","timeMs":0,"layer":"Object","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "crumble":{"parts":[{"emitter":"dust","timeMs":0,"layer":"Above","scale":100},{"emitter":"shards","timeMs":0,"layer":"Above","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "shatter":{"parts":[{"emitter":"dust","timeMs":0,"layer":"Above","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "aura":{"parts":[{"sc":"fx","export":"aura","timeMs":0,"layer":"Ground","scale":100}],"scale":100,"loop":true,"forcedMs":0,"follow":false},
        "smoke":{"parts":[{"emitter":"still","timeMs":0,"layer":"Object","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "dashStart":{"parts":[{"sc":"fx","export":"dashStart","timeMs":0,"layer":"Ground","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "dashEnd":{"parts":[{"sc":"fx","export":"dashEnd","timeMs":0,"layer":"Ground","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "charge":{"parts":[{"sc":"fx","export":"charge","timeMs":0,"layer":"Ground","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false}},
       "emitters":{
        "puff":{"clips":[["fx","p"]],"ParticleCount":4,"ParticleMinLife":200,"ParticleMaxLife":400,"ParticleMaxAngle":360,"ParticleRandomAngle":true,"ParticleMinSpeed":40,"ParticleMaxSpeed":70,"Inertia":100,"StartScale":100,"EndScale":200,"MinLife":1,"MaxLife":1},
        "ruin":{"clips":[["fx","ruin"]],"ParticleCount":1,"ParticleMinLife":800000,"ParticleMaxLife":800000},
        "spark":{"clips":[["fx","spark"]],"enemy":"sparkRed","ParticleCount":3,"ParticleMinLife":2000,"ParticleMaxLife":2000,"ParticleMaxAngle":90,"ParticleRandomAngle":true,"ParticleMinSpeed":100,"ParticleMaxSpeed":100,"ParticleMinInterval":100,"ParticleMaxInterval":100,"RotateToDirection":true,"ParticleAngleRelativeToParent":true,"MinLife":1000,"MaxLife":1000},
        "sparkRed":{"clips":[["fx","sparkRed"]],"ParticleCount":3,"ParticleMinLife":2000,"ParticleMaxLife":2000,"ParticleMaxAngle":90,"ParticleRandomAngle":true,"ParticleMinSpeed":100,"ParticleMaxSpeed":100,"ParticleMinInterval":100,"ParticleMaxInterval":100,"RotateToDirection":true,"ParticleAngleRelativeToParent":true,"MinLife":1000,"MaxLife":1000},
        "still":{"clips":[["fx","still"]],"ParticleCount":1,"ParticleMinLife":1000,"ParticleMaxLife":1000,"MinLife":1,"MaxLife":1},
        "dust":{"clips":[["fx","dust"]],"ParticleCount":4,"ParticleMinAngle":250,"ParticleMaxAngle":290,"RotateToDirection":true,"ParticleMinLife":1000,"ParticleMaxLife":1000,"MinLife":1,"MaxLife":1},
        "shards":{"clips":[["fx","shards"]],"ParticleCount":4,"ParticleMinAngle":250,"ParticleMaxAngle":290,"RotateToDirection":true,"ParticleAngleRelativeToParent":true,"ParticleMinLife":1000,"ParticleMaxLife":1000,"MinLife":1,"MaxLife":1}}}
      """;

  /** How high the tests' flying bodies show. */
  private static final int FLYING = 2500;

  private static final ClipFacts CLIPS =
      new ClipFacts() {
        @Override
        public int frames(String sc, String export) {
          return 10;
        }

        @Override
        public int fps(String sc, String export) {
          return 20;
        }

        @Override
        public boolean chargeClip(EntityFrame entity) {
          return !entity.name().equals("Clipless");
        }
      };

  private static EntityFrame entity(int id, EntityKind kind, int side, String name, int x, int y, EntityState state) {
    return new EntityFrame(
        id, kind, side, name, x, y, 500, 100, 100, 0, 0, false, false, state, false, false, false, 0, 0, 0, 1, 0, 0, 0,
        List.of(), false, EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
        ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
        DashTimerFrame.NONE);
  }

  private static EntityFrame flying(int id, int side, String name, int x, int y) {
    return new EntityFrame(
        id, EntityKind.TROOP, side, name, x, y, 500, 100, 100, 0, 0, true, false, EntityState.MOVING, false, false, false,
        0, 0, 0, 1, 0, 0, 0, List.of(), false, EntityFrame.NO_LEVEL, AttackFrame.NONE,
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  private static EntityFrame projectile(int id, String name, int x, int y) {
    return new EntityFrame(
        id, EntityKind.PROJECTILE, 0, name, x, y, 0, 0, 0, 0, 0, false, false, EntityState.NONE, false, false, false,
        0, 0, 0, 0, 9000, 9000, 300, List.of(), false, EntityFrame.NO_LEVEL, AttackFrame.NONE,
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  private static EntityFrame arrow(int id, int x, int y, int aimX, int aimY) {
    return new EntityFrame(
        id, EntityKind.PROJECTILE, 0, "Arrow", x, y, 0, 0, 0, 0, 0, false, false, EntityState.NONE, false, false, false,
        0, 0, 0, 0, aimX, aimY, 300, List.of(), false, EntityFrame.NO_LEVEL, AttackFrame.NONE,
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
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

  private static EntityFrame withBuffs(EntityFrame entity, String... buffs) {
    List<StatusFrame> statuses = new ArrayList<>();
    for (String buff : buffs) {
      statuses.add(new StatusFrame(buff, 1000, 2000, entity.side()));
    }
    return new EntityFrame(
        entity.id(), entity.kind(), entity.side(), entity.name(), entity.x(), entity.y(), entity.radius(),
        entity.hitPoints(), entity.maxHitPoints(), entity.shield(), entity.maxShield(), entity.air(), entity.king(),
        entity.state(), entity.deploying(), entity.hidden(), entity.hasTarget(), entity.targetX(), entity.targetY(),
        entity.headingX(), entity.headingY(), entity.aimX(), entity.aimY(), entity.height(), statuses, false,
        EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
        ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
        DashTimerFrame.NONE);
  }

  private static EntityFrame withStatuses(EntityFrame entity, StatusFrame... statuses) {
    return new EntityFrame(
        entity.id(), entity.kind(), entity.side(), entity.name(), entity.x(), entity.y(), entity.radius(),
        entity.hitPoints(), entity.maxHitPoints(), entity.shield(), entity.maxShield(), entity.air(), entity.king(),
        entity.state(), entity.deploying(), entity.hidden(), entity.hasTarget(), entity.targetX(), entity.targetY(),
        entity.headingX(), entity.headingY(), entity.aimX(), entity.aimY(), entity.height(), List.of(statuses), false,
        EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
        ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
        DashTimerFrame.NONE);
  }

  /** An instance of a buff of 1000 ms told after its given number of 50 ms visits. */
  private static StatusFrame visited(String buff, int visits) {
    return new StatusFrame(buff, 1000 - visits * 50, 1000, 0);
  }

  private static long count(Effects effects, String clip) {
    return clips(effects).stream().filter(clip::equals).count();
  }

  private static Effects effects() {
    return new Effects(EffectTable.parse(TABLE), CLIPS, entity -> entity.air() ? FLYING : 0);
  }

  private static List<String> clips(Effects effects) {
    List<String> names = new ArrayList<>();
    effects.parts(0, 0).forEach(part -> names.add(part.clip()));
    return names;
  }

  private static EntityFrame knight(int x, int y) {
    return entity(1, EntityKind.TROOP, 0, "Knight", x, y, EntityState.MOVING);
  }

  @Test
  void a_play_spawns_its_spell_rows_effects_at_the_placed_point_in_its_sides_version_following_nothing() {
    Effects effects = effects();
    effects.plays(List.of(new Effects.Play(List.of("Bolt"), 1, 4000, 9000)));
    effects.tick(tick(0), 0);
    assertThat(clips(effects)).as("nothing fires at the first tick taken").isEmpty();
    effects.plays(
        List.of(
            new Effects.Play(List.of("Bolt"), 1, 4000, 9000),
            new Effects.Play(Arrays.asList(null, "Copy", "Unbaked"), 0, 2000, 3000)));
    effects.tick(tick(1, knight(5000, 5000)), 0);
    List<Part> parts = effects.parts(0, 0);
    assertThat(parts)
        .extracting(Part::clip, Part::x, Part::y, Part::lift, Part::side)
        .containsExactly(tuple("dieRed", 4000f, 9000f, 0, 1), tuple("hit", 2000f, 3000f, 0, 0));
    assertThat(parts.get(0).id()).isEqualTo(Effects.NO_OWNER);
    effects.tick(tick(2, entity(1, EntityKind.TROOP, 0, "Knight", 6000, 6000, EntityState.MOVING)), 0);
    assertThat(effects.parts(0, 0))
        .as("taken once, and kept where it was placed")
        .extracting(Part::clip, Part::x, Part::y)
        .containsExactly(tuple("dieRed", 4000f, 9000f), tuple("hit", 2000f, 3000f));
  }

  /**
   * 16.402.20's effect listener (`FUN_00950258`) takes an effect's `EnemyVersion` for a play whose
   * player is not the viewing one: the view's bottom side here, whichever side that is.
   */
  @Test
  void a_play_takes_its_enemy_version_when_its_side_is_not_the_one_at_the_bottom_of_the_view() {
    Effects effects = effects();
    effects.tick(tick(0), 1);
    effects.plays(
        List.of(
            new Effects.Play(List.of("Bolt"), 0, 4000, 9000),
            new Effects.Play(List.of("Bolt"), 1, 2000, 3000)));
    effects.tick(tick(1, knight(5000, 5000)), 1);
    assertThat(effects.parts(0, 0))
        .extracting(Part::clip, Part::side)
        .containsExactly(tuple("dieRed", 0), tuple("die", 1));
  }

  @Test
  void nothing_fires_at_the_first_tick_told() {
    Effects effects = effects();
    effects.tick(tick(100, knight(5000, 5000)), 0);
    effects.tick(tick(101, knight(5000, 5000)), 0);
    effects.tick(tick(102, knight(5000, 5000)), 0);
    assertThat(clips(effects)).isEmpty();
  }

  @Test
  void a_component_starts_when_the_clock_reaches_its_time_scaled_by_effect_and_component() {
    Effects effects = effects();
    effects.tick(tick(0), 0);
    effects.tick(tick(1, knight(5000, 6000)), 0);
    assertThat(clips(effects)).isEmpty();
    effects.tick(tick(2, knight(5000, 6000)), 0);
    assertThat(clips(effects)).isEmpty();
    effects.tick(tick(3, knight(5000, 6000)), 0);
    Part late = effects.parts(0, 0).get(0);
    assertThat(late.clip()).isEqualTo("late");
    assertThat(late.scale()).isEqualTo(1f);
    assertThat(late.layer()).isEqualTo("Ground");
  }

  private static List<DeathFrame> death(int id, String name, int x, int y) {
    return List.of(new DeathFrame(id, name, 0, x, y, DeathCause.KILLED));
  }

  @Test
  void a_death_the_battle_tells_fires_where_it_died_for_the_side_in_view() {
    Effects effects = effects();
    effects.tick(tick(0, knight(5000, 6000)), 1);
    effects.tick(events(1, death(1, "Knight", 5100, 6100), List.of(), knight(5100, 6100)), 1);
    Part died = effects.parts(0, 1).get(0);
    assertThat(died.clip()).isEqualTo("dieRed");
    assertThat(died.x()).isEqualTo(5100f);
    assertThat(died.y()).isEqualTo(6100f);
  }

  @Test
  void leaving_with_no_death_told_is_no_death() {
    Effects effects = effects();
    effects.tick(tick(0, knight(1, 1)), 0);
    effects.tick(tick(1), 0);
    assertThat(clips(effects)).isEmpty();
  }

  @Test
  void a_buff_overrides_the_death_effect() {
    Effects effects = effects();
    effects.tick(tick(0, withBuffs(knight(1, 1), "Curse")), 0);
    effects.tick(events(1, death(1, "Knight", 1, 1), List.of()), 0);
    assertThat(clips(effects)).containsExactly("muzzle");
  }

  @Test
  void a_strike_fires_the_attacker_s_effect_at_the_victim_and_a_special_one_its_special() {
    Effects effects = effects();
    EntityFrame victim = entity(2, EntityKind.TROOP, 1, "Archer", 7000, 8000, EntityState.STANDING);
    effects.tick(tick(0, knight(1, 1), victim), 0);
    effects.tick(events(1, List.of(), List.of(new StrikeFrame(1, 2, false), new StrikeFrame(1, 2, true)), knight(1, 1), victim), 0);
    assertThat(clips(effects)).containsExactly("hit", "muzzle");
    assertThat(effects.parts(0, 0).get(0).x()).isEqualTo(7000f);
  }

  @Test
  void a_buff_plays_once_then_before_then_lasting_with_its_top_until_it_goes() {
    Effects effects = effects();
    effects.tick(tick(0, knight(1, 1)), 0);
    effects.tick(tick(1, withBuffs(knight(1, 1), "Rage")), 0);
    assertThat(clips(effects)).containsExactly("hit", "muzzle", "die");
    Part top = effects.parts(0, 0).get(2);
    // 30 x 2 / 12 = 5 scene units, shown at half height: 5 x 500 / 2.
    assertThat(top.lift()).isEqualTo(1250);
    effects.tick(tick(2, withBuffs(knight(1, 1), "Rage")), 0);
    effects.tick(tick(3, withBuffs(knight(1, 1), "Rage")), 0);
    assertThat(clips(effects)).contains("trail").doesNotContain("muzzle");
    Part lasting = effects.parts(0, 0).stream().filter(part -> part.clip().equals("trail")).findFirst().orElseThrow();
    assertThat(lasting.scale()).isEqualTo(0.5f);
    effects.tick(tick(4, knight(1, 1)), 0);
    assertThat(clips(effects)).doesNotContain("trail", "die");
  }

  @Test
  void a_buff_hits_as_its_visits_reach_its_frequency_and_a_refresh_keeps_its_count() {
    Effects effects = effects();
    effects.tick(tick(0, knight(1, 1)), 0);
    // HitFrequency 100: a hit every 2 visits.
    effects.tick(tick(1, withStatuses(knight(1, 1), visited("Snare", 1))), 0);
    assertThat(count(effects, "hit")).isZero();
    effects.tick(tick(2, withStatuses(knight(1, 1), visited("Snare", 2))), 0);
    assertThat(count(effects, "hit")).isEqualTo(1);
    effects.tick(tick(3, withStatuses(knight(1, 1), visited("Snare", 3))), 0);
    assertThat(count(effects, "hit")).isEqualTo(1);
    // Refreshed: 1300 left of 1500 is still its 4th visit.
    effects.tick(tick(4, withStatuses(knight(1, 1), new StatusFrame("Snare", 1300, 1500, 0))), 0);
    assertThat(count(effects, "hit")).isEqualTo(2);
    Part hit = effects.parts(0, 0).stream().filter(part -> part.clip().equals("hit")).findFirst().orElseThrow();
    assertThat(hit.x()).isEqualTo(1f);
    // Its MarkEffect never plays: no moment of it was read.
    assertThat(clips(effects)).doesNotContain("die");
  }

  @Test
  void a_buff_going_plays_its_remove_effect_by_its_scale_after_the_hit_of_the_visit_that_spent_it() {
    Effects effects = effects();
    effects.tick(tick(0, withStatuses(knight(1, 1), visited("Snare", 18))), 0);
    effects.tick(tick(1, withStatuses(knight(1, 1), visited("Snare", 19))), 0);
    assertThat(count(effects, "hit")).isZero();
    // 50 ms left: its 20th visit spends it, and hits.
    effects.tick(tick(2, knight(1, 1)), 0);
    assertThat(count(effects, "hit")).isEqualTo(1);
    Part removed = effects.parts(0, 0).stream().filter(part -> part.clip().equals("muzzle")).findFirst().orElseThrow();
    assertThat(removed.scale()).isEqualTo(0.7f);
  }

  @Test
  void one_of_two_instances_going_plays_one_remove_effect() {
    Effects effects = effects();
    effects.tick(tick(0, withStatuses(knight(1, 1), visited("Snare", 1), visited("Snare", 4))), 0);
    effects.tick(tick(1, withStatuses(knight(1, 1), visited("Snare", 2), visited("Snare", 5))), 0);
    effects.tick(tick(2, withStatuses(knight(1, 1), visited("Snare", 3))), 0);
    assertThat(count(effects, "muzzle")).isEqualTo(1);
  }

  @Test
  void a_buff_on_a_carrier_that_dies_plays_no_remove_effect() {
    Effects effects = effects();
    effects.tick(tick(0, withStatuses(knight(1, 1), visited("Snare", 1))), 0);
    effects.tick(events(1, death(1, "Knight", 1, 1), List.of(), knight(1, 1)), 0);
    assertThat(clips(effects)).doesNotContain("muzzle");
  }

  @Test
  void a_negative_frequency_hits_once_on_the_first_visit() {
    Effects effects = effects();
    effects.tick(tick(0, knight(1, 1)), 0);
    effects.tick(tick(1, withStatuses(knight(1, 1), visited("Sting", 1))), 0);
    effects.tick(tick(2, withStatuses(knight(1, 1), visited("Sting", 2))), 0);
    assertThat(count(effects, "hit")).isEqualTo(1);
  }

  @Test
  void no_hit_plays_without_damage_from_a_source_s_clock_or_at_the_first_tick_told() {
    Effects effects = effects();
    effects.tick(tick(0, withStatuses(knight(1, 1), visited("Snare", 2))), 0);
    assertThat(clips(effects)).isEmpty();
    effects.tick(tick(1, withStatuses(knight(1, 1), visited("Quake", 2), visited("Harmless", 2), visited("TowerBite", 2))), 0);
    assertThat(count(effects, "hit")).isZero();
  }

  @Test
  void a_crown_tower_hit_needs_only_its_per_hit_damage() {
    Effects effects = effects();
    EntityFrame tower = entity(5, EntityKind.TOWER, 1, "PrincessTower", 3000, 3000, EntityState.STANDING);
    effects.tick(tick(0, tower), 0);
    effects.tick(tick(1, withStatuses(tower, visited("TowerBite", 2))), 0);
    assertThat(count(effects, "hit")).isEqualTo(1);
  }

  @Test
  void a_17_456_damage_table_gates_the_hit_as_the_old_columns_did() {
    Effects effects = effects();
    effects.tick(tick(0, knight(1, 1)), 0);
    effects.tick(tick(1, withStatuses(knight(1, 1), visited("Vine", 2), visited("VineTower", 2))), 0);
    assertThat(count(effects, "hit")).isEqualTo(1);
    Effects towers = effects();
    EntityFrame tower = entity(5, EntityKind.TOWER, 1, "PrincessTower", 3000, 3000, EntityState.STANDING);
    towers.tick(tick(0, tower), 0);
    towers.tick(tick(1, withStatuses(tower, visited("VineTower", 2))), 0);
    assertThat(count(towers, "hit")).isEqualTo(1);
  }

  @Test
  void a_buff_on_at_the_first_tick_told_shows_only_what_lasts() {
    Effects effects = effects();
    effects.tick(tick(50, withBuffs(knight(1, 1), "Rage")), 0);
    assertThat(clips(effects)).containsExactly("muzzle", "die");
  }

  @Test
  void a_projectile_on_at_the_first_tick_told_trails_but_does_not_launch() {
    Effects effects = effects();
    EntityFrame archer = entity(1, EntityKind.TROOP, 0, "Archer", 2000, 2000, EntityState.ATTACKING);
    effects.tick(tick(50, archer, arrow(2, 2100, 2100, 9000, 9000)), 0);
    assertThat(clips(effects)).containsExactly("trail");
  }

  @Test
  void a_unit_s_continuous_effect_keeps_to_it_whatever_its_row_says() {
    Effects effects = effects();
    effects.tick(tick(0), 0);
    effects.tick(tick(1, entity(6, EntityKind.TROOP, 0, "Walker", 1000, 1000, EntityState.MOVING)), 0);
    effects.tick(tick(2, entity(6, EntityKind.TROOP, 0, "Walker", 2000, 3000, EntityState.MOVING)), 0);
    assertThat(only(effects, "aura")).extracting(Part::x, Part::y).containsExactly(2000f, 3000f);
  }

  private static EntityFrame ball(int x, int height) {
    return new EntityFrame(
        7, EntityKind.PROJECTILE, 0, "Ball", x, 1000, 0, 0, 0, 0, 0, false, false, EntityState.NONE, false, false, false,
        0, 0, 0, 0, 0, 0, height, List.of(), false, EntityFrame.NO_LEVEL, AttackFrame.NONE,
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  @Test
  void a_trail_s_particle_that_does_not_follow_keeps_the_height_it_spawned_at() {
    Effects effects = new Effects(EffectTable.parse(TABLE), CLIPS, EntityFrame::height);
    effects.tick(tick(0), 0);
    effects.tick(tick(1, ball(1000, 1500)), 0);
    effects.tick(tick(2, ball(2000, 500)), 0);
    assertThat(only(effects, "still")).extracting(Part::x, Part::lift).containsExactly(1000f, 1500);
    effects.tick(tick(3), 0);
    assertThat(only(effects, "still")).extracting(Part::x, Part::lift).containsExactly(1000f, 1500);
  }

  @Test
  void a_one_shot_ends_with_its_clip() {
    Effects effects = effects();
    effects.tick(tick(0, knight(1, 1)), 0);
    effects.tick(events(1, death(1, "Knight", 1, 1), List.of()), 0);
    assertThat(clips(effects)).containsExactly("die");
    for (int tick = 2; tick < 12; tick++) {
      effects.tick(tick(tick), 0);
    }
    assertThat(clips(effects)).isEmpty();
  }

  @Test
  void a_projectile_launches_from_its_owner_row_trails_and_hits_where_it_aims() {
    Effects effects = effects();
    EntityFrame archer = entity(1, EntityKind.TROOP, 0, "Archer", 2000, 2000, EntityState.ATTACKING);
    effects.tick(tick(0, archer), 0);
    effects.tick(tick(1, archer, arrow(2, 2100, 2100, 9000, 9000)), 0);
    assertThat(clips(effects)).containsExactly("muzzle", "trail");
    Part muzzle = effects.parts(0, 0).get(0);
    assertThat(muzzle.x()).isEqualTo(2100f);
    effects.tick(tick(2, archer, arrow(2, 3000, 3000, 9000, 9000)), 0);
    assertThat(trail(effects, 0)).extracting(Part::x, Part::lift).containsExactly(2100f, 0);
    assertThat(trail(effects, 0.5f).x()).isEqualTo(2550f);
    assertThat(trail(effects, 1).x()).isEqualTo(3000f);
    effects.tick(tick(3, archer), 0);
    Part hit = effects.parts(0, 0).stream().filter(part -> part.clip().equals("hit")).findFirst().orElseThrow();
    assertThat(hit.x()).isEqualTo(9000f);
    assertThat(hit.y()).isEqualTo(9000f);
    assertThat(clips(effects)).doesNotContain("trail");
  }

  private static Part trail(Effects effects, float share) {
    return effects.parts(share, 0).stream().filter(part -> part.clip().equals("trail")).findFirst().orElseThrow();
  }

  private static Part only(Effects effects, String clip) {
    return effects.parts(1, 0).stream().filter(part -> part.clip().equals(clip)).findFirst().orElseThrow();
  }

  @Test
  void a_hit_that_follows_keeps_to_its_victim_not_its_attacker() {
    Effects effects = effects();
    EntityFrame bandit = entity(1, EntityKind.TROOP, 0, "Bandit", 1000, 1000, EntityState.ATTACKING);
    effects.tick(tick(0, bandit, knightOf(2, 7000, 8000)), 0);
    effects.tick(events(1, List.of(), List.of(new StrikeFrame(1, 2, false)), bandit, knightOf(2, 7000, 8000)), 0);
    effects.tick(tick(2, bandit, knightOf(2, 7100, 8100)), 0);
    assertThat(only(effects, "cling")).extracting(Part::x, Part::y, Part::id).containsExactly(7100f, 8100f, 1);
  }

  @Test
  void a_launch_that_follows_keeps_to_its_projectile_not_its_shooter() {
    Effects effects = effects();
    EntityFrame musketeer = entity(1, EntityKind.TROOP, 0, "Musketeer", 2000, 2000, EntityState.ATTACKING);
    effects.tick(tick(0, musketeer), 0);
    effects.tick(tick(1, musketeer, projectile(2, "Bullet", 2100, 2100)), 0);
    effects.tick(tick(2, musketeer, projectile(2, "Bullet", 3000, 3000)), 0);
    assertThat(only(effects, "cling")).extracting(Part::x, Part::y).containsExactly(3000f, 3000f);
  }

  private static EntityFrame knightOf(int id, int x, int y) {
    return entity(id, EntityKind.TROOP, 1, "Knight", x, y, EntityState.STANDING);
  }

  @Test
  void effects_at_a_flying_body_show_as_high_as_it() {
    Effects effects = effects();
    EntityFrame bat = flying(2, 1, "Knight", 3000, 3000);
    effects.tick(tick(0, knight(1, 1), bat), 0);
    effects.tick(
        events(1, death(2, "Knight", 3000, 3000), List.of(new StrikeFrame(1, 2, false)), knight(1, 1), bat), 0);
    assertThat(effects.parts(0, 0))
        .extracting(Part::clip, Part::lift)
        .containsExactly(tuple("dieRed", FLYING), tuple("hit", FLYING));
    Effects buffed = effects();
    EntityFrame raged = flying(3, 0, "Knight", 3000, 3000);
    buffed.tick(tick(0, raged), 0);
    buffed.tick(tick(1, withBuffs(raged, "Rage")), 0);
    assertThat(buffed.parts(0, 0))
        .extracting(Part::clip, Part::lift)
        .containsExactly(tuple("hit", FLYING), tuple("muzzle", FLYING), tuple("die", FLYING + 1250));
  }

  @Test
  void a_looping_buff_s_restart_keeps_one_cycle_and_its_nested_one_shot_ends() {
    Effects effects = effects();
    effects.tick(tick(0, knight(1, 1)), 0);
    List<Long> hits = new ArrayList<>();
    for (int tick = 1; tick <= 40; tick++) {
      effects.tick(tick(tick, withBuffs(knight(1, 1), "Haste")), 0);
      hits.add(clips(effects).stream().filter("hit"::equals).count());
    }
    // A 500 ms hit in a 600 ms cycle: on for ten ticks, off for two, and never two at once.
    assertThat(hits.subList(0, 13)).containsExactly(1L, 1L, 1L, 1L, 1L, 1L, 1L, 1L, 1L, 1L, 0L, 0L, 1L);
    assertThat(hits).containsOnly(0L, 1L);
  }

  @Test
  void a_loop_ends_once_nothing_it_started_shows_unless_it_restarts() {
    EffectTable table = EffectTable.parse(TABLE);
    EffectRun steps = looping(table, "steps", EffectRun.Options.NONE);
    EffectRun trail = looping(table, "trail", EffectRun.Options.NONE);
    EffectRun pulse = looping(table, "pulse", new EffectRun.Options(false, false, true, true, 0));
    for (int tick = 0; tick < 40; tick++) {
      for (EffectRun run : List.of(steps, trail, pulse)) {
        run.follow(null, 0);
        run.step(50);
      }
    }
    assertThat(List.of(steps.finished(), trail.finished(), pulse.finished())).containsExactly(true, false, false);
  }

  private static EffectRun looping(EffectTable table, String effect, EffectRun.Options options) {
    return new EffectRun(
        table, CLIPS, null, new java.util.SplittableRandom(1), table.effect(effect), true, 1f, 0, 0, 0, options, 1, 0,
        knight(1, 1), 0, 0, 0);
  }

  @Test
  void a_particle_with_no_scales_of_its_own_takes_its_effect_s() {
    Effects effects = effects();
    effects.tick(tick(0, entity(3, EntityKind.AREA_EFFECT, 0, "Heal", 4000, 4000, EntityState.NONE)), 0);
    assertThat(effects.parts(0, 0)).extracting(Part::clip, Part::scale).containsExactly(tuple("still", 2f));
  }

  private static TickFrame passes(int tick, List<AreaHitPassFrame> passes, EntityFrame... entities) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(entities), false, 1, List.of(), 0, 0, 0, 0, 0, List.of(), List.of(),
        List.of(), List.of(), passes);
  }

  @Test
  void an_area_s_hit_effect_plays_on_each_hit_pass_told_even_as_its_area_leaves() {
    Effects effects = effects();
    EntityFrame love = entity(3, EntityKind.AREA_EFFECT, 0, "Love", 4000, 4000, EntityState.NONE);
    effects.tick(tick(0, love), 0);
    effects.tick(tick(1, love), 0);
    assertThat(clips(effects)).isEmpty();
    effects.tick(passes(2, List.of(new AreaHitPassFrame(3, "Love", 4000, 4000)), love), 0);
    assertThat(clips(effects)).hasSize(1);
    // The area left with its pass: the pass carries its name and point, its side is as last told.
    effects.tick(passes(3, List.of(new AreaHitPassFrame(3, "Love", 4000, 4000))), 0);
    assertThat(clips(effects)).hasSize(2);
    // A pass of an area never told plays nothing.
    effects.tick(passes(4, List.of(new AreaHitPassFrame(9, "Love", 0, 0))), 0);
    assertThat(clips(effects)).hasSizeLessThanOrEqualTo(2);
  }

  private static EntityFrame bomber() {
    return entity(4, EntityKind.TROOP, 0, "Bomber", 5000, 5000, EntityState.MOVING);
  }

  /** A Bomber's death in side 0's view, its blast and sparks sent along its facing, to tick 3. */
  private static Effects blasted() {
    Effects effects = effects();
    effects.tick(tick(0, bomber()), 0);
    effects.tick(events(1, death(4, "Bomber", 5000, 5000), List.of(), bomber()), 0);
    effects.tick(tick(2, bomber()), 0);
    effects.tick(tick(3, bomber()), 0);
    return effects;
  }

  @Test
  void a_flip_mid_run_plays_the_other_side_s_version_on_the_same_field_with_clocks_held() {
    Effects kept = blasted();
    Effects flipped = blasted();
    flipped.flipView(1);
    sameField(kept.parts(0.5f, 0), flipped.parts(0.5f, 1));
    for (int tick = 4; tick < 8; tick++) {
      kept.tick(tick(tick, bomber()), 0);
      flipped.tick(tick(tick, bomber()), 1);
    }
    sameField(kept.parts(0.5f, 0), flipped.parts(0.5f, 1));
  }

  /** The flipped view shows the red version, each part where it was on the field, the sparks turned. */
  private static void sameField(List<Part> kept, List<Part> flipped) {
    assertThat(kept).extracting(Part::clip).contains("blast", "spark");
    assertThat(flipped).hasSameSizeAs(kept);
    for (int index = 0; index < kept.size(); index++) {
      Part was = kept.get(index);
      Part now = flipped.get(index);
      assertThat(now.clip()).isEqualTo(was.clip() + "Red");
      assertThat(now)
          .extracting(Part::x, Part::y, Part::lift, Part::frame, Part::timeMs, Part::scale, Part::alpha)
          .containsExactly(was.x(), was.y(), was.lift(), was.frame(), was.timeMs(), was.scale(), was.alpha());
      assertThat(now.angle()).isEqualTo(was.clip().equals("spark") ? was.angle() + 180 : was.angle());
    }
  }

  @Test
  void a_flip_switches_a_nested_effect_to_the_one_the_other_version_nests_there() {
    Effects effects = effects();
    EntityFrame nester = entity(5, EntityKind.TROOP, 0, "Nester", 6000, 6000, EntityState.MOVING);
    effects.tick(tick(0, nester), 0);
    effects.tick(events(1, death(5, "Nester", 6000, 6000), List.of(), nester), 0);
    effects.tick(tick(2, nester), 0);
    List<Part> blue = effects.parts(0.5f, 0);
    assertThat(blue).extracting(Part::source, Part::clip).containsExactly(tuple("inA", "a"));
    effects.flipView(1);
    List<Part> red = effects.parts(0.5f, 1);
    assertThat(red).extracting(Part::source, Part::clip).containsExactly(tuple("inB", "b"));
    assertThat(red.get(0))
        .extracting(Part::x, Part::y, Part::frame, Part::timeMs)
        .containsExactly(blue.get(0).x(), blue.get(0).y(), blue.get(0).frame(), blue.get(0).timeMs());
    effects.flipView(0);
    assertThat(effects.parts(0.5f, 0)).isEqualTo(blue);
  }

  private static List<Float> angles(Effects effects, String clip) {
    return effects.parts(0, 0).stream().filter(part -> part.clip().equals(clip)).map(Part::angle).toList();
  }

  @Test
  void a_particle_goes_at_its_own_angle_plus_its_spawn_s_and_its_owner_s_facing_only_where_its_row_asks() {
    // The Golem faces (0, 1), up the field: -90 degrees on side 0's screen.
    EntityFrame golem = entity(1, EntityKind.TROOP, 0, "Golem", 5000, 1000, EntityState.ATTACKING);
    Effects died = effects();
    died.tick(tick(0, golem), 0);
    died.tick(events(1, death(1, "Golem", 5000, 1000), List.of(), golem), 0);
    assertThat(angles(died, "dust")).containsExactly(250f, 260f, 270f, 280f);
    assertThat(angles(died, "shards")).containsExactly(160f, 170f, 180f, 190f);
    // A hit goes along the hit, from the Golem to its victim on its left: -180 degrees.
    Effects hit = effects();
    EntityFrame victim = knightOf(2, 1000, 1000);
    hit.tick(tick(0, golem, victim), 0);
    hit.tick(events(1, List.of(), List.of(new StrikeFrame(1, 2, false)), golem, victim), 0);
    assertThat(angles(hit, "dust")).containsExactly(70f, 80f, 90f, 100f);
  }

  @Test
  void flipping_twice_returns_the_same_picture() {
    Effects kept = blasted();
    Effects twice = blasted();
    twice.flipView(1);
    kept.tick(tick(4, bomber()), 0);
    twice.tick(tick(4, bomber()), 1);
    twice.flipView(0);
    assertThat(twice.parts(0.5f, 0)).isEqualTo(kept.parts(0.5f, 0));
    for (int tick = 5; tick < 8; tick++) {
      kept.tick(tick(tick, bomber()), 0);
      twice.tick(tick(tick, bomber()), 0);
    }
    assertThat(twice.parts(0.5f, 0)).isEqualTo(kept.parts(0.5f, 0));
  }

  @Test
  void a_flying_body_ends_with_its_death_effect() {
    Effects effects = effects();
    EntityFrame log =
        new EntityFrame(
            2, EntityKind.PROJECTILE, 0, "Log", 100, 100, 0, 0, 0, 0, 0, false, false, EntityState.NONE, false, false,
            false, 0, 0, 0, 0, 0, 0, 0, List.of(), false, EntityFrame.NO_LEVEL, AttackFrame.NONE,
            EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER,
            List.of(), MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
    effects.tick(tick(0, log), 0);
    effects.tick(tick(1), 0);
    assertThat(clips(effects)).containsExactly("die");
    assertThat(effects.parts(0, 0).get(0).x()).isEqualTo(100f);
  }

  @Test
  void an_area_effect_leaves_its_clips_to_the_roster_and_its_particles_need_no_stand_in() {
    Effects effects = effects();
    EntityFrame zap = entity(3, EntityKind.AREA_EFFECT, 0, "Zap", 4000, 4000, EntityState.NONE);
    assertThat(effects.drawsArea(zap)).isTrue();
    effects.tick(tick(0, zap), 0);
    assertThat(clips(effects)).containsOnly("p").hasSize(4);
  }

  @Test
  void a_tower_explodes_but_its_ruin_is_the_arena_s() {
    Effects effects = effects();
    effects.tick(tick(0, entity(9, EntityKind.TOWER, 0, "PrincessTower", 4000, 4000, EntityState.NONE)), 0);
    effects.tick(events(1, List.of(new DeathFrame(9, "PrincessTower", 0, 4000, 4000, DeathCause.KILLED)), List.of()), 0);
    assertThat(clips(effects)).containsOnly("p");
  }

  @Test
  void the_same_trace_shows_the_same_particles() {
    assertThat(run()).isEqualTo(run());
  }

  private static List<Part> run() {
    Effects effects = effects();
    effects.tick(tick(0, entity(3, EntityKind.AREA_EFFECT, 0, "Zap", 4000, 4000, EntityState.NONE)), 0);
    for (int tick = 1; tick < 4; tick++) {
      effects.tick(tick(tick, entity(3, EntityKind.AREA_EFFECT, 0, "Zap", 4000, 4000, EntityState.NONE)), 0);
    }
    return effects.parts(0.5f, 0);
  }

  @Test
  void a_particle_follows_the_read_motion() {
    EffectTable table =
        EffectTable.parse(
            """
            {"ruins":[],"rows":{},"effects":{},"emitters":{"e":{"clips":[["fx","p"]],"ParticleCount":1,
             "ParticleMinLife":1000,"ParticleMaxLife":1000,"ParticleMinSpeed":100,"ParticleMaxSpeed":100,
             "Inertia":100,"ParticleMinVelocityZ":20,"ParticleMaxVelocityZ":20,"ParticleGravity":-100,
             "StartScale":100,"EndScale":200,"FadeInDuration":100,"FadeOutDuration":200}}}
            """);
    Particle particle =
        new Particle(table.emitter("e"), new java.util.SplittableRandom(1), 0, 1, 1f, 0f, false, 0f, 0f, 0);
    assertThat(particle.step(50)).isFalse();
    // Three 16 ms steps, 2 ms carried: speed falls 1.6 a step, and x moves speed x 16 x 0.0001.
    float expected = (98.4f + 96.8f + 95.2f) * 16 * 0.0001f;
    assertThat(particle.x).isCloseTo(expected, org.assertj.core.data.Offset.offset(0.001f));
    // z = (2 + g t / 2) t / 1000, at 48 ms and g = -0.01.
    assertThat(particle.z).isCloseTo((2f - 0.01f * 24f) * 48f * 0.001f, org.assertj.core.data.Offset.offset(0.001f));
    assertThat(particle.alpha()).isCloseTo(0.48f, org.assertj.core.data.Offset.offset(0.001f));
    assertThat(particle.scale(1f)).isCloseTo(1.048f, org.assertj.core.data.Offset.offset(0.001f));
    // 992 ms are stepped after twenty ticks, in whole 16 ms steps; the life of 1000 ends in the next.
    for (int tick = 0; tick < 19; tick++) {
      assertThat(particle.step(50)).isFalse();
    }
    assertThat(particle.step(50)).isTrue();
  }
  private static TickFrame dashed(int tick, List<DashFrame> dashes, EntityFrame... entities) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(entities), false, 1, List.of(), 0, 0, 0, 0, 0, List.of(), List.of(),
        List.of(), dashes, List.of());
  }

  private static List<Part> parts(Effects effects, String clip) {
    return effects.parts(0, 0).stream().filter(part -> part.clip().equals(clip)).toList();
  }

  @Test
  void a_dash_wind_up_plays_its_start_effect_and_a_landing_its_landing_effect_at_the_unit_without_following_it() {
    Effects effects = effects();
    effects.tick(dashed(0, List.of(), entity(4, EntityKind.TROOP, 0, "Dasher", 1000, 1000, EntityState.MOVING)), 0);
    effects.tick(
        dashed(
            1,
            List.of(new DashFrame(4, DashMoment.WINDUP_STARTED)),
            entity(4, EntityKind.TROOP, 0, "Dasher", 1000, 1000, EntityState.MOVING)),
        0);
    assertThat(clips(effects)).containsExactly("dashStart");
    assertThat(parts(effects, "dashStart").get(0).x()).isEqualTo(1000f);
    // The dash's start plays nothing; leaving DASHING is no landing.
    effects.tick(
        dashed(
            2,
            List.of(new DashFrame(4, DashMoment.STARTED)),
            entity(4, EntityKind.TROOP, 0, "Dasher", 2000, 1000, EntityState.DASHING)),
        0);
    assertThat(clips(effects)).containsExactly("dashStart");
    // A landing plays while the unit is still DASHING, as a row with a landing hold stays.
    effects.tick(
        dashed(
            3,
            List.of(new DashFrame(4, DashMoment.LANDED)),
            entity(4, EntityKind.TROOP, 0, "Dasher", 3000, 1000, EntityState.DASHING)),
        0);
    assertThat(parts(effects, "dashEnd")).extracting(Part::x).containsExactly(3000f);
    effects.tick(dashed(4, List.of(), entity(4, EntityKind.TROOP, 0, "Dasher", 4000, 1000, EntityState.MOVING)), 0);
    assertThat(parts(effects, "dashEnd")).extracting(Part::x).containsExactly(3000f);
    assertThat(parts(effects, "dashStart")).extracting(Part::x).containsExactly(1000f);
  }

  @Test
  void a_dash_holds_its_dash_effect_kept_to_the_unit_while_it_is_told_dashing() {
    Effects effects = effects();
    effects.tick(dashed(0, List.of(), entity(4, EntityKind.TROOP, 0, "Flyer", 1000, 1000, EntityState.MOVING)), 0);
    assertThat(clips(effects)).isEmpty();
    effects.tick(dashed(1, List.of(), entity(4, EntityKind.TROOP, 0, "Flyer", 1000, 1000, EntityState.DASHING)), 0);
    assertThat(parts(effects, "trail")).extracting(Part::x).containsExactly(1000f);
    effects.tick(dashed(2, List.of(), entity(4, EntityKind.TROOP, 0, "Flyer", 2000, 1000, EntityState.DASHING)), 0);
    assertThat(effects.parts(1, 0).stream().filter(part -> part.clip().equals("trail")).toList())
        .extracting(Part::x)
        .containsExactly(2000f);
    effects.tick(dashed(3, List.of(), entity(4, EntityKind.TROOP, 0, "Flyer", 2000, 1000, EntityState.MOVING)), 0);
    assertThat(parts(effects, "trail")).isEmpty();
  }

  @Test
  void a_dash_moment_on_the_first_tick_told_or_of_an_entity_never_told_plays_nothing() {
    Effects effects = effects();
    EntityFrame dasher = entity(4, EntityKind.TROOP, 0, "Dasher", 1000, 1000, EntityState.MOVING);
    effects.tick(dashed(7, List.of(new DashFrame(4, DashMoment.WINDUP_STARTED)), dasher), 0);
    effects.tick(dashed(8, List.of(new DashFrame(9, DashMoment.LANDED)), dasher), 0);
    assertThat(clips(effects)).isEmpty();
    // A landing of a unit gone this tick plays where it was last told.
    effects.tick(dashed(9, List.of(new DashFrame(4, DashMoment.LANDED))), 0);
    assertThat(parts(effects, "dashEnd")).extracting(Part::x).containsExactly(1000f);
  }

  private static EntityFrame charging(int id, String name, int x, EntityState state, int progress) {
    return new EntityFrame(
        id, EntityKind.TROOP, 0, name, x, 1000, 500, 100, 100, 0, 0, false, false, state, false, false, false, 0, 0,
        0, 1, 0, 0, 0, List.of(), false, 1, AttackFrame.NONE, progress, progress >= EntityFrame.CHARGE_COMPLETE,
        ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
        DashTimerFrame.NONE);
  }

  @Test
  void a_charge_plays_once_as_a_moving_unit_s_charge_completes_at_the_unit_and_again_after_it_stops() {
    Effects effects = effects();
    effects.tick(tick(0), 0);
    effects.tick(tick(1, charging(5, "Charger", 1000, EntityState.MOVING, 0)), 0);
    effects.tick(tick(2, charging(5, "Charger", 1000, EntityState.MOVING, 9999)), 0);
    assertThat(clips(effects)).isEmpty();
    effects.tick(tick(3, charging(5, "Charger", 2000, EntityState.MOVING, 10000)), 0);
    assertThat(parts(effects, "charge")).extracting(Part::x).containsExactly(2000f);
    // It does not follow the unit, and plays no more while the unit stays in the charge's slot.
    effects.tick(tick(4, charging(5, "Charger", 3000, EntityState.MOVING, 10000)), 0);
    assertThat(parts(effects, "charge")).extracting(Part::x).containsExactly(2000f);
    // Attacking takes another slot; walking on with the charge still complete takes the charge's again.
    effects.tick(tick(5, charging(5, "Charger", 3000, EntityState.ATTACKING, 10000)), 0);
    effects.tick(tick(6, charging(5, "Charger", 3000, EntityState.MOVING, 10000)), 0);
    assertThat(parts(effects, "charge")).extracting(Part::x).containsExactly(2000f, 3000f);
  }

  @Test
  void a_charge_plays_nothing_where_the_art_has_no_charge_clip_or_at_the_first_tick_told_but_a_new_unit_s_does() {
    Effects effects = effects();
    effects.tick(tick(0, charging(5, "Charger", 1000, EntityState.MOVING, 10000)), 0);
    effects.tick(tick(1, charging(5, "Charger", 1000, EntityState.MOVING, 10000)), 0);
    effects.tick(
        tick(2, charging(5, "Charger", 1000, EntityState.MOVING, 10000), charging(6, "Clipless", 2000, EntityState.MOVING, 10000)),
        0);
    assertThat(clips(effects)).isEmpty();
    // A unit made with its charge complete takes the charge's slot on its graphics' first update.
    effects.tick(tick(3, charging(7, "Charger", 3000, EntityState.MOVING, 10000)), 0);
    assertThat(parts(effects, "charge")).extracting(Part::x).containsExactly(3000f);
  }
}
