package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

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

class ShadowTest {

  private static final String SC =
      """
      {"exports":{"u_idle1_1":1,"u_idle1_2":1,"u_idle1_3":1,"u_idle1_4":1,"u_idle1_5":1},
       "matrices":[1,0,0,1,0,0],"colors":[255,255,255,255,0,0,0],
       "atlases":{"0":{"file":"a.png","width":8,"height":8}},
       "shapes":{"100":[[0,0,0,0,0,1,0,1,0,0,1,0,1]]},
       "clips":{"1":{"fps":24,"labels":{},"children":[100],"blend":[0],"frames":[[0,0,0]]}}}
      """;

  private static final String LOOK =
      "\"shadowLook\":{\"r\":0,\"g\":30,\"b\":0,\"a\":55,\"offsetX\":100,\"offsetY\":200,"
          + "\"blurDistance\":170}";

  private static final ArtLibrary LIBRARY =
      new ArtLibrary() {
        private final ScArt art = ScArt.parse(SC);

        @Override
        public ScArt art(String sc) {
          return art;
        }

        @Override
        public byte[] atlas(String file) {
          throw new UnsupportedOperationException();
        }
      };

  private static String row(String kind, String extra, String shadow) {
    return "{\"kind\":\"" + kind + "\",\"sc\":\"s\",\"blue\":\"u\",\"red\":\"u\",\"scalePercent\":50,"
        + "\"blueClips\":{\"tokens\":{\"idle1\":[1,2,3,4,5]}},\"redClips\":{\"tokens\":{\"idle1\":[1,2,3,4,5]}}"
        + extra + (shadow == null ? "" : ",\"shadow\":" + shadow) + "}";
  }

  private static final String KNIGHT = "{\"scaleX\":80,\"scaleY\":60,\"skew\":25,\"x\":-5,\"y\":-10}";

  private static Scene.Units units(String rows, String look) {
    return new Scene.Units(
        Roster.parse("{\"rows\":{" + rows + "}" + (look == null ? "" : "," + look) + "}"), LIBRARY);
  }

  private static EntityFrame unit(String name, int headingX, int headingY) {
    return new EntityFrame(
        7, EntityKind.TROOP, 0, name, 1000, 2000, 500, 50, 100, 0, 0, false, false, EntityState.STANDING,
        false, false, false, 0, 0, headingX, headingY, 0, 0, 0, List.of(), false,
        EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
        ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
        DashTimerFrame.NONE);
  }

  private static TickFrame tick(EntityFrame... entities) {
    return new TickFrame(1, 50, false, -1, List.of(entities), false, 0, List.of(), 0, 0, 0, 0, 0,
        List.of(), List.of(), List.of(), List.of(), List.of());
  }

  private static Scene scene(Scene.Units units, EntityFrame entity, int bottomSide) {
    TickFrame frame = tick(entity);
    units.tick(frame, bottomSide);
    return Scene.of(null, frame, 1f, units, bottomSide);
  }

  private static Scene.Silhouette silhouette(Scene scene) {
    return scene.items().get(0).silhouette();
  }

  @Test
  @DisplayName("a silhouette is the body's clip, upside down and leaning, under everything else")
  void silhouetteOfBody() {
    Scene scene =
        scene(units("\"Knight\":" + row("CHARACTER", "", KNIGHT), LOOK), unit("Knight", 0, 0), 0);
    Scene.Sprite body =
        scene.items().stream().map(Scene.Item::sprite).filter(s -> s != null).findFirst().orElseThrow();
    Scene.Silhouette shape = silhouette(scene);
    assertThat(shape.clip()).isEqualTo(body.clip());
    assertThat(shape.frame()).isEqualTo(body.frame());
    assertThat(shape.x()).isEqualTo(body.x());
    assertThat(shape.y()).isEqualTo(body.y());
    // 40 game units a clip unit, at the row's scale of 50%.
    assertThat(shape.a()).isCloseTo(20 * 0.8f, within(1e-4f));
    assertThat(shape.d()).isCloseTo(-20 * 0.6f, within(1e-4f));
    // The lean and the offset do not take the row's scale.
    assertThat(shape.c()).isCloseTo(40 * 0.25f, within(1e-4f));
    assertThat(shape.offsetX()).isEqualTo(40f * -5);
    assertThat(shape.offsetY()).isEqualTo(40f * -10);
  }

