package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ScArtTest {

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

  @Test
  @DisplayName("a parsed file and a parsed roster are held unmodifiable, so one parse can serve many battles")
  void parsedArtIsUnmodifiable() {
    ScArt art = ScArt.parse(TOPS);
    assertThatThrownBy(() -> art.exports.put("other", 9)).isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> art.clips.remove(1)).isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> art.shapes.clear()).isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> art.atlases.clear()).isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> art.texts.clear()).isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> art.bounds.clear()).isInstanceOf(UnsupportedOperationException.class);
    Roster roster = Roster.parse("{\"rows\":{}}");
    assertThatThrownBy(() -> roster.rows.clear()).isInstanceOf(UnsupportedOperationException.class);
  }
}
