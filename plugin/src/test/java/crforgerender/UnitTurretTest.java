package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.StringJoiner;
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

/**
 * A unit whose {@code turret} child the client poses: a row with HasRotationOnTimeline and no set of
 * directional clips, as Cannon and Xbow (docs/findings/aim-angles.md).
 */
class UnitTurretTest {

  /** The turret clip's frame count, as Cannon's and Xbow's art has it. */
  private static final int TURRET_FRAMES = 19;

  private static String frames(int count, String each) {
    StringJoiner out = new StringJoiner(",", "[", "]");
    for (int i = 0; i < count; i++) {
      out.add(each.replace("#", Integer.toString(i)));
    }
    return out.toString();
  }

  /** A body of three frames, each a base shape and the turret, and a turret of a frame a direction. */
  private static final String SC =
      """
      {"exports":{"cannon":1,"turret":2,"cart_idle1_1":3},
       "matrices":[1,0,0,1,0,0, 1,0,0,1,0,-80],"colors":[255,255,255,255,0,0,0],
       "atlases":{"0":{"file":"a.png","width":8,"height":8}},
       "shapes":{"100":[[0,0,0,0,0,1,0,1,0,0,1,0,1]]},
       "clips":{
        "1":{"fps":30,"labels":{},"children":[100,2],"blend":[0,0],"named":{"turret":1},
          "frames":%s},
        "2":{"fps":30,"labels":{},"children":[100],"blend":[0],"frames":%s},
        "3":{"fps":30,"labels":{},"children":[100],"blend":[0],"frames":[[0,0,0]]}}}
      """
          .formatted(frames(3, "[0,0,0,1,1,0]"), frames(TURRET_FRAMES, "[0,0,0]"));

  private static final String ROSTER =
      """
      {"rows":{
        "Cannon":{"kind":"BUILDING","sc":"s","blue":"cannon","red":"cannon","rotationOnTimeline":true,
          "turretMovement":15,"projectile":"TowerCannonball",
          "blueClips":{"exact":"cannon"},"redClips":{"exact":"cannon"},
          "shadow":{"scaleX":90,"scaleY":-90,"skew":10,"x":-7,"y":10}},
        "Cart":{"kind":"CHARACTER","sc":"s","blue":"cart","red":"cart","rotationOnTimeline":true,
          "blueClips":{"tokens":{"idle1":[1]}},"redClips":{"tokens":{"idle1":[1]}}},
        "TowerCannonball":{"kind":"PROJECTILE","sc":"s","blue":"turret","red":"turret",
          "blueClips":{"exact":"turret"},"redClips":{"exact":"turret"},"speed":1000}}}
      """;

  private static final ArtLibrary LIBRARY =
      new ArtLibrary() {
        private final ScArt art = ScArt.parse(SC);

        @Override
        public ScArt art(String sc) {
          return art;
        }

        @Override
        public byte[] atlas(String file) {
          throw new AssertionError();
        }
      };

  private final Scene.Units units = new Scene.Units(Roster.parse(ROSTER), LIBRARY);

