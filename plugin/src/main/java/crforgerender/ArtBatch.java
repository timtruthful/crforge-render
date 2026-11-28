package crforgerender;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes.Usage;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix4;

/**
 * Draws triangle strips with the art's colour transform: a multiply and an add per vertex, which
 * libGDX's own batches do not carry. It flushes when the atlas or the blend changes, so paint order
 * holds.
 *
 * <p>Colour is premultiplied by alpha throughout, as client 16.402.20's stage draws 2D art
 * (docs/findings/effects-colour.md, "How the client blends 2D art"): an atlas's texels are premultiplied,
 * the stage's shader ({@code builtin_stage}, its {@code BASIC} variant) gives {@code texel × (mul.rgb ×
 * mul.a, mul.a) + (add.rgb × mul.a, 0) × texel.a}, and each blend mode's factors take that colour.
 */
final class ArtBatch implements AutoCloseable {

  private static final String VERTEX =
      """
      attribute vec4 a_position;
      attribute vec4 a_mul;
      attribute vec4 a_add;
      attribute vec2 a_texCoord0;
      uniform mat4 u_projTrans;
      varying vec4 v_mul;
      varying vec4 v_add;
      varying vec2 v_uv;
      void main() {
        v_mul = a_mul;
        v_add = a_add;
        v_uv = a_texCoord0;
        gl_Position = u_projTrans * a_position;
      }
      """;

  private static final String FRAGMENT =
      """
      #ifdef GL_ES
      precision mediump float;
      #endif
      varying vec4 v_mul;
      varying vec4 v_add;
      varying vec2 v_uv;
      uniform sampler2D u_texture;
      uniform float u_straight;
      void main() {
        vec4 t = texture2D(u_texture, v_uv);
        t.rgb *= mix(1.0, t.a, u_straight);
        gl_FragColor = vec4(t.rgb * v_mul.rgb * v_mul.a + v_add.rgb * (v_mul.a * t.a), t.a * v_mul.a);
      }
      """;

  /** The silhouette pass: only how much of the art covers a point. */
  private static final String MASK_FRAGMENT =
      """
      #ifdef GL_ES
      precision mediump float;
      #endif
      varying vec4 v_mul;
      varying vec2 v_uv;
      uniform sampler2D u_texture;
      void main() {
        gl_FragColor = vec4(0.0, 0.0, 0.0, texture2D(u_texture, v_uv).a * v_mul.a);
      }
      """;

  private static final int FLOATS_A_VERTEX = 6;

  private static final int MAX_VERTICES = 16384;

  private final Mesh mesh =
      new Mesh(
          false,
          MAX_VERTICES,
          MAX_VERTICES * 3,
          new VertexAttribute(Usage.Position, 2, "a_position"),
          new VertexAttribute(Usage.ColorPacked, 4, "a_mul"),
          new VertexAttribute(Usage.ColorPacked, 4, "a_add"),
          new VertexAttribute(Usage.TextureCoordinates, 2, "a_texCoord0"));

  private final ShaderProgram artShader = new ShaderProgram(VERTEX, FRAGMENT);

  private final ShaderProgram maskShader = new ShaderProgram(VERTEX, MASK_FRAGMENT);

  private ShaderProgram shader = artShader;

  private final float[] vertices = new float[MAX_VERTICES * FLOATS_A_VERTEX];

  private final short[] indices = new short[MAX_VERTICES * 3];

  private int vertexCount;

  private int indexCount;

  private Texture texture;

  private int blend = -1;

  /**
   * Not a clip's blend value: an image whose colour is already premultiplied by its alpha, laid as a
   * clip's normal blend is (a 3D actor's offscreen image, {@link ActorPainter}).
   */
  static final int PREMULTIPLIED = -2;

  /**
   * Not a clip's blend value: an image whose colour is not premultiplied, which the shader premultiplies
   * before laying it as a clip's normal blend is (the HUD bake's glyph atlases, white on clear).
   */
  static final int STRAIGHT = -3;

  /**
   * The stage blend mode each {@code .sc} blend value's low six bits take, 16.402.20's table at {@code
   * 0x4404e8} read by the movie clip's child setup ({@code FUN_0133ee08} into {@code FUN_0133cbf0}): 0
   * normal, 1 additive, 2 multiply, 3 screen, 4 opaque. It has 16 entries.
   */
  private static final int[] STAGE_MODES = {0, 0, 0, 2, 3, 0, 0, 0, 1, 0, 0, 0, 4, 0, 0, 4};

