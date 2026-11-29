package crforgerender;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes.Usage;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.BufferUtils;
import java.nio.IntBuffer;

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

  /** The projection the batch was last begun with, which a clip mask's pass restores. */
  private final Matrix4 projection = new Matrix4();

  /** A clip mask's own target, the viewport's size, with a stencil: made on the first mask. */
  private FrameBuffer maskTarget;

  private final IntBuffer maskBound = BufferUtils.newIntBuffer(16);

  private final IntBuffer maskViewport = BufferUtils.newIntBuffer(16);

  /** Each clip mask's stage in turn: none, drawing its mask, drawing its content. */
  private int maskStage;

  private static final int MASK_NONE = 0;

  private static final int MASK_SHAPES = 1;

  private static final int MASK_CONTENT = 2;

  /**
   * Not a stage mode: an image whose colour is already premultiplied by its alpha, laid as a
   * clip's normal blend is (a 3D actor's offscreen image, {@link ActorPainter}).
   */
  static final int PREMULTIPLIED = -2;

  /**
   * Not a stage mode: an image whose colour is not premultiplied, which the shader premultiplies
   * before laying it as a clip's normal blend is (the HUD bake's glyph atlases, white on clear).
   */
  static final int STRAIGHT = -3;

  /**
   * The stage blend mode each {@code .sc} blend value's low six bits take, 16.402.20's table at {@code
   * 0x4404e8} read by the movie clip's child setup ({@code FUN_0133ee08} into {@code FUN_0133cbf0}): 0
   * normal, 1 additive, 2 multiply, 3 screen, 4 opaque. It has 16 entries. A mode is the three bits
   * {@code 0x380} of a display object's flags shifted down by 7, which the sprite's render ORs with its
   * parent's as it draws each child ({@code FUN_01352f60}), so a mode a child takes is its own OR the
   * modes of the clips holding it ({@link #inherit}).
   */
  private static final int[] STAGE_MODES = {0, 0, 0, 2, 3, 0, 0, 0, 1, 0, 0, 0, 4, 0, 0, 4};

  /**
   * The bit of a {@code .sc} blend value that hides its child: the child setup ({@code FUN_0133ee08})
   * sets the child's visible byte ({@code +0x8}, 1 from the display object's constructor {@code
   * FUN_0133c4d4}) to whether this bit is clear, and the sprite's render ({@code FUN_01352f60}) skips a
   * child whose byte is 0.
   */
  static final int HIDDEN = 0x40;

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
    this.projection.set(projection);
    shader.setUniformMatrix("u_projTrans", projection);
    shader.setUniformi("u_texture", 0);
    if (shader == artShader) {
      shader.setUniformf("u_straight", 0f);
    }
    Gdx.gl.glEnable(GL20.GL_BLEND);
    blend = -1;
    texture = null;
  }

  /**
   * Draws one strip of points: world x and y, packed multiply and add, u and v.
   *
   * @param mode the stage mode it is drawn in ({@link #inherit}), or {@link #PREMULTIPLIED} or {@link
   *     #STRAIGHT}
   */
  void strip(Texture atlas, int mode, float[] points, int count) {
    if (count < 3) {
      return;
    }
    if (atlas != texture
        || mode != blend
        || vertexCount + count > MAX_VERTICES
        || indexCount + (count - 2) * 3 > indices.length) {
      flush();
      texture = atlas;
      blend = mode;
      applyBlend(mode);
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
   * The stage blend mode of a clip's blend value, by its low six bits; normal for one of this batch's own
   * values, and for low bits past the table, which the bake refuses (the client reads past it).
   */
  static int stageMode(int value) {
    if (value < 0) {
      return 0;
    }
    int low = value & 0x3f;
    return low < STAGE_MODES.length ? STAGE_MODES[low] : 0;
  }

  /** Whether a clip's blend value hides its child ({@link #HIDDEN}). */
  static boolean hidden(int value) {
    return value >= 0 && (value & HIDDEN) != 0;
  }

  /**
   * The stage mode a child is drawn in: its own value's mode ORed with the mode its parent is drawn in,
   * as the sprite's render ORs the child's flags {@code & 0xbff} with the parent's ({@code FUN_01352f60}).
   * So a normal child takes its parent's mode, and two other modes combine bit by bit: an additive child
   * of a screen clip is drawn screen, an additive child of an opaque clip takes mode 5.
   */
  static int inherit(int parentMode, int value) {
    return parentMode | stageMode(value);
  }

  /**
   * The GL blend of a stage mode, as 16.402.20's stage pipeline builder ({@code FUN_0135ba4c}) sets it from
   * the mode's bits ({@code & 0x380}), colour then alpha: normal {@code ONE, ONE_MINUS_SRC_ALPHA};
   * additive {@code ONE, ONE} and alpha {@code ZERO, ONE}; multiply {@code DST_COLOR,
   * ONE_MINUS_SRC_ALPHA}; screen {@code ONE, ONE_MINUS_SRC_COLOR}; opaque with blending off; mode 5,
   * which only an OR of an additive and an opaque mode reaches, {@code SRC_ALPHA, ONE_MINUS_SRC_ALPHA};
   * modes 6 and 7 the builder's default, normal. Each adds. The GL layer takes the builder's pair as
   * colour then alpha: the GL pipeline's constructor ({@code FUN_01586240}) copies the descriptor whole,
   * 0x120 bytes on, so its fields {@code +0x174} to {@code +0x180} are the builder's source colour,
   * source alpha, destination colour and destination alpha.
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
      case 5 -> new int[] {
        GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA, GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA
      };
      default -> new int[] {
        GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA, GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA
      };
    };
  }

  /**
   * Sets the blend for a stage mode by the client's stage (docs/findings/effects-colour.md, "How the
   * client blends 2D art"), or for one of this batch's own values, laid as normal.
   */
  private void applyBlend(int mode) {
    if (shader == maskShader) {
      Gdx.gl.glEnable(GL20.GL_BLEND);
      Gdx.gl.glBlendFunc(GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA);
      return;
    }
    shader.setUniformf("u_straight", mode == STRAIGHT ? 1f : 0f);
    int[] factors = blendFactors(Math.max(mode, 0));
    if (factors == null) {
      Gdx.gl.glDisable(GL20.GL_BLEND);
      return;
    }
    Gdx.gl.glEnable(GL20.GL_BLEND);
    Gdx.gl.glBlendEquation(GL20.GL_FUNC_ADD);
    Gdx.gl.glBlendFuncSeparate(factors[0], factors[1], factors[2], factors[3]);
  }

  /**
   * Begins a clip's mask, at its {@code .sc} modifier 38: what is drawn next marks where its content may
   * show, and draws nothing, until {@link #clipMaskContent}. The client's stage draws a clip's mask
   * through a stencil; the target the host or harness draws into need not hold one, so the mask and its
   * content are drawn into this batch's own target, the viewport's size with a stencil, and laid over the
   * target at {@link #clipMaskEnd} as premultiplied art laid normally.
   */
  void clipMaskBegin() {
    flush();
    if (maskStage != MASK_NONE) {
      throw new IllegalStateException("a clip mask inside a clip mask");
    }
    maskViewport.clear();
    Gdx.gl.glGetIntegerv(GL20.GL_VIEWPORT, maskViewport);
    maskBound.clear();
    Gdx.gl.glGetIntegerv(GL20.GL_FRAMEBUFFER_BINDING, maskBound);
    int width = Math.max(1, maskViewport.get(2));
    int height = Math.max(1, maskViewport.get(3));
    if (maskTarget == null || maskTarget.getWidth() != width || maskTarget.getHeight() != height) {
      if (maskTarget != null) {
        maskTarget.dispose();
      }
      maskTarget = new FrameBuffer(Pixmap.Format.RGBA8888, width, height, true, true);
    }
    maskTarget.bind();
    Gdx.gl.glViewport(0, 0, width, height);
    Gdx.gl.glClearColor(0, 0, 0, 0);
    Gdx.gl.glClearStencil(0);
    Gdx.gl.glStencilMask(0xff);
    Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_STENCIL_BUFFER_BIT);
    Gdx.gl.glEnable(GL20.GL_STENCIL_TEST);
    Gdx.gl.glStencilFunc(GL20.GL_ALWAYS, 1, 0xff);
    Gdx.gl.glStencilOp(GL20.GL_KEEP, GL20.GL_KEEP, GL20.GL_REPLACE);
    Gdx.gl.glColorMask(false, false, false, false);
    maskStage = MASK_SHAPES;
  }

  /** Begins a clip mask's content, at its modifier 39: what is drawn next shows only where the mask covers. */
  void clipMaskContent() {
    flush();
    if (maskStage != MASK_SHAPES) {
      throw new IllegalStateException("a clip mask's content with no mask begun");
    }
    Gdx.gl.glColorMask(true, true, true, true);
    Gdx.gl.glStencilFunc(GL20.GL_EQUAL, 1, 0xff);
    Gdx.gl.glStencilOp(GL20.GL_KEEP, GL20.GL_KEEP, GL20.GL_KEEP);
    maskStage = MASK_CONTENT;
  }

  /** Ends a clip mask, at its modifier 40: lays its content over the target it was begun on. */
  void clipMaskEnd() {
    flush();
    if (maskStage == MASK_NONE) {
      throw new IllegalStateException("a clip mask's end with no mask begun");
    }
    Gdx.gl.glDisable(GL20.GL_STENCIL_TEST);
    Gdx.gl.glColorMask(true, true, true, true);
    Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, maskBound.get(0));
    Gdx.gl.glViewport(maskViewport.get(0), maskViewport.get(1), maskViewport.get(2), maskViewport.get(3));
    maskStage = MASK_NONE;
    // The target's texels fill the viewport one to one: clip space's corners, its bottom row first.
    float mul = Color.toFloatBits(255, 255, 255, 255);
    float add = Color.toFloatBits(0, 0, 0, 255);
    float[] quad = {-1, -1, mul, add, 0, 0, 1, -1, mul, add, 1, 0, -1, 1, mul, add, 0, 1, 1, 1, mul, add, 1, 1};
    shader.setUniformMatrix("u_projTrans", IDENTITY);
    strip(maskTarget.getColorBufferTexture(), PREMULTIPLIED, quad, 4);
    flush();
    shader.setUniformMatrix("u_projTrans", projection);
  }

  private static final Matrix4 IDENTITY = new Matrix4();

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
    if (maskTarget != null) {
      maskTarget.dispose();
    }
    artShader.dispose();
    maskShader.dispose();
  }
}
