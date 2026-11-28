package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.GL20;
import org.junit.jupiter.api.Test;

/** How a clip's blend value is laid, by client 16.402.20's stage: docs/findings/effects-colour.md. */
class ArtBatchTest {

  @Test
  void a_blend_value_takes_its_stage_mode_by_the_clients_table() {
    assertThat(ArtBatch.stageMode(0)).isZero();
    assertThat(ArtBatch.stageMode(1)).isZero();
    assertThat(ArtBatch.stageMode(2)).isZero();
    assertThat(ArtBatch.stageMode(3)).as("multiply").isEqualTo(2);
    assertThat(ArtBatch.stageMode(4)).as("screen").isEqualTo(3);
    assertThat(ArtBatch.stageMode(8)).as("additive").isEqualTo(1);
    assertThat(ArtBatch.stageMode(12)).as("opaque").isEqualTo(4);
    assertThat(ArtBatch.stageMode(15)).as("opaque").isEqualTo(4);
    assertThat(ArtBatch.stageMode(ArtBatch.PREMULTIPLIED)).isZero();
    assertThat(ArtBatch.stageMode(ArtBatch.STRAIGHT)).isZero();
  }

  @Test
  void a_values_low_six_bits_pick_the_mode_and_bit_0x40_hides_the_child() {
    assertThat(ArtBatch.stageMode(64 | 8)).as("additive, hidden").isEqualTo(1);
    assertThat(ArtBatch.stageMode(128 | 3)).as("bit 0x80 is not read").isEqualTo(2);
    assertThat(ArtBatch.hidden(64)).isTrue();
    assertThat(ArtBatch.hidden(64 | 12)).isTrue();
    assertThat(ArtBatch.hidden(8)).isFalse();
    assertThat(ArtBatch.hidden(0)).isFalse();
    assertThat(ArtBatch.hidden(ArtBatch.PREMULTIPLIED)).isFalse();
  }

  @Test
  void a_child_is_drawn_in_its_own_mode_ored_with_its_parents() {
    assertThat(ArtBatch.inherit(0, 8)).as("additive under normal").isEqualTo(1);
    assertThat(ArtBatch.inherit(1, 0)).as("normal under additive").isEqualTo(1);
    assertThat(ArtBatch.inherit(3, 8)).as("additive under screen draws screen").isEqualTo(3);
    assertThat(ArtBatch.inherit(1, 3)).as("multiply under additive draws screen").isEqualTo(3);
    assertThat(ArtBatch.inherit(4, 8)).as("additive under opaque").isEqualTo(5);
    assertThat(ArtBatch.inherit(4, 3)).as("multiply under opaque").isEqualTo(6);
  }

  @Test
  void each_stage_mode_lays_premultiplied_colour_by_the_pipeline_builders_factors() {
    assertThat(ArtBatch.blendFactors(0))
        .containsExactly(GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA, GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA);
    assertThat(ArtBatch.blendFactors(1)).containsExactly(GL20.GL_ONE, GL20.GL_ONE, GL20.GL_ZERO, GL20.GL_ONE);
    assertThat(ArtBatch.blendFactors(2))
        .containsExactly(
            GL20.GL_DST_COLOR, GL20.GL_ONE_MINUS_SRC_ALPHA, GL20.GL_DST_COLOR, GL20.GL_ONE_MINUS_SRC_ALPHA);
    assertThat(ArtBatch.blendFactors(3))
        .containsExactly(GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_COLOR, GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_COLOR);
    assertThat(ArtBatch.blendFactors(4)).as("blending off").isNull();
    assertThat(ArtBatch.blendFactors(5))
        .containsExactly(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA, GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    assertThat(ArtBatch.blendFactors(6)).as("the builder's default").isEqualTo(ArtBatch.blendFactors(0));
    assertThat(ArtBatch.blendFactors(7)).as("the builder's default").isEqualTo(ArtBatch.blendFactors(0));
  }
}