  ArtBatch() {
    if (!artShader.isCompiled()) {
      throw new IllegalStateException("the art shader failed: " + artShader.getLog());
    }
    if (!maskShader.isCompiled()) {
      throw new IllegalStateException("the mask shader failed: " + maskShader.getLog());
    }
  }

  void begin(Matrix4 projection) {
    start(artShader, projection);
  }

  /** As {@link #begin}, for silhouettes: coverage alone, whatever a clip's blend says. */
  void beginMask(Matrix4 projection) {
    start(maskShader, projection);
  }

  private void start(ShaderProgram program, Matrix4 projection) {
    shader = program;
    shader.bind();
    shader.setUniformMatrix("u_projTrans", projection);
    shader.setUniformi("u_texture", 0);
    if (shader == artShader) {
      shader.setUniformf("u_straight", 0f);
    }
    Gdx.gl.glEnable(GL20.GL_BLEND);
    blend = -1;
    texture = null;
  }

  /** Draws one strip of points: world x and y, packed multiply and add, u and v. */
  void strip(Texture atlas, int blendValue, float[] points, int count) {
    if (count < 3) {
      return;
    }
    if (atlas != texture
        || blendValue != blend
        || vertexCount + count > MAX_VERTICES
        || indexCount + (count - 2) * 3 > indices.length) {
      flush();
      texture = atlas;
      blend = blendValue;
      applyBlend(blendValue);
    }
    System.arraycopy(points, 0, vertices, vertexCount * FLOATS_A_VERTEX, count * FLOATS_A_VERTEX);
    for (int i = 0; i < count - 2; i++) {
      indices[indexCount++] = (short) (vertexCount + i);
      indices[indexCount++] = (short) (vertexCount + i + 1);
      indices[indexCount++] = (short) (vertexCount + i + 2);
    }
    vertexCount += count;
  }

  /** The stage blend mode of a clip's blend value, or of one of this batch's own values (normal). */
  static int stageMode(int value) {
    return value >= 0 && value < STAGE_MODES.length ? STAGE_MODES[value] : 0;
  }

  /**
   * The GL blend of a stage mode, as 16.402.20's stage pipeline builder ({@code FUN_0135ba4c}) sets it,
   * colour then alpha: normal {@code ONE, ONE_MINUS_SRC_ALPHA}; additive {@code ONE, ONE} and alpha
   * {@code ZERO, ONE}; multiply {@code DST_COLOR, ONE_MINUS_SRC_ALPHA}; screen {@code ONE,
   * ONE_MINUS_SRC_COLOR}; opaque with blending off. Each adds.
   *
   * @return source and destination colour, then alpha, factors; null for blending off
   */
  static int[] blendFactors(int mode) {
    return switch (mode) {
      case 1 -> new int[] {GL20.GL_ONE, GL20.GL_ONE, GL20.GL_ZERO, GL20.GL_ONE};
      case 2 -> new int[] {
        GL20.GL_DST_COLOR, GL20.GL_ONE_MINUS_SRC_ALPHA, GL20.GL_DST_COLOR, GL20.GL_ONE_MINUS_SRC_ALPHA
      };
      case 3 -> new int[] {
        GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_COLOR, GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_COLOR
      };
      case 4 -> null;
      default -> new int[] {
        GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA, GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA
      };
    };
  }

  /**
   * Sets the blend for a clip's blend value by the client's stage (docs/findings/effects-colour.md, "How
   * the client blends 2D art"). The bake leaves out any clip holding a value it has not checked.
   */
  private void applyBlend(int value) {
    if (shader == maskShader) {
      Gdx.gl.glEnable(GL20.GL_BLEND);
      Gdx.gl.glBlendFunc(GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA);
      return;
    }
    shader.setUniformf("u_straight", value == STRAIGHT ? 1f : 0f);
    int[] factors = blendFactors(stageMode(value));
    if (factors == null) {
      Gdx.gl.glDisable(GL20.GL_BLEND);
      return;
    }
    Gdx.gl.glEnable(GL20.GL_BLEND);
    Gdx.gl.glBlendEquation(GL20.GL_FUNC_ADD);
    Gdx.gl.glBlendFuncSeparate(factors[0], factors[1], factors[2], factors[3]);
  }

  void flush() {
    if (indexCount == 0) {
      return;
    }
    texture.bind(0);
    mesh.setVertices(vertices, 0, vertexCount * FLOATS_A_VERTEX);
    mesh.setIndices(indices, 0, indexCount);
    mesh.render(shader, GL20.GL_TRIANGLES, 0, indexCount);
    vertexCount = 0;
    indexCount = 0;
  }

  @Override
  public void close() {
    mesh.dispose();
    artShader.dispose();
    maskShader.dispose();
  }
}
