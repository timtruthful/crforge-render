package crforgerender.effects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

/** The emitter's spawn and the particle's bounce, as the 16.402.20 client reads (docs/findings/effects.md). */
class ParticleRulesTest {

  private static EffectTable.Emitter emitter(String fields) {
    return emitter(100000, fields);
  }

  private static EffectTable.Emitter emitter(int particleLife, String fields) {
    return EffectTable.parse(
            """
            {"ruins":[],"rows":{},"effects":{},"emitters":{"e":{"clips":[["fx","p"]],"MinLife":100000,
             "MaxLife":100000,"ParticleMinLife":%d,"ParticleMaxLife":%d%s}}}
            """
                .formatted(particleLife, particleLife, fields))
        .emitter("e");
  }

  /** The live particles after each 50 ms tick, the first at 0 ms as an effect starts its emitters. */
  private static List<Integer> live(EmitterRun run, int ticks) {
    List<Integer> live = new ArrayList<>();
    run.step(0, 0, 0, 0, 0, false);
    live.add(run.particles.size());
    for (int tick = 1; tick < ticks; tick++) {
      run.step(50, 0, 0, 0, 0, false);
      live.add(run.particles.size());
    }
    return live;
  }

  @Test
  void an_emitter_keeps_no_more_live_particles_than_its_count() {
    EmitterRun run = new EmitterRun(emitter(",\"ParticleCount\":3"), new SplittableRandom(1), 1f);
    assertThat(live(run, 5)).containsOnly(3);
  }

  @Test
  void an_emitter_without_a_count_spawns_nothing() {
    EmitterRun run = new EmitterRun(emitter(""), new SplittableRandom(1), 1f);
    assertThat(live(run, 5)).containsOnly(0);
  }

  @Test
  void the_count_caps_at_a_hundred() {
    EmitterRun run = new EmitterRun(emitter(",\"ParticleCount\":150"), new SplittableRandom(1), 1f);
    assertThat(live(run, 2)).containsOnly(100);
  }

  @Test
  void even_angles_spread_over_the_capped_count() {
    EmitterRun run =
        new EmitterRun(
            emitter(",\"ParticleCount\":200,\"ParticleMaxAngle\":360,\"RotateToDirection\":true"),
            new SplittableRandom(1),
            1f);
    run.step(0, 0, 0, 0, 0, false);
    // The client divides by its cap of 100, not the row's 200: 360 / 100 a particle, in whole degrees.
    assertThat(run.particles.get(1).angle(false)).isEqualTo(3f);
    assertThat(run.particles.get(50).angle(false)).isEqualTo(180f);
  }

  @Test
  void a_tick_either_counts_the_wait_down_or_spawns() {
    EmitterRun run =
        new EmitterRun(
            emitter(",\"ParticleCount\":10,\"ParticleMinInterval\":100,\"ParticleMaxInterval\":100"),
            new SplittableRandom(1),
            1f);
    // Wait 100 after the spawn at 0, then 50 and 0 after the next two ticks: the second spawn is the
    // third tick's, at 150 ms.
    assertThat(live(run, 7)).containsExactly(1, 1, 1, 2, 2, 2, 3);
  }

  @Test
  void a_spawn_steps_its_particle_by_the_time_the_wait_ran_over() {
    EmitterRun run =
        new EmitterRun(
            emitter(",\"ParticleCount\":10,\"ParticleMinInterval\":30,\"ParticleMaxInterval\":30"),
            new SplittableRandom(1),
            1f);
    // Wait 30 after the first spawn, -20 after the next tick, so the third tick spawns 20 ms over and
    // waits 10.
    assertThat(live(run, 3)).containsExactly(1, 1, 2);
    assertThat(run.particles.get(0).ageMs()).isEqualTo(100);
    assertThat(run.particles.get(1).ageMs()).isEqualTo(20);
  }

  @Test
  void a_full_emitter_starts_its_wait_again_from_nothing() {
    EmitterRun run =
        new EmitterRun(
            emitter(120, ",\"ParticleCount\":1,\"ParticleMinInterval\":10,\"ParticleMaxInterval\":10"),
            new SplittableRandom(1),
            1f);
    // Wait 10, then -40 at 50 ms; at 100 ms it is full, so the wait is 0; at 150 ms the first has died
    // and the next spawns with no time over.
    assertThat(live(run, 4)).containsExactly(1, 1, 1, 1);
    assertThat(run.particles.get(0).ageMs()).isZero();
  }

  @Test
  void a_bounce_scales_the_direction_and_leaves_the_speed() {
    String fall =
        ",\"ParticleCount\":1,\"ParticleMinSpeed\":100,\"ParticleMaxSpeed\":100,\"Inertia\":100,"
            + "\"ParticleStartZ\":10,\"ParticleGravity\":-10000";
    Particle bounced = new Particle(emitter(fall), new SplittableRandom(1), 0, 1, 1f, 0, false, 0, 0, 0);
    Particle falling = new Particle(emitter(fall + ",\"NoBounce\":true"), new SplittableRandom(1), 0, 1, 1f, 0, false, 0, 0, 0);
    // z = 1 - 0.0005 t², which reaches the floor at 0 in the third 16 ms step.
    for (int step = 0; step < 3; step++) {
      bounced.step(16);
      falling.step(16);
    }
    assertThat(bounced.z).isZero();
    // From here the speed falls by 1.6 a step in both. Scaling the speed instead would let the bounced
    // one's ratio fall, step by step, below 0.65.
    for (int step = 0; step < 5; step++) {
      float fromX = bounced.x;
      float fromFalling = falling.x;
      bounced.step(16);
      falling.step(16);
      assertThat((bounced.x - fromX) / (falling.x - fromFalling)).isCloseTo(0.65f, within(0.0001f));
    }
  }

  @Test
  void a_row_without_no_bounce_lands_on_the_ground_and_a_no_bounce_row_falls_through() {
    // The Archer's death burst, Death_elixir_burst1, has no NoBounce: its pieces fall back to the
    // ground and stay on it rather than sinking below it, which on screen drifts them down the field.
    String fall =
        ",\"ParticleCount\":1,\"ParticleMinSpeed\":0,\"ParticleMaxSpeed\":0,\"ParticleStartZ\":39,"
            + "\"ParticleMinVelocityZ\":600,\"ParticleMaxVelocityZ\":600,\"ParticleGravity\":-1700";
    Particle landing = new Particle(emitter(fall), new SplittableRandom(1), 0, 1, 1f, 0, false, 0, 0, 0);
    Particle sinking =
        new Particle(emitter(fall + ",\"NoBounce\":true"), new SplittableRandom(1), 0, 1, 1f, 0, false, 0, 0, 0);
    float lowest = Float.MAX_VALUE;
    for (int tick = 0; tick < 40; tick++) {
      landing.step(50);
      sinking.step(50);
      lowest = Math.min(lowest, landing.z);
    }
    // z = 3.9 + (60 - 0.085 t) t / 1000 would be far below 0 by 2 s without a floor.
    assertThat(lowest).isGreaterThanOrEqualTo(0f);
    assertThat(sinking.z).isLessThan(-100f);
  }
}
