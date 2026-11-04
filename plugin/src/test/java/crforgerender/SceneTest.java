package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.ServiceLoader;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.PresentationPlugin;
import org.crforge.presentation.TickFrame;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SceneTest {

  /** A unit of one shape: every clip the slice asks for, in direction 1 only. */
  private static final String UNIT =
      """
      {"atlas":{"file":"a.png","width":8,"height":8},"hitSpeedMs":900,"loadTimeMs":400,
       "scalePercent":87,"blueExport":"u","redExport":"u_enemy",
       "shapes":[[[0,0,0,0,1,0,1,0,0,1,0,1]]],
       "clips":{
        "u_idle1_1":{"fps":24,"labels":{},"frames":[[[0,1,0,0,1,0,0,255,255,255,255,0,0,0]]]},
        "u_run1_1":{"fps":24,"labels":{},"frames":[[],[],[],[]]},
        "u_attack1_1":{"fps":24,"labels":{"action_frame":14},
          "frames":[[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[]]},
        "u_enemy_idle1_1":{"fps":24,"labels":{},"frames":[[]]}}}
      """;

  private static EntityFrame unit(int id, int side, int x, int y, EntityState state) {
    return new EntityFrame(
        id, EntityKind.TROOP, side, "Archer", x, y, 500, 50, 100, 0, 0, false, false, state, false,
        false, false, 0, 0, 0, 100, 0, 0);
  }

  private static EntityFrame tower(int id) {
    return new EntityFrame(
        id, EntityKind.TOWER, 0, "PrincessTower", 3500, 6500, 1000, 100, 100, 0, 0, false, false,
        EntityState.NONE, false, false, false, 0, 0, 0, 0, 0, 0);
  }

  private static TickFrame tick(int tick, EntityFrame... entities) {
    return new TickFrame(tick, tick * 50, false, -1, List.of(entities));
  }

  private static Scene.Units units() {
    return new Scene.Units(UnitArt.parse(UNIT), "Archer", 1);
  }

  @Test
  @DisplayName("a refresh tweens between the two ticks, and ends exactly on the latest")
  void tween() {
    Scene.Units units = units();
    TickFrame before = tick(1, unit(7, 0, 1000, 2000, EntityState.MOVING));
    TickFrame after = tick(2, unit(7, 0, 1100, 2200, EntityState.MOVING));
    units.tick(before, 0);
    units.tick(after, 0);
    Scene.Sprite half = Scene.of(before, after, 0.5f, units, 0).items().get(0).sprite();
    assertThat(half.x()).isEqualTo(1050f);
    assertThat(half.y()).isEqualTo(2100f);
    Scene.Sprite end = Scene.of(before, after, 1f, units, 0).items().get(0).sprite();
    assertThat(end.x()).isEqualTo(1100f);
    assertThat(end.y()).isEqualTo(2200f);
  }

  @Test
  @DisplayName("a clip's frame holds between ticks: only the position tweens")
  void frameSnapsToTheTick() {
    Scene.Units units = units();
    TickFrame before = tick(1, unit(7, 0, 0, 0, EntityState.MOVING));
    TickFrame after = tick(2, unit(7, 0, 100, 0, EntityState.MOVING));
    units.tick(before, 0);
    units.tick(after, 0);
    int early = Scene.of(before, after, 0.1f, units, 0).items().get(0).sprite().frame();
    int late = Scene.of(before, after, 0.9f, units, 0).items().get(0).sprite().frame();
    assertThat(early).isEqualTo(late).isEqualTo(1);
  }

  @Test
  @DisplayName("an entity new at the tick has nothing to tween from")
  void newEntity() {
    Scene.Units units = units();
    TickFrame before = tick(1);
    TickFrame after = tick(2, unit(7, 0, 1000, 2000, EntityState.DEPLOYING));
    units.tick(before, 0);
    units.tick(after, 0);
    Scene.Sprite sprite = Scene.of(before, after, 0.25f, units, 0).items().get(0).sprite();
    assertThat(sprite.x()).isEqualTo(1000f);
    assertThat(sprite.clip()).isEqualTo("u_idle1_1");
  }

  @Test
  @DisplayName("what has no art is a visible stand-in, never another unit's art")
  void placeholder() {
    Scene.Units units = units();
    TickFrame frame = tick(0, tower(1));
    units.tick(frame, 0);
    Scene.Item item = Scene.of(null, frame, 1f, units, 0).items().get(0);
    assertThat(item.sprite()).isNull();
    assertThat(item.placeholder().name()).isEqualTo("PrincessTower");
  }

  @Test
  @DisplayName("the other side shows the enemy art; a clip the art lacks is refused")
  void missingClipRefused() {
    Scene.Units units = units();
    TickFrame frame = tick(0, unit(7, 1, 0, 0, EntityState.MOVING));
    units.tick(frame, 0);
    assertThatThrownBy(() -> Scene.of(null, frame, 1f, units, 0))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("u_enemy_run1_1");
  }

  @Test
  @DisplayName("the same ticks give the same scene text")
  void deterministic() {
    String[] runs = new String[2];
    for (int run = 0; run < 2; run++) {
      Scene.Units units = units();
      TickFrame before = tick(1, unit(7, 0, 1000, 2000, EntityState.MOVING), tower(1));
      TickFrame after = tick(2, unit(7, 0, 1100, 2200, EntityState.ATTACKING), tower(1));
      units.tick(before, 0);
      units.tick(after, 0);
      runs[run] = Scene.of(before, after, 1f / 3, units, 0).text();
    }
    assertThat(runs[0]).isEqualTo(runs[1]);
  }

  @Test
  @DisplayName("a colour transform in the art is refused, not drawn as none")
  void colourRefused() {
    String tinted = UNIT.replace("255,255,255,255,0,0,0", "255,0,255,255,0,0,0");
    assertThatThrownBy(() -> UnitArt.parse(tinted)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @DisplayName("ServiceLoader finds the plugin by the id the host logs")
  void serviceLoader() {
    assertThat(ServiceLoader.load(PresentationPlugin.class))
        .singleElement()
        .satisfies(plugin -> assertThat(plugin.id()).isEqualTo("crforge-render"));
  }

  @Test
  @DisplayName("without baked art the plugin refuses to start, so the host falls back")
  void noArtRefused() {
    // The test classpath holds the plugin's resources only when a bake ran; skip the claim then.
    org.junit.jupiter.api.Assumptions.assumeTrue(
        CrForgeRenderPlugin.class.getResource("/crforge-render/16.635.3/chr_archer/unit.json")
            == null);
    assertThatThrownBy(
            () ->
                new CrForgeRenderPlugin()
                    .battleStarted(new org.crforge.presentation.BattleStart(18000, 32000, 0)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("run the bake");
  }
}
