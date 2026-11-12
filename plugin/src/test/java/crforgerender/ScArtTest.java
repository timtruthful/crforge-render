package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ScArtTest {

  /** A shape reaching 5 along x: the points (3, 0) and (-5, 0). */
  private static final String SHAPES = "\"shapes\":{\"100\":[[0,3,0,0,0,-5,0,0,0]]}";

  /**
   * {@code leaf} draws the shape. {@code left} and {@code right} place the leaf, and {@code top}
   * places all three. Matrix 0 is the identity, 1 scales by 2 and moves by 10, and 2 scales by -0.5
   * and moves by -1.
   */
  private static final String NESTED =
      """
      {"exports":{"leaf":1,"left":2,"right":3,"top":4},
       "matrices":[1,0,0,1,0,0, 2,0,0,2,10,0, -0.5,0,0,0.5,-1,0],
       "colors":[],"atlases":{},%s,
       "clips":{
        "1":{"fps":24,"labels":{},"children":[100],"blend":[0],"frames":[[0,0,0]]},
        "2":{"fps":24,"labels":{},"children":[1],"blend":[0],"frames":[[0,1,0]]},
        "3":{"fps":24,"labels":{},"children":[1],"blend":[0],"frames":[[0,2,0]]},
        "4":{"fps":24,"labels":{},"children":[2,3,1],"blend":[0,0,0],
          "frames":[[1,1,0],[0,2,0],[2,0,0]]}}}
      """
          .formatted(SHAPES);

  /** Worked by hand: 5, then 10 + 2 * 5, 1 + 0.5 * 5, and the furthest of top's three placements. */
  private static final Map<String, Float> REACHES =
      Map.of("leaf", 5f, "left", 20f, "right", 3.5f, "top", 17f);

  /** Clips nested {@code depth} deep, each placing the next on both its frames. */
  private static String chain(int depth) {
    String clip = "\"%d\":{\"fps\":24,\"labels\":{},\"children\":[%d],\"blend\":[0],\"frames\":[%s]}";
    StringJoiner clips = new StringJoiner(",");
    for (int id = 1; id < depth; id++) {
      clips.add(clip.formatted(id, id + 1, "[0,0,0],[0,0,0]"));
    }
    clips.add(clip.formatted(depth, 100, "[0,0,0]"));
    return """
        {"exports":{"top":1},"matrices":[1,0,0,1,0,0],"colors":[],"atlases":{},%s,"clips":{%s}}
        """
        .formatted(SHAPES, clips);
  }

  @Test
  @DisplayName("a clip's reach is the same whichever export asks first, and every time it is asked")
  void reachKeepsItsValue() {
    List<List<String>> orders =
        List.of(List.of("top", "right", "left", "leaf"), List.of("leaf", "left", "right", "top"));
    for (List<String> order : orders) {
      ScArt art = ScArt.parse(NESTED);
      for (String export : order) {
        assertThat(art.halfWidth(export)).isEqualTo(REACHES.get(export));
      }
      for (String export : order) {
        assertThat(art.halfWidth(export)).isEqualTo(REACHES.get(export));
      }
    }
  }

  @Test
  @DisplayName("an export the file does not hold reaches nothing")
  void unknownExport() {
    assertThat(ScArt.parse(NESTED).halfWidth("missing")).isZero();
  }

  @Test
  @DisplayName("a clip placed many times over is measured once, not once per placement")
  void deepNestingIsMeasuredOnce() {
    ScArt art = ScArt.parse(chain(60));
    float half = assertTimeoutPreemptively(Duration.ofSeconds(10), () -> art.halfWidth("top"));
    assertThat(half).isEqualTo(5f);
  }

  /**
   * {@code low} draws a shape whose points reach y -4 and 6; {@code moved} places it by matrix 1,
   * which scales by 2 and moves by 3 down; {@code both} places {@code moved} and, on its second frame
   * only, the shape at -50, which the first frame's bounds leave out.
   */
  private static final String TOPS =
      """
      {"exports":{"low":1,"moved":2,"both":3,"empty":4},
       "matrices":[1,0,0,1,0,0, 2,0,0,2,0,3, 1,0,0,1,0,-46],
       "colors":[],"atlases":{},
       "shapes":{"100":[[0,0,-4,0,0,1,6,0,0]]},
       "clips":{
        "1":{"fps":24,"labels":{},"children":[100],"blend":[0],"frames":[[0,0,0]]},
        "2":{"fps":24,"labels":{},"children":[1],"blend":[0],"frames":[[0,1,0]]},
        "3":{"fps":24,"labels":{},"children":[2,100],"blend":[0,0],"frames":[[0,0,0],[0,0,0,1,2,0]]},
        "4":{"fps":24,"labels":{},"children":[],"blend":[],"frames":[[]]}}}
      """;

  @Test
  @DisplayName("an export's top is the least y of its first frame, through nested placements")
  void topOfTheFirstFrame() {
    ScArt art = ScArt.parse(TOPS);
    assertThat(art.top("low")).isEqualTo(-4f);
    // 2 * -4 + 3.
    assertThat(art.top("moved")).isEqualTo(-5f);
    // The second frame's -50 is not the first frame's.
    assertThat(art.top("both")).isEqualTo(-5f);
    assertThat(art.top("empty")).isNaN();
    assertThat(art.top("none")).isNaN();
  }
}