  @Test
  @DisplayName("effects on the client's layers under Shadow paint under the silhouettes, Ground's over them")
  void effectLayersAroundSilhouettes() {
    Scene.Units units = units("\"Knight\":" + row("CHARACTER", "", KNIGHT), LOOK);
    TickFrame frame = tick(unit("Knight", 0, 0));
    units.tick(frame, 0);
    Scene.Overlay overlay =
        new Scene.Overlay() {
          @Override
          public void paint(float alpha, int bottomSide, java.util.function.BiConsumer<String, Scene.Sprite> add) {
            for (String layer : List.of("Ground", "Base", "Background1")) {
              add.accept(layer, new Scene.Sprite(-1, 0, layer, "fx", layer, 0, false, 0, 0, 0, 40f, 0f, 0, 1f, false));
            }
          }

          @Override
          public boolean drawsArea(EntityFrame entity) {
            return false;
          }
        };
    List<String> order =
        Scene.of(null, frame, 1f, units, 0, overlay).items().stream()
            .filter(item -> item.bar() == null)
            .map(item -> item.silhouette() != null ? "silhouette" : item.sprite().row())
            .toList();
    assertThat(order).containsExactly("Base", "Background1", "silhouette", "Ground", "Knight");
  }

  @Test
  @DisplayName("a mirrored body mirrors only the silhouette's width")
  void mirroredBody() {
    boolean seen = false;
    for (int[] heading : new int[][] {{1, 0}, {-1, 0}}) {
      Scene scene = scene(units("\"Knight\":" + row("CHARACTER", "", KNIGHT), LOOK), unit("Knight", heading[0], heading[1]), 0);
      Scene.Sprite body =
          scene.items().stream().map(Scene.Item::sprite).filter(s -> s != null).findFirst().orElseThrow();
      Scene.Silhouette shape = silhouette(scene);
      assertThat(shape.a() < 0).isEqualTo(body.mirrored());
      assertThat(shape.c()).isPositive();
      assertThat(shape.offsetX()).isNegative();
      seen |= body.mirrored();
    }
    assertThat(seen).isTrue();
  }

  @Test
  @DisplayName("a flying row's negative height stays upright, on the ground under the lifted body")
  void flyingRow() {
    String row = row("CHARACTER", ",\"flyingHeight\":1500", "{\"scaleX\":85,\"scaleY\":-60,\"skew\":0,\"x\":0,\"y\":20}");
    Scene scene = scene(units("\"Minion\":" + row, LOOK), unit("Minion", 0, 0), 0);
    Scene.Silhouette shape = silhouette(scene);
    assertThat(shape.d()).isPositive();
    assertThat(shape.y()).isEqualTo(2000f);
    assertThat(shape.offsetY()).isEqualTo(800f);
  }

  @Test
  @DisplayName("a row with no shadow height takes its width, as the client's loader does")
  void heightDefaultsToWidth() {
    Roster roster =
        Roster.parse(
            "{\"rows\":{\"K\":" + row("CHARACTER", "", "{\"scaleX\":80,\"scaleY\":0,\"skew\":0,\"x\":0,\"y\":0}") + "}}");
    assertThat(roster.row("K").shadow().scaleY()).isEqualTo(80);
  }

  @Test
  @DisplayName("no silhouette for a row without one, or a roster with no look")
  void noneWithoutColumns() {
    Scene without = scene(units("\"Knight\":" + row("CHARACTER", "", null), LOOK), unit("Knight", 0, 0), 0);
    assertThat(without.items()).noneMatch(item -> item.silhouette() != null);
    Scene noLook = scene(units("\"Knight\":" + row("CHARACTER", "", KNIGHT), null), unit("Knight", 0, 0), 0);
    assertThat(noLook.items()).noneMatch(item -> item.silhouette() != null);
  }

  @Test
  @DisplayName("the composite's colour and spread follow the client's formula")
  void compositeValues() {
    Roster.ShadowLook look = new Roster.ShadowLook(0, 30, 0, 55, 100, 200, 170);
    assertThat(ShadowPass.color(look))
        .containsExactly(new float[] {0, 30 / 510f, 0, 55 / 128f}, within(1e-6f));
    float[] offset = ShadowPass.offset(look, 200, 400);
    assertThat(offset[0]).isCloseTo(100f / (1.7f * 100 * 200), within(1e-6f));
    assertThat(offset[1]).isCloseTo(100f / (1.7f * 200 * 400), within(1e-6f));
  }
}
