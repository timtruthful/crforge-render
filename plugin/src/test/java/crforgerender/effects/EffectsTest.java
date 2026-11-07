package crforgerender.effects;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.crforge.presentation.DeathCause;
import org.crforge.presentation.DeathFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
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
        "Archer":{"CHARACTER":{"columns":{"ProjectileEffect":"muzzle"},"projectile":"Arrow"}},
        "Arrow":{"PROJECTILE":{"columns":{"HitEffect":"hit","TrailEffect":"trail"}}},
        "Log":{"PROJECTILE":{"columns":{"HitEffect":"hit","DeathEffect":"die"},"flyingBody":true}},
        "Zap":{"AEO":{"columns":{"OneShotEffect":"both"}}},
        "PrincessTower":{"BUILDING":{"columns":{"DeathEffect":"explode"}}}},
       "effects":{
        "die":{"parts":[{"sc":"fx","export":"die","timeMs":0,"layer":"Object","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false,"enemy":"dieRed"},
        "dieRed":{"parts":[{"sc":"fx","export":"dieRed","timeMs":0,"layer":"Object","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "spawn":{"parts":[{"sc":"fx","export":"late","timeMs":100,"layer":"Ground","scale":50}],"scale":200,"loop":false,"forcedMs":0,"follow":false},
        "hit":{"parts":[{"sc":"fx","export":"hit","timeMs":0,"layer":"Above","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "muzzle":{"parts":[{"sc":"fx","export":"muzzle","timeMs":0,"layer":"Above","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "trail":{"parts":[{"sc":"fx","export":"trail","timeMs":0,"layer":"Object","scale":100}],"scale":100,"loop":true,"forcedMs":0,"follow":true},
        "both":{"parts":[{"sc":"fx","export":"swf","timeMs":0,"layer":"Ground","scale":100},{"emitter":"puff","timeMs":0,"layer":"Above","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false},
        "explode":{"parts":[{"emitter":"puff","timeMs":0,"layer":"Above","scale":100},{"emitter":"ruin","timeMs":0,"layer":"Ground","scale":100}],"scale":100,"loop":false,"forcedMs":0,"follow":false}},
       "emitters":{
        "puff":{"clips":[["fx","p"]],"ParticleCount":4,"ParticleMinLife":200,"ParticleMaxLife":400,"ParticleMaxAngle":360,"ParticleRandomAngle":true,"ParticleMinSpeed":40,"ParticleMaxSpeed":70,"Inertia":100,"StartScale":100,"EndScale":200,"MinLife":1,"MaxLife":1},
        "ruin":{"clips":[["fx","ruin"]],"ParticleCount":1,"ParticleMinLife":800000,"ParticleMaxLife":800000}}}
      """;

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
      };

  private static EntityFrame entity(int id, EntityKind kind, int side, String name, int x, int y, EntityState state) {
    return new EntityFrame(
        id, kind, side, name, x, y, 500, 100, 100, 0, 0, false, false, state, false, false, false, 0, 0, 0, 1, 0, 0, 0);
  }

  private static EntityFrame arrow(int id, int x, int y, int aimX, int aimY) {
    return new EntityFrame(
        id, EntityKind.PROJECTILE, 0, "Arrow", x, y, 0, 0, 0, 0, 0, false, false, EntityState.NONE, false, false, false,
        0, 0, 0, 0, aimX, aimY, 300);
  }

  private static TickFrame tick(int tick, EntityFrame... entities) {
    return new TickFrame(tick, tick * 50, false, -1, List.of(entities), false, 1, List.of(), 0, 0, 0, 0, 0);
  }

  private static TickFrame events(int tick, List<DeathFrame> deaths, List<StrikeFrame> strikes, EntityFrame... entities) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(entities), false, 1, List.of(), 0, 0, 0, 0, 0, deaths, strikes);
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
        entity.headingX(), entity.headingY(), entity.aimX(), entity.aimY(), entity.height(), statuses, false);
  }

  private static Effects effects() {
    return new Effects(EffectTable.parse(TABLE), CLIPS);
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
  void a_buff_on_at_the_first_tick_told_shows_only_what_lasts() {
    Effects effects = effects();
    effects.tick(tick(50, withBuffs(knight(1, 1), "Rage")), 0);
    assertThat(clips(effects)).containsExactly("muzzle", "die");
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
    Part trail = effects.parts(1, 0).stream().filter(part -> part.clip().equals("trail")).findFirst().orElseThrow();
    assertThat(trail.x()).isEqualTo(3000f);
    effects.tick(tick(3, archer), 0);
    Part hit = effects.parts(0, 0).stream().filter(part -> part.clip().equals("hit")).findFirst().orElseThrow();
    assertThat(hit.x()).isEqualTo(9000f);
    assertThat(hit.y()).isEqualTo(9000f);
    assertThat(clips(effects)).doesNotContain("trail");
  }

  @Test
  void a_flying_body_ends_with_its_death_effect() {
    Effects effects = effects();
    EntityFrame log =
        new EntityFrame(
            2, EntityKind.PROJECTILE, 0, "Log", 100, 100, 0, 0, 0, 0, 0, false, false, EntityState.NONE, false, false,
            false, 0, 0, 0, 0, 0, 0, 0);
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
        new Particle(table.emitter("e"), new java.util.SplittableRandom(1), 0, 1f, 0f, 0f, 0f);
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
}
