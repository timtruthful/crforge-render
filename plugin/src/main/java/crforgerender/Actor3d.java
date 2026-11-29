package crforgerender;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A 3D actor as the 3D bake wrote it (tools/bake/bake_3d.py): a skinned mesh, its skeleton, each
 * ASM state's clip as one local pose per frame, and the actor environment's camera and light. Plain
 * values only; posing is {@link Pose3d}'s, choosing a state and frame is {@link Actors3d}'s.
 */
final class Actor3d {

  /** A node of the skeleton: its parent's index, or -1, and its rest translation, rotation, scale. */
  record Node(String name, int parent, float[] t, float[] r, float[] s) {}

  /**
   * A clip baked at its own rate, one key a frame.
   *
   * @param nodes the nodes it moves
   * @param trs for each of them, ten floats a frame: translation, rotation (x, y, z, w), scale
   */
  record Clip(int fps, int frames, int[] nodes, float[][] trs) {}

  /**
   * A mesh of the model: its triangles, a run of {@link #indices}, and the texture its material
   * names. Every part shares the one vertex set and skin (docs/findings/3d-more-actors.md).
   */
  record Part(String name, int first, int count, int texture) {}

  /**
   * A material's diffuse texture as the bake wrote it, and whether its colours are sRGB-encoded; for
   * an effect material, its {@link Effect}, and its file is the effect's {@code mainTex}.
   *
   * @param alpha whether the material is an {@code uber_pbr} one blended by its alpha (a {@code .rmat}
   *     field 6 of 5): drawn after the opaque parts, its alpha the diffuse texture's
   *     (docs/findings/3d-more-actors.md, "Alpha uber_pbr")
   * @param cull the faces client 16.402.20 culls: {@code back}, {@code front} or {@code none}
   */
  record Texture(String file, boolean srgb, Effect effect, boolean alpha, String cull) {
    Texture(String file, boolean srgb, Effect effect) {
      this(file, srgb, effect, false, "back");
    }
  }

  /**
   * A {@code vfx_mask2} effect material, drawn after the opaque parts with its blend mode
   * (docs/findings/3d-more-actors.md, "The hero Wizard's wings").
   *
   * @param additive whether its blend mode is {@code additive_alpha} (its colour times its alpha
   *     added onto what is drawn) rather than {@code alpha} (laid over it by its alpha)
   * @param colorAsAlpha the shader's {@code COLOR_AS_ALPHA} keyword, and likewise {@code
   *     DISTORTION}, {@code DISSOLVE} and {@code MASK_2_DISSOVE}
   * @param uniforms each of the shader's uniforms, by its name, as 1, 2 or 4 floats
   * @param textures each texture slot the variant samples, by its name, to its baked file
   */
  record Effect(
      boolean additive,
      boolean colorAsAlpha,
      boolean distortion,
      boolean dissolve,
      boolean mask2Dissolve,
      Map<String, float[]> uniforms,
      Map<String, String> textures) {

    /** The uniforms the shader reads, by name, with the number of floats each holds. */
    static final Map<String, Integer> UNIFORMS =
        Map.ofEntries(
            Map.entry("mainTex_UV", 4),
            Map.entry("main_speedxy", 2),
            Map.entry("mainColor", 4),
            Map.entry("maskTex_UV", 4),
            Map.entry("mask_speedxy_pow_mul", 4),
            Map.entry("mask_rgba_selector", 4),
            Map.entry("distortionTex_UV", 4),
            Map.entry("dist_speedxy_wmain_wmask", 4),
            Map.entry("dist_rgba_selector", 4),
            Map.entry("dissolveTex_UV", 4),
            Map.entry("disv_speedxy", 2),
            Map.entry("disv_rgba_selector", 4),
            Map.entry("disv_amount", 1),
            Map.entry("disv_edge_hardness", 1));

    /** The texture slots the variant samples. */
    List<String> slots() {
      List<String> slots = new ArrayList<>(List.of("mainTex", "maskTex"));
      if (distortion) {
        slots.add("distortionTex");
      }
      if (dissolve) {
        slots.add("dissolveTex");
      }
      if (mask2Dissolve) {
        slots.add("maskTex2");
      }
      return slots;
    }

    static Effect parse(String material, JsonValue effect) {
      String blend = effect.getString("blend");
      if (!blend.equals("alpha") && !blend.equals("additive_alpha")) {
        throw new IllegalArgumentException(material + "'s effect has blend mode " + blend + ", not one drawn");
      }
      JsonValue keywords = effect.get("keywords");
      Map<String, float[]> uniforms = new TreeMap<>();
      for (Map.Entry<String, Integer> uniform : UNIFORMS.entrySet()) {
        JsonValue value = effect.get("uniforms").get(uniform.getKey());
        float[] floats = value == null ? null : value.asFloatArray();
        if (floats == null || floats.length != uniform.getValue()) {
          throw new IllegalArgumentException(material + "'s effect gives " + uniform.getKey() + " no value");
        }
        uniforms.put(uniform.getKey(), floats);
      }
      Map<String, String> textures = new TreeMap<>();
      for (JsonValue slot : effect.get("textures")) {
        textures.put(slot.name, slot.getString("file"));
      }
      Effect read =
          new Effect(
              blend.equals("additive_alpha"),
              keywords.getBoolean("colorAsAlpha"),
              keywords.getBoolean("distortion"),
              keywords.getBoolean("dissolve"),
              keywords.getBoolean("mask2Dissolve"),
              Map.copyOf(uniforms),
              Map.copyOf(textures));
      if (read.mask2Dissolve && !read.dissolve) {
        throw new IllegalArgumentException(material + "'s effect has MASK_2_DISSOVE without DISSOLVE");
      }
      if (!textures.keySet().equals(new java.util.TreeSet<>(read.slots()))) {
        throw new IllegalArgumentException(material + "'s effect textures are not the slots its variant samples");
      }
      return read;
    }
  }