  private static EntityFrame entity(
      int id, EntityKind kind, String name, int side, int x, int y, EntityState state, int headingX, int headingY) {
    return new EntityFrame(
        id, kind, side, name, x, y, 500, 50, 100, 0, 0, false, false, state, false, false, false, 0, 0,
        headingX, headingY, 0, 0, 0, List.of(), false, EntityFrame.NO_LEVEL, AttackFrame.NONE,
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  private static EntityFrame cannon(int id, int side, int x, int y, int headingX, int headingY) {
    return entity(id, EntityKind.BUILDING, "Cannon", side, x, y, EntityState.ATTACKING, headingX, headingY);
  }

  private static EntityFrame ball(int id, int side, int x, int y) {
    return entity(id, EntityKind.PROJECTILE, "TowerCannonball", side, x, y, EntityState.NONE, 0, 0);
  }

  private static TickFrame frame(int tick, EntityFrame... entities) {
    return new TickFrame(tick, tick * 50, false, -1, List.of(entities), false, 0, List.of(), 0, 0, 0, 0, 0,
        List.of(), List.of(), List.of(), List.of(), List.of());
  }

  private Scene scene(TickFrame frame, int view) {
    units.tick(frame, view);
    return Scene.of(null, frame, 1f, units, view);
  }

  private static Scene.Sprite body(Scene scene, int id) {
    return scene.items().stream()
        .map(Scene.Item::sprite)
        .filter(sprite -> sprite != null && sprite.id() == id)
        .findFirst()
        .orElseThrow();
  }

  @Test
  @DisplayName("the body holds its first frame, unmirrored, whichever way it is headed")
  void bodyHeld() {
    for (int[] heading : new int[][] {{0, 100}, {100, 0}, {-100, 0}, {0, -100}, {-70, 70}}) {
      Scene.Sprite sprite = body(scene(frame(1, cannon(1, 0, 0, 0, heading[0], heading[1])), 0), 1);
      assertThat(sprite.clip()).isEqualTo("cannon");
      assertThat(sprite.frame()).isZero();
      assertThat(sprite.mirrored()).isFalse();
      assertThat(sprite.angle()).isZero();
    }
  }

  @Test
  @DisplayName("the turret takes the client's frame and mirror for the heading told, and keeps the last")
  void turretFrame() {
    // Right on screen, 90 degrees: the middle frame, unmirrored; left, the same frame mirrored.
    Stage.KingPose right = scene(frame(1, cannon(1, 0, 0, 0, 100, 0)), 0).pose(1);
    assertThat(right.turretFrame()).isEqualTo(Turret.frame(90, TURRET_FRAMES)).isEqualTo(9);
    assertThat(right.turretMirrored()).isFalse();
    Stage.KingPose left = scene(frame(2, cannon(1, 0, 0, 0, -100, 0)), 0).pose(1);
    assertThat(left.turretFrame()).isEqualTo(9);
    assertThat(left.turretMirrored()).isTrue();
    // No heading told: the last one held.
    Stage.KingPose held = scene(frame(3, cannon(1, 0, 0, 0, 0, 0)), 0).pose(1);
    assertThat(held.turretFrame()).isEqualTo(9);
    assertThat(held.turretMirrored()).isTrue();
    // Seen from the other side, the same heading points the other way on screen.
    Stage.KingPose flipped = scene(frame(4, cannon(1, 0, 0, 0, -100, 0)), 1).pose(1);
    assertThat(flipped.turretMirrored()).isFalse();
  }

  @Test
  @DisplayName("before a heading, the turret looks towards the other side")
  void turretBeforeHeading() {
    Scene scene = scene(frame(1, cannon(1, 0, 0, 0, 0, 0), cannon(2, 1, 0, 20000, 0, 0)), 0);
    assertThat(scene.pose(1).turretFrame()).isZero();
    assertThat(scene.pose(2).turretFrame()).isEqualTo(TURRET_FRAMES - 1);
  }

  @Test
  @DisplayName("a new ball of the row's Projectile pushes back the nearest of its side's cannons, easing as 1 over time")
  void turretPush() {
    EntityFrame near = cannon(1, 0, 0, 0, 0, 100);
    EntityFrame far = cannon(2, 0, 6000, 0, 0, 100);
    // At the first tick told, the client's timer is 100 s, and a ball told then was not just fired.
    Scene start = scene(frame(1, near, far, ball(50, 0, 100, 100)), 0);
    assertThat(start.pose(1).turretPushY()).isCloseTo(15f / 1501, within(1e-6f));
    // A new ball: looking up the screen, the nearest cannon is pushed TurretMovement down it.
    Scene shot = scene(frame(2, near, far, ball(50, 0, 100, 100), ball(51, 0, 200, 300)), 0);
    assertThat(shot.pose(1).turretPushX()).isCloseTo(0f, within(1e-6f));
    assertThat(shot.pose(1).turretPushY()).isEqualTo(15f);
    assertThat(shot.pose(2).turretPushY()).isCloseTo(15f / (15 * 100.05f + 1), within(1e-6f));
    // A tick on, the push eases: 15 / (15 × 0.05 + 1).
    Scene after = scene(frame(3, near, far, ball(51, 0, 300, 600)), 0);
    assertThat(after.pose(1).turretPushY()).isCloseTo(15f / 1.75f, within(1e-5f));
    // The other side's ball pushes no cannon of this side.
    Scene other = scene(frame(4, near, far, ball(52, 1, 100, 100)), 0);
    assertThat(other.pose(1).turretPushY()).isCloseTo(15f / (15 * 0.1f + 1), within(1e-5f));
  }

  @Test
  @DisplayName("a row with directional clips is not posed: it turns by its clips")
  void directionalNotPosed() {
    Scene scene =
        scene(frame(1, entity(1, EntityKind.TROOP, "Cart", 0, 0, 0, EntityState.STANDING, 100, 0)), 0);
    assertThat(scene.pose(1)).isNull();
    assertThat(body(scene, 1).clip()).isEqualTo("cart_idle1_1");
  }
}
