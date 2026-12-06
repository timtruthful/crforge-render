package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.crforge.presentation.AnimationParameterFrame;
import org.crforge.presentation.AttackFrame;
import org.crforge.presentation.DashTimerFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.ForcedAnimationFrame;
import org.crforge.presentation.MakerFrame;
import org.crforge.presentation.TickFrame;
import org.junit.jupiter.api.Test;

/** The 3D actor's data, pose, state, frame and turn, on a small actor checked by hand. */
class Actor3dTest {

  /** A quarter turn's quaternion part; before ACTOR, which uses it. */
  private static final float QUARTER = (float) Math.sqrt(0.5);

  /**
   * A root, a bone a unit up, a head on it and a lip in front of the head, along -y, which is the
   * face the bake read. One joint, the bone, holds three vertices, drawn as two parts: a body and an
   * eye, each with its texture. The attack clip turns the bone a quarter about z on its frame 1.
   */
  private static final String ACTOR =
      """
      {"name":"Giantling",
       "row":{"prefab":"p","flyingHeight":3000,"hitSpeedMs":1700,"loadTimeMs":900,"deployTimeMs":1000},
       "prefab":{"pos":[0,0.25,0],"scl":[0.75,0.75,0.75]},
       "nodes":[
        {"name":"CHARACTER","parent":-1,"t":[0,0,0],"r":[0,0,0,1],"s":[1,1,1]},
        {"name":"bone","parent":0,"t":[0,0,1],"r":[0,0,0,1],"s":[1,1,1]},
        {"name":"head_s","parent":1,"t":[0,0,1],"r":[0,0,0,1],"s":[1,1,1]},
        {"name":"uplip_a_s","parent":2,"t":[0,-1,0],"r":[0,0,0,1],"s":[1,1,1]}],
       "joints":[1],
       "inverseBind":[1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,-1,1],
       "mesh":{"positions":[1,0,1, 0,1,1, 0,0,2],"normals":[0,0,1, 0,0,1, 0,0,1],
        "uvs":[0,0, 1,0, 0,1],"joints":[0,0,0,0, 0,0,0,0, 0,0,0,0],
        "weights":[1,0,0,0, 1,0,0,0, 1,0,0,0],"indices":[0,1,2, 2,1,0],
        "parts":[{"name":"body","first":0,"count":3,"material":0},{"name":"eye","first":3,"count":3,"material":1}]},
       "clips":{
        "c/idle":{"fps":30,"frames":3,"nodes":[]},
        "c/walk":{"fps":30,"frames":5,"nodes":[]},
        "c/attack":{"fps":30,"frames":32,"nodes":[{"node":1,"trs":%s}]}},
       "asm":{"default":"Idle","states":{
        "Idle":{"clip":"c/idle","loop":false,"markers":{},"hides":[]},
        "Walk":{"clip":"c/walk","loop":true,"markers":{"action_frame1":1},"hides":[]},
        "Attack":{"clip":"c/attack","loop":false,"markers":{"action_frame":13},
         "hides":[{"part":"eye","from":13,"to":20}]}}},
       "remap":{"0":"Walk","1":"Idle","2":"Attack","5":"Deploy"},
       "face":{"forward":[0,-1]},
       "bounds":{"reach":1,"low":0,"high":2},
       "camera":{"forward":[0,-0.6,-0.8],"up":[0,-0.8,0.6]},
       "light":{"direction":[0,0,-1],"intensity":2,"color":[255,255,255],"ambient":[132,115,106]},
       "textures":[{"file":"Giantling_0_diffuse.png","srgb":true},{"file":"Giantling_1_diffuse.png","srgb":false}]}
      """
          .formatted(attackTrack());

  /** The bone at rest on every frame but 1, where it turns a quarter about z. */
  private static String attackTrack() {
    StringBuilder out = new StringBuilder("[");
    for (int frame = 0; frame < 32; frame++) {
      String rotation = frame == 1 ? "0,0," + QUARTER + "," + QUARTER : "0,0,0,1";
      out.append(frame == 0 ? "" : ",").append("0,0,1,").append(rotation).append(",1,1,1");
    }
    return out.append("]").toString();
  }

  private static Actor3d actor() {
    return Actor3d.parse(ACTOR);
  }

  private static EntityFrame giantling(int id, int side, EntityState state, boolean deploying, int hx, int hy) {
    return new EntityFrame(
        id, EntityKind.TROOP, side, "Giantling", 3000, 9000, 750, 50, 100, 0, 0, true, false, state,
        deploying, false, false, 0, 0, hx, hy, 0, 0, 0, List.of(), false, 3, AttackFrame.NONE,
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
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

  private static TickFrame tick(int tick, EntityFrame... entities) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(entities), false, 0, List.of(), 0, 0, 0, 0, 0,
        List.of(), List.of(), List.of(), List.of(), List.of());
  }

  @Test
  void restPoseKeepsTheMeshWhereTheModelNodePlacesAndScalesIt() {
    Actor3d actor = actor();
    float[] positions = new float[9];
    float[] normals = new float[9];
    Pose3d.skin(actor, Pose3d.world(actor, actor.clips.get("c/idle"), 0), 0, positions, normals);
    assertThat(positions).containsExactly(new float[] {0.75f, 0.25f, 0.75f, 0, 1f, 0.75f, 0, 0.25f, 1.5f}, within(1e-6f));
    assertThat(normals).containsExactly(new float[] {0, 0, 1, 0, 0, 1, 0, 0, 1}, within(1e-6f));
  }

  @Test
  void aClipFrameTurnsTheVerticesItsJointHolds() {
    Actor3d actor = actor();
    float[] positions = new float[9];
    float[] normals = new float[9];
    Pose3d.skin(actor, Pose3d.world(actor, actor.clips.get("c/attack"), 1), 0, positions, normals);
    // (1, 0, 0) from the bone turns to (0, 1, 0): (0, 1, 1) in the model, then placed and scaled.
    assertThat(positions[0]).isCloseTo(0f, within(1e-5f));
    assertThat(positions[1]).isCloseTo(1.0f, within(1e-5f));
    assertThat(positions[2]).isCloseTo(0.75f, within(1e-5f));
  }

  @Test
  void yawTurnsTheWholePoseAboutTheVertical() {
    Actor3d actor = actor();
    float[] positions = new float[9];
    float[] normals = new float[9];
    Pose3d.skin(actor, Pose3d.world(actor, null, 0), 90, positions, normals);
    // (0.75, 0.25) a quarter turn counter-clockwise is (-0.25, 0.75).
    assertThat(positions[0]).isCloseTo(-0.25f, within(1e-5f));
    assertThat(positions[1]).isCloseTo(0.75f, within(1e-5f));
  }

