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
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * Draws a 3D actor offscreen, as W-17 recommended (docs/findings/3d-pipeline.md): posed on the
 * processor by {@link Pose3d}, seen through the actor environment's orthographic camera into a
 * target with its own depth, then handed back as one image for the 2D draw order. Under an
 * orthographic camera the image does not depend on where in the arena the actor is.
 *
 * <p>Each mesh of the model is drawn with its own material's diffuse texture, over the one posed
 * vertex set. The shading is a stand-in for the game's {@code uber_pbr}: the diffuse texture lit by the
 * environment's main light, a Lambert term, and its ambient colour (docs/parity/README.md,
 * 3d-shading).
 */
final class ActorPainter implements AutoCloseable {

  /**
   * Game units a model unit covers on the ground. Not read: W-17's estimate that one unit is about a
   * tile, from the collision radius against the body's width (docs/parity/README.md, 3d-scale).
   */
  static final float GAME_UNITS_PER_MODEL_UNIT = 1000f;

  /** The offscreen target's largest side, in pixels. */
  private static final int MAX_PIXELS = 1024;

  private static final int MIN_PIXELS = 16;

  private static final String VERTEX =
      """
      attribute vec3 a_position;
      attribute vec3 a_normal;
      attribute vec2 a_texCoord0;
      uniform mat4 u_view;
      varying vec3 v_normal;
      varying vec2 v_uv;
      void main() {
        v_normal = a_normal;
        v_uv = a_texCoord0;
        gl_Position = u_view * vec4(a_position, 1.0);
      }
      """;

  private static final String FRAGMENT =
      """
      #ifdef GL_ES
      precision mediump float;
      #endif
      varying vec3 v_normal;
      varying vec2 v_uv;
      uniform sampler2D u_texture;
      uniform vec3 u_toLight;
      uniform vec3 u_light;
      uniform vec3 u_ambient;
      uniform float u_srgb;
      void main() {
        vec4 texel = texture2D(u_texture, v_uv);
        vec3 albedo = mix(texel.rgb, pow(texel.rgb, vec3(2.2)), u_srgb);
        float lambert = max(dot(normalize(v_normal), u_toLight), 0.0);
        vec3 lit = albedo * (pow(u_ambient, vec3(2.2)) + u_light * lambert);
        gl_FragColor = vec4(mix(lit, pow(lit, vec3(1.0 / 2.2)), u_srgb), 1.0);
      }
      """;

  private static final int FLOATS_A_VERTEX = 8;

  private final ShaderProgram shader = new ShaderProgram(VERTEX, FRAGMENT);

  private final ArtLibrary library;

  private final Map<String, Mesh> meshes = new HashMap<>();

  private final Map<String, Texture> textures = new HashMap<>();

  private final IntBuffer viewport = ints(16);

  private final IntBuffer bound = ints(16);

  private FrameBuffer target;

  private float[] positions = new float[0];

  private float[] normals = new float[0];

  private float[] vertices = new float[0];

  ActorPainter(ArtLibrary library) {
    this.library = library;
    if (!shader.isCompiled()) {
      throw new IllegalStateException("the actor shader failed: " + shader.getLog());
    }
  }

  /**
   * Half the side of the square an actor's image covers, in model units: enough for any vertex of
   * any frame of its clips, where its model node puts it.
   */
  static float halfSide(Actor3d actor) {
    float scale = Math.max(actor.modelScale[0], Math.max(actor.modelScale[1], actor.modelScale[2]));
    float height = Math.max(Math.abs(actor.low), Math.abs(actor.high));
    float offset =
        (float)
            Math.sqrt(
                actor.modelPos[0] * actor.modelPos[0]
                    + actor.modelPos[1] * actor.modelPos[1]
                    + actor.modelPos[2] * actor.modelPos[2]);
    return (float) Math.sqrt(actor.reach * actor.reach + height * height) * scale + offset;
  }

  /**
   * The view's matrix, column-major: x along the camera's right, y along its up and z along its
   * forward, each over the half side, so the square around the actor's origin fills the target.
   */
  static float[] view(Actor3d actor, float half) {
    float[] f = actor.cameraForward;
    float[] u = actor.cameraUp;
    float[] r = {f[1] * u[2] - f[2] * u[1], f[2] * u[0] - f[0] * u[2], f[0] * u[1] - f[1] * u[0]};
    return new float[] {
      r[0] / half, u[0] / half, f[0] / half, 0,
      r[1] / half, u[1] / half, f[1] / half, 0,
      r[2] / half, u[2] / half, f[2] / half, 0,
      0, 0, 0, 1
    };
  }

