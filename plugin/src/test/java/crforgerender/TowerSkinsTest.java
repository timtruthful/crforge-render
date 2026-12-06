package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.crforge.presentation.AttackFrame;
import org.crforge.presentation.BattleStart;
import org.crforge.presentation.DashTimerFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.ForcedAnimationFrame;
import org.crforge.presentation.MakerFrame;
import org.crforge.presentation.TickFrame;
import org.crforge.presentation.TowerSkinFrame;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TowerSkinsTest {

  private static final int SHARK = 94000001;

  private static final int GOLD = 87000002;

  /** The default file: the row's own clips; tops -65 for the base and -80 for the King. */
  private static final String DEFAULT_SC =
      """
      {"exports":{"base_b":1,"base_r":1,"top_b":2,"top_r":2,"king_b":3,"king_r":3,"ruin":2,"t_idle1_1":2},
       "matrices":[1,0,0,1,0,0],"colors":[],"atlases":{},
       "shapes":{"100":[[0,0,-65,0,0,0,40,0,0]],"101":[[0,0,-80,0,0,0,50,0,0]]},
       "clips":{
        "1":{"fps":30,"labels":{},"children":[100],"blend":[0],"frames":[[0,0,0]]},
        "2":{"fps":30,"labels":{},"children":[],"blend":[],"frames":[[]]},
        "3":{"fps":30,"labels":{},"children":[101],"blend":[0],"frames":[[0,0,0]]}}}
      """;

  /** A chronos set's file: its princess base's top is -90.2 on the blue side and -70 on the red. */
  private static final String SHARK_SC =
      """
      {"exports":{"princesstower_blue":1,"princesstower_red":2,"princesstower_blue_top":3,
        "princesstower_red_top":3,"kingtower_blue":4,"kingtower_red":4},
       "matrices":[1,0,0,1,0,0],"colors":[],"atlases":{},
       "shapes":{"100":[[0,0,-90.2,0,0,0,40,0,0]],"101":[[0,0,-70,0,0,0,40,0,0]],
        "102":[[0,0,-200,0,0,0,40,0,0]]},
       "clips":{
        "1":{"fps":30,"labels":{},"children":[100],"blend":[0],"frames":[[0,0,0]]},
        "2":{"fps":30,"labels":{},"children":[101],"blend":[0],"frames":[[0,0,0]]},
        "3":{"fps":30,"labels":{},"children":[],"blend":[],"frames":[[]]},
        "4":{"fps":30,"labels":{},"children":[102],"blend":[0],"frames":[[0,0,0]]}}}
      """;

  private static final String ARENA =
      """
      {"arena":"A","location":"L","ground":{"sc":"tower","export":"ruin"},"decos":[],
       "towers":{
        "PrincessTower":{"sc":"tower","blue":"base_b","red":"base_r","blueTop":"top_b","redTop":"top_r",
          "hitSpeedMs":800,"loadTimeMs":0,"skinType":"PrincessTower","skinBar":true,
          "troop":{"row":"Troop","sc":"tower","blue":"t","red":"t","height":2200,
            "blueClips":{"tokens":{"idle1":[1]}},"redClips":{"tokens":{"idle1":[1]}}}},
        "KingTower":{"sc":"tower","blue":"king_b","red":"king_r","hitSpeedMs":1000,"loadTimeMs":500,
          "skinType":"KingTower","ruler":{"sc":"tower","blue":"top_b","red":"top_r"}}},
       "skinSets":{
        "87000002":{"name":"GoldRush","sc":"tower",
          "KingTower":{"blue":"king_b","red":"king_r"},
          "PrincessTower":{"blue":"base_b","red":"base_r"}},
        "94000001":{"name":"TowerSkin1","sc":"shark",
          "KingTower":{"blue":"kingtower_blue","red":"kingtower_red"},
          "PrincessTower":{"blue":"princesstower_blue","red":"princesstower_red",
            "blueTop":"princesstower_blue_top","redTop":"princesstower_red_top"}}}}
      """;

  private static final Arena PARSED = Arena.parse(ARENA);

  private static final ArtLibrary LIBRARY =
      new ArtLibrary() {
        private final ScArt tower = ScArt.parse(DEFAULT_SC);

        private final ScArt shark = ScArt.parse(SHARK_SC);

        @Override
        public ScArt art(String sc) {
          return sc.equals("shark") ? shark : tower;
        }

        @Override
        public byte[] atlas(String file) {
          throw new AssertionError();
        }
      };

  private static TowerSkinFrame skin(int player, List<Integer> os, List<Integer> ss, int ats) {
    return new TowerSkinFrame(player, os, ss, ats, false);
  }

  private static BattleStart replay(TowerSkinFrame... skins) {
    return new BattleStart(18000, 32000, 0, List.of(skins), 7, true);
  }

  @Test
  @DisplayName("the selected set is ats, or the one ss entry when os holds it, and Default's id for an empty ss")
  void selectedIdFollowsTheReroll() {
    // The fork's test replay: all three are Default.
    assertThat(TowerSkins.selectedId(skin(0, List.of(TowerSkins.DEFAULT), List.of(TowerSkins.DEFAULT), TowerSkins.DEFAULT)))
        .isEqualTo(TowerSkins.DEFAULT);
    // One ss entry that os holds wins over ats.
    assertThat(TowerSkins.selectedId(skin(0, List.of(SHARK, GOLD), List.of(SHARK), GOLD))).isEqualTo(SHARK);
    // One that os does not hold leaves ats.
    assertThat(TowerSkins.selectedId(skin(0, List.of(GOLD), List.of(SHARK), GOLD))).isEqualTo(GOLD);
    // An empty ss asks for Default, which wins only when os holds it.
    assertThat(TowerSkins.selectedId(skin(0, List.of(), List.of(), SHARK))).isEqualTo(SHARK);
    assertThat(TowerSkins.selectedId(skin(0, List.of(TowerSkins.DEFAULT), List.of(), SHARK)))
        .isEqualTo(TowerSkins.DEFAULT);
    // A 0 entry is never handed on.
    assertThat(TowerSkins.selectedId(skin(0, List.of(0), List.of(0), SHARK))).isEqualTo(SHARK);
  }

  @Test
  @DisplayName("a longer ss is followed only when every pick it could make comes out the same")
  void longerSsIsUnknownUnlessEveryPickAgrees() {
    // Neither entry is in os: whatever the random picks, ats stays.
    assertThat(TowerSkins.selectedId(skin(0, List.of(), List.of(SHARK, GOLD), SHARK))).isEqualTo(SHARK);
    // The same entry twice.
    assertThat(TowerSkins.selectedId(skin(0, List.of(GOLD), List.of(GOLD, GOLD), SHARK))).isEqualTo(GOLD);
    // Two picks that differ: which the home's random takes is not established.
    assertThat(TowerSkins.selectedId(skin(0, List.of(SHARK, GOLD), List.of(SHARK, GOLD), SHARK))).isNull();
    TowerSkins.Side side = TowerSkins.of(skin(0, List.of(SHARK, GOLD), List.of(SHARK, GOLD), SHARK), PARSED.skinSets);
    assertThat(side.choice()).isEqualTo(TowerSkins.Choice.UNKNOWN);
    assertThat(side.set()).isNull();
  }

  @Test
  @DisplayName("each side asks its own player's set; Default, no row and no replay ask none")
  void sidesTakeTheirPlayersSet() {
    TowerSkins.Side[] sides =
        TowerSkins.of(
            replay(
                skin(1, List.of(SHARK), List.of(SHARK), SHARK),
                skin(0, List.of(TowerSkins.DEFAULT), List.of(TowerSkins.DEFAULT), TowerSkins.DEFAULT)),
            PARSED.skinSets);
    assertThat(sides[0].choice()).isEqualTo(TowerSkins.Choice.NONE);
    assertThat(sides[1].choice()).isEqualTo(TowerSkins.Choice.SET);
    assertThat(sides[1].set().name()).isEqualTo("TowerSkin1");
    assertThat(TowerSkins.of(skin(0, List.of(), List.of(), 87000099), PARSED.skinSets).choice())
        .isEqualTo(TowerSkins.Choice.NO_ROW);
    assertThat(TowerSkins.of(skin(0, List.of(), List.of(), 0), PARSED.skinSets).choice())
        .isEqualTo(TowerSkins.Choice.NONE);
    // A battle that is no replay's: its seed and skins mean nothing.
    TowerSkins.Side[] none =
        TowerSkins.of(
            new BattleStart(18000, 32000, 0, List.of(skin(0, List.of(SHARK), List.of(SHARK), SHARK)), 0, false),
            PARSED.skinSets);
    assertThat(none[0].choice()).isEqualTo(TowerSkins.Choice.NONE);
  }

  @Test
  @DisplayName("the bake's skin sets are read by id, with each tower's names")
  void arenaReadsSkinSets() {
    Arena.SkinSet shark = PARSED.skinSets.get(SHARK);
    assertThat(shark.sc()).isEqualTo("shark");
    assertThat(shark.names("PrincessTower").redTop()).isEqualTo("princesstower_red_top");
    assertThat(shark.names("KingTower").blueTop()).isNull();
    assertThat(shark.names(null)).isNull();
    assertThat(PARSED.towers.get("PrincessTower").skinBar()).isTrue();
    assertThat(PARSED.towers.get("KingTower").skinBar()).isFalse();
    assertThat(Arena.parse(ARENA.replace("\"skinSets\"", "\"unused\"")).skinSets).isEmpty();
  }

  private static EntityFrame tower(int id, String name, boolean king, int side) {
    return new EntityFrame(
        id, EntityKind.TOWER, side, name, 3500, side == 0 ? 6500 : 25500, 1000, 100, 100, 0, 0, false, king,
        EntityState.STANDING, false, false, false, 0, 0, 0, 0, 0, 0, 0, List.of(), false,
        EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
        ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
        DashTimerFrame.NONE);
  }

  private static Stage stage(TowerSkins.Side[] sides) {
    return new Stage(PARSED, LIBRARY, sides);
  }

  private static TowerSkins.Side[] sharkOnSide1() {
    return TowerSkins.of(replay(skin(1, List.of(SHARK), List.of(SHARK), SHARK)), PARSED.skinSets);
  }

  @Test
  @DisplayName("a princess tower's bar sits on its set's base clip for the side shown; the King's never moves")
  void barAnchorFollowsTheSet() {
    Stage skinned = stage(sharkOnSide1());
    // Side 1 asks TowerSkin1: its base's top, rounded up, by which side the view shows it as.
    assertThat(skinned.barAnchor(tower(3, "PrincessTower", false, 1), 1)).isEqualTo(-90f);
    assertThat(skinned.barAnchor(tower(3, "PrincessTower", false, 1), 0)).isEqualTo(-70f);
    // Side 0 asks none: the row's own clip.
    assertThat(skinned.barAnchor(tower(4, "PrincessTower", false, 0), 0)).isEqualTo(-65f);
    // The King's bar stays at its place, set or none.
    assertThat(skinned.barAnchor(tower(9, "KingTower", true, 1), 1)).isZero();
    // GoldRush names the same clips here, so the same anchor.
    TowerSkins.Side[] gold = TowerSkins.of(replay(skin(0, List.of(GOLD), List.of(GOLD), GOLD)), PARSED.skinSets);
    assertThat(stage(gold).barAnchor(tower(4, "PrincessTower", false, 0), 0)).isEqualTo(-65f);
  }

  private static List<Scene.Sprite> sprites(Stage stage, EntityFrame entity, int view) {
    stage.tick(new TickFrame(0, 0, false, -1, List.of(entity), false, 0, List.of(), 0, 0, 0, 0, 0,
        List.of(), List.of(), List.of(), List.of(), List.of()), view);
    return new ArrayList<>(stage.tower(entity, 0, entity.x(), entity.y(), view));
  }

  @Test
  @DisplayName("a side's set draws its princess towers' base and top, and its King's body, from the set's file")
  void towersAreDrawnInTheSet() {
    Stage skinned = stage(sharkOnSide1());
    List<Scene.Sprite> princess = sprites(skinned, tower(3, "PrincessTower", false, 1), 0);
    assertThat(princess.get(0).sc()).isEqualTo("shark");
    assertThat(princess.get(0).clip()).isEqualTo("princesstower_red");
    Scene.Sprite top = princess.get(princess.size() - 1);
    assertThat(top.sc()).isEqualTo("shark");
    assertThat(top.clip()).isEqualTo("princesstower_red_top");
    List<Scene.Sprite> king = sprites(skinned, tower(9, "KingTower", true, 1), 1);
    assertThat(king.get(0).sc()).isEqualTo("shark");
    assertThat(king.get(0).clip()).isEqualTo("kingtower_blue");
    // The set's King has no turret child: its ruler is still posed in its place.
    Stage.KingPose pose = skinned.pose(tower(9, "KingTower", true, 1), 1);
    assertThat(pose.rulerExport()).isEqualTo("top_b");
    // The other side keeps the row's art.
    List<Scene.Sprite> own = sprites(skinned, tower(4, "PrincessTower", false, 0), 0);
    assertThat(own.get(0).sc()).isEqualTo("tower");
    assertThat(own.get(0).clip()).isEqualTo("base_b");
    assertThat(own.get(own.size() - 1).clip()).isEqualTo("top_b");
  }

  @Test
  @DisplayName("a set the bake left a side's export of out leaves that tower in the row's art")
  void missingExportKeepsTheRowsArt() {
    Map<Integer, Arena.SkinSet> sets =
        Map.of(
            SHARK,
            new Arena.SkinSet(
                "TowerSkin1", "shark", Arena.SkinNames.NONE,
                new Arena.SkinNames("princesstower_blue", null, null, null)));
    TowerSkins.Side[] sides = TowerSkins.of(replay(skin(1, List.of(SHARK), List.of(SHARK), SHARK)), sets);
    Stage partial = stage(sides);
    List<Scene.Sprite> red = sprites(partial, tower(3, "PrincessTower", false, 1), 0);
    assertThat(red.get(0).sc()).isEqualTo("tower");
    assertThat(partial.barAnchor(tower(3, "PrincessTower", false, 1), 0)).isEqualTo(-65f);
    List<Scene.Sprite> blue = sprites(partial, tower(3, "PrincessTower", false, 1), 1);
    assertThat(blue.get(0).clip()).isEqualTo("princesstower_blue");
    // The set names no top: none is drawn.
    assertThat(blue).noneMatch(sprite -> "top_b".equals(sprite.clip()));
  }
}
