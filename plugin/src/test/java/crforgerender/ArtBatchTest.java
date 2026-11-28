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
  }
}