  /**
   * A part an ASM state's {@code HideMesh} event hides: from the clip's frame {@code from} up to,
   * not including, {@code to} (docs/findings/3d-more-actors.md, "Hidden meshes"). A {@code held}
   * hide, from an event with no end frame, also stays hidden through the state's next entries once
   * its frame has been reached, until the actor shows another state, as the client keeps it ({@link
   * Actors3d}); {@code to} is then its clip's frame count.
   */
  record Hide(String part, int from, int to, boolean held) {
    Hide(String part, int from, int to) {
      this(part, from, to, false);
    }
  }

  /**
   * A rider the actor's prefab hangs on a mount point (docs/findings/3d-more-actors.md, "Mount
   * points"): the bone it hangs at, as a node of the carrier's skeleton, and its own actor. The
   * client sets the rider's place to the bone's translation and rotation each update, without the
   * bone's scale, and gives its ASM the carrier's state by name ({@link Actors3d}).
   *
   * @param boneReach the furthest the bone's origin goes from the carrier's prefab origin in any
   *     frame of its clips, where the carrier's model node places it, for the image's size
   */
  record Rider(String bone, int node, float boneReach, Actor3d actor) {}

  /** A {@code Selector}'s entry: the state it enters when its parameter has this value. */
  record Switch(int value, String state) {}

  /**
   * The animation parameter a {@code Selector} selects on, by name, and the value the client gives
   * it when it makes the actor, its {@code DefaultValue} in the remapping's {@code AnimationParams}
   * (docs/findings/3d-more-actors.md, "Selector").
   */
  record Parameter(String name, int defaultValue) {

    /** {@code EquipState}, which the client's character graphics set by the unit's shield. */
    static final Parameter EQUIP_STATE = new Parameter("EquipState", 0);

    /** {@code PropState}'s name: the battle sets it, and the presentation API tells it. */
    static final String PROP_STATE = "PropState";
  }