  /**
   * Draws an actor into the target, and leaves the framebuffer, viewport and depth test as it found
   * them.
   *
   * @param pixelsPerGameUnit the host's pixels a game unit covers, so the image is drawn at about
   *     the size it shows
   * @return the target's colour, the actor's origin at its centre, its up the image's up
   */
  Texture paint(Scene.Actor shown, Actor3d actor, float pixelsPerGameUnit) {
    float half = halfSide(actor);
    int side =
        Math.max(
            MIN_PIXELS,
            Math.min(MAX_PIXELS, (int) Math.ceil(2 * half * GAME_UNITS_PER_MODEL_UNIT * pixelsPerGameUnit)));
    Actor3d.State state = actor.states.get(shown.state());
    Actor3d.Clip clip = actor.clips.get(state.clip());
    int count = actor.vertexCount();
    if (positions.length < 3 * count) {
      positions = new float[3 * count];
      normals = new float[3 * count];
      vertices = new float[FLOATS_A_VERTEX * count];
    }
    Pose3d.skin(actor, Pose3d.world(actor, clip, shown.frame()), shown.yaw(), positions, normals);
    for (int v = 0; v < count; v++) {
      int at = FLOATS_A_VERTEX * v;
      vertices[at] = positions[3 * v];
      vertices[at + 1] = positions[3 * v + 1];
      vertices[at + 2] = positions[3 * v + 2];
      vertices[at + 3] = normals[3 * v];
      vertices[at + 4] = normals[3 * v + 1];
      vertices[at + 5] = normals[3 * v + 2];
      vertices[at + 6] = actor.uvs[2 * v];
      vertices[at + 7] = actor.uvs[2 * v + 1];
    }
    Mesh mesh = meshes.computeIfAbsent(actor.name, name -> mesh(actor));
    mesh.setVertices(vertices, 0, FLOATS_A_VERTEX * count);

    viewport.clear();
    Gdx.gl.glGetIntegerv(GL20.GL_VIEWPORT, viewport);
    bound.clear();
    Gdx.gl.glGetIntegerv(GL20.GL_FRAMEBUFFER_BINDING, bound);
    if (target == null || target.getWidth() != side) {
      if (target != null) {
        target.dispose();
      }
      target = new FrameBuffer(Pixmap.Format.RGBA8888, side, side, true);
      target.getColorBufferTexture().setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
    }
    target.bind();
    Gdx.gl.glViewport(0, 0, side, side);
    Gdx.gl.glClearColor(0, 0, 0, 0);
    Gdx.gl.glClearDepthf(1);
    Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
    Gdx.gl.glDisable(GL20.GL_BLEND);
    Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
    Gdx.gl.glDepthFunc(GL20.GL_LESS);
    Gdx.gl.glDepthMask(true);

    shader.bind();
    shader.setUniformMatrix4fv("u_view", view(actor, half), 0, 16);
    shader.setUniformi("u_texture", 0);
    float[] d = actor.lightDirection;
    shader.setUniformf("u_toLight", -d[0], -d[1], -d[2]);
    float[] c = actor.lightColor;
    float strength = actor.lightIntensity / (float) Math.PI;
    shader.setUniformf("u_light", c[0] * strength, c[1] * strength, c[2] * strength);
    float[] a = actor.ambient;
    shader.setUniformf("u_ambient", a[0], a[1], a[2]);
    for (Actor3d.Part part : actor.parts) {
      if (!state.shows(part, shown.frame())) {
        continue;
      }
      Actor3d.Texture diffuse = actor.textures.get(part.texture());
      texture(diffuse.file()).bind(0);
      shader.setUniformf("u_srgb", diffuse.srgb() ? 1f : 0f);
      mesh.render(shader, GL20.GL_TRIANGLES, part.first(), part.count());
    }

    Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
    Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, bound.get(0));
    Gdx.gl.glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
    Gdx.gl.glEnable(GL20.GL_BLEND);
    return target.getColorBufferTexture();
  }

  private static Mesh mesh(Actor3d actor) {
    Mesh mesh =
        new Mesh(
            false,
            actor.vertexCount(),
            actor.indices.length,
            new VertexAttribute(Usage.Position, 3, "a_position"),
            new VertexAttribute(Usage.Normal, 3, "a_normal"),
            new VertexAttribute(Usage.TextureCoordinates, 2, "a_texCoord0"));
    mesh.setIndices(actor.indices);
    return mesh;
  }

  private Texture texture(String diffuse) {
    return textures.computeIfAbsent(
        diffuse,
        file -> {
          byte[] png = library.actorTexture(file);
          Pixmap pixmap = new Pixmap(png, 0, png.length);
          Texture texture = new Texture(pixmap);
          texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
          texture.setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.Repeat);
          pixmap.dispose();
          return texture;
        });
  }

  private static IntBuffer ints(int count) {
    return ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
  }

  @Override
  public void close() {
    shader.dispose();
    meshes.values().forEach(Mesh::dispose);
    textures.values().forEach(Texture::dispose);
    if (target != null) {
      target.dispose();
    }
  }
}
