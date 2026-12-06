package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.List;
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

class StageTest {

  /** A tower with its named children, a troop's idle and attack, and still art. */
  private static final String SC =
      """
      {"exports":{"base":1,"top":1,"ruin":1,"ground":8,"rock":8,
        "king_b":2,"king_r":2,"ruler_b":1,"ruler_r":1,
        "t_idle1_1":1,"t_bottom":1,"t_idle1_2":1,"t_attack1_1":3,"t_attack1_2":3},
       "matrices":[1,0,0,1,0,0],"colors":[255,255,255,255,0,0,0],
       "atlases":{"0":{"file":"a.png","width":8,"height":8}},
       "shapes":{"100":[[0,0,0,0,0,1,0,1,0,0,1,0,1]]},
       "clips":{
        "1":{"fps":24,"labels":{},"children":[100],"blend":[0],"frames":[[0,0,0]]},
        "2":{"fps":30,"labels":{"idle":0,"start":1,"stop":7},"children":[4,5,6],"blend":[0,0,0],
          "named":{"turret":0,"king_dummy":1},
          "frames":[[0,0,0,1,0,0,2,0,0],[0,0,0,1,0,0,2,0,0],[0,0,0,1,0,0,2,0,0],[0,0,0,1,0,0,2,0,0],
            [0,0,0,1,0,0,2,0,0],[0,0,0,1,0,0,2,0,0],[0,0,0,1,0,0,2,0,0],[0,0,0,1,0,0,2,0,0]]},
        "3":{"fps":24,"labels":{"action_frame":3},"children":[7],"blend":[0],
          "frames":[[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0]]},
        "4":{"fps":30,"labels":{},"children":[100],"blend":[0],
          "frames":[[0,0,0],[0,0,0],[0,0,0],[0,0,0]]},
        "5":{"fps":30,"labels":{},"children":[],"blend":[],"frames":[[]]},
        "6":{"fps":30,"labels":{},"children":[],"blend":[],"frames":[[],[],[],[],[],[],[],[]]},
        "7":{"fps":24,"labels":{},"children":[],"blend":[],"frames":[[],[],[],[],[],[]]},
        "8":{"fps":24,"labels":{},"children":[9],"blend":[0],"frames":[[0,0,0]]},
        "9":{"fps":20,"labels":{},"children":[],"blend":[],"frames":[[],[],[],[]]}}}
      """;

