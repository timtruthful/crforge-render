package crforgerender;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes.Usage;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix4;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;

/**
 * The client's route for shadows on its high quality setting (docs/findings/character-shadow.md):
 * every silhouette goes into one half-resolution target, then that target is laid over the ground in
 * one colour. So shadows that overlap do not darken each other.
 */
final class ShadowPass implements AutoCloseable {

  /** Draws one silhouette into the current batch. */
  interface Painter {
    void paint(Scene.Silhouette silhouette, int bottomSide);
  }

  private static final String VERTEX =
      """
      attribute vec2 a_position;
      attribute vec2 a_texCoord0;
      varying vec2 v_uv;
      void main() {
        v_uv = a_texCoord0;
        gl_Position = vec4(a_position, 0.0, 1.0);
      }
      """;

  /** The fragment of the package's custom_shadow shader. */
  private static final String FRAGMENT =
      """
      #ifdef GL_ES
      precision mediump float;
      #endif
      varying vec2 v_uv;
      uniform sampler2D u_texture;
      uniform vec4 u_c;
      uniform vec2 u_offset;
      void main() {
        float sum = texture2D(u_texture, v_uv + u_offset).a
            + texture2D(u_texture, v_uv + vec2(-u_offset.x, u_offset.y)).a
            + texture2D(u_texture, v_uv - u_offset).a
            + texture2D(u_texture, v_uv + vec2(u_offset.x, -u_offset.y)).a;
        gl_FragColor = u_c * min(sum, 1.0);
      }
      """;

  private final Roster.ShadowLook look;

  private final ShaderProgram shader = new ShaderProgram(VERTEX, FRAGMENT);

  private final Mesh quad =
      new Mesh(
          true,
          4,
          0,
          new VertexAttribute(Usage.Position, 2, "a_position"),
          new VertexAttribute(Usage.TextureCoordinates, 2, "a_texCoord0"));

  private final IntBuffer viewport = ints(16);

  private final IntBuffer bound = ints(16);

  private FrameBuffer target;

  ShadowPass(Roster.ShadowLook look) {
    this.look = look;
    if (!shader.isCompiled()) {
      throw new IllegalStateException("the shadow shader failed: " + shader.getLog());
    }
    quad.setVertices(new float[] {-1, -1, 0, 0, 1, -1, 1, 0, 1, 1, 1, 1, -1, 1, 0, 1});
  }

  /** What the composite multiplies by, from a location's columns, as the client's composite does. */
  static float[] color(Roster.ShadowLook look) {
    return new float[] {look.r() / 510f, look.g() / 510f, look.b() / 510f, look.a() / 128f};
  }

  /**
   * How far the composite's samples lie from a point, as shares of the target.
   *
   * @param width the target's width in pixels
   * @param height the target's height in pixels
   * @return the x and y share
   */
  static float[] offset(Roster.ShadowLook look, int width, int height) {
    float distance = look.blurDistance() * 0.01f;
    return new float[] {
      100f / (distance * look.offsetX() * width), 100f / (distance * look.offsetY() * height)
    };
  }

  /** Paints a scene's silhouettes, if it has any. Leaves the framebuffer and viewport as it found. */
  void paint(Scene scene, ArtBatch batch, Matrix4 projection, Painter painter) {
    if (scene.items().stream().noneMatch(item -> item.silhouette() != null)) {
      return;
    }
    viewport.clear();
    Gdx.gl.glGetIntegerv(GL20.GL_VIEWPORT, viewport);
    bound.clear();
    Gdx.gl.glGetIntegerv(GL20.GL_FRAMEBUFFER_BINDING, bound);
    int width = Math.max(viewport.get(2) / 2, 1);
    int height = Math.max(viewport.get(3) / 2, 1);
    if (target == null || target.getWidth() != width || target.getHeight() != height) {
      if (target != null) {
        target.dispose();
      }
      target = new FrameBuffer(Pixmap.Format.RGBA8888, width, height, false);
      target.getColorBufferTexture().setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
    }

    target.bind();
    Gdx.gl.glViewport(0, 0, width, height);
    Gdx.gl.glClearColor(0, 0, 0, 0);
    Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
    batch.beginMask(projection);
    for (Scene.Item item : scene.items()) {
      if (item.silhouette() != null) {
        painter.paint(item.silhouette(), scene.bottomSide());
      }
    }
    batch.flush();

    Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, bound.get(0));
    Gdx.gl.glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
    composite(width, height);
    Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
  }

  private void composite(int width, int height) {
    float[] c = color(look);
    float[] offset = offset(look, width, height);
    Gdx.gl.glBlendFunc(GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA);
    target.getColorBufferTexture().bind(0);
    shader.bind();
    shader.setUniformi("u_texture", 0);
    shader.setUniformf("u_c", c[0], c[1], c[2], c[3]);
    shader.setUniformf("u_offset", offset[0], offset[1]);
    quad.render(shader, GL20.GL_TRIANGLE_FAN);
  }

  private static IntBuffer ints(int count) {
    return ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
  }

  @Override
  public void close() {
    shader.dispose();
    quad.dispose();
    if (target != null) {
      target.dispose();
    }
  }
}
