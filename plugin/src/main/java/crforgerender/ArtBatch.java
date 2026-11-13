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
      void main() {
        vec4 c = texture2D(u_texture, v_uv) * v_mul;
        gl_FragColor = vec4(c.rgb + v_add.rgb * c.a, c.a);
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
   * Not a clip's blend value: an image whose colour is already premultiplied by its alpha, laid with
   * {@code ONE, ONE_MINUS_SRC_ALPHA} (a 3D actor's offscreen image, {@link ActorPainter}).
   */
  static final int PREMULTIPLIED = -2;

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

  /**
   * The blend values prior tools named from SupercellFlash, and which W-15 did not check against
   * the client (docs/parity/README.md, blend-modes): 3 multiply, 4 screen, 8 add, the rest normal.
   * The bake leaves out any clip holding another value.
   */
  private void applyBlend(int value) {
    if (shader == maskShader) {
      Gdx.gl.glBlendFunc(GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA);
      return;
    }
    switch (value) {
      case PREMULTIPLIED -> Gdx.gl.glBlendFunc(GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA);
      case 3 -> Gdx.gl.glBlendFunc(GL20.GL_DST_COLOR, GL20.GL_ONE_MINUS_SRC_ALPHA);
      case 4 -> Gdx.gl.glBlendFunc(GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_COLOR);
      case 8 -> Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE);
      default -> Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    }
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