  private static final String ARENA =
      """
      {"arena":"A","location":"L","ground":{"sc":"s","export":"ground"},
       "decos":[
        {"name":"r","sc":"s","export":"rock","x":100,"y":1000},
        {"name":"r","sc":"s","export":"rock","x":200,"y":31000}],
       "towers":{
        "PrincessTower":{"sc":"s","blue":"base","red":"base","blueTop":"top","redTop":"top",
          "hitSpeedMs":800,"loadTimeMs":0,
          "troop":{"row":"Troop","sc":"s","blue":"t","red":"t","height":2200,
            "blueClips":{"tokens":{"idle1":[1,2],"attack1":[1,2]}},
            "redClips":{"tokens":{"idle1":[1,2],"attack1":[1,2]}}},
          "ruin":{"sc":"s","export":"ruin"}},
        "Cannoneer":{"sc":"s","blue":"base","red":"base","blueTop":"top","redTop":"top",
          "hitSpeedMs":2200,"loadTimeMs":1400,
          "troop":{"row":"TowerCannoneer","sc":"s","blue":"t","red":"t","height":2200,
            "blueTop":"t_bottom","redTop":"t_bottom",
            "blueClips":{"tokens":{"idle1":[1,2],"attack1":[1,2]}},
            "redClips":{"tokens":{"idle1":[1,2],"attack1":[1,2]}}},
          "ruin":{"sc":"s","export":"ruin"}},
        "KingTower":{"sc":"s","blue":"king_b","red":"king_r","hitSpeedMs":1000,"loadTimeMs":500,
          "turretMovement":5,"projectile":"KingProjectile",
          "ruler":{"sc":"s","blue":"ruler_b","red":"ruler_r"},
          "ruin":{"sc":"s","export":"ruin"}}}}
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

  private static final Roster ROSTER = Roster.parse("{\"rows\":{}}");

  private final Stage stage = new Stage(Arena.parse(ARENA), LIBRARY);

  private final Scene.Units units = new Scene.Units(ROSTER, LIBRARY);

  private static EntityFrame tower(
      int id, String name, boolean king, int side, int x, int y, int hp, EntityState state, boolean target, int tx, int ty) {
    return new EntityFrame(
        id, EntityKind.TOWER, side, name, x, y, 1000, hp, 100, 0, 0, false, king, state, false, false,
        target, tx, ty, 0, 0, 0, 0, 0, List.of(), false, EntityFrame.NO_LEVEL, AttackFrame.NONE,
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  private static EntityFrame princess(int id, int side) {
    return tower(id, "PrincessTower", false, side, 3500, side == 0 ? 6500 : 25500, 100, EntityState.STANDING, false, 0, 0);
  }

  private static EntityFrame king(int hp, boolean target, int tx, int ty) {
    return tower(9, "KingTower", true, 0, 9000, 3000, hp, EntityState.STANDING, target, tx, ty);
  }

  private static TickFrame frame(int tick, EntityFrame... entities) {
    return new TickFrame(tick, tick * 50, false, -1, List.of(entities), false, 0, List.of(), 0, 0, 0, 0, 0,
        List.of(), List.of(), List.of(), List.of(), List.of());
  }

  private Scene scene(TickFrame frame, int view) {
    stage.tick(frame, view);
    units.tick(frame, view);
    return Scene.of(null, frame, 1f, units, stage, view);
  }

  private static List<Scene.Sprite> sprites(Scene scene) {
    List<Scene.Sprite> sprites = new ArrayList<>();
    for (Scene.Item item : scene.items()) {
      if (item.sprite() != null) {
        sprites.add(item.sprite());
      }
    }
    return sprites;
  }

  /** The clips of what belongs to an entity, in paint order. */
  private static List<String> clips(Scene scene, int id) {
    return sprites(scene).stream().filter(sprite -> sprite.id() == id).map(Scene.Sprite::clip).toList();
  }

  @Test
  @DisplayName("on a location, a character's silhouette lies over the ground and under the character")
  void silhouetteOverGround() {
    Roster roster =
        Roster.parse(
            "{\"rows\":{\"Knight\":{\"kind\":\"CHARACTER\",\"sc\":\"s\",\"blue\":\"t\",\"red\":\"t\","
                + "\"scalePercent\":100,\"blueClips\":{\"tokens\":{\"idle1\":[1,2]}},"
                + "\"redClips\":{\"tokens\":{\"idle1\":[1,2]}},"
                + "\"shadow\":{\"scaleX\":80,\"scaleY\":60,\"skew\":0,\"x\":0,\"y\":0}}},"
                + "\"shadowLook\":{\"r\":0,\"g\":30,\"b\":0,\"a\":55,\"offsetX\":100,\"offsetY\":200,"
                + "\"blurDistance\":170}}");
    Scene.Units withShadows = new Scene.Units(roster, LIBRARY);
    EntityFrame knight =
        new EntityFrame(
            7, EntityKind.TROOP, 0, "Knight", 9000, 12000, 500, 50, 100, 0, 0, false, false,
            EntityState.STANDING, false, false, false, 0, 0, 0, 0, 0, 0, 0, List.of(), false,
            EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
            ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
            DashTimerFrame.NONE);
    TickFrame frame = frame(1, knight);
    stage.tick(frame, 0);
    withShadows.tick(frame, 0);
    List<Scene.Item> items = Scene.of(null, frame, 1f, withShadows, stage, 0).items();
    int ground = -1;
    int shadow = -1;
    int body = -1;
    for (int i = 0; i < items.size(); i++) {
      Scene.Item item = items.get(i);
      if (item.silhouette() != null) {
        shadow = i;
      } else if (item.sprite() != null && item.sprite().clip().equals("ground")) {
        ground = i;
      } else if (item.sprite() != null && item.sprite().id() == 7) {
        body = i;
      }
    }
    assertThat(ground).isNotNegative();
    assertThat(shadow).isGreaterThan(ground);
    assertThat(body).isGreaterThan(shadow);
  }

  @Test
  @DisplayName("a tower troop's own top goes over it at its place and lift, under the tower's top")
  void troopTop() {
    EntityFrame cannoneer =
        tower(2, "Cannoneer", false, 0, 3500, 6500, 100, EntityState.STANDING, false, 0, 0);
    Scene scene = scene(frame(0, cannoneer), 0);
    assertThat(clips(scene, 2)).containsExactly("base", "t_idle1_1", "t_bottom", "top");
    List<Scene.Sprite> parts = sprites(scene).stream().filter(sprite -> sprite.id() == 2).toList();
    Scene.Sprite troop = parts.get(1);
    Scene.Sprite troopTop = parts.get(2);
    assertThat(troopTop.row()).isEqualTo("TowerCannoneer");
    assertThat(troopTop.frame()).isZero();
    assertThat(troopTop.lift()).isEqualTo(troop.lift()).isEqualTo(1100);
    assertThat(troopTop.mirrored()).isEqualTo(troop.mirrored());
    assertThat(troopTop.x()).isEqualTo(troop.x());
    assertThat(troopTop.y()).isEqualTo(troop.y());
    // The princess's troop has no top of its own.
    assertThat(clips(scene(frame(1, princess(1, 0)), 0), 1)).containsExactly("base", "t_idle1_1", "top");
  }

  @Test
  @DisplayName("the ground paints first, then a ruin, then the decos")
  void paintOrder() {
    scene(frame(0, princess(1, 0)), 0);
    List<Scene.Sprite> sprites = sprites(scene(frame(1), 0));
    assertThat(sprites).extracting(Scene.Sprite::clip).containsExactly("ground", "ruin", "rock", "rock");
  }

  @Test
  @DisplayName("what holds one frame runs its children on the tick clock, in either view, and its text says so")
  void locationChildrenRun() {
    Scene at3 = scene(frame(3, princess(1, 0)), 0);
    List<Scene.Sprite> location = sprites(at3).stream().filter(sprite -> sprite.id() < 0).toList();
    assertThat(location).hasSize(3).allMatch(sprite -> sprite.frame() == 0 && sprite.timeMs() == 150);
    // 150 ms at 20 fps over 4 frames.
    assertThat(location).allMatch(sprite -> childFrame(sprite, 0) == 3);
    assertThat(at3.text()).contains("\nd0 150\n", "\nd1 150\n", "\nd2 150\n");

    Scene at5 = scene(frame(5, princess(1, 0)), 1);
    assertThat(sprites(at5).stream().filter(sprite -> sprite.id() < 0)).allMatch(sprite -> childFrame(sprite, 0) == 1);
    assertThat(at5.text()).contains("\nd0 250\n");

    // A tower's parts and a ruin hold their frame on the same clock.
    assertThat(sprites(at3).stream().filter(sprite -> sprite.clip().equals("base") || sprite.clip().equals("top")))
        .hasSize(2)
        .allMatch(sprite -> sprite.timeMs() == 150);
    Scene gone = scene(frame(6), 0);
    assertThat(sprites(gone).stream().filter(sprite -> sprite.clip().equals("ruin")))
        .hasSize(1)
        .allMatch(sprite -> sprite.timeMs() == 300);
  }

  @Test
  @DisplayName("the decos go among the towers by depth, and a view turned round turns them")
  void depth() {
    TickFrame frame = frame(0, princess(1, 0), princess(2, 1));
    List<Integer> ids = sprites(scene(frame, 0)).stream().map(Scene.Sprite::id).toList();
    // In side 0's view the location's y = 1000 is far, so its rock is before the far tower's art.
    assertThat(ids.indexOf(Stage.decoId(0))).isLessThan(ids.indexOf(2));
    assertThat(ids.indexOf(Stage.decoId(1))).isGreaterThan(ids.indexOf(1));

    Stage turned = new Stage(Arena.parse(ARENA), LIBRARY);
    turned.tick(frame, 1);
    units.tick(frame, 1);
    List<Scene.Sprite> other = sprites(Scene.of(null, frame, 1f, units, turned, 1));
    List<Integer> otherIds = other.stream().map(Scene.Sprite::id).toList();
    assertThat(otherIds.indexOf(Stage.decoId(0))).isLessThan(otherIds.indexOf(1));
    assertThat(otherIds.indexOf(Stage.decoId(1))).isGreaterThan(otherIds.indexOf(2));
    // The same point of the location, half a turn round in the arena's terms.
    Scene.Sprite rock = other.stream().filter(sprite -> sprite.id() == Stage.decoId(0)).findFirst().orElseThrow();
    assertThat(rock.x()).isEqualTo(Arena.WIDTH - 100f);
    assertThat(rock.y()).isEqualTo(1000f);
  }

  @Test
  @DisplayName("what walks is painted by depth among decos, and what flies over them")
  void flying() {
    TickFrame frame =
        frame(
            0,
            new EntityFrame(
                5, EntityKind.TROOP, 0, "Bat", 100, 500, 100, 1, 1, 0, 0, true, false, EntityState.MOVING, false,
                false, false, 0, 0, 0, 0, 0, 0, 0, List.of(), false, EntityFrame.NO_LEVEL,
                AttackFrame.NONE, EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE,
                EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0, DashTimerFrame.NONE));
    List<Scene.Item> items = scene(frame, 0).items();
    int bat = -1;
    int nearest = -1;
    for (int i = 0; i < items.size(); i++) {
      if (items.get(i).placeholder() != null) {
        bat = i;
      }
      if (items.get(i).sprite() != null && items.get(i).sprite().id() == Stage.decoId(1)) {
        nearest = i;
      }
    }
    assertThat(bat).isGreaterThan(nearest);
  }

  @Test
  @DisplayName("a princess tower is its base, its troop lifted on it, then its top")
  void princessStack() {
    Scene scene = scene(frame(0, princess(1, 0)), 0);
    assertThat(clips(scene, 1)).containsExactly("base", "t_idle1_1", "top");
    Scene.Sprite troop = sprites(scene).stream().filter(sprite -> sprite.row().equals("Troop")).findFirst().orElseThrow();
    assertThat(troop.lift()).isEqualTo(1100);
    assertThat(scene.pose(1)).isNull();
    // The other side's troop starts facing the viewer: its last direction.
    assertThat(clips(scene(frame(1, princess(1, 0), princess(2, 1)), 0), 2)).contains("t_idle1_2");
  }

  @Test
  @DisplayName("a troop attacks on the battle's state, and shows its label as the hit falls due")
  void troopAttack() {
    EntityFrame attacking =
        tower(1, "PrincessTower", false, 0, 3500, 6500, 100, EntityState.ATTACKING, true, 3500, 12000);
    Scene first = scene(frame(0, attacking), 0);
    assertThat(clips(first, 1)).contains("t_attack1_1");
    // The period is 800 ms and the clip 250 ms, so the label falls on the timer's period.
    Scene.Sprite due = null;
    for (int tick = 1; tick < 16; tick++) {
      Scene scene = scene(frame(tick, attacking), 0);
      if (tick == 15) {
        due = sprites(scene).stream().filter(sprite -> sprite.row().equals("Troop")).findFirst().orElseThrow();
      }
    }
    assertThat(due.frame()).isEqualTo(3);
  }

  @Test
  @DisplayName("a troop's attack follows the tower's attack timer as the battle tells it, not the ticks it has attacked")
  void troopAttackFollowsTheToldTimer() {
    // Told already at a hit on its first tick attacking, as after a retarget the battle kept the
    // timer through: the label shows now, where a timer counted from this tick would show frame 0.
    EntityFrame attacking =
        AttackTimeTest.told(
            tower(1, "PrincessTower", false, 0, 3500, 6500, 100, EntityState.ATTACKING, true, 3500, 12000),
            1600, 800, 0);
    assertThat(troopOf(scene(frame(0, attacking), 0)).frame()).isEqualTo(3);
  }

  @Test
  @DisplayName("a troop's attack frame comes from the attack timer: children as long as it follow it")
  void troopAttackChildrenFollowTheFrame() {
    Scene.Sprite idle = troopOf(scene(frame(0, princess(1, 0)), 0));
    assertThat(idle.syncChildren()).isFalse();

    EntityFrame attacking =
        tower(1, "PrincessTower", false, 0, 3500, 6500, 100, EntityState.ATTACKING, true, 3500, 12000);
    Scene.Sprite due = null;
    for (int tick = 1; tick <= 16; tick++) {
      due = troopOf(scene(frame(tick, attacking), 0));
    }
    assertThat(due.frame()).isEqualTo(3);
    assertThat(due.timeMs()).isEqualTo(750);
    // Its own clock, 750 ms at 24 fps over 6 frames, would show frame 0.
    assertThat(childFrame(due, 0)).isEqualTo(3);
  }

  @Test
  @DisplayName("the King's frame comes from its wake: children as long as it follow it, and the rest run from it")
  void kingChildrenFollowTheFrame() {
    EntityFrame a = princess(1, 0);
    EntityFrame b = princess(2, 0);
    Scene.Sprite asleep = kingOf(scene(frame(0, king(100, false, 0, 0), a, b), 0));
    assertThat(asleep.timeMs()).isZero();
    assertThat(childFrame(asleep, 2)).isZero();

    scene(frame(10, king(99, false, 0, 0), a, b), 0);
    Scene.Sprite waking = kingOf(scene(frame(12, king(99, false, 0, 0), a, b), 0));
    assertThat(waking.frame()).isEqualTo(4);
    assertThat(waking.timeMs()).isEqualTo(100);
    assertThat(childFrame(waking, 2)).isEqualTo(4);
  }

  @Test
  @DisplayName("a king tower's bar is asleep until the King wakes, then runs its intro from the wake")
  void kingBarIntroRunsFromTheWake() {
    EntityFrame a = princess(1, 0);
    EntityFrame b = princess(2, 0);
    assertThat(barOf(scene(frame(0, king(100, false, 0, 0), a, b), 0), 9).introMs()).isEqualTo(Scene.Bar.ASLEEP);
    scene(frame(10, king(99, false, 0, 0), a, b), 0);
    assertThat(barOf(scene(frame(12, king(99, false, 0, 0), a, b), 0), 9).introMs()).isEqualTo(100);
    // A princess tower's bar is not the controller's.
    assertThat(barOf(scene(frame(13, king(99, false, 0, 0), a, b), 0), 1).introMs()).isEqualTo(Scene.Bar.NO_INTRO);
  }

  private static Scene.Bar barOf(Scene scene, int id) {
    return scene.items().stream()
        .map(Scene.Item::bar)
        .filter(bar -> bar != null && bar.id() == id)
        .findFirst()
        .orElseThrow();
  }

  @Test
  @DisplayName("the King sleeps on idle, wakes when hit, and holds on stop")
  void kingWakesWhenHit() {
    EntityFrame other = princess(1, 0);
    EntityFrame second = princess(2, 0);
    assertThat(sprites(scene(frame(0, king(100, false, 0, 0), other, second), 0)).stream()
            .filter(sprite -> sprite.id() == 9).findFirst().orElseThrow().frame())
        .isZero();
    assertThat(frameOfKing(scene(frame(10, king(99, false, 0, 0), other, second), 0))).isEqualTo(1);
    // 30 frames a second: three frames in two ticks.
    assertThat(frameOfKing(scene(frame(12, king(99, false, 0, 0), other, second), 0))).isEqualTo(4);
    assertThat(frameOfKing(scene(frame(40, king(99, false, 0, 0), other, second), 0))).isEqualTo(7);
  }

  @Test
  @DisplayName("the King wakes when its side falls to fewer than two princess towers")
  void kingWakesOnATowerLost() {
    assertThat(frameOfKing(scene(frame(0, king(100, false, 0, 0), princess(1, 0), princess(2, 0)), 0))).isZero();
    assertThat(frameOfKing(scene(frame(1, king(100, false, 0, 0), princess(1, 0)), 0))).isEqualTo(1);
  }

  private static int frameOfKing(Scene scene) {
    return kingOf(scene).frame();
  }

  private static Scene.Sprite kingOf(Scene scene) {
    return sprites(scene).stream().filter(sprite -> sprite.id() == 9).findFirst().orElseThrow();
  }

  private static Scene.Sprite troopOf(Scene scene) {
    return sprites(scene).stream().filter(sprite -> sprite.row().equals("Troop")).findFirst().orElseThrow();
  }

  /** The frame a child slot of a sprite's clip shows, by what the painter is given. */
  private static int childFrame(Scene.Sprite sprite, int slot) {
    ScArt art = LIBRARY.art(sprite.sc());
    ScArt.Clip clip = art.export(sprite.clip());
    ScArt.Clip child = art.clips.get(clip.children()[slot]);
    return clip.childFrame(slot, child, sprite.frame(), sprite.timeMs(), sprite.syncChildren());
  }

  @Test
  @DisplayName("the turret looks at the other side asleep, then at the target over its half turn")
  void turret() {
    EntityFrame a = princess(1, 0);
    EntityFrame b = princess(2, 0);
    Stage.KingPose asleep = scene(frame(0, king(100, false, 0, 0), a, b), 0).pose(9);
    assertThat(asleep.turretFrame()).isZero();
    assertThat(asleep.rulerExport()).isEqualTo("ruler_b");
    // Waking, with a heading told, it has not turned.
    assertThat(
            scene(
                    frame(
                        1,
                        new EntityFrame(
                            9, EntityKind.TOWER, 0, "KingTower", 9000, 3000, 1000, 99, 100, 0, 0, false, true,
                            EntityState.STANDING, false, false, false, 0, 0, 100, 10, 0, 0, 0,
                            List.of(), false, EntityFrame.NO_LEVEL, AttackFrame.NONE,
                            EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE,
                            EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
                            DashTimerFrame.NONE),
                        a,
                        b),
                    0)
                .pose(9)
                .turretFrame())
        .isZero();
    // Nor to the target the battle still tells while the King wakes.
    assertThat(scene(frame(71, king(99, true, 12000, 3000), a, b), 0).pose(9).turretFrame()).isZero();
    // Awake: right on screen is halfway through the 4 frames of the half turn.
    Stage.KingPose right = scene(frame(72, king(99, true, 12000, 3000), a, b), 0).pose(9);
    assertThat(right.turretFrame()).isEqualTo(2);
    assertThat(right.turretMirrored()).isFalse();
    Stage.KingPose left = scene(frame(73, king(99, true, 6000, 3000), a, b), 0).pose(9);
    assertThat(left.turretMirrored()).isTrue();
    // With nothing to look at, it holds.
    Stage.KingPose held = scene(frame(74, king(99, false, 0, 0), a, b), 0).pose(9);
    assertThat(held.turretFrame()).isEqualTo(left.turretFrame());
    assertThat(held.turretMirrored()).isEqualTo(left.turretMirrored());
    assertThat(scene(frame(75, king(99, false, 0, 0), a, b), 0).text()).contains("9 KingPose[");
  }

  private static EntityFrame projectile(int id, int side, String name) {
    return new EntityFrame(
        id, EntityKind.PROJECTILE, side, name, 9000, 4000, 100, 1, 1, 0, 0, false, false,
        EntityState.STANDING, false, false, false, 0, 0, 0, 0, 0, 0, 0, List.of(), false,
        EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
        ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
        DashTimerFrame.NONE);
  }

  @Test
  @DisplayName("a cannonball of the King's row first told on its side pushes its turret back, easing as 1 over time")
  void turretPush() {
    EntityFrame a = princess(1, 0);
    EntityFrame b = princess(2, 0);
    // Before any shot the client's timer has run from 100 s: the push is all but nothing. A
    // cannonball told on the first tick was not just fired, nor is it as it goes on being told.
    Stage.KingPose before = scene(frame(0, king(100, false, 0, 0), a, b, projectile(50, 0, "KingProjectile")), 0).pose(9);
    assertThat(before.turretPushY()).isCloseTo(5f / 501, within(1e-6f));
    assertThat(scene(frame(1, king(100, false, 0, 0), a, b, projectile(50, 0, "KingProjectile")), 0)
            .pose(9)
            .turretPushY())
        .isLessThan(0.01f);
    // Another side's, or another row's, is not the King's.
    assertThat(
            scene(
                    frame(2, king(100, false, 0, 0), a, b, projectile(51, 1, "KingProjectile"),
                        projectile(52, 0, "TowerPrincessProjectile")),
                    0)
                .pose(9)
                .turretPushY())
        .isLessThan(0.01f);
    // A new one is: looking up the screen, the turret is pushed TurretMovement down it.
    Stage.KingPose shot = scene(frame(3, king(100, false, 0, 0), a, b, projectile(53, 0, "KingProjectile")), 0).pose(9);
    assertThat(shot.turretPushX()).isCloseTo(0f, within(1e-6f));
    assertThat(shot.turretPushY()).isEqualTo(5f);
    // Four ticks, 0.2 s, later: 5 / (5 × 0.2 + 1).
    assertThat(scene(frame(7, king(100, false, 0, 0), a, b, projectile(53, 0, "KingProjectile")), 0).pose(9).turretPushY())
        .isEqualTo(2.5f);
  }

  @Test
  @DisplayName("the turret is drawn at its art's place plus the push, its x scale 1 or -1 for the mirror")
  void turretMatrix() {
    ScArt art = LIBRARY.art("s");
    ScArt.Clip clip = art.export("king_b");
    Stage.KingPose pose = new Stage.KingPose(2, true, -1.5f, 4f, "s", "ruler_b");
    float[] m = SceneRenderer.turretMatrix(art, clip, 0, 0, pose);
    assertThat(m).containsExactly(-1f, 0f, 0f, 1f, -1.5f, 4f);
  }

  @Test
  @DisplayName("a view turned round with no tick told turns the troop's facing, and back again")
  void flip() {
    TickFrame frame = frame(0, princess(1, 0));
    assertThat(clips(scene(frame, 0), 1)).contains("t_idle1_1");
    stage.flipView(1);
    assertThat(clips(Scene.of(null, frame, 1f, units, stage, 1), 1)).contains("t_idle1_2");
    stage.flipView(0);
    assertThat(clips(Scene.of(null, frame, 1f, units, stage, 0), 1)).contains("t_idle1_1");
  }

  @Test
  @DisplayName("a tower gone leaves its ruin from that tick, under what walks, and it stays")
  void ruin() {
    assertThat(clips(scene(frame(0, princess(1, 0)), 0), 1)).doesNotContain("ruin");
    Scene gone = scene(frame(1), 0);
    assertThat(clips(gone, 1)).containsExactly("ruin");
    assertThat(sprites(gone).stream().filter(sprite -> sprite.id() == 1).findFirst().orElseThrow().x()).isEqualTo(3500f);
    assertThat(clips(scene(frame(2), 0), 1)).containsExactly("ruin");
  }

  @Test
  @DisplayName("a king tower dead but still told shows its ruin alone, and no stand-in")
  void deadKing() {
    scene(frame(0, king(100, false, 0, 0)), 0);
    Scene dead = scene(frame(1, king(0, false, 0, 0)), 0);
    assertThat(clips(dead, 9)).containsExactly("ruin");
    assertThat(dead.items()).allMatch(item -> item.placeholder() == null && item.bar() == null);
  }

  @Test
  @DisplayName("a tower with no art stays a visible stand-in")
  void otherTower() {
    Scene scene = scene(frame(0, tower(7, "PrincessTower_chess", false, 0, 3500, 6500, 100, EntityState.STANDING, false, 0, 0)), 0);
    assertThat(scene.items()).anyMatch(item -> item.placeholder() != null && item.placeholder().name().equals("PrincessTower_chess"));
  }

  @Test
  @DisplayName("the location's art is short in the scene's text, and its place in the order is kept")
  void text() {
    String text = scene(frame(0, princess(1, 0)), 0).text();
    assertThat(text).startsWith("scene tick=0 bottom=0 location=L\n");
    assertThat(text).contains("\nd2 0\n", "\nd0 0\n").doesNotContain("id=-");
  }

  @Test
  @DisplayName("the same ticks give the same scenes")
  void deterministic() {
    Stage again = new Stage(Arena.parse(ARENA), LIBRARY);
    Scene.Units otherUnits = new Scene.Units(ROSTER, LIBRARY);
    List<TickFrame> frames =
        List.of(frame(0, princess(1, 0), king(100, false, 0, 0)), frame(1, king(90, true, 0, 9000)), frame(2));
    for (TickFrame frame : frames) {
      stage.tick(frame, 0);
      units.tick(frame, 0);
      again.tick(frame, 0);
      otherUnits.tick(frame, 0);
      assertThat(Scene.of(null, frame, 1f, units, stage, 0).text())
          .isEqualTo(Scene.of(null, frame, 1f, otherUnits, again, 0).text());
    }
  }

  @Test
  @DisplayName("a tower with a troop anchors its bar at the top of its side's art, rounded up; one with none at its place")
  void barAnchorIsTheTopOfTheSidesArt() {
    // KingTower_blue's and KingTower_red's tops on 16.635.3: -80.75 and -75; StarTower_base_blue's -65.
    String sc =
        """
        {"exports":{"king_b":1,"king_r":2,"base":3},
         "matrices":[1,0,0,1,0,0],"colors":[],"atlases":{},
         "shapes":{"100":[[0,0,-80.75,0,0,0,50,0,0]],"101":[[0,0,-75,0,0,0,53,0,0]],"102":[[0,0,-65,0,0,0,40,0,0]]},
         "clips":{
          "1":{"fps":30,"labels":{},"children":[100],"blend":[0],"frames":[[0,0,0]]},
          "2":{"fps":30,"labels":{},"children":[101],"blend":[0],"frames":[[0,0,0]]},
          "3":{"fps":30,"labels":{},"children":[102],"blend":[0],"frames":[[0,0,0]]}}}
        """;
    ScArt art = ScArt.parse(sc);
    ArtLibrary library =
        new ArtLibrary() {
          @Override
          public ScArt art(String file) {
            return art;
          }

          @Override
          public byte[] atlas(String file) {
            throw new AssertionError();
          }
        };
    Stage tops = new Stage(Arena.parse(ARENA), library);
    // A tower whose row has a troop (AttachedCharacter) reads its side's clip.
    assertThat(tops.barAnchor(princess(3, 0), 0)).isEqualTo(-65f);
    assertThat(tops.barAnchor(princess(3, 0), 1)).isEqualTo(-65f);
    // KingTower has none: the client reads no clip, whatever its art's bounds, on either side.
    EntityFrame own = king(100, false, 0, 0);
    assertThat(tops.barAnchor(own, 0)).isZero();
    assertThat(tops.barAnchor(own, 1)).isZero();
    // Art with no bounds anchors at the tower's place; what is not a tower this stage draws, too.
    assertThat(stage.barAnchor(princess(3, 0), 0)).isZero();
    EntityFrame troop =
        new EntityFrame(
            5, EntityKind.TROOP, 0, "KingTower", 0, 0, 500, 10, 10, 0, 0, false, false,
            EntityState.STANDING, false, false, false, 0, 0, 0, 0, 0, 0, 0, List.of(), false,
            EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
            ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
            DashTimerFrame.NONE);
    assertThat(tops.barAnchor(troop, 0)).isZero();
  }

  @Test
  @DisplayName("the stage's towers carry their anchor on their bars, and units none")
  void towerBarsCarryTheirAnchor() {
    Scene scene = scene(frame(0, king(100, false, 0, 0)), 0);
    Scene.Bar bar = scene.items().stream().filter(item -> item.bar() != null).findFirst().orElseThrow().bar();
    assertThat(bar.anchor()).isEqualTo(stage.barAnchor(king(100, false, 0, 0), 0));
    assertThat(bar.lift()).isZero();
  }
}
