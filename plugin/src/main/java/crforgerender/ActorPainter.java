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
import java.util.function.Predicate;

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
 *
 * <p>An effect material's mesh ({@code vfx_mask2}, the hero Wizard's wings) is drawn after the opaque
 * ones, by the game's own shader's sums, blended by the material's blend mode as client 16.402.20
 * maps it, depth-tested against the opaque meshes but not writing depth (docs/findings/3d-more-actors.md,
 * "The hero Wizard's wings"). The target holds colour premultiplied by its alpha, so a part added
 * onto nothing still shows when the image is laid over the arena.
 *
 * <p>An {@code uber_pbr} material blended by its alpha (the hero Berserker's bear mask) is drawn
 * after the opaque parts too, by the same stand-in shading, its alpha the diffuse texture's as the
 * game's shader has it, blended as client 16.402.20 blends a {@code .rmat} field 6 of 5, culling the
 * faces its field 7 names, depth-tested but not writing depth (approximated: the client's depth
 * write for it is not read; docs/findings/3d-more-actors.md, "Alpha uber_pbr").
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
      uniform float u_alpha;
      void main() {
        vec4 texel = texture2D(u_texture, v_uv);
        vec3 albedo = mix(texel.rgb, pow(texel.rgb, vec3(2.2)), u_srgb);
        float lambert = max(dot(normalize(v_normal), u_toLight), 0.0);
        vec3 lit = albedo * (pow(u_ambient, vec3(2.2)) + u_light * lambert);
        gl_FragColor = vec4(mix(lit, pow(lit, vec3(1.0 / 2.2)), u_srgb), mix(1.0, texel.a, u_alpha));
      }
      """;

  /**
   * The fragment shader of {@code sc3d/shaders/vfx_mask2.frag.shader}, its sixteen variants as one:
   * each keyword is a uniform switch, and each sum is the game's, in the same order. Its time is
   * the battle's, in seconds (approximated: the game's {@code u_lightDirectionTime.w} is not read).
   */
  static final String EFFECT_FRAGMENT =
      """
      #ifdef GL_ES
      precision highp float;
      #endif
      varying vec2 v_uv;
      uniform sampler2D u_mainTex;
      uniform sampler2D u_maskTex;
      uniform sampler2D u_distortionTex;
      uniform sampler2D u_dissolveTex;
      uniform sampler2D u_maskTex2;
      uniform vec4 mainTex_UV;
      uniform vec2 main_speedxy;
      uniform vec4 mainColor;
      uniform vec4 maskTex_UV;
      uniform vec4 mask_speedxy_pow_mul;
      uniform vec4 mask_rgba_selector;
      uniform vec4 distortionTex_UV;
      uniform vec4 dist_speedxy_wmain_wmask;
      uniform vec4 dist_rgba_selector;
      uniform vec4 dissolveTex_UV;
      uniform vec2 disv_speedxy;
      uniform vec4 disv_rgba_selector;
      uniform float disv_amount;
      uniform float disv_edge_hardness;
      uniform float u_time;
      uniform float u_colorAsAlpha;
      uniform float u_distortion;
      uniform float u_dissolve;
      uniform float u_mask2Dissolve;
      void main() {
        float distortion = 0.0;
        if (u_distortion > 0.5) {
          distortion = dot(texture2D(u_distortionTex, v_uv * distortionTex_UV.xy + distortionTex_UV.zw
              + dist_speedxy_wmain_wmask.xy * u_time), dist_rgba_selector);
        }
        vec4 mainTexel = texture2D(u_mainTex, v_uv * mainTex_UV.xy + mainTex_UV.zw + main_speedxy * u_time
            + vec2(distortion * dist_speedxy_wmain_wmask.z));
        float mask = clamp(pow(dot(texture2D(u_maskTex, v_uv * maskTex_UV.xy + maskTex_UV.zw
            + mask_speedxy_pow_mul.xy * u_time + vec2(distortion * dist_speedxy_wmain_wmask.w)),
            mask_rgba_selector), mask_speedxy_pow_mul.z) * mask_speedxy_pow_mul.w, 0.0, 1.0);
        vec4 colour = mainColor;
        if (u_colorAsAlpha > 0.5) {
          colour.a = colour.a * mainTexel.x;
        } else {
          colour = mainTexel * mainColor;
        }
        colour.a = colour.a * mask;
        if (u_dissolve > 0.5) {
          float dissolve = smoothstep(disv_edge_hardness, 1.0 - disv_edge_hardness,
              clamp((dot(texture2D(u_dissolveTex, v_uv * dissolveTex_UV.xy + dissolveTex_UV.zw
              + disv_speedxy * u_time), disv_rgba_selector) + 1.0) - disv_amount * 2.0, 0.0, 1.0));
          if (u_mask2Dissolve > 0.5) {
            dissolve = mix(dissolve, 1.0, texture2D(u_maskTex2, v_uv).x);
          }
          colour.a = colour.a * dissolve;
        }
        gl_FragColor = colour;
      }
      """;

  /** The effect shader's texture units, by slot. */
  private static final Map<String, Integer> UNITS =
      Map.of("mainTex", 0, "maskTex", 1, "distortionTex", 2, "dissolveTex", 3, "maskTex2", 4);

  private static final int FLOATS_A_VERTEX = 8;

  private final ShaderProgram shader = new ShaderProgram(VERTEX, FRAGMENT);

  /** Compiled when an effect part is first drawn, so an actor without one never needs it. */
  private ShaderProgram effectShader;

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
   * any frame of its clips, where its model node puts it, and of its riders', wherever their bones
   * take them.
   */
  static float halfSide(Actor3d actor) {
    float half = ownHalfSide(actor);
    for (Actor3d.Rider rider : actor.riders) {
      half = Math.max(half, rider.boneReach() + ownHalfSide(rider.actor()));
    }
    return half;
  }

  private static float ownHalfSide(Actor3d actor) {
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
   * @param seconds the battle's time, which moves an effect material's textures
   * @return the target's colour, premultiplied by its alpha, the actor's origin at its centre, its
   *     up the image's up
   */
  Texture paint(Scene.Actor shown, Actor3d actor, float pixelsPerGameUnit, float seconds) {
    float half = halfSide(actor);
    int side =
        Math.max(
            MIN_PIXELS,
            Math.min(MAX_PIXELS, (int) Math.ceil(2 * half * GAME_UNITS_PER_MODEL_UNIT * pixelsPerGameUnit)));
    Actor3d.State state = actor.states.get(shown.state());
    Actor3d.Clip clip = actor.clips.get(state.clip());
    float[][] world = Pose3d.world(actor, clip, shown.frame());
    Mesh mesh = posed(actor, world, null, shown.yaw());
    // Each rider at its bone (docs/findings/3d-more-actors.md, "Mount points"), drawn into the same
    // target with the same depth, so the carrier and its riders hide each other where they overlap.
    int riders = actor.riders.size();
    Mesh[] riderMeshes = new Mesh[riders];
    Actor3d.State[] riderStates = new Actor3d.State[riders];
    for (int k = 0; k < riders; k++) {
      Actor3d rider = actor.riders.get(k).actor();
      Scene.RiderPose pose = shown.riders().get(k);
      riderStates[k] = rider.states.get(pose.state());
      Actor3d.Clip riderClip = rider.clips.get(riderStates[k].clip());
      riderMeshes[k] =
          posed(
              rider,
              Pose3d.world(rider, riderClip, pose.frame()),
              Pose3d.mount(actor, world[actor.riders.get(k).node()]),
              shown.yaw());
    }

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
    shader.setUniformf("u_alpha", 0f);
    opaque(actor, mesh, part -> shown.shows(state, part), false);
    for (int k = 0; k < riders; k++) {
      Actor3d.State riderState = riderStates[k];
      Scene.RiderPose pose = shown.riders().get(k);
      opaque(actor.riders.get(k).actor(), riderMeshes[k], part -> pose.shows(riderState, part), false);
    }
    // The alpha-blended uber_pbr parts, in the model's order, the carrier's then each rider's. The
    // client's order for its transparent meshes is not read.
    Gdx.gl.glEnable(GL20.GL_BLEND);
    Gdx.gl.glBlendFuncSeparate(
        GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA, GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA);
    Gdx.gl.glDepthMask(false);
    shader.setUniformf("u_alpha", 1f);
    opaque(actor, mesh, part -> shown.shows(state, part), true);
    for (int k = 0; k < riders; k++) {
      Actor3d.State riderState = riderStates[k];
      Scene.RiderPose pose = shown.riders().get(k);
      opaque(actor.riders.get(k).actor(), riderMeshes[k], part -> pose.shows(riderState, part), true);
    }
    boolean[] effectBound = {false};
    effects(actor, mesh, part -> shown.shows(state, part), half, seconds, effectBound, actor);
    for (int k = 0; k < riders; k++) {
      Actor3d.State riderState = riderStates[k];
      Scene.RiderPose pose = shown.riders().get(k);
      effects(
          actor.riders.get(k).actor(), riderMeshes[k], part -> pose.shows(riderState, part), half, seconds, effectBound, actor);
    }

    Gdx.gl.glDisable(GL20.GL_CULL_FACE);
    Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
    Gdx.gl.glDepthMask(true);
    Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, bound.get(0));
    Gdx.gl.glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
    Gdx.gl.glEnable(GL20.GL_BLEND);
    return target.getColorBufferTexture();
  }

  /**
   * Poses an actor's vertices, skinned at a pose, placed by place when not null and turned by the
   * yaw, into its mesh.
   */
  private Mesh posed(Actor3d actor, float[][] world, float[] place, float yaw) {
    int count = actor.vertexCount();
    if (positions.length < 3 * count) {
      positions = new float[3 * count];
      normals = new float[3 * count];
      vertices = new float[FLOATS_A_VERTEX * count];
    }
    Pose3d.skin(actor, world, place, yaw, positions, normals);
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
    return mesh;
  }

  /**
   * An actor's opaque parts that show, or with alpha its alpha-blended {@code uber_pbr} ones, each
   * with its material's diffuse texture; a blended one culls the faces its material names.
   */
  private void opaque(Actor3d actor, Mesh mesh, Predicate<Actor3d.Part> shows, boolean alpha) {
    for (Actor3d.Part part : actor.parts) {
      Actor3d.Texture diffuse = actor.textures.get(part.texture());
      if (diffuse.effect() != null || diffuse.alpha() != alpha || !shows.test(part)) {
        continue;
      }
      cull(diffuse.cull());
      texture(diffuse.file()).bind(0);
      shader.setUniformf("u_srgb", diffuse.srgb() ? 1f : 0f);
      mesh.render(shader, GL20.GL_TRIANGLES, part.first(), part.count());
    }
  }

  /**
   * Culls the faces a part's material names, as the client's GL state code does for its pass's cull
   * mode ({@code FUN_0156de1c}). Front faces wind counter-clockwise, as glTF has them and GL takes by
   * default; the client's own front winding is not read (Believed).
   */
  private static void cull(String faces) {
    if (faces.equals("none")) {
      Gdx.gl.glDisable(GL20.GL_CULL_FACE);
    } else {
      Gdx.gl.glEnable(GL20.GL_CULL_FACE);
      Gdx.gl.glCullFace(faces.equals("back") ? GL20.GL_BACK : GL20.GL_FRONT);
    }
  }

  /**
   * The effect parts, in the model's order, over the opaque ones: each blended into the target by its
   * blend mode, its colour premultiplied as the target's is (the alpha channel takes {@code ONE,
   * ONE_MINUS_SRC_ALPHA} for {@code alpha} and is left as it is for {@code additive_alpha}).
   *
   * @param bound whether the effect shader is bound, set once it is
   * @param seen the actor whose camera the image is seen through
   */
  private void effects(
      Actor3d actor,
      Mesh mesh,
      Predicate<Actor3d.Part> shows,
      float half,
      float seconds,
      boolean[] bound,
      Actor3d seen) {
    for (Actor3d.Part part : actor.parts) {
      Actor3d.Texture material = actor.textures.get(part.texture());
      Actor3d.Effect effect = material.effect();
      if (effect == null || !shows.test(part)) {
        continue;
      }
      cull(material.cull());
      if (!bound[0]) {
        if (effectShader == null) {
          effectShader = new ShaderProgram(VERTEX, EFFECT_FRAGMENT);
          if (!effectShader.isCompiled()) {
            throw new IllegalStateException("the actor effect shader failed: " + effectShader.getLog());
          }
        }
        effectShader.bind();
        effectShader.setUniformMatrix4fv("u_view", view(seen, half), 0, 16);
        effectShader.setUniformf("u_time", seconds);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glDepthMask(false);
        bound[0] = true;
      }
      if (effect.additive()) {
        Gdx.gl.glBlendFuncSeparate(GL20.GL_SRC_ALPHA, GL20.GL_ONE, GL20.GL_ZERO, GL20.GL_ONE);
      } else {
        Gdx.gl.glBlendFuncSeparate(
            GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA, GL20.GL_ONE, GL20.GL_ONE_MINUS_SRC_ALPHA);
      }
      for (Map.Entry<String, String> slot : effect.textures().entrySet()) {
        int unit = UNITS.get(slot.getKey());
        texture(slot.getValue()).bind(unit);
        effectShader.setUniformi("u_" + slot.getKey(), unit);
      }
      Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
      for (Map.Entry<String, float[]> uniform : effect.uniforms().entrySet()) {
        float[] v = uniform.getValue();
        switch (v.length) {
          case 1 -> effectShader.setUniformf(uniform.getKey(), v[0]);
          case 2 -> effectShader.setUniformf(uniform.getKey(), v[0], v[1]);
          default -> effectShader.setUniformf(uniform.getKey(), v[0], v[1], v[2], v[3]);
        }
      }
      effectShader.setUniformf("u_colorAsAlpha", effect.colorAsAlpha() ? 1f : 0f);
      effectShader.setUniformf("u_distortion", effect.distortion() ? 1f : 0f);
      effectShader.setUniformf("u_dissolve", effect.dissolve() ? 1f : 0f);
      effectShader.setUniformf("u_mask2Dissolve", effect.mask2Dissolve() ? 1f : 0f);
      mesh.render(effectShader, GL20.GL_TRIANGLES, part.first(), part.count());
    }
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
    if (effectShader != null) {
      effectShader.dispose();
    }
    meshes.values().forEach(Mesh::dispose);
    textures.values().forEach(Texture::dispose);
    if (target != null) {
      target.dispose();
    }
  }
}