  /**
   * An ASM state: its clip, whether it loops, its markers' frames, and the parts it hides. A {@code
   * Random} state has no clip of its own; it names the clip states it draws one of, by the client's
   * odds, a repeated one counting each time. A {@code Selector} on {@code EquipState} or {@code
   * PropState} has none either; it names its parameter and the state, a clip or a {@code Random},
   * each value of the parameter enters (docs/findings/3d-more-actors.md, "Random, Selector and
   * Sequence states"). Any other state's parameter is null.
   */
  record State(
      String name,
      String clip,
      boolean loop,
      Map<String, Integer> markers,
      List<Hide> hides,
      List<String> random,
      List<Switch> selector,
      Parameter parameter) {

    State(String name, String clip, boolean loop, Map<String, Integer> markers, List<Hide> hides, List<String> random) {
      this(name, clip, loop, markers, hides, random, List.of(), null);
    }

    /** Whether a part shows at a frame of this state's clip. */
    boolean shows(Part part, int frame) {
      for (Hide hide : hides) {
        if (hide.part().equals(part.name()) && frame >= hide.from() && frame < hide.to()) {
          return false;
        }
      }
      return true;
    }

    boolean isRandom() {
      return !random.isEmpty();
    }

    /** Whether any of this state's hides is held ({@link Hide#held}). */
    boolean holds() {
      return hides.stream().anyMatch(Hide::held);
    }

    boolean isSelector() {
      return !selector.isEmpty();
    }

    /**
     * The state a {@code Selector} enters for a value of its parameter: the first entry whose switch
     * value equals it, else its first entry, as the client's does (read in client 16.402.20, so
     * approximated). Any other state is itself.
     */
    String entered(int value) {
      if (!isSelector()) {
        return name;
      }
      for (Switch entry : selector) {
        if (entry.value() == value) {
          return entry.state();
        }
      }
      return selector.get(0).state();
    }

    /**
     * Whether the state names a release marker at all, {@code action_frame} or {@code action_frame1},
     * even at frame 0: the client's label lookup finds it, where a clip with neither gives -1 and is
     * not scheduled (docs/findings/3d-more-actors.md, "Attack sequences").
     */
    boolean marked() {
      return markers.containsKey("action_frame") || markers.containsKey("action_frame1");
    }

    /**
     * The frame the client times an attack by: its {@code action_frame}, else its {@code
     * action_frame1}, or 0 for neither. Read in client 16.402.20's attack frame routine, so
     * approximated (docs/findings/3d-more-actors.md, "The Mega Minion's attack marker"): it falls
     * back to {@code action_frame1} for every row but a {@code Kamikaze} one, which the bake refuses
     * when its attack has no {@code action_frame}.
     */
    int release() {
      Integer label = markers.get("action_frame");
      if (label == null) {
        label = markers.get("action_frame1");
      }
      return label == null ? 0 : label;
    }
  }

  final String name;

  final int hitSpeedMs;

  final int loadTimeMs;

  final int deployTimeMs;

  /**
   * The row's {@code AttackSequence}, when the client picks the attack's ASM state by it: the
   * entry at the battle's sequence index names the state, through {@link #sequenceSlot}. Empty for
   * a row it does not (docs/findings/3d-more-actors.md, "Attack sequences").
   */
  final List<Integer> attackSequence;

  /**
   * The row's {@code IngamePathfindVisible}, by which the client shows the run in {@code
   * INGAME_PATHFIND} (docs/findings/state-clips.md).
   */
  final boolean ingamePathfindVisible;

  /**
   * Whether the row has a shield, for which the client builds a second ASM whose {@code EquipState}
   * is 1 and shows it while the unit's shield is above 0 (docs/findings/3d-more-actors.md,
   * "Selector").
   */
  final boolean equipShield;

  /** The prefab's model node: its place and scale under the prefab's root. */
  final float[] modelPos;

  final float[] modelScale;

  /**
   * The model node's turn, a 3x3 rotation, column-major, or null where it is not turned: its
   * {@code rot} in degrees, Rz(z)·Rx(x)·Ry(−y), the engine's order (docs/findings/
   * 3d-more-actors.md, "Turned and several model nodes"), applied as T·R·S.
   */
  final float[] modelTurn;

  /**
   * The node an IK point of the prefab's model sets the rotation of each update, or -1 for none,
   * and that rotation, a unit quaternion (x, y, z, w) in the node's parent's space
   * (docs/findings/3d-more-actors.md, "How the client turns a 3D actor").
   */
  final int ikNode;

  final float[] ikRotation;

  /**
   * Whether the client's turn reaches the actor: false where an IK point takes the turn and its
   * constraint holds the bone, so the prefab is drawn as it stands.
   */
  final boolean turns;

  final List<Node> nodes;

  /** The skin's joints, as node indices, and their inverse bind matrices, 16 floats each. */
  final int[] joints;

  final float[] inverseBind;

  final float[] positions;

  final float[] normals;

  final float[] uvs;

  /** Four joints a vertex, as indices into {@link #joints}, and their weights. */
  final int[] vertexJoints;

  final float[] weights;

  final short[] indices;

  /** The meshes, each a run of {@link #indices} drawn with one texture. */
  final List<Part> parts;

  final Map<String, Clip> clips;

  final Map<String, State> states;

  final String defaultState;