  @Test
  void aFrameOutsideTheClipIsRefused() {
    Actor3d actor = actor();
    assertThatThrownBy(() -> Pose3d.world(actor, actor.clips.get("c/idle"), 3))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void theTurnIsTheClientsFacingAngleNegatedAndMatchesTheFaceTurnedToTheHeading() {
    // The client turns the prefab's root by (0, 0, -a), a the heading's whole degrees plus 450 or
    // 270 by the view. Through the actor environment's camera (on +y, looking to -y) that turns a
    // rig facing -y to the heading on screen, which the face rule this replaced computed.
    assertThat(Pose3d.yaw(90, 0)).isEqualTo(0f);
    assertThat(Pose3d.yaw(270, 0)).isEqualTo(180f);
    assertThat(Pose3d.yaw(0, 0)).isEqualTo(270f);
    assertThat(Pose3d.yaw(180, 0)).isEqualTo(90f);
    for (int angle = 0; angle < 360; angle += 15) {
      for (int bottomSide = 0; bottomSide < 2; bottomSide++) {
        double radians = Math.toRadians(angle);
        double viewX = (bottomSide == 0 ? 1 : -1) * Math.cos(radians);
        double viewY = (bottomSide == 0 ? 1 : -1) * Math.sin(radians);
        // The camera's right is -x and its away -y; the rig faces -y.
        double face = Math.toDegrees(Math.atan2(-viewY, -viewX) - Math.atan2(-1, 0));
        double expected = ((face % 360) + 360) % 360;
        double difference = Math.abs(Pose3d.yaw(angle, bottomSide) - expected) % 360;
        assertThat(Math.min(difference, 360 - difference)).isLessThan(1e-6);
      }
    }
  }

  @Test
  void theTurnHoldsAWholeDegreeAngleForHalfASecondAsTheClientsCharacterGraphicsDo() {
    Actors3d actors = new Actors3d(Map.of("Giantling", actor()));
    // Side 0 before its first heading faces up the arena (angle 90): yaw 0.
    actors.tick(tick(0, giantling(1, 0, EntityState.MOVING, false, 0, 0)));
    assertThat(actors.scene(giantling(1, 0, EntityState.MOVING, false, 0, 0), 0, 0, 0, 0).yaw()).isEqualTo(0f);
    // The first heading is taken at once: along the width, angle 0, yaw 270.
    actors.tick(tick(1, giantling(1, 0, EntityState.MOVING, false, 100, 0)));
    assertThat(actors.scene(giantling(1, 0, EntityState.MOVING, false, 100, 0), 1, 0, 0, 0).yaw()).isEqualTo(270f);
    // A new angle within 0.5 s is held off; after it, taken, in whole degrees of the table.
    actors.tick(tick(5, giantling(1, 0, EntityState.MOVING, false, 100, 100)));
    assertThat(actors.scene(giantling(1, 0, EntityState.MOVING, false, 100, 100), 5, 0, 0, 0).yaw()).isEqualTo(270f);
    actors.tick(tick(11, giantling(1, 0, EntityState.MOVING, false, 100, 100)));
    assertThat(actors.scene(giantling(1, 0, EntityState.MOVING, false, 100, 100), 11, 0, 0, 0).yaw()).isEqualTo(315f);
    // Side 1 at the bottom turns everything half round.
    assertThat(actors.scene(giantling(1, 0, EntityState.MOVING, false, 100, 100), 11, 0, 0, 1).yaw()).isEqualTo(135f);
  }

  @Test
  void anIkPointThatHoldsItsBoneSetsItsRotationOverTheClipsAndStopsTheTurn() {
    String held =
        ACTOR.replace("\"face\":{\"forward\":[0,-1]},",
            "\"face\":{\"from\":\"none\"},\"ik\":{\"bone\":\"bone\",\"rotation\":[0,0,0,1],\"turns\":false},");
    Actor3d actor = Actor3d.parse(held);
    assertThat(actor.turns).isFalse();
    // The attack clip turns the bone a quarter on frame 1; the IK point holds it at rest.
    float[][] world = Pose3d.world(actor, actor.clips.get("c/attack"), 1);
    float[][] rest = Pose3d.world(actor, null, 0);
    assertThat(world[1]).containsExactly(rest[1], within(1e-6f));
    Actors3d actors = new Actors3d(Map.of("Giantling", actor));
    actors.tick(tick(0, giantling(1, 0, EntityState.MOVING, false, 100, 0)));
    assertThat(actors.scene(giantling(1, 0, EntityState.MOVING, false, 100, 0), 0, 0, 0, 0).yaw()).isEqualTo(0f);
  }

  @Test
  void aRowWhosePrefabHoldsNoModelDrawsNothing() {
    Actors3d actors = new Actors3d(Map.of("Giantling", actor()), Set.of("Tomb"));
    EntityFrame tomb =
        new EntityFrame(
            8, EntityKind.BUILDING, 0, "Tomb", 0, 0, 750, 50, 100, 0, 0, false, false, EntityState.NONE,
            false, false, false, 0, 0, 0, 0, 0, 0, 0, List.of(), false, 3, AttackFrame.NONE,
            EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER,
            List.of(), MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
    assertThat(actors.drawsNothing(tomb)).isTrue();
    assertThat(actors.draws(tomb)).isFalse();
    assertThat(actors.drawsNothing(giantling(1, 0, EntityState.MOVING, false, 0, 1))).isFalse();
  }

  @Test
  void aTurnedModelNodeIsAppliedInTheEnginesOrder() {
    // Rz(z)·Rx(x)·Ry(−y): a half turn about z sends x to -x and y to -y.
    float[] half = Actor3d.turn(new float[] {0, 0, 180});
    assertThat(half[0]).isCloseTo(-1f, within(1e-6f));
    assertThat(half[4]).isCloseTo(-1f, within(1e-6f));
    assertThat(half[8]).isCloseTo(1f, within(1e-6f));
    assertThat(Actor3d.turn(new float[] {0, 0, 0})).isNull();
    // y is negated: a turn of 90 about y sends z to -x (column 2 is the image of z).
    float[] y = Actor3d.turn(new float[] {0, 90, 0});
    assertThat(y[6]).isCloseTo(-1f, within(1e-6f));
    // x applies before z: x 90 then z 90 sends y to z, then z stays.
    float[] xz = Actor3d.turn(new float[] {90, 0, 90});
    assertThat(xz[5]).isCloseTo(1f, within(1e-6f));
  }

  @Test
  void aBattleStateReachesItsAsmStateThroughTheRemapping() {
    Actor3d actor = actor();
    assertThat(Actors3d.state(actor, giantling(1, 0, EntityState.MOVING, false, 0, 1), -1)).isEqualTo("Walk");
    // The client's slot 1 for these (docs/findings/state-clips.md): this row has no
    // IngamePathfindVisible.
    assertThat(Actors3d.state(actor, giantling(1, 0, EntityState.INGAME_PATHFIND, false, 0, 1), -1)).isEqualTo("Idle");
    assertThat(Actors3d.state(actor, giantling(1, 0, EntityState.SPAWN_PATHFIND, false, 0, 1), -1)).isEqualTo("Idle");
    assertThat(Actors3d.state(actor, giantling(1, 0, EntityState.ROUTE_FOLLOWING_ALTERNATE, false, 0, 1), -1))
        .isEqualTo("Idle");
    assertThat(Actors3d.state(actor, giantling(1, 0, EntityState.ATTACKING, false, 0, 1), -1)).isEqualTo("Attack");
    assertThat(Actors3d.state(actor, giantling(1, 0, EntityState.STANDING, false, 0, 1), -1)).isEqualTo("Idle");
  }

  @Test
  void anIngamePathfindVisibleRowWalksWhilePathfinding() {
    Actor3d actor =
        Actor3d.parse(ACTOR.replace("\"row\":{", "\"row\":{\"ingamePathfindVisible\":true,"));
    assertThat(Actors3d.state(actor, giantling(1, 0, EntityState.INGAME_PATHFIND, false, 0, 1), -1)).isEqualTo("Walk");
  }

  @Test
  void theAbilityFollowUpTakesSlot17() {
    Actor3d actor =
        Actor3d.parse(
            ACTOR.replace("\"5\":\"Deploy\"}", "\"5\":\"Deploy\",\"17\":\"Attack\"}"));
    assertThat(Actors3d.state(actor, giantling(1, 0, EntityState.ABILITY_FOLLOW_UP, false, 0, 1), -1)).isEqualTo("Attack");
  }

  @Test
  void aStateTheAsmLacksFallsBackToItsDefault() {
    // Slot 5, deploy, remaps to Deploy, which this ASM has not.
    assertThat(Actors3d.state(actor(), giantling(1, 0, EntityState.DEPLOYING, true, 0, 1), -1)).isEqualTo("Idle");
  }

  /**
   * The Giantling with a charge's state and two custom states: {@code Custom1} on the 3-frame idle
   * clip (100 ms at 30 frames a second), {@code Custom2} on the 5-frame walk clip, and no {@code
   * Custom3}.
   */
  private static Actor3d customActor() {
    return Actor3d.parse(
        ACTOR
            .replace(
                "\"Idle\":{\"clip\"",
                "\"Charge\":{\"clip\":\"c/walk\",\"loop\":true,\"markers\":{},\"hides\":[]},"
                    + "\"Custom1\":{\"clip\":\"c/idle\",\"loop\":false,\"markers\":{},\"hides\":[]},"
                    + "\"Custom2\":{\"clip\":\"c/walk\",\"loop\":false,\"markers\":{},\"hides\":[]},"
                    + "\"Idle\":{\"clip\"")
            .replace(
                "\"5\":\"Deploy\"}",
                "\"5\":\"Deploy\",\"3\":\"Charge\",\"24\":\"Custom1\",\"26\":\"Custom2\",\"28\":\"Custom3\"}"));
  }

  private static EntityFrame giantling(int id, EntityState state, int chargeProgress, ForcedAnimationFrame forced) {
    return new EntityFrame(
        id, EntityKind.TROOP, 0, "Giantling", 3000, 9000, 750, 50, 100, 0, 0, false, false, state, false, false,
        false, 0, 0, 0, 1, 0, 0, 0, List.of(), false, 3, AttackFrame.NONE, chargeProgress, chargeProgress >= 10000,
        forced, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  private static EntityFrame giantling(int id, EntityState state, ForcedAnimationFrame forced) {
    return giantling(id, state, EntityFrame.NO_CHARGE, forced);
  }

  @Test
  void aMovingUnitWhoseChargeIsCompleteShowsTheChargeAndWithoutOneIdle() {
    Actor3d actor = customActor();
    ForcedAnimationFrame none = ForcedAnimationFrame.NONE;
    assertThat(Actors3d.state(actor, giantling(1, EntityState.MOVING, 9999, none), -1)).isEqualTo("Walk");
    assertThat(Actors3d.state(actor, giantling(1, EntityState.MOVING, 10000, none), -1)).isEqualTo("Charge");
    // Only MOVING takes the charge's slot.
    assertThat(Actors3d.state(actor, giantling(1, EntityState.ATTACKING, 10000, none), -1)).isEqualTo("Attack");
    // An actor with no charge's state shows the client's slot 1, not the walk.
    assertThat(Actors3d.state(actor(), giantling(1, EntityState.MOVING, 10000, none), -1)).isEqualTo("Idle");
  }

  /** The Giantling with a {@code Warp} state at slot 27, on its walk clip. */
  private static Actor3d warpActor() {
    return Actor3d.parse(
        ACTOR
            .replace(
                "\"Idle\":{\"clip\"",
                "\"Warp\":{\"clip\":\"c/walk\",\"loop\":true,\"markers\":{},\"hides\":[]},\"Idle\":{\"clip\"")
            .replace("\"5\":\"Deploy\"}", "\"5\":\"Deploy\",\"27\":\"Warp\"}"));
  }

  private static EntityFrame warping(EntityState state, boolean warping) {
    EntityFrame e = giantling(1, state, ForcedAnimationFrame.NONE);
    return new EntityFrame(
        e.id(), e.kind(), e.side(), e.name(), e.x(), e.y(), e.radius(), e.hitPoints(), e.maxHitPoints(), e.shield(),
        e.maxShield(), e.air(), e.king(), e.state(), e.deploying(), e.hidden(), e.hasTarget(), e.targetX(),
        e.targetY(), e.headingX(), e.headingY(), e.aimX(), e.aimY(), e.height(), e.statuses(), e.isClone(), e.level(),
        e.attack(), e.chargeProgress(), e.charging(), e.forcedAnimation(), e.carrierId(), e.animationParameters(),
        e.maker(), warping, 0, DashTimerFrame.NONE);
  }

  @Test
  void aMovingUnitWithTheWarpTagShowsWarpAndWithoutTheStateItsDefault() {
    Actor3d actor = warpActor();
    assertThat(Actors3d.state(actor, warping(EntityState.MOVING, true), -1)).isEqualTo("Warp");
    assertThat(Actors3d.state(actor, warping(EntityState.MOVING, false), -1)).isEqualTo("Walk");
    // Only a moving unit takes the warp's slot.
    assertThat(Actors3d.state(actor, warping(EntityState.ATTACKING, true), -1)).isEqualTo("Attack");
    // An actor with no Warp state asks for a slot with no clip and shows its default.
    assertThat(Actors3d.state(actor(), warping(EntityState.MOVING, true), -1)).isEqualTo("Idle");
  }

  @Test
  void aForcedCustomStateTakesSlot24For1And26For2And28AboveAndNoneOtherwise() {
    assertThat(Actors3d.customSlot(ForcedAnimationFrame.NONE)).isZero();
    assertThat(Actors3d.customSlot(new ForcedAnimationFrame("a", 1, 5, 0, 0))).isEqualTo(24);
    assertThat(Actors3d.customSlot(new ForcedAnimationFrame("a", 2, 5, 0, 0))).isEqualTo(26);
    assertThat(Actors3d.customSlot(new ForcedAnimationFrame("a", 3, 5, 0, 0))).isEqualTo(28);
    // The client's loader gives a row without the column 1; the battle tells it 0.
    assertThat(Actors3d.customSlot(new ForcedAnimationFrame("a", 0, 5, 0, 0))).isEqualTo(24);
    assertThat(Actors3d.customSlot(new ForcedAnimationFrame("a", -1, 5, 0, 0))).isZero();
  }

  @Test
  void aForcedStatePlaysItsClipOverItsPlaybackDurationAndEndsAsTheClipEnds() {
    Actor3d actor = customActor();
    Actor3d.Clip clip = actor.clips.get("c/walk");
    // No PlaybackDuration: the clip's own 166 ms for its 5 frames.
    ForcedAnimationFrame own = new ForcedAnimationFrame("a", 2, 10, -1, 0);
    assertThat(Actors3d.forcedFrame(clip, own, 10)).isZero();
    assertThat(Actors3d.forcedFrame(clip, own, 11)).isEqualTo(1);
    assertThat(Actors3d.forcedFrame(clip, own, 13)).isEqualTo(4);
    assertThat(Actors3d.forcedEnds(clip, own, 13)).isFalse();
    // 200 ms in, past the clip: its last frame, on the update that ends it.
    assertThat(Actors3d.forcedFrame(clip, own, 14)).isEqualTo(4);
    assertThat(Actors3d.forcedEnds(clip, own, 14)).isTrue();
    // A PlaybackDuration of 500 ms stretches the 5 frames over it.
    ForcedAnimationFrame slow = new ForcedAnimationFrame("a", 2, 10, 500, 0);
    assertThat(Actors3d.forcedFrame(clip, slow, 12)).isEqualTo(1);
    assertThat(Actors3d.forcedEnds(clip, slow, 19)).isFalse();
    assertThat(Actors3d.forcedEnds(clip, slow, 20)).isTrue();
  }

  @Test
  void aForcedDurationHoldsTheStateForItsTicksAndTheClipWraps() {
    Actor3d.Clip clip = customActor().clips.get("c/walk");
    ForcedAnimationFrame held = new ForcedAnimationFrame("a", 2, 10, 100, 450);
    // 5 frames over 100 ms: a frame each 20 ms, so 150 ms in is frame 7, wrapped to 2.
    assertThat(Actors3d.forcedFrame(clip, held, 13)).isEqualTo(2);
    // 450 ms is 9 ticks.
    assertThat(Actors3d.forcedEnds(clip, held, 18)).isFalse();
    assertThat(Actors3d.forcedEnds(clip, held, 19)).isTrue();
  }

  @Test
  void aForcedStateOverridesTheBattlesAndGivesWayOnTheUpdateAfterItEnds() {
    Actors3d actors = new Actors3d(Map.of("Giantling", customActor()));
    ForcedAnimationFrame forced = new ForcedAnimationFrame("Giantling_play", 0, 10, -1, 0);
    // Custom1's clip is 3 frames, 100 ms: two ticks.
    EntityFrame attacking = giantling(7, EntityState.ATTACKING, forced);
    actors.tick(tick(10, attacking));
    assertThat(actors.scene(attacking, 10, 0, 0, 0).state()).isEqualTo("Custom1");
    actors.tick(tick(11, attacking));
    assertThat(actors.scene(attacking, 11, 0, 0, 0).frame()).isEqualTo(1);
    actors.tick(tick(12, attacking));
    Scene.Actor last = actors.scene(attacking, 12, 0, 0, 0);
    assertThat(last.state()).isEqualTo("Custom1");
    assertThat(last.frame()).isEqualTo(2);
    // The battle still holds the run; the view has ended it.
    actors.tick(tick(13, attacking));
    assertThat(actors.scene(attacking, 13, 0, 0, 0).state()).isEqualTo("Attack");
    // A later run starts it again.
    EntityFrame again = giantling(7, EntityState.MOVING, new ForcedAnimationFrame("Giantling_play", 1, 14, -1, 0));
    actors.tick(tick(14, again));
    assertThat(actors.scene(again, 14, 0, 0, 0).state()).isEqualTo("Custom1");
    // Its stop ends it at once.
    EntityFrame stopped = giantling(7, EntityState.MOVING, ForcedAnimationFrame.NONE);
    actors.tick(tick(15, stopped));
    assertThat(actors.scene(stopped, 15, 0, 0, 0).state()).isEqualTo("Walk");
  }

  @Test
  void aForcedCustomStateTheAsmLacksShowsItsDefault() {
    Actors3d actors = new Actors3d(Map.of("Giantling", customActor()));
    EntityFrame forced = giantling(7, EntityState.MOVING, new ForcedAnimationFrame("a", 3, 10, -1, 0));
    actors.tick(tick(10, forced));
    assertThat(actors.scene(forced, 10, 0, 0, 0).state()).isEqualTo("Idle");
  }

  /** The attack time of a frame that tells none, derived from the ticks in state. */
  private static AttackTime derived(Actor3d actor, int ticksInState) {
    return AttackTime.derived(actor.loadTimeMs, actor.hitSpeedMs, ticksInState);
  }

  @Test
  void aLoopingStateWrapsAtItsLastKeysTime() {
    Actor3d actor = actor();
    Actor3d.State walk = actor.states.get("Walk");
    // 1.5 frames a tick at 30 fps, over 4 frames' length.
    assertThat(Actors3d.frame(actor, walk, "run1", 0, derived(actor, 0))).isZero();
    assertThat(Actors3d.frame(actor, walk, "run1", 1, derived(actor, 1))).isEqualTo(1);
    assertThat(Actors3d.frame(actor, walk, "run1", 2, derived(actor, 2))).isEqualTo(3);
    assertThat(Actors3d.frame(actor, walk, "run1", 3, derived(actor, 3))).isZero();
  }

  @Test
  void aStateWithNoLoopPlaysOnceAndHolds() {
    Actor3d actor = actor();
    Actor3d.State idle = actor.states.get("Idle");
    assertThat(Actors3d.frame(actor, idle, "idle1", 1, derived(actor, 1))).isEqualTo(1);
    assertThat(Actors3d.frame(actor, idle, "idle1", 40, derived(actor, 40))).isEqualTo(2);
  }

  @Test
  void anAttackShowsItsActionFrameOnTheTickItsTimerReachesTheHit() {
    Actor3d actor = actor();
    Actor3d.State attack = actor.states.get("Attack");
    // The timer starts at the load time and counts a tick in the tick it starts: 900 + 16 * 50 = 1700.
    assertThat(Actors3d.frame(actor, attack, "attack1", 15, derived(actor, 15))).isEqualTo(13);
    assertThat(Actors3d.frame(actor, attack, "attack1", 0, derived(actor, 0))).isZero();
  }

  @Test
  void aDashWithNoRunVariantShowsIdleAndAJumpTheWalk() {
    Actor3d actor = actor();
    assertThat(Actors3d.runVariants(actor)).isZero();
    assertThat(Actors3d.state(actor, giantling(1, 0, EntityState.DASHING, false, 0, 1), 0)).isEqualTo("Idle");
    assertThat(Actors3d.state(actor, giantling(1, 0, EntityState.JUMPING, false, 0, 1), 0)).isEqualTo("Walk");
  }

  @Test
  void aDashOrJumpShowsTheRunVariantDrawn() {
    Actor3d actor =
        Actor3d.parse(
            ACTOR
                .replace(
                    "\"remap\":{",
                    "\"remap\":{\"4\":\"Dash\",\"13\":\"Dash2\",\"15\":\"Dash4\",")
                .replace(
                    "\"Idle\":{",
                    "\"Dash\":{\"clip\":\"c/walk\",\"loop\":true,\"markers\":{},\"hides\":[]},"
                        + "\"Dash2\":{\"clip\":\"c/walk\",\"loop\":true,\"markers\":{},\"hides\":[]},"
                        + "\"Dash4\":{\"clip\":\"c/walk\",\"loop\":true,\"markers\":{},\"hides\":[]},"
                        + "\"Idle\":{"));
    // Slots 4 and 13 count two, slot 15 one more; the third drawn is slot 15's.
    assertThat(Actors3d.runVariants(actor)).isEqualTo(3);
    EntityFrame dashing = giantling(1, 0, EntityState.DASHING, false, 0, 1);
    assertThat(Actors3d.state(actor, dashing, 0)).isEqualTo("Dash");
    assertThat(Actors3d.state(actor, dashing, 1)).isEqualTo("Dash2");
    assertThat(Actors3d.state(actor, giantling(1, 0, EntityState.JUMPING, false, 0, 1), 3)).isEqualTo("Dash4");
  }

  @Test
  void aMissingLowerRunVariantSlotShowsTheDefaultState() {
    Actor3d actor =
        Actor3d.parse(
            ACTOR
                .replace("\"remap\":{", "\"remap\":{\"13\":\"Dash2\",\"15\":\"Dash4\",")
                .replace(
                    "\"Idle\":{",
                    "\"Dash2\":{\"clip\":\"c/walk\",\"loop\":true,\"markers\":{},\"hides\":[]},"
                        + "\"Dash4\":{\"clip\":\"c/walk\",\"loop\":true,\"markers\":{},\"hides\":[]},"
                        + "\"Idle\":{"));
    assertThat(Actors3d.runVariants(actor)).isEqualTo(2);
    EntityFrame dashing = giantling(1, 0, EntityState.DASHING, false, 0, 1);
    assertThat(Actors3d.state(actor, dashing, 0)).isEqualTo(Actors3d.state(actor, giantling(1, 0, EntityState.STANDING, false, 0, 1), 0));
    assertThat(Actors3d.state(actor, dashing, 1)).isEqualTo("Dash2");
  }

  @Test
  void anAttackWithNoActionFrameIsTimedByItsActionFrame1() {
    Actor3d actor = actor();
    Actor3d.State attack = actor.states.get("Attack");
    Actor3d.State marked =
        new Actor3d.State(
            "Attack", attack.clip(), false, Map.of("action_frame1", 10), List.of(), List.of());
    assertThat(marked.release()).isEqualTo(10);
    assertThat(attack.release()).isEqualTo(13);
    assertThat(actor.states.get("Idle").release()).isZero();
    // The hit, at the timer's 1700, shows the release frame: 10 here, as 13 for action_frame.
    assertThat(Actors3d.frame(actor, marked, "attack1", 0, new AttackTime(1700, actor.hitSpeedMs)))
        .isEqualTo(10);
  }

  @Test
  void anAttackFollowsTheToldTimerNotTheTicksInState() {
    Actor3d actor = actor();
    Actor3d.State attack = actor.states.get("Attack");
    // The battle's timer at the hit, told on the attack's first tick (kept through a retarget):
    // the action frame shows now, where the derived timer would show the rest frame.
    assertThat(Actors3d.frame(actor, attack, "attack1", 0, new AttackTime(1700, actor.hitSpeedMs)))
        .isEqualTo(13);
    assertThat(Actors3d.frame(actor, attack, "attack1", 15, new AttackTime(900, actor.hitSpeedMs)))
        .isZero();
  }

  @Test
  void aSceneDrawsTheActorAtItsToldHeightInsteadOfAStandIn() {
    Actors3d actors = new Actors3d(Map.of("Giantling", actor()));
    Scene.Units units = new Scene.Units(Roster.parse("{\"rows\":{}}"), null);
    // The battle tells a flyer at its row's FlyingHeight.
    TickFrame frame =
        tick(10, leap(giantling(7, 0, EntityState.MOVING, false, 0, 1), 3000, DashTimerFrame.NONE));
    actors.tick(frame);
    Scene scene = Scene.of(null, frame, 1f, units, null, actors, 0, null);
    assertThat(scene.items()).noneMatch(item -> item.placeholder() != null);
    Scene.Actor shown =
        scene.items().stream().map(Scene.Item::actor).filter(a -> a != null).findFirst().orElseThrow();
    assertThat(shown.state()).isEqualTo("Walk");
    assertThat(shown.lift()).isEqualTo(1500);
    assertThat(shown.yaw()).isCloseTo(0f, within(1e-3f));
    Scene.Bar bar = scene.items().stream().map(Scene.Item::bar).filter(b -> b != null).findFirst().orElseThrow();
    assertThat(bar.lift()).isEqualTo(1500);
    assertThat(scene.text()).contains("Actor[id=7").contains("state=Walk");
  }

  @Test
  void theOtherSidesViewSeesTheActorFromTheOtherWay() {
    Actors3d actors = new Actors3d(Map.of("Giantling", actor()));
    EntityFrame entity = giantling(7, 0, EntityState.MOVING, false, 0, 1);
    actors.tick(tick(10, entity));
    assertThat(actors.scene(entity, 10, 0, 0, 0).yaw()).isCloseTo(0f, within(1e-3f));
    assertThat(actors.scene(entity, 10, 0, 0, 1).yaw()).isCloseTo(180f, within(1e-3f));
  }

  @Test
  void anActorKeepsItsLastHeadingWhenTheBattleTellsNone() {
    Actors3d actors = new Actors3d(Map.of("Giantling", actor()));
    actors.tick(tick(10, giantling(7, 0, EntityState.MOVING, false, 1, 0)));
    EntityFrame still = giantling(7, 0, EntityState.STANDING, false, 0, 0);
    actors.tick(tick(11, still));
    assertThat(actors.scene(still, 11, 0, 0, 0).yaw()).isCloseTo(270f, within(1e-3f));
  }

  @Test
  void aStateRestartsItsClipOnlyWhenTheAsmStateChanges() {
    // A row with IngamePathfindVisible walks while pathfinding.
    Actor3d visible = Actor3d.parse(ACTOR.replace("\"row\":{", "\"row\":{\"ingamePathfindVisible\":true,"));
    Actors3d actors = new Actors3d(Map.of("Giantling", visible));
    actors.tick(tick(10, giantling(7, 0, EntityState.MOVING, false, 0, 1)));
    EntityFrame path = giantling(7, 0, EntityState.INGAME_PATHFIND, false, 0, 1);
    actors.tick(tick(11, path));
    // Both are Walk: the clip runs on from tick 10.
    assertThat(actors.scene(path, 11, 0, 0, 0).frame()).isEqualTo(1);
  }

  @Test
  void onlyATroopOrBuildingWithABakedRowIsAnActor() {
    Actors3d actors = new Actors3d(Map.of("Giantling", actor()));
    // A character the battle shows as a building (the hero Tombstone's tomb) is drawn as its row's.
    EntityFrame building =
        new EntityFrame(
            8, EntityKind.BUILDING, 0, "Giantling", 0, 0, 750, 50, 100, 0, 0, false, false, EntityState.NONE,
            false, false, false, 0, 0, 0, 0, 0, 0, 0, List.of(), false, 3, AttackFrame.NONE,
            EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER,
            List.of(), MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
    assertThat(actors.draws(building)).isTrue();
    EntityFrame projectile =
        new EntityFrame(
            9, EntityKind.PROJECTILE, 0, "Giantling", 0, 0, 750, 50, 100, 0, 0, false, false, EntityState.NONE,
            false, false, false, 0, 0, 0, 0, 0, 0, 0, List.of(), false, 3, AttackFrame.NONE,
            EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER,
            List.of(), MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
    assertThat(actors.draws(projectile)).isFalse();
    assertThat(Actors3d.none().draws(giantling(7, 0, EntityState.MOVING, false, 0, 1))).isFalse();
  }

  @Test
  void theImageHoldsEveryVertexAndTheViewLooksAlongTheCamera() {
    Actor3d actor = actor();
    // reach 1 and height 2 at scale 0.75, and the model node a quarter off the origin.
    assertThat(ActorPainter.halfSide(actor)).isCloseTo((float) Math.sqrt(5) * 0.75f + 0.25f, within(1e-5f));
    float[] view = ActorPainter.view(actor, 2);
    // A point along the camera's forward goes deeper, not across.
    float[] f = actor.cameraForward;
    assertThat(view[0] * f[0] + view[4] * f[1] + view[8] * f[2]).isCloseTo(0f, within(1e-6f));
    assertThat(view[2] * f[0] + view[6] * f[1] + view[10] * f[2]).isCloseTo(0.5f, within(1e-6f));
  }

  @Test
  void meshArraysThatDisagreeAreRefused() {
    assertThatThrownBy(() -> Actor3d.parse(ACTOR.replace("\"uvs\":[0,0, 1,0, 0,1]", "\"uvs\":[0,0]")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void eachPartIsARunOfTheTrianglesWithItsMaterialsTexture() {
    Actor3d actor = actor();
    assertThat(actor.parts)
        .containsExactly(new Actor3d.Part("body", 0, 3, 0), new Actor3d.Part("eye", 3, 3, 1));
    assertThat(actor.textures.get(actor.parts.get(1).texture()))
        .isEqualTo(new Actor3d.Texture("Giantling_1_diffuse.png", false, null));
  }

  /** The eye's material as a vfx_mask2 effect, as the bake writes the hero Wizard's wings. */
  private static final String EFFECT =
      """
      {"file":"Giantling_1_mainTex.png","srgb":false,"material":"wings",
       "effect":{"blend":"%s","cull":"none",
        "keywords":{"colorAsAlpha":false,"distortion":true,"dissolve":true,"mask2Dissolve":%s},
        "uniforms":{"mainTex_UV":[0.9,1,0.15,0.1],"main_speedxy":[0,0],"mainColor":[1,1,1,1],
         "maskTex_UV":[1,1.25,-0.1,0.05],"mask_speedxy_pow_mul":[0,0,1,1],"mask_rgba_selector":[0,0,0,1],
         "distortionTex_UV":[0.6,1,0,0],"dist_speedxy_wmain_wmask":[0.5,0,0.1,0.1],
         "dist_rgba_selector":[0,0,1,0],"dissolveTex_UV":[0.4,1,0,0],"disv_speedxy":[1,0.005],
         "disv_rgba_selector":[0,1,0,0],"disv_amount":[0.435],"disv_edge_hardness":[0.261]},
        "textures":{"mainTex":{"file":"Giantling_1_mainTex.png"},"maskTex":{"file":"Giantling_1_maskTex.png"},
         "distortionTex":{"file":"Giantling_1_distortionTex.png"},
         "dissolveTex":{"file":"Giantling_1_dissolveTex.png"}%s}}}
      """;

  private static Actor3d effectActor(String blend, boolean mask2, String extraTexture) {
    String effect = EFFECT.formatted(blend, mask2, extraTexture).strip();
    return Actor3d.parse(ACTOR.replace("{\"file\":\"Giantling_1_diffuse.png\",\"srgb\":false}", effect));
  }

  @Test
  void anEffectMaterialCarriesItsBlendKeywordsUniformsAndTheTexturesItsVariantSamples() {
    Actor3d actor = effectActor("additive_alpha", true, ",\"maskTex2\":{\"file\":\"Giantling_1_maskTex2.png\"}");
    Actor3d.Effect effect = actor.textures.get(actor.parts.get(1).texture()).effect();
    assertThat(effect.additive()).isTrue();
    assertThat(effect.colorAsAlpha()).isFalse();
    assertThat(effect.distortion() && effect.dissolve() && effect.mask2Dissolve()).isTrue();
    assertThat(effect.uniforms().get("disv_amount")).containsExactly(0.435f);
    assertThat(effect.uniforms().get("mask_rgba_selector")).containsExactly(0f, 0f, 0f, 1f);
    assertThat(effect.textures())
        .containsEntry("maskTex2", "Giantling_1_maskTex2.png")
        .containsEntry("mainTex", "Giantling_1_mainTex.png")
        .hasSize(5);
    assertThat(actor.textures.get(actor.parts.get(0).texture()).effect()).isNull();
    assertThat(effectActor("alpha", false, "").textures.get(1).effect().additive()).isFalse();
  }

  @Test
  void anEffectWithABlendNotDrawnOrTexturesNotItsVariantsIsRefused() {
    assertThatThrownBy(() -> effectActor("screen", false, "")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> effectActor("alpha", true, "")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> effectActor("alpha", false, ",\"maskTex2\":{\"file\":\"m.png\"}"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> Actor3d.parse(effectActorJson().replace("\"disv_amount\":[0.435],", "")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static String effectActorJson() {
    return ACTOR.replace(
        "{\"file\":\"Giantling_1_diffuse.png\",\"srgb\":false}", EFFECT.formatted("alpha", false, "").strip());
  }

  @Test
  void partsThatDoNotTileTheTrianglesAreRefused() {
    assertThatThrownBy(() -> Actor3d.parse(ACTOR.replace("\"first\":3,\"count\":3", "\"first\":3,\"count\":0")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> Actor3d.parse(ACTOR.replace("\"first\":3", "\"first\":2")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aPartNamingNoTextureIsRefused() {
    assertThatThrownBy(() -> Actor3d.parse(ACTOR.replace("\"material\":1}", "\"material\":2}")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aHiddenPartIsNotShownFromItsFirstFrameUpToItsEnd() {
    Actor3d actor = actor();
    Actor3d.State attack = actor.states.get("Attack");
    Actor3d.Part body = actor.parts.get(0);
    Actor3d.Part eye = actor.parts.get(1);
    assertThat(attack.hides()).containsExactly(new Actor3d.Hide("eye", 13, 20));
    assertThat(attack.shows(eye, 12)).isTrue();
    assertThat(attack.shows(eye, 13)).isFalse();
    assertThat(attack.shows(eye, 19)).isFalse();
    assertThat(attack.shows(eye, 20)).isTrue();
    assertThat(attack.shows(body, 15)).isTrue();
    assertThat(actor.states.get("Idle").shows(eye, 1)).isTrue();
  }

  @Test
  void aHideNamingNoPartOrFramesOutsideItsClipIsRefused() {
    assertThatThrownBy(() -> Actor3d.parse(ACTOR.replace("\"part\":\"eye\"", "\"part\":\"weapon\"")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("not one part");
    assertThatThrownBy(() -> Actor3d.parse(ACTOR.replace("\"to\":20", "\"to\":33")))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("outside its clip");
    assertThatThrownBy(() -> Actor3d.parse(ACTOR.replace("\"to\":20", "\"to\":13")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aStateNamingAClipNotBakedIsRefused() {
    assertThatThrownBy(() -> Actor3d.parse(ACTOR.replace("\"clip\":\"c/idle\"", "\"clip\":\"c/none\"")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  /** The attack as a Random state over two clip states, the second listed twice. */
  private static final String RANDOM_ATTACK =
      "\"Attack\":{\"random\":[\"Swing\",\"Stab\",\"Swing\"],\"loop\":false,\"markers\":{},\"hides\":[]},"
          + "\"Swing\":{\"clip\":\"c/attack\",\"loop\":false,\"markers\":{\"action_frame\":13},\"hides\":[]},"
          + "\"Stab\":{\"clip\":\"c/attack\",\"loop\":false,\"markers\":{\"action_frame\":12},\"hides\":[]}";

  /** ACTOR's attack state, as its text block reads once its indentation is stripped. */
  private static final String CLIP_ATTACK =
      "\"Attack\":{\"clip\":\"c/attack\",\"loop\":false,\"markers\":{\"action_frame\":13},\n"
          + "   \"hides\":[{\"part\":\"eye\",\"from\":13,\"to\":20}]}";

  private static Actor3d randomActor() {
    assertThat(ACTOR).contains(CLIP_ATTACK);
    return Actor3d.parse(
        ACTOR.replace(
            CLIP_ATTACK, RANDOM_ATTACK));
  }

  @Test
  void aRandomStateKeepsItsEntriesInOrderWithRepeatsAndNoClip() {
    Actor3d.State attack = randomActor().states.get("Attack");
    assertThat(attack.isRandom()).isTrue();
    assertThat(attack.clip()).isNull();
    assertThat(attack.random()).containsExactly("Swing", "Stab", "Swing");
  }

  @Test
  void aRandomStateDrawingAnythingButABakedClipStateIsRefused() {
    String missing = RANDOM_ATTACK.replace("[\"Swing\",\"Stab\",\"Swing\"]", "[\"Swing\",\"Gone\"]");
    String nested = RANDOM_ATTACK.replace("[\"Swing\",\"Stab\",\"Swing\"]", "[\"Swing\",\"Attack\"]");
    for (String states : List.of(missing, nested)) {
      assertThatThrownBy(
              () ->
                  Actor3d.parse(
                      ACTOR.replace(
                          CLIP_ATTACK,
                          states)))
          .isInstanceOf(IllegalArgumentException.class);
    }
  }

  @Test
  void theClientsDrawGivesTwoEntriesEachHalfAndTheEndsOfThreeAQuarter() {
    int[] two = new int[2];
    int[] three = new int[3];
    for (int bits = 0; bits <= Actors3d.RANDOM_15_BITS; bits++) {
      two[Actors3d.drawIndex(2, bits)]++;
      three[Actors3d.drawIndex(3, bits)]++;
    }
    assertThat(two).containsExactly(16384, 16384);
    assertThat(three[0] + three[1] + three[2]).isEqualTo(32768);
    assertThat(three[0]).isCloseTo(8192, within(2));
    assertThat(three[1]).isCloseTo(16384, within(2));
    assertThat(three[2]).isCloseTo(8192, within(2));
    assertThat(Actors3d.drawIndex(1, Actors3d.RANDOM_15_BITS)).isZero();
  }

  @Test
  void aRandomAttackShowsADrawnEntryAndDrawsAgainOnlyWhenItsFrameGoesBack() {
    Actors3d actors = new Actors3d(Map.of("Giantling", randomActor()));
    String shown = null;
    int lastFrame = -1;
    java.util.Set<String> seen = new java.util.TreeSet<>();
    for (int tick = 10; tick < 500; tick++) {
      EntityFrame attacking = giantling(7, 0, EntityState.ATTACKING, false, 0, 1);
      actors.tick(tick(tick, attacking));
      Scene.Actor actor = actors.scene(attacking, tick, 0, 0, 0);
      assertThat(actor.state()).isIn("Swing", "Stab");
      if (shown != null && !actor.state().equals(shown)) {
        assertThat(actor.frame()).isLessThan(lastFrame);
      }
      shown = actor.state();
      lastFrame = actor.frame();
      seen.add(shown);
    }
    assertThat(seen).containsExactly("Stab", "Swing");
  }

  @Test
  void theSameTicksDrawTheSameEntries() {
    StringBuilder first = new StringBuilder();
    StringBuilder second = new StringBuilder();
    for (StringBuilder out : List.of(first, second)) {
      Actors3d actors = new Actors3d(Map.of("Giantling", randomActor()));
      for (int tick = 10; tick < 300; tick++) {
        EntityFrame attacking = giantling(7, 0, EntityState.ATTACKING, false, 0, 1);
        actors.tick(tick(tick, attacking));
        out.append(actors.scene(attacking, tick, 0, 0, 0).state()).append(',');
      }
    }
    assertThat(first.toString()).isEqualTo(second.toString());
  }

  /** ACTOR's row, as its text block reads once its indentation is stripped. */
  private static final String ROW =
      "\"row\":{\"prefab\":\"p\",\"flyingHeight\":3000,\"hitSpeedMs\":1700,\"loadTimeMs\":900,\"deployTimeMs\":1000}";

  /** ACTOR's remapping. */
  private static final String REMAP = "\"remap\":{\"0\":\"Walk\",\"1\":\"Idle\",\"2\":\"Attack\",\"5\":\"Deploy\"}";

  /**
   * ACTOR with an attack sequence of two steps: step 0 is entry 0, the attack's own slot 2, and step
   * 1 is entry 1, slot 6, {@code Attack2}: the attack clip again, with its action_frame at 7, so its
   * wind-up is shorter than {@code Attack}'s.
   */
  private static Actor3d sequenceActor(String sequence, String attack2Markers) {
    assertThat(ACTOR).contains(ROW).contains(REMAP).contains(CLIP_ATTACK);
    return Actor3d.parse(
        ACTOR.replace(ROW, ROW.replace("}", ",\"attackSequence\":" + sequence + "}"))
            .replace(REMAP, REMAP.replace("}", ",\"6\":\"Attack2\"}"))
            .replace(
                CLIP_ATTACK,
                CLIP_ATTACK
                    + ",\"Attack2\":{\"clip\":\"c/attack\",\"loop\":false,\"markers\":"
                    + attack2Markers
                    + ",\"hides\":[]}"));
  }

  private static Actor3d sequenceActor() {
    return sequenceActor("[0,1]", "{\"action_frame\":7}");
  }

  /** A Giantling whose battle is at a step of its attack sequence. */
  private static EntityFrame giantling(int id, EntityState state, int step) {
    return giantling(id, state, step, 0);
  }

  /** A Giantling as the battle tells it, with its attack timer. */
  private static EntityFrame giantling(int id, EntityState state, int step, int timerMs) {
    return new EntityFrame(
        id, EntityKind.TROOP, 0, "Giantling", 3000, 9000, 750, 50, 100, 0, 0, true, false, state, false, false,
        false, 0, 0, 0, 1, 0, 0, 0, List.of(), false, 3, new AttackFrame(timerMs, 0, 0, 1700, 900, step),
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  /** The battle's timer on a tick of an attack begun on tick 100: the load credited and a step a tick. */
  private static int timerFrom100(int tick) {
    return 900 + (tick - 99) * 50;
  }

  @Test
  void anEntryPicksSlot5PlusItselfFrom1To3AndTheAttacksOwnSlotOtherwise() {
    assertThat(Actor3d.sequenceSlot(0)).isEqualTo(2);
    assertThat(Actor3d.sequenceSlot(1)).isEqualTo(6);
    assertThat(Actor3d.sequenceSlot(2)).isEqualTo(7);
    assertThat(Actor3d.sequenceSlot(3)).isEqualTo(8);
    assertThat(Actor3d.sequenceSlot(4)).isEqualTo(2);
    Actor3d actor = sequenceActor();
    assertThat(actor.attackSequence).containsExactly(0, 1);
    assertThat(actor.sequenceState(0)).isEqualTo("Attack");
    assertThat(actor.sequenceState(1)).isEqualTo("Attack2");
    assertThat(actor().attackSequence).isEmpty();
  }

  @Test
  void aSequenceWithOneEntryOrAStepWithNoClipStateOrAFirstStepWithNoMarkerIsRefused() {
    for (Runnable parse :
        List.<Runnable>of(
            () -> sequenceActor("[1]", "{\"action_frame\":7}"),
            () -> sequenceActor("[0,2]", "{\"action_frame\":7}"),
            () -> sequenceActor("[0,-1]", "{\"action_frame\":7}"),
            () -> sequenceActor("[1,0]", "{}"))) {
      assertThatThrownBy(parse::run).isInstanceOf(IllegalArgumentException.class);
    }
  }

  @Test
  void aLaterStepWithNoReleaseMarkerIsNeverTakenAndTheFirstStepShowsInItsPlace() {
    // The hero Electro Wizard's ability attacks: the client times such a clip with no label, which
    // gives frame 0 within the cycle, so it never switches to the step (docs/findings/3d-more-actors.md).
    Actor3d actor = sequenceActor("[0,1]", "{}");
    assertThat(actor.states.get("Attack2").release()).isZero();
    for (int ticks = 0; ticks <= 40; ticks++) {
      assertThat(Actors3d.switchesStep(actor, null, 1, "attack1", derived(actor, ticks))).isFalse();
    }
    Actors3d actors = new Actors3d(Map.of("Giantling", actor));
    // Step 0 is held from its wind-up; the battle then steps on to 1, which is never taken.
    for (int tick = 100; tick <= 160; tick++) {
      EntityFrame attacking = giantling(7, EntityState.ATTACKING, tick - 100 <= 15 ? 0 : 1, timerFrom100(tick));
      actors.tick(tick(tick, attacking));
      Scene.Actor shown = actors.scene(attacking, tick, 0, 0, 0);
      assertThat(shown.state()).as("tick %d", tick).isEqualTo("Attack");
      assertThat(shown.frame())
          .isEqualTo(Actors3d.frame(actor, actor.states.get("Attack"), "attack1", tick - 100, derived(actor, tick - 100)));
    }
    // An attack begun at that step, none held, draws the first step in its place.
    EntityFrame fresh = giantling(8, EntityState.ATTACKING, 1, timerFrom100(100));
    actors.tick(tick(161, fresh));
    assertThat(actors.scene(fresh, 161, 0, 0, 0).state()).isEqualTo("Attack");
    assertThat(Actors3d.drawnStep(actor, fresh, AttackClips.NO_STEP, 1)).isZero();
    assertThat(Actors3d.drawnStep(actor, fresh, 0, 1)).isZero();
    // A step with its marker is drawn while none is held, as before.
    assertThat(Actors3d.drawnStep(sequenceActor(), fresh, AttackClips.NO_STEP, 1)).isEqualTo(1);
  }

  @Test
  void theBattlesStepShowsOnceItsClipWindsUpAndTheStepBeforeGoesOnUntilThen() {
    Actor3d actor = sequenceActor();
    // Attack2's lead is min(1700, 1066) * 7 / 32 = 233 ms, from 1467 within a cycle: its frame is
    // still 0 at a timer of 900 + 12 * 50 = 1500 and 2 at 1550, 12 ticks into the attack.
    assertThat(Actors3d.switchesStep(actor, null, 1, "attack1", derived(actor, 11))).isFalse();
    assertThat(Actors3d.switchesStep(actor, null, 1, "attack1", derived(actor, 12))).isTrue();
    Actors3d actors = new Actors3d(Map.of("Giantling", actor));
    // Step 0 is taken at its wind-up and hits at 1700, 15 ticks in; the battle then steps on to 1,
    // whose clip winds up in the next cycle from a timer of 1700 + 1467, 46 ticks in (3250).
    for (int tick = 100; tick <= 150; tick++) {
      EntityFrame attacking = giantling(7, EntityState.ATTACKING, tick - 100 <= 15 ? 0 : 1, timerFrom100(tick));
      actors.tick(tick(tick, attacking));
      Scene.Actor shown = actors.scene(attacking, tick, 0, 0, 0);
      if (tick - 100 < 46) {
        assertThat(shown.state()).as("tick %d", tick).isEqualTo("Attack");
        assertThat(shown.frame())
            .isEqualTo(Actors3d.frame(actor, actor.states.get("Attack"), "attack1", tick - 100, derived(actor, tick - 100)));
      } else {
        assertThat(shown.state()).as("tick %d", tick).isEqualTo("Attack2");
      }
    }
  }

  @Test
  void theStepShownIsLetGoOutsideAnAttackAndKeptForAStepNotInTheSequence() {
    Actors3d actors = new Actors3d(Map.of("Giantling", sequenceActor()));
    for (int tick = 100; tick <= 120; tick++) {
      actors.tick(tick(tick, giantling(7, EntityState.ATTACKING, 1, timerFrom100(tick))));
    }
    // Within the attack, a step past the sequence or none keeps the step shown.
    for (int step : new int[] {AttackFrame.NO_SEQUENCE_STEP, 2}) {
      EntityFrame attacking = giantling(7, EntityState.ATTACKING, step);
      actors.tick(tick(121, attacking));
      assertThat(actors.scene(attacking, 121, 0, 0, 0).state()).isEqualTo("Attack2");
    }
    // Walking lets go of it: the next attack shows the battle's step from its start, its wind-up
    // not yet begun (the client reads no step there; docs/findings/3d-more-actors.md).
    EntityFrame walking = giantling(7, EntityState.MOVING, 1);
    actors.tick(tick(122, walking));
    assertThat(actors.scene(walking, 122, 0, 0, 0).state()).isEqualTo("Walk");
    EntityFrame attacking = giantling(7, EntityState.ATTACKING, 0);
    actors.tick(tick(123, attacking));
    assertThat(actors.scene(attacking, 123, 0, 0, 0).state()).isEqualTo("Attack");
    // With no step held and none from the battle, the first step's.
    EntityFrame none = giantling(8, EntityState.ATTACKING, AttackFrame.NO_SEQUENCE_STEP);
    actors.tick(tick(124, none));
    assertThat(actors.scene(none, 124, 0, 0, 0).state()).isEqualTo("Attack");
  }

  @Test
  void anActorNotDrawnByASequenceShowsItsAttackWhateverTheStep() {
    Actors3d actors = new Actors3d(Map.of("Giantling", actor()));
    for (int tick = 100; tick <= 130; tick++) {
      EntityFrame attacking = giantling(7, EntityState.ATTACKING, 1);
      actors.tick(tick(tick, attacking));
      assertThat(actors.scene(attacking, tick, 0, 0, 0).state()).isEqualTo("Attack");
    }
  }
  /** ACTOR's eye hide as one held from frame 13, as an event with no end frame bakes. */
  private static final String HELD = "{\"part\":\"eye\",\"from\":13,\"to\":32,\"held\":true}";

  private static Actor3d heldActor() {
    assertThat(ACTOR).contains(CLIP_ATTACK);
    return Actor3d.parse(ACTOR.replace(CLIP_ATTACK, CLIP_ATTACK.replace("{\"part\":\"eye\",\"from\":13,\"to\":20}", HELD)));
  }

  @Test
  void aHeldHideIsReadAndMustRunToItsClipsEnd() {
    Actor3d actor = heldActor();
    assertThat(actor.states.get("Attack").hides()).containsExactly(new Actor3d.Hide("eye", 13, 32, true));
    assertThat(actor.holds()).isTrue();
    assertThat(actor().holds()).isFalse();
    assertThatThrownBy(() -> Actor3d.parse(ACTOR.replace(CLIP_ATTACK, CLIP_ATTACK.replace("\"to\":20}", "\"to\":20,\"held\":true}"))))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("clip's end");
    // Whether the client keeps a hide from one draw of a Random to the next is not read.
    String swingHeld =
        RANDOM_ATTACK.replace(
            "\"action_frame\":13},\"hides\":[]", "\"action_frame\":13},\"hides\":[" + HELD + "]");
    assertThat(swingHeld).isNotEqualTo(RANDOM_ATTACK);
    assertThatThrownBy(() -> Actor3d.parse(ACTOR.replace(CLIP_ATTACK, swingHeld)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("holds a hide");
  }

  @Test
  void aHeldHideKeepsItsPartHiddenThroughTheStatesNextEntriesUntilAnotherStateShows() {
    Actor3d actor = heldActor();
    Actor3d.Part eye = actor.parts.get(1);
    Actors3d actors = new Actors3d(Map.of("Giantling", actor));
    boolean reached = false;
    boolean heldIntoTheNextHit = false;
    // Three hits of one attack (1700 ms each from a timer of 900): the clip's frame goes back to 0
    // at each hit's next wind-up, and the state is entered again, which keeps the hide.
    for (int tick = 100; tick <= 200; tick++) {
      EntityFrame attacking = giantling(7, EntityState.ATTACKING, 0, timerFrom100(tick));
      actors.tick(tick(tick, attacking));
      Scene.Actor shown = actors.scene(attacking, tick, 0, 0, 0);
      assertThat(shown.state()).isEqualTo("Attack");
      reached |= shown.frame() >= 13;
      assertThat(shown.shows(actor.states.get("Attack"), eye)).as("tick %d", tick).isEqualTo(!reached);
      heldIntoTheNextHit |= reached && shown.frame() < 13;
    }
    assertThat(heldIntoTheNextHit).isTrue();
    // Another state shows it again, and the next attack shows it until its frame 13 again.
    EntityFrame walking = giantling(7, EntityState.MOVING, 0);
    actors.tick(tick(201, walking));
    assertThat(actors.scene(walking, 201, 0, 0, 0).held()).isEmpty();
    EntityFrame attacking = giantling(7, EntityState.ATTACKING, 0, 900);
    actors.tick(tick(202, attacking));
    Scene.Actor shown = actors.scene(attacking, 202, 0, 0, 0);
    assertThat(shown.frame()).isLessThan(13);
    assertThat(shown.held()).isEmpty();
    assertThat(shown.shows(actor.states.get("Attack"), eye)).isTrue();
  }

  @Test
  void aHeldHideIsShownAgainWhenTheSequenceShowsItsOtherStep() {
    assertThat(ACTOR).contains(CLIP_ATTACK);
    Actor3d actor =
        Actor3d.parse(
            ACTOR.replace(ROW, ROW.replace("}", ",\"attackSequence\":[0,1]}"))
                .replace(REMAP, REMAP.replace("}", ",\"6\":\"Attack2\"}"))
                .replace(
                    CLIP_ATTACK,
                    CLIP_ATTACK.replace("{\"part\":\"eye\",\"from\":13,\"to\":20}", HELD)
                        + ",\"Attack2\":{\"clip\":\"c/attack\",\"loop\":false,\"markers\":{\"action_frame\":7},\"hides\":["
                        + HELD
                        + "]}"));
    Actors3d actors = new Actors3d(Map.of("Giantling", actor));
    // As theBattlesStepShowsOnceItsClipWindsUpAndTheStepBeforeGoesOnUntilThen: Attack until 46
    // ticks in, then Attack2, which the client's player is set to, showing every hide again.
    for (int tick = 100; tick <= 150; tick++) {
      EntityFrame attacking = giantling(7, EntityState.ATTACKING, tick - 100 <= 15 ? 0 : 1, timerFrom100(tick));
      actors.tick(tick(tick, attacking));
      Scene.Actor shown = actors.scene(attacking, tick, 0, 0, 0);
      if (tick == 145) {
        assertThat(shown.state()).isEqualTo("Attack");
        assertThat(shown.held()).containsExactly("eye");
      }
      if (tick == 146) {
        assertThat(shown.state()).isEqualTo("Attack2");
        assertThat(shown.frame()).isLessThan(13);
        assertThat(shown.held()).isEmpty();
      }
    }
  }

  /** Scene.Actor's components, whose default text a scene with no held part must keep. */
  private record Actor(
      int id, int side, String name, String state, String clip, int frame, float yaw, float x, float y, int lift, float alpha) {}

  @Test
  void anActorsTextNamesItsHeldPartsOnlyWhereThereAreAny() {
    Scene.Actor none = new Scene.Actor(7, 1, "Giantling", "Attack", "c/attack", 12, 33.5f, 1.25f, -2f, 0, 0.5f, List.of());
    assertThat(none.toString())
        .isEqualTo(new Actor(7, 1, "Giantling", "Attack", "c/attack", 12, 33.5f, 1.25f, -2f, 0, 0.5f).toString());
    Scene.Actor held = new Scene.Actor(7, 1, "Giantling", "Attack", "c/attack", 12, 33.5f, 1.25f, -2f, 0, 0.5f, List.of("eye"));
    assertThat(held.toString()).isEqualTo(none.toString().replace("]", ", held=[eye]]"));
  }

  /** ACTOR's idle state, as its text block reads once its indentation is stripped. */
  private static final String CLIP_IDLE = "\"Idle\":{\"clip\":\"c/idle\",\"loop\":false,\"markers\":{},\"hides\":[]}";

  /**
   * ACTOR as the hero Knight's ASM has it: its idle and attack are {@code Selector}s on {@code
   * EquipState}, the idle entering a clip state for 0 and another for 1, the attack a Random for 0
   * and a clip state for 1; the row has a shield when {@code shield} is set.
   */
  private static String selectorActor(boolean shield) {
    assertThat(ACTOR).contains(ROW).contains(CLIP_IDLE).contains(CLIP_ATTACK);
    return ACTOR.replace(ROW, shield ? ROW.replace("}", ",\"equipShield\":true}") : ROW)
        .replace(
            CLIP_IDLE,
            "\"Idle\":{\"selector\":[{\"value\":0,\"state\":\"IdleBasic\"},{\"value\":1,\"state\":\"Idle_shield\"}],"
                + "\"loop\":true,\"markers\":{},\"hides\":[]},"
                + "\"IdleBasic\":{\"clip\":\"c/idle\",\"loop\":true,\"markers\":{},\"hides\":[]},"
                + "\"Idle_shield\":{\"clip\":\"c/walk\",\"loop\":true,\"markers\":{},\"hides\":[]}")
        .replace(
            CLIP_ATTACK,
            "\"Attack\":{\"selector\":[{\"value\":0,\"state\":\"AttackBasic\"},{\"value\":1,\"state\":\"Swing\"}],"
                + "\"loop\":false,\"markers\":{},\"hides\":[]},"
                + "\"AttackBasic\":{\"random\":[\"Swing\",\"Stab\"],\"loop\":false,\"markers\":{},\"hides\":[]},"
                + "\"Swing\":{\"clip\":\"c/attack\",\"loop\":false,\"markers\":{\"action_frame\":13},\"hides\":[]},"
                + "\"Stab\":{\"clip\":\"c/attack\",\"loop\":false,\"markers\":{\"action_frame\":12},\"hides\":[]}");
  }

  /** A Giantling standing or attacking, with a shield of {@code shield} hit points left. */
  private static EntityFrame shielded(EntityState state, int shield) {
    return new EntityFrame(
        7, EntityKind.TROOP, 0, "Giantling", 3000, 9000, 750, 50, 100, shield, 200, true, false, state,
        false, false, false, 0, 0, 0, 1, 0, 0, 0, List.of(), false, 3, AttackFrame.NONE,
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  @Test
  void aSelectorKeepsEachSwitchValueAndTheStateItEnters() {
    Actor3d actor = Actor3d.parse(selectorActor(true));
    Actor3d.State idle = actor.states.get("Idle");
    assertThat(actor.equipShield).isTrue();
    assertThat(Actor3d.parse(selectorActor(false)).equipShield).isFalse();
    assertThat(actor().equipShield).isFalse();
    assertThat(idle.isSelector()).isTrue();
    assertThat(idle.clip()).isNull();
    assertThat(idle.selector())
        .containsExactly(new Actor3d.Switch(0, "IdleBasic"), new Actor3d.Switch(1, "Idle_shield"));
    assertThat(idle.entered(0)).isEqualTo("IdleBasic");
    assertThat(idle.entered(1)).isEqualTo("Idle_shield");
    // No entry for the value: the first.
    assertThat(idle.entered(2)).isEqualTo("IdleBasic");
    assertThat(actor.states.get("IdleBasic").entered(1)).isEqualTo("IdleBasic");
  }

  @Test
  void aSelectorEnteringAMissingStateOrAnotherSelectorIsRefused() {
    String json = selectorActor(true);
    for (String wrong :
        List.of(
            json.replace("{\"value\":1,\"state\":\"Idle_shield\"}", "{\"value\":1,\"state\":\"Gone\"}"),
            json.replace("{\"value\":1,\"state\":\"Idle_shield\"}", "{\"value\":1,\"state\":\"Attack\"}"),
            json.replace("[\"Swing\",\"Stab\"]", "[\"Swing\",\"Attack\"]"),
            json.replace("\"selector\":[{\"value\":0,\"state\":\"IdleBasic\"},{\"value\":1,\"state\":\"Idle_shield\"}]", "\"selector\":[]"))) {
      assertThat(wrong).isNotEqualTo(json);
      assertThatThrownBy(() -> Actor3d.parse(wrong)).isInstanceOf(IllegalArgumentException.class);
    }
  }

  @Test
  void aRowWithAShieldShowsTheShieldEntryWhileItsShieldIsUp() {
    Actor3d actor = Actor3d.parse(selectorActor(true));
    assertThat(Actors3d.equipState(actor, shielded(EntityState.STANDING, 200))).isEqualTo(1);
    assertThat(Actors3d.equipState(actor, shielded(EntityState.STANDING, 0))).isZero();
    assertThat(Actors3d.entered(actor, "Idle", shielded(EntityState.STANDING, 1))).isEqualTo("Idle_shield");
    assertThat(Actors3d.entered(actor, "Idle", shielded(EntityState.STANDING, 0))).isEqualTo("IdleBasic");
    assertThat(Actors3d.entered(actor, "Attack", shielded(EntityState.ATTACKING, 5))).isEqualTo("Swing");
    assertThat(Actors3d.entered(actor, "Attack", shielded(EntityState.ATTACKING, 0))).isEqualTo("AttackBasic");
    // A row with no shield has no second ASM: its EquipState stays 0, whatever the battle tells.
    Actor3d unshielded = Actor3d.parse(selectorActor(false));
    assertThat(Actors3d.equipState(unshielded, shielded(EntityState.STANDING, 200))).isZero();
    assertThat(Actors3d.entered(unshielded, "Idle", shielded(EntityState.STANDING, 200))).isEqualTo("IdleBasic");
  }

  @Test
  void theShieldBreakingEntersTheOtherEntryAfresh() {
    Actors3d actors = new Actors3d(Map.of("Giantling", Actor3d.parse(selectorActor(true))));
    for (int tick = 10; tick < 20; tick++) {
      actors.tick(tick(tick, shielded(EntityState.STANDING, 200)));
    }
    Scene.Actor before = actors.scene(shielded(EntityState.STANDING, 200), 19, 0, 0, 0);
    assertThat(before.state()).isEqualTo("Idle_shield");
    assertThat(before.frame()).isGreaterThan(0);
    actors.tick(tick(20, shielded(EntityState.STANDING, 0)));
    Scene.Actor after = actors.scene(shielded(EntityState.STANDING, 0), 20, 0, 0, 0);
    assertThat(after.state()).isEqualTo("IdleBasic");
    assertThat(after.frame()).isZero();
  }

  @Test
  void anAttackWithoutItsShieldDrawsFromItsRandomAndWithItShowsTheShieldClip() {
    Actors3d actors = new Actors3d(Map.of("Giantling", Actor3d.parse(selectorActor(true))));
    java.util.Set<String> bare = new java.util.TreeSet<>();
    for (int tick = 10; tick < 400; tick++) {
      EntityFrame attacking = shielded(EntityState.ATTACKING, tick < 200 ? 200 : 0);
      actors.tick(tick(tick, attacking));
      String state = actors.scene(attacking, tick, 0, 0, 0).state();
      if (tick < 200) {
        assertThat(state).isEqualTo("Swing");
      } else {
        bare.add(state);
      }
    }
    assertThat(bare).containsExactly("Stab", "Swing");
  }

  /** The PropState parameter as the bake writes it on a Selector on PropState. */
  private static final String PROP = "\"parameter\":{\"name\":\"PropState\",\"default\":%d}";

  /**
   * ACTOR as the hero Barbarian Barrel's and the evolved Angry Barbarians' ASMs have it: its idle is
   * a looping {@code Selector} on {@code PropState} whose entries do not loop, 1 listed first, and
   * its attack a {@code Selector} on {@code PropState} that is step 0 of an attack sequence, beside
   * {@code Attack2}.
   */
  private static String propActor(int defaultValue, String attackProp) {
    assertThat(ACTOR).contains(ROW).contains(REMAP).contains(CLIP_IDLE).contains(CLIP_ATTACK);
    String prop = PROP.formatted(defaultValue);
    return ACTOR.replace(ROW, ROW.replace("}", ",\"attackSequence\":[0,1]}"))
        .replace(REMAP, REMAP.replace("}", ",\"6\":\"Attack2\"}"))
        .replace(
            CLIP_IDLE,
            "\"Idle\":{\"selector\":[{\"value\":1,\"state\":\"Idle_Prop\"},{\"value\":0,\"state\":\"Idle_Origin\"}],"
                + prop
                + ",\"loop\":true,\"markers\":{},\"hides\":[]},"
                + "\"Idle_Origin\":{\"clip\":\"c/attack\",\"loop\":false,\"markers\":{},\"hides\":[]},"
                + "\"Idle_Prop\":{\"clip\":\"c/attack\",\"loop\":false,\"markers\":{},\"hides\":[]}")
        .replace(
            CLIP_ATTACK,
            "\"Attack\":{\"selector\":[{\"value\":0,\"state\":\"Attack_Origin\"},{\"value\":1,\"state\":\"Attack_Prop\"}],"
                + prop
                + ",\"loop\":true,\"markers\":{},\"hides\":[]},"
                + "\"Attack_Origin\":{\"clip\":\"c/attack\",\"loop\":false,\"markers\":{\"action_frame\":13},\"hides\":[]},"
                + "\"Attack_Prop\":{\"clip\":\"c/attack\",\"loop\":false,\"markers\":"
                + attackProp
                + ",\"hides\":[]},"
                + "\"Attack2\":{\"clip\":\"c/attack\",\"loop\":false,\"markers\":{\"action_frame\":7},\"hides\":[]}");
  }

  private static Actor3d propActor() {
    return Actor3d.parse(propActor(0, "{\"action_frame\":10}"));
  }

  /** A Giantling in a state, with the animation parameters the battle told. */
  private static EntityFrame propped(EntityState state, AnimationParameterFrame... told) {
    return propped(state, AttackFrame.NONE, told);
  }

  private static EntityFrame propped(EntityState state, AttackFrame attack, AnimationParameterFrame... told) {
    return new EntityFrame(
        7, EntityKind.TROOP, 0, "Giantling", 3000, 9000, 750, 50, 100, 0, 0, true, false, state, false, false,
        false, 0, 0, 0, 1, 0, 0, 0, List.of(), false, 3, attack, EntityFrame.NO_CHARGE, false,
        ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(told), MakerFrame.NONE, false, 0,
        DashTimerFrame.NONE);
  }

  private static AnimationParameterFrame prop(int value) {
    return new AnimationParameterFrame("PropState", value);
  }

  @Test
  void aSelectorOnPropStateKeepsItsParameterAndOneWithoutIsOnEquipState() {
    Actor3d actor = propActor();
    assertThat(actor.states.get("Idle").parameter()).isEqualTo(new Actor3d.Parameter("PropState", 0));
    assertThat(Actor3d.parse(selectorActor(true)).states.get("Idle").parameter())
        .isEqualTo(Actor3d.Parameter.EQUIP_STATE);
    assertThat(actor.states.get("Idle_Origin").parameter()).isNull();
    // MountState, which the client's mount code sets, is not drawn.
    String mount = propActor(0, "{\"action_frame\":10}").replace("\"PropState\"", "\"MountState\"");
    assertThatThrownBy(() -> Actor3d.parse(mount)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aSelectorOnPropStateEntersTheEntryForTheValueTheBattleSetElseTheDefault() {
    Actor3d actor = propActor();
    // Not set yet: the remapping's DefaultValue, 0, whose entry is listed second.
    assertThat(Actors3d.parameterValue(actor, actor.states.get("Idle").parameter(), propped(EntityState.STANDING)))
        .isZero();
    assertThat(Actors3d.entered(actor, "Idle", propped(EntityState.STANDING))).isEqualTo("Idle_Origin");
    assertThat(Actors3d.entered(actor, "Idle", propped(EntityState.STANDING, prop(1)))).isEqualTo("Idle_Prop");
    assertThat(Actors3d.entered(actor, "Idle", propped(EntityState.STANDING, prop(0)))).isEqualTo("Idle_Origin");
    // No entry for the value: the first.
    assertThat(Actors3d.entered(actor, "Idle", propped(EntityState.STANDING, prop(3)))).isEqualTo("Idle_Prop");
    // Another parameter's value is not PropState's.
    assertThat(
            Actors3d.entered(
                actor, "Idle", propped(EntityState.STANDING, new AnimationParameterFrame("Other", 1))))
        .isEqualTo("Idle_Origin");
    Actor3d defaulted = Actor3d.parse(propActor(1, "{\"action_frame\":10}"));
    assertThat(Actors3d.entered(defaulted, "Idle", propped(EntityState.STANDING))).isEqualTo("Idle_Prop");
    // The shield does not move PropState.
    assertThat(Actors3d.entered(actor, "Idle", shielded(EntityState.STANDING, 200))).isEqualTo("Idle_Origin");
  }

  @Test
  void aChangeOfPropStateCarriesTheEntrysFrameIntoTheNext() {
    Actors3d actors = new Actors3d(Map.of("Giantling", propActor()));
    for (int tick = 10; tick < 20; tick++) {
      actors.tick(tick(tick, propped(EntityState.STANDING, prop(1))));
    }
    // 10 ticks in, 15 frames at 30 fps; the Selector's update sets the new entry's clip there.
    actors.tick(tick(20, propped(EntityState.STANDING, prop(0))));
    Scene.Actor changed = actors.scene(propped(EntityState.STANDING, prop(0)), 20, 0, 0, 0);
    assertThat(changed.state()).isEqualTo("Idle_Origin");
    assertThat(changed.frame()).isEqualTo(15);
    actors.tick(tick(21, propped(EntityState.STANDING, prop(0))));
    assertThat(actors.scene(propped(EntityState.STANDING, prop(0)), 21, 0, 0, 0).frame()).isEqualTo(16);
    // Another state, then the Selector again: entered afresh.
    actors.tick(tick(22, propped(EntityState.MOVING, prop(0))));
    actors.tick(tick(23, propped(EntityState.STANDING, prop(1))));
    Scene.Actor again = actors.scene(propped(EntityState.STANDING, prop(1)), 23, 0, 0, 0);
    assertThat(again.state()).isEqualTo("Idle_Prop");
    assertThat(again.frame()).isZero();
  }

  @Test
  void anEntryThatDoesNotLoopLoopsUnderASelectorWithLoop() {
    Actor3d actor = propActor();
    Actor3d.State origin = actor.states.get("Idle_Origin");
    assertThat(Actors3d.loops(actor, "Idle", origin)).isTrue();
    assertThat(Actors3d.loops(actor, null, origin)).isFalse();
    // Not an entry of that Selector.
    assertThat(Actors3d.loops(actor, "Attack", origin)).isFalse();
    // 25 ticks are 37 frames: past the 32 frame clip's end it is entered again, as a loop wraps.
    assertThat(Actors3d.frame(actor, origin, new Actors3d.Entered("Idle", 0), "idle1", 25, derived(actor, 25)))
        .isEqualTo(37 % 31);
    assertThat(Actors3d.frame(actor, origin, "idle1", 25, derived(actor, 25))).isEqualTo(31);
  }

  @Test
  void anAttackSequenceStepThatIsASelectorIsTimedByTheEntryItsValueEnters() {
    Actor3d actor = propActor();
    assertThat(actor.attackSequence).containsExactly(0, 1);
    EntityFrame prop = propped(EntityState.ATTACKING, prop(1));
    EntityFrame origin = propped(EntityState.ATTACKING, prop(0));
    assertThat(Actors3d.shownState(actor, prop, "Attack", "attack1", 0)).isEqualTo("Attack_Prop");
    assertThat(Actors3d.shownState(actor, origin, "Attack", "attack1", 0)).isEqualTo("Attack_Origin");
    assertThat(Actors3d.shownState(actor, origin, "Attack", "attack1", 1)).isEqualTo("Attack2");
    // Attack_Prop releases at 10, Attack_Origin at 13: Attack_Prop's wind-up starts later in the
    // cycle, min(1700, 1066) * 10 / 32 = 333 ms before the hit, against 433 for Attack_Origin: at
    // 1320 Attack_Origin shows frame 1 and Attack_Prop still 0.
    AttackTime at = new AttackTime(1320, 1700);
    assertThat(Actors3d.switchesStep(actor, origin, 0, "attack1", at)).isTrue();
    assertThat(Actors3d.switchesStep(actor, prop, 0, "attack1", at)).isFalse();
    for (String untimed : List.of("{}", "{\"action_frame2\":4}")) {
      assertThatThrownBy(() -> Actor3d.parse(propActor(0, untimed))).isInstanceOf(IllegalArgumentException.class);
    }
  }

  /**
   * The Giantling, its model node left at the origin, hanging a rider on its bone: a one-joint
   * triangle with an idle and a walk, and, when asked, an attack (docs/findings/3d-more-actors.md,
   * "Mount points").
   */
  private static String riderActor(boolean riderAttacks, String carrierPrefab) {
    String attack =
        riderAttacks ? ",\"Attack\":{\"clip\":\"r/idle\",\"loop\":false,\"markers\":{},\"hides\":[]}" : "";
    String rider =
        """
        "riders":[{"bone":"bone","node":1,"boneReach":1.5,"rider":"r",
         "prefab":{"pos":[0,0,0],"scl":[2,2,2]},
         "nodes":[{"name":"root","parent":-1,"t":[0,0,0],"r":[0,0,0,1],"s":[1,1,1]}],
         "joints":[0],
         "inverseBind":[1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1],
         "mesh":{"positions":[1,0,0, 0,1,0, 0,0,1],"normals":[1,0,0, 1,0,0, 1,0,0],
          "uvs":[0,0, 1,0, 0,1],"joints":[0,0,0,0, 0,0,0,0, 0,0,0,0],
          "weights":[1,0,0,0, 1,0,0,0, 1,0,0,0],"indices":[0,1,2],
          "parts":[{"name":"rhino","first":0,"count":3,"material":0}]},
         "clips":{"r/idle":{"fps":30,"frames":3,"nodes":[]},"r/walk":{"fps":30,"frames":5,"nodes":[]}},
         "asm":{"default":"Idle","states":{
          "Idle":{"clip":"r/idle","loop":false,"markers":{},"hides":[]},
          "Walk":{"clip":"r/walk","loop":true,"markers":{},"hides":[]}%s}},
         "bounds":{"reach":0.5,"low":0,"high":1},
         "textures":[{"file":"Giantling_rider0_0_diffuse.png","srgb":true}]}],
        """
            .formatted(attack);
    return ACTOR
        .replace("\"prefab\":{\"pos\":[0,0.25,0],\"scl\":[0.75,0.75,0.75]}", carrierPrefab)
        .replace("\"textures\":[{\"file\":\"Giantling_0", rider + "\"textures\":[{\"file\":\"Giantling_0");
  }

  private static final String AT_THE_ORIGIN = "\"prefab\":{\"pos\":[0,0,0],\"scl\":[1,1,1]}";

  @Test
  void aRiderHangsAtItsBoneSeenAndLitAsItsCarrier() {
    Actor3d actor = Actor3d.parse(riderActor(false, AT_THE_ORIGIN));
    assertThat(actor.riders).hasSize(1);
    Actor3d.Rider rider = actor.riders.get(0);
    assertThat(rider.bone()).isEqualTo("bone");
    assertThat(rider.node()).isEqualTo(1);
    assertThat(rider.actor().name).isEqualTo("Giantling/rider0");
    assertThat(rider.actor().cameraForward).isSameAs(actor.cameraForward);
    assertThat(rider.actor().ambient).isSameAs(actor.ambient);
    assertThat(rider.actor().remap).isEmpty();
    // Every other actor has none.
    assertThat(actor().riders).isEmpty();
  }

  @Test
  void aRiderAtANodeThatIsNotItsBoneIsRefused() {
    assertThatThrownBy(() -> Actor3d.parse(riderActor(false, AT_THE_ORIGIN).replace("\"node\":1,", "\"node\":2,")))
        .isInstanceOf(IllegalArgumentException.class);
    // A carrier whose model node is placed and scaled hangs its rider: the client's bone matrices
    // hold the model node (docs/findings/3d-more-actors.md, "Mount points").
    assertThat(Actor3d.parse(riderActor(false, PLACED)).riders).hasSize(1);
  }

  private static final String PLACED = "\"prefab\":{\"pos\":[0,0.25,0],\"scl\":[1.1,1.1,1.1]}";

  @Test
  void aRiderOnAPlacedCarrierHangsWhereTheCarriersModelNodeTakesItsBone() {
    // The bone a quarter turn about z, scaled by 3, at (1, 2, 3) in the carrier's model; the
    // carrier's model node scales it by 1.1 and moves it 0.25 along y: (1.1, 2.45, 3.3), turned as
    // before, the scale left out.
    float[] bone = Pose3d.trs(new float[] {1, 2, 3}, 0, new float[] {0, 0, QUARTER, QUARTER}, 0, new float[] {3, 3, 3}, 0);
    Actor3d carrier = Actor3d.parse(riderActor(false, PLACED));
    assertThat(Pose3d.mount(carrier, bone))
        .containsExactly(new float[] {0, 1, 0, 0, -1, 0, 0, 0, 0, 0, 1, 0, 1.1f, 2.45f, 3.3f, 1}, within(1e-5f));
    // A carrier at the origin places the bone as it is.
    assertThat(Pose3d.mount(Actor3d.parse(riderActor(false, AT_THE_ORIGIN)), bone)).containsExactly(Pose3d.mount(bone), within(1e-6f));
  }

  @Test
  void anAlphaBlendedUberPbrMaterialCarriesItsCullModeAndOpaqueOnesCullBackFaces() {
    Actor3d actor =
        Actor3d.parse(
            riderActor(false, PLACED)
                .replace(
                    "\"Giantling_rider0_0_diffuse.png\",\"srgb\":true}",
                    "\"Giantling_rider0_0_diffuse.png\",\"srgb\":true,\"blend\":\"alpha\",\"cull\":\"back\"}"));
    Actor3d.Texture mask = actor.riders.get(0).actor().textures.get(0);
    assertThat(mask.alpha()).isTrue();
    assertThat(mask.cull()).isEqualTo("back");
    assertThat(actor.textures.get(0).alpha()).isFalse();
    // An opaque part culls back faces: the client's pass starts so and nothing changes it.
    assertThat(actor.textures.get(0).cull()).isEqualTo("back");
    for (String odd :
        List.of(
            "\"blend\":\"additive_alpha\",\"cull\":\"back\"",
            "\"blend\":\"alpha\"",
            "\"cull\":\"front\"",
            "\"blend\":\"alpha\",\"cull\":\"sideways\"")) {
      assertThatThrownBy(
              () ->
                  Actor3d.parse(
                      riderActor(false, AT_THE_ORIGIN)
                          .replace(
                              "\"Giantling_rider0_0_diffuse.png\",\"srgb\":true}",
                              "\"Giantling_rider0_0_diffuse.png\",\"srgb\":true," + odd + "}")))
          .isInstanceOf(IllegalArgumentException.class);
    }
  }

  @Test
  void aRiderIsPlacedByItsBonesTranslationAndRotationWithoutItsScale() {
    // The bone a quarter turn about z, scaled by 3, at (1, 2, 3).
    float[] bone = Pose3d.trs(new float[] {1, 2, 3}, 0, new float[] {0, 0, QUARTER, QUARTER}, 0, new float[] {3, 3, 3}, 0);
    float[] place = Pose3d.mount(bone);
    assertThat(place)
        .containsExactly(new float[] {0, 1, 0, 0, -1, 0, 0, 0, 0, 0, 1, 0, 1, 2, 3, 1}, within(1e-6f));
    Actor3d rider = Actor3d.parse(riderActor(false, AT_THE_ORIGIN)).riders.get(0).actor();
    float[] positions = new float[9];
    float[] normals = new float[9];
    Pose3d.skin(rider, Pose3d.world(rider, null, 0), place, 0, positions, normals);
    // (1, 0, 0), scaled by the rider's model node to (2, 0, 0), turned to (0, 2, 0), then moved.
    assertThat(new float[] {positions[0], positions[1], positions[2]}).containsExactly(new float[] {1, 4, 3}, within(1e-5f));
    assertThat(new float[] {normals[0], normals[1], normals[2]}).containsExactly(new float[] {0, 1, 0}, within(1e-5f));
  }

  @Test
  void theImageHoldsTheRiderWhereverItsBoneGoes() {
    Actor3d actor = Actor3d.parse(riderActor(false, AT_THE_ORIGIN));
    // The carrier alone: sqrt(1 + 4). The rider: 1.5 from the bone, then sqrt(0.25 + 1) at scale 2.
    float rider = 1.5f + (float) Math.sqrt(1.25) * 2;
    assertThat(ActorPainter.halfSide(actor)).isCloseTo(Math.max((float) Math.sqrt(5), rider), within(1e-5f));
  }

  @Test
  void aRiderShowsTheStateItsCarrierGivesAndKeepsItsOwnWhenItHasNone() {
    Actors3d actors = new Actors3d(Map.of("Giantling", Actor3d.parse(riderActor(false, AT_THE_ORIGIN))));
    ForcedAnimationFrame none = ForcedAnimationFrame.NONE;
    EntityFrame walking = giantling(1, EntityState.MOVING, none);
    EntityFrame attacking = giantling(1, EntityState.ATTACKING, none);
    actors.tick(tick(10, walking));
    actors.tick(tick(11, walking));
    actors.tick(tick(12, walking));
    // Walk since tick 10, on its own clock: two ticks are 3 frames of a 5 frame loop.
    assertThat(actors.scene(walking, 12, 0, 0, 0).riders()).containsExactly(new Scene.RiderPose("Walk", "r/walk", 3));
    actors.tick(tick(13, attacking));
    // The rider has no Attack: it keeps its Walk from tick 10, 4 frames on, wrapped at the loop.
    Scene.Actor shown = actors.scene(attacking, 13, 0, 0, 0);
    assertThat(shown.state()).isEqualTo("Attack");
    assertThat(shown.riders()).containsExactly(new Scene.RiderPose("Walk", "r/walk", 0));
    actors.tick(tick(14, walking));
    // Walk given again: entered afresh.
    assertThat(actors.scene(walking, 14, 0, 0, 0).riders()).containsExactly(new Scene.RiderPose("Walk", "r/walk", 0));
    assertThat(shown.toString()).endsWith(", riders=[RiderPose[state=Walk, clip=r/walk, frame=0]]]");
    assertThat(actors.scene(walking, 14, 0, 0, 0).toString()).contains("riders=");
  }

  @Test
  void aRiderInTheGivenAttackTakesItsCarriersFrame() {
    Actors3d actors = new Actors3d(Map.of("Giantling", Actor3d.parse(riderActor(true, AT_THE_ORIGIN))));
    EntityFrame attacking = giantling(1, EntityState.ATTACKING, ForcedAnimationFrame.NONE);
    for (int tick = 10; tick <= 40; tick++) {
      actors.tick(tick(tick, attacking));
      Scene.Actor shown = actors.scene(attacking, tick, 0, 0, 0);
      // The rider's attack clip has 3 frames and does not loop: the carrier's frame, held at its last.
      assertThat(shown.riders()).containsExactly(new Scene.RiderPose("Attack", "r/idle", Math.min(shown.frame(), 2)));
    }
  }

  @Test
  void aRidersFrameIsGivenOnlyInTheStatesWhoseFrameTheClientGives() {
    for (String token : List.of("attack1", "ability1", "dash1", "jump1")) {
      assertThat(Actors3d.givesFrame(token, false)).isTrue();
    }
    for (String token : List.of("run1", "idle1", "deploy1")) {
      assertThat(Actors3d.givesFrame(token, false)).isFalse();
    }
    assertThat(Actors3d.givesFrame("idle1", true)).isTrue();
    Actor3d.Clip clip = new Actor3d.Clip(30, 5, new int[0], new float[0][]);
    Actor3d.State loop = new Actor3d.State("Walk", "c", true, Map.of(), List.of(), List.of());
    Actor3d.State once = new Actor3d.State("Idle", "c", false, Map.of(), List.of(), List.of());
    assertThat(Actors3d.riderFrame(loop, clip, true, 6, 99)).isEqualTo(2);
    assertThat(Actors3d.riderFrame(once, clip, true, 6, 99)).isEqualTo(4);
    // Its own clock: 3 ticks are 4 frames.
    assertThat(Actors3d.riderFrame(once, clip, false, 0, 3)).isEqualTo(4);
  }
}