  /** Whether any state's hide is held ({@link Hide#held}). */
  boolean holds() {
    return states.values().stream().anyMatch(State::holds);
  }

  /** AnimState slot to ASM state name (the client's remapping table). */
  final Map<Integer, String> remap;

  /** The furthest any vertex reaches from the model's vertical axis, and its height range. */
  final float reach;

  final float low;

  final float high;

  final float[] cameraForward;

  final float[] cameraUp;

  /** Which way the main light shines, and its intensity, colour and the ambient colour, 0 to 1. */
  final float[] lightDirection;

  final float lightIntensity;

  final float[] lightColor;

  final float[] ambient;

  /** Each material's diffuse texture, by the index a {@link Part} names. */
  final List<Texture> textures;

  /** The riders its prefab hangs on its mount points, in the prefab's order; none for most. */
  final List<Rider> riders;

  /**
   * A model node's turn as a column-major 3x3, or null for none: Rz(z)·Rx(x)·Ry(−y) of its angles
   * in degrees, as client 16.402.20's node update builds it ({@code FUN_01536c8c}).
   */
  static float[] turn(float[] degrees) {
    if (degrees[0] == 0 && degrees[1] == 0 && degrees[2] == 0) {
      return null;
    }
    double x = StrictMath.toRadians(degrees[0]);
    double y = StrictMath.toRadians(-degrees[1]);
    double z = StrictMath.toRadians(degrees[2]);
    double[][] rx = {{1, 0, 0}, {0, StrictMath.cos(x), -StrictMath.sin(x)}, {0, StrictMath.sin(x), StrictMath.cos(x)}};
    double[][] ry = {{StrictMath.cos(y), 0, StrictMath.sin(y)}, {0, 1, 0}, {-StrictMath.sin(y), 0, StrictMath.cos(y)}};
    double[][] rz = {{StrictMath.cos(z), -StrictMath.sin(z), 0}, {StrictMath.sin(z), StrictMath.cos(z), 0}, {0, 0, 1}};
    double[][] m = times(rz, times(rx, ry));
    float[] out = new float[9];
    for (int column = 0; column < 3; column++) {
      for (int row = 0; row < 3; row++) {
        out[column * 3 + row] = (float) m[row][column];
      }
    }
    return out;
  }

  private static double[][] times(double[][] a, double[][] b) {
    double[][] out = new double[3][3];
    for (int i = 0; i < 3; i++) {
      for (int j = 0; j < 3; j++) {
        for (int k = 0; k < 3; k++) {
          out[i][j] += a[i][k] * b[k][j];
        }
      }
    }
    return out;
  }

  private Actor3d(JsonValue root) {
    this(root, null, root.getString("name"));
  }

  /**
   * An actor, or with a carrier, a rider of it: a rider has no row of its own, and is seen through
   * its carrier's camera and lit by its carrier's light, as it is drawn into the carrier's image.
   */
  private Actor3d(JsonValue root, Actor3d carrier, String name) {
    this.name = name;
    JsonValue row = carrier == null ? root.get("row") : null;
    hitSpeedMs = row == null ? 0 : row.getInt("hitSpeedMs");
    loadTimeMs = row == null ? 0 : row.getInt("loadTimeMs");
    deployTimeMs = row == null ? 0 : row.getInt("deployTimeMs");
    JsonValue sequence = row == null ? null : row.get("attackSequence");
    List<Integer> sequenceList = new ArrayList<>();
    if (sequence != null) {
      for (int entry : sequence.asIntArray()) {
        sequenceList.add(entry);
      }
    }
    attackSequence = List.copyOf(sequenceList);
    ingamePathfindVisible = row != null && row.getBoolean("ingamePathfindVisible", false);
    equipShield = row != null && row.getBoolean("equipShield", false);
    JsonValue prefab = root.get("prefab");
    modelPos = prefab.get("pos").asFloatArray();
    modelScale = prefab.get("scl").asFloatArray();
    modelTurn = prefab.has("rot") ? turn(prefab.get("rot").asFloatArray()) : null;
    List<Node> nodeList = new ArrayList<>();
    for (JsonValue node : root.get("nodes")) {
      int parent = node.getInt("parent");
      if (parent >= nodeList.size()) {
        throw new IllegalArgumentException("node " + node.getString("name") + " comes before its parent");
      }
      nodeList.add(
          new Node(
              node.getString("name"),
              parent,
              node.get("t").asFloatArray(),
              node.get("r").asFloatArray(),
              node.get("s").asFloatArray()));
    }
    nodes = List.copyOf(nodeList);
    joints = root.get("joints").asIntArray();
    inverseBind = root.get("inverseBind").asFloatArray();
    JsonValue mesh = root.get("mesh");
    positions = mesh.get("positions").asFloatArray();
    normals = mesh.get("normals").asFloatArray();
    uvs = mesh.get("uvs").asFloatArray();
    vertexJoints = mesh.get("joints").asIntArray();
    weights = mesh.get("weights").asFloatArray();
    int[] wide = mesh.get("indices").asIntArray();
    indices = new short[wide.length];
    for (int i = 0; i < wide.length; i++) {
      if (wide[i] > 0xFFFF) {
        throw new IllegalArgumentException("a vertex index above 65535");
      }
      indices[i] = (short) wide[i];
    }
    List<Texture> textureList = new ArrayList<>();
    for (JsonValue texture : root.get("textures")) {
      JsonValue effect = texture.get("effect");
      String blend = texture.getString("blend", null);
      String cull = texture.getString("cull", null);
      if (blend != null && (!blend.equals("alpha") || effect != null)) {
        throw new IllegalArgumentException(texture.getString("material") + " has blend " + blend + ", not one drawn");
      }
      if (effect != null) {
        // An effect material's cull mode is its .rmat's field 7, the bake's, on the effect.
        cull = effect.getString("cull", null);
      } else if (blend == null && cull == null) {
        // An opaque part: a pass the client makes starts culling back faces (FUN_01418b28 sets +0xbc
        // to 2), and neither the glTF material path nor an override's unstated field 7 changes it
        // (docs/findings/3d-more-actors.md, "Depth, order and culling").
        cull = "back";
      }
      if (cull == null || !List.of("back", "front", "none").contains(cull) || (blend == null && effect == null && !cull.equals("back"))) {
        throw new IllegalArgumentException(texture.getString("material") + " has cull " + cull + " for blend " + blend);
      }
      textureList.add(
          new Texture(
              texture.getString("file"),
              texture.getBoolean("srgb"),
              effect == null ? null : Effect.parse(texture.getString("material"), effect),
              blend != null,
              cull));
    }
    textures = List.copyOf(textureList);
    List<Part> partList = new ArrayList<>();
    int covered = 0;
    for (JsonValue part : mesh.get("parts")) {
      Part read =
          new Part(part.getString("name"), part.getInt("first"), part.getInt("count"), part.getInt("material"));
      if (read.first() != covered || read.count() <= 0 || read.count() % 3 != 0) {
        throw new IllegalArgumentException(name + "'s parts do not tile its triangles");
      }
      if (read.texture() < 0 || read.texture() >= textures.size()) {
        throw new IllegalArgumentException(name + "'s part " + read.name() + " names no texture");
      }
      covered += read.count();
      partList.add(read);
    }
    if (covered != indices.length) {
      throw new IllegalArgumentException(name + "'s parts do not tile its triangles");
    }
    parts = List.copyOf(partList);
    Map<String, Clip> clipMap = new TreeMap<>();
    for (JsonValue clip : root.get("clips")) {
      JsonValue tracks = clip.get("nodes");
      int[] moved = new int[tracks.size];
      float[][] trs = new float[tracks.size][];
      int i = 0;
      for (JsonValue track : tracks) {
        moved[i] = track.getInt("node");
        trs[i] = track.get("trs").asFloatArray();
        i++;
      }
      clipMap.put(clip.name, new Clip(clip.getInt("fps"), clip.getInt("frames"), moved, trs));
    }
    clips = Map.copyOf(clipMap);
    JsonValue asm = root.get("asm");
    defaultState = asm.getString("default");
    Map<String, State> stateMap = new TreeMap<>();
    for (JsonValue state : asm.get("states")) {
      Map<String, Integer> markers = new TreeMap<>();
      for (JsonValue marker : state.get("markers")) {
        markers.put(marker.name, marker.asInt());
      }
      JsonValue selector = state.get("selector");
      if (selector != null) {
        List<Switch> switches = new ArrayList<>();
        for (JsonValue entry : selector) {
          switches.add(new Switch(entry.getInt("value"), entry.getString("state")));
        }
        if (switches.isEmpty()) {
          throw new IllegalArgumentException("state " + state.name + " is a Selector with no entries");
        }
        // The bake writes the parameter only for one on PropState; one without is on EquipState.
        JsonValue param = state.get("parameter");
        Parameter parameter =
            param == null
                ? Parameter.EQUIP_STATE
                : new Parameter(param.getString("name"), param.getInt("default"));
        if (!parameter.name().equals(Parameter.EQUIP_STATE.name())
            && !parameter.name().equals(Parameter.PROP_STATE)) {
          throw new IllegalArgumentException(
              "state " + state.name + " is a Selector on " + parameter.name() + ", which is not drawn");
        }
        stateMap.put(
            state.name,
            new State(
                state.name,
                null,
                state.getBoolean("loop"),
                Map.copyOf(markers),
                List.of(),
                List.of(),
                List.copyOf(switches),
                parameter));
        continue;
      }
      JsonValue random = state.get("random");
      if (random != null) {
        stateMap.put(
            state.name,
            new State(
                state.name,
                null,
                state.getBoolean("loop"),
                Map.copyOf(markers),
                List.of(),
                List.of(random.asStringArray())));
        continue;
      }
      String clip = state.getString("clip");
      if (!clips.containsKey(clip)) {
        throw new IllegalArgumentException("state " + state.name + " names a clip not baked: " + clip);
      }
      List<Hide> hides = new ArrayList<>();
      for (JsonValue hide : state.get("hides")) {
        Hide read =
            new Hide(hide.getString("part"), hide.getInt("from"), hide.getInt("to"), hide.getBoolean("held", false));
        if (parts.stream().filter(part -> part.name().equals(read.part())).count() != 1) {
          throw new IllegalArgumentException("state " + state.name + " hides " + read.part() + ", not one part");
        }
        if (read.from() < 0 || read.from() >= read.to() || read.to() > clips.get(clip).frames()) {
          throw new IllegalArgumentException(
              "state " + state.name + " hides " + read.part() + " over frames outside its clip");
        }
        if (read.held() && read.to() != clips.get(clip).frames()) {
          throw new IllegalArgumentException(
              "state " + state.name + " holds " + read.part() + " hidden but not to its clip's end");
        }
        hides.add(read);
      }
      stateMap.put(
          state.name,
          new State(state.name, clip, state.getBoolean("loop"), Map.copyOf(markers), List.copyOf(hides), List.of()));
    }
    for (State state : stateMap.values()) {
      if (state.isRandom()) {
        for (String sub : state.random()) {
          State drawn = stateMap.get(sub);
          if (drawn == null || drawn.clip() == null) {
            throw new IllegalArgumentException("state " + state.name() + " draws " + sub + ", not a baked clip state");
          }
          if (drawn.holds()) {
            // Whether the client keeps a hide from one draw of a Random to the next is not read.
            throw new IllegalArgumentException("state " + state.name() + " draws " + sub + ", which holds a hide");
          }
        }
      }
      for (Switch entry : state.selector()) {
        State entered = stateMap.get(entry.state());
        if (entered == null || entered.isSelector()) {
          throw new IllegalArgumentException(
              "state " + state.name() + " enters " + entry.state() + ", not a baked clip or Random state");
        }
        if (entered.holds()) {
          // Whether the client keeps a hide when the entry shown changes is not read.
          throw new IllegalArgumentException("state " + state.name() + " enters " + entry.state() + ", which holds a hide");
        }
      }
    }
    states = Map.copyOf(stateMap);
    Map<Integer, String> remapMap = new TreeMap<>();
    // A rider has none: its carrier's state names its states (Actors3d).
    JsonValue remapping = carrier == null ? root.get("remap") : null;
    if (remapping != null) {
      for (JsonValue entry : remapping) {
        remapMap.put(Integer.parseInt(entry.name), entry.asString());
      }
    }
    remap = Map.copyOf(remapMap);
    JsonValue ik = root.get("ik");
    if (ik == null) {
      ikNode = -1;
      ikRotation = null;
      turns = carrier == null || carrier.turns;
    } else {
      int found = -1;
      for (int k = 0; k < nodes.size(); k++) {
        if (nodes.get(k).name().equals(ik.getString("bone"))) {
          found = k;
        }
      }
      if (found < 0) {
        throw new IllegalArgumentException("no node " + ik.getString("bone") + " for the IK point");
      }
      ikNode = found;
      ikRotation = ik.get("rotation").asFloatArray();
      turns = ik.getBoolean("turns");
    }
    JsonValue bounds = root.get("bounds");
    reach = bounds.getFloat("reach");
    low = bounds.getFloat("low");
    high = bounds.getFloat("high");
    if (carrier == null) {
      JsonValue camera = root.get("camera");
      cameraForward = camera.get("forward").asFloatArray();
      cameraUp = camera.get("up").asFloatArray();
      JsonValue light = root.get("light");
      lightDirection = light.get("direction").asFloatArray();
      lightIntensity = light.getFloat("intensity");
      lightColor = unit(light.get("color").asIntArray());
      ambient = unit(light.get("ambient").asIntArray());
    } else {
      cameraForward = carrier.cameraForward;
      cameraUp = carrier.cameraUp;
      lightDirection = carrier.lightDirection;
      lightIntensity = carrier.lightIntensity;
      lightColor = carrier.lightColor;
      ambient = carrier.ambient;
    }
    if (positions.length % 3 != 0
        || normals.length != positions.length
        || uvs.length / 2 != positions.length / 3
        || vertexJoints.length / 4 != positions.length / 3
        || weights.length != vertexJoints.length
        || inverseBind.length != 16 * joints.length) {
      throw new IllegalArgumentException(name + "'s mesh arrays do not agree in length");
    }
    if (!states.containsKey(defaultState)) {
      throw new IllegalArgumentException(name + "'s default state is not baked");
    }
    List<Rider> riderList = new ArrayList<>();
    JsonValue riding = carrier == null ? root.get("riders") : null;
    if (riding != null) {
      int index = 0;
      for (JsonValue rider : riding) {
        int node = rider.getInt("node");
        String bone = rider.getString("bone");
        if (node < 0 || node >= nodes.size() || !nodes.get(node).name().equals(bone)) {
          throw new IllegalArgumentException(name + "'s rider hangs at node " + node + ", not its bone " + bone);
        }
        Actor3d actor = new Actor3d(rider, this, name + "/rider" + index);
        if (!actor.states.values().stream().allMatch(state -> state.clip() != null && !state.holds())) {
          // The bake draws a rider's clip states only (rider_states).
          throw new IllegalArgumentException(name + "'s rider has a state that is not a clip state");
        }
        riderList.add(new Rider(bone, node, rider.getFloat("boneReach"), actor));
        index++;
      }
    }
    riders = List.copyOf(riderList);
    if (attackSequence.size() == 1) {
      throw new IllegalArgumentException(name + "'s attack sequence has one entry");
    }
    for (int step = 0; step < attackSequence.size(); step++) {
      if (attackSequence.get(step) < 0) {
        throw new IllegalArgumentException(name + "'s attack sequence has a negative entry");
      }
      String named = sequenceState(step);
      State asked = named == null ? null : states.get(named);
      // A step that is a Selector is timed by the entry its parameter enters, each a clip state.
      List<State> shown =
          asked == null || !asked.isSelector()
              ? Collections.singletonList(asked)
              : asked.selector().stream().map(entry -> states.get(entry.state())).toList();
      for (State state : shown) {
        if (state == null || state.clip() == null) {
          throw new IllegalArgumentException(
              name + "'s attack sequence step " + step + " names no baked clip state: " + named);
        }
        // A later step's clip state may have none: the client never switches to it, and the first
        // step is shown in its place (Actors3d.switchesStep, Actors3d.drawnStep).
        if (state.release() <= 0 && (step == 0 || asked.isSelector() || state.marked())) {
          throw new IllegalArgumentException(name + "'s attack sequence state " + state.name() + " has no release marker");
        }
      }
    }
  }

  /**
   * The AnimState slot an attack sequence entry picks, by the client's rule (read in client
   * 16.402.20, so approximated): 5 + the entry for entries 1 to 3, which the remapping takes to
   * {@code Attack2} to {@code Attack4}, and otherwise the attack's own slot 2.
   */
  static int sequenceSlot(int entry) {
    return AttackClips.stepSlot(entry);
  }

  /** The ASM state of a step of {@link #attackSequence}, through the remapping; null if it names none. */
  String sequenceState(int step) {
    return remap.get(sequenceSlot(attackSequence.get(step)));
  }

  static Actor3d parse(String json) {
    return new Actor3d(new JsonReader().parse(json));
  }

  int vertexCount() {
    return positions.length / 3;
  }

  private static float[] unit(int[] rgb) {
    return new float[] {rgb[0] / 255f, rgb[1] / 255f, rgb[2] / 255f};
  }
}
