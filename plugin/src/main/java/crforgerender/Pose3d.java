package crforgerender;

/**
 * Poses a 3D actor at a clip's frame, on the processor: each node's local transform from the clip
 * or its rest pose, multiplied down the node tree, then each vertex skinned by its four joints'
 * world matrix times inverse bind matrix (glTF 2.0, "Skins"). Then the prefab's model node places
 * and scales it, a rider is placed at its carrier's bone, and the actor turns about its vertical
 * axis.
 *
 * <p>Plain float arithmetic and {@link StrictMath}, so the same frame gives the same vertices on
 * every machine. Matrices are column-major 4x4, as glTF's.
 */
final class Pose3d {

  private Pose3d() {}

  /** Each node's matrix in the model's space at a frame of a clip, or at rest for a null clip. */
  static float[][] world(Actor3d actor, Actor3d.Clip clip, int frame) {
    int count = actor.nodes.size();
    float[][] local = new float[count][];
    for (int i = 0; i < count; i++) {
      Actor3d.Node node = actor.nodes.get(i);
      local[i] = i == actor.ikNode
          ? trs(node.t(), 0, actor.ikRotation, 0, node.s(), 0)
          : trs(node.t(), 0, node.r(), 0, node.s(), 0);
    }
    if (clip != null) {
      if (frame < 0 || frame >= clip.frames()) {
        throw new IllegalArgumentException("frame " + frame + " of a clip of " + clip.frames());
      }
      for (int k = 0; k < clip.nodes().length; k++) {
        float[] v = clip.trs()[k];
        int at = frame * 10;
        // An IK bone's rotation is the IK component's, set in the pose each update over the
        // clip's (FUN_008d9b74); its place and scale stay the clip's.
        int node = clip.nodes()[k];
        local[node] = node == actor.ikNode
            ? trs(v, at, actor.ikRotation, 0, v, at + 7)
            : trs(v, at, v, at + 3, v, at + 7);
      }
    }
    float[][] world = new float[count][];
    for (int i = 0; i < count; i++) {
      int parent = actor.nodes.get(i).parent();
      world[i] = parent < 0 ? local[i] : multiply(world[parent], local[i]);
    }
    return world;
  }

  /**
   * The actor's vertices and normals at a pose, in the prefab root's space turned by a yaw: x and y
   * on the ground, z up.
   *
   * @param world the nodes' matrices, from {@link #world}
   * @param yawDegrees the turn about z, counter-clockwise seen from above
   * @param positions where the positions go, three floats a vertex
   * @param normals where the normals go, unit length
   */
  static void skin(Actor3d actor, float[][] world, float yawDegrees, float[] positions, float[] normals) {
    skin(actor, world, null, yawDegrees, positions, normals);
  }

  /**
   * As {@link #skin(Actor3d, float[][], float, float[], float[])}, for an actor placed in another's
   * space before the yaw: a rider, at its carrier's bone ({@link #mount}).
   *
   * @param place a rotation and translation, column-major, or null for none
   */
  static void skin(
      Actor3d actor, float[][] world, float[] place, float yawDegrees, float[] positions, float[] normals) {
    int joints = actor.joints.length;
    float[][] skin = new float[joints][];
    for (int j = 0; j < joints; j++) {
      skin[j] = multiply(world[actor.joints[j]], actor.inverseBind, 16 * j);
    }
    double yaw = StrictMath.toRadians(yawDegrees);
    float cos = (float) StrictMath.cos(yaw);
    float sin = (float) StrictMath.sin(yaw);
    float[] scale = actor.modelScale;
    float[] offset = actor.modelPos;
    float[] turn = actor.modelTurn;
    float[] m = new float[16];
    for (int v = 0; v < actor.vertexCount(); v++) {
      java.util.Arrays.fill(m, 0);
      for (int k = 0; k < 4; k++) {
        float w = actor.weights[4 * v + k];
        if (w != 0) {
          float[] s = skin[actor.vertexJoints[4 * v + k]];
          for (int e = 0; e < 16; e++) {
            m[e] += w * s[e];
          }
        }
      }
      float px = actor.positions[3 * v];
      float py = actor.positions[3 * v + 1];
      float pz = actor.positions[3 * v + 2];
      float x = (m[0] * px + m[4] * py + m[8] * pz + m[12]) * scale[0];
      float y = (m[1] * px + m[5] * py + m[9] * pz + m[13]) * scale[1];
      float z = (m[2] * px + m[6] * py + m[10] * pz + m[14]) * scale[2];
      if (turn != null) {
        float turnedX = turn[0] * x + turn[3] * y + turn[6] * z;
        float turnedY = turn[1] * x + turn[4] * y + turn[7] * z;
        z = turn[2] * x + turn[5] * y + turn[8] * z;
        x = turnedX;
        y = turnedY;
      }
      x += offset[0];
      y += offset[1];
      z += offset[2];
      if (place != null) {
        float placedX = place[0] * x + place[4] * y + place[8] * z + place[12];
        float placedY = place[1] * x + place[5] * y + place[9] * z + place[13];
        z = place[2] * x + place[6] * y + place[10] * z + place[14];
        x = placedX;
        y = placedY;
      }
      positions[3 * v] = cos * x - sin * y;
      positions[3 * v + 1] = sin * x + cos * y;
      positions[3 * v + 2] = z;
      float nx = actor.normals[3 * v];
      float ny = actor.normals[3 * v + 1];
      float nz = actor.normals[3 * v + 2];
      // The upper 3x3, then renormalised: exact for rotations and uniform scale, as every joint
      // of this rig's clips holds; a non-uniform scale bends normals slightly (3d-shading).
      float qx = m[0] * nx + m[4] * ny + m[8] * nz;
      float qy = m[1] * nx + m[5] * ny + m[9] * nz;
      float qz = m[2] * nx + m[6] * ny + m[10] * nz;
      if (turn != null) {
        float turnedX = turn[0] * qx + turn[3] * qy + turn[6] * qz;
        float turnedY = turn[1] * qx + turn[4] * qy + turn[7] * qz;
        qz = turn[2] * qx + turn[5] * qy + turn[8] * qz;
        qx = turnedX;
        qy = turnedY;
      }
      if (place != null) {
        float placedX = place[0] * qx + place[4] * qy + place[8] * qz;
        float placedY = place[1] * qx + place[5] * qy + place[9] * qz;
        qz = place[2] * qx + place[6] * qy + place[10] * qz;
        qx = placedX;
        qy = placedY;
      }
      float length = (float) Math.sqrt(qx * qx + qy * qy + qz * qz);
      if (length > 0) {
        qx /= length;
        qy /= length;
        qz /= length;
      }
      normals[3 * v] = cos * qx - sin * qy;
      normals[3 * v + 1] = sin * qx + cos * qy;
      normals[3 * v + 2] = qz;
    }
  }

  /**
   * Where a rider is placed under its carrier's prefab root: the bone's matrix in the carrier's
   * model, placed and scaled by the carrier's model node as client 16.402.20's bone matrices hold it
   * (each the model node's world matrix times the bone's in the model, {@code FUN_0142cc64}; the
   * rider's root, a child of the carrier's root, is set to it as a world place, {@code
   * FUN_01429b10}; docs/findings/3d-more-actors.md, "Mount points"), then {@link #mount(float[])}.
   * The model node is not turned (the bake refuses one that is).
   *
   * @param carrier the actor whose model node places the bone
   * @param bone the bone's matrix in the carrier's model, from {@link #world}
   */
  static float[] mount(Actor3d carrier, float[] bone) {
    float[] placed = bone.clone();
    for (int column = 0; column < 4; column++) {
      for (int row = 0; row < 3; row++) {
        placed[4 * column + row] *= carrier.modelScale[row];
      }
    }
    for (int row = 0; row < 3; row++) {
      placed[12 + row] += carrier.modelPos[row];
    }
    return mount(placed);
  }

  /**
   * Where a rider is placed, from its bone's placed matrix ({@link #mount(Actor3d, float[])}): the
   * bone's translation and its rotation, each axis brought to unit length, so the bone's scale is
   * left out, as client 16.402.20's mount component sets a rider's node from the bone's matrix
   * decomposed into translation, rotation and scale, the scale unused ({@code FUN_008f116c}, {@code
   * FUN_01537810}; docs/findings/3d-more-actors.md, "Mount points"). An axis of length 0 is kept as
   * it is, as the client's decomposition divides by 1 there.
   */
  static float[] mount(float[] bone) {
    float[] place = bone.clone();
    for (int axis = 0; axis < 3; axis++) {
      int at = 4 * axis;
      float length =
          (float) Math.sqrt(place[at] * place[at] + place[at + 1] * place[at + 1] + place[at + 2] * place[at + 2]);
      if (length != 0) {
        place[at] /= length;
        place[at + 1] /= length;
        place[at + 2] /= length;
      }
      place[at + 3] = 0;
    }
    place[15] = 1;
    return place;
  }

  /**
   * The actor's turn about its vertical axis, by client 16.402.20's rule (docs/findings/
   * 3d-more-actors.md, "How the client turns a 3D actor"): the character graphics hand the 3D
   * visual object the facing angle {@code a}, the heading's angle in whole degrees plus 450 or 270
   * by the view ({@link Facing#angle}'s offsets), and its update sets the prefab root's turn to
   * {@code (0, 0, -a)} ({@code FUN_00e11fe0}).
   *
   * @param angle the heading's angle in whole degrees, counter-clockwise from the width's axis
   * @param bottomSide the side at the bottom of the view
   * @return degrees, counter-clockwise seen from above, from 0 to 359
   */
  static float yaw(int angle, int bottomSide) {
    return Math.floorMod(angle - (bottomSide == 0 ? 450 : 270), 360);
  }

  static float[] trs(float[] t, int ti, float[] r, int ri, float[] s, int si) {
    float x = r[ri];
    float y = r[ri + 1];
    float z = r[ri + 2];
    float w = r[ri + 3];
    float sx = s[si];
    float sy = s[si + 1];
    float sz = s[si + 2];
    return new float[] {
      (1 - 2 * (y * y + z * z)) * sx, 2 * (x * y + z * w) * sx, 2 * (x * z - y * w) * sx, 0,
      2 * (x * y - z * w) * sy, (1 - 2 * (x * x + z * z)) * sy, 2 * (y * z + x * w) * sy, 0,
      2 * (x * z + y * w) * sz, 2 * (y * z - x * w) * sz, (1 - 2 * (x * x + y * y)) * sz, 0,
      t[ti], t[ti + 1], t[ti + 2], 1
    };
  }

  static float[] multiply(float[] a, float[] b) {
    return multiply(a, b, 0);
  }

  /** a times the matrix in b at an offset, both column-major. */
  static float[] multiply(float[] a, float[] b, int at) {
    float[] out = new float[16];
    for (int column = 0; column < 4; column++) {
      for (int row = 0; row < 4; row++) {
        float sum = 0;
        for (int k = 0; k < 4; k++) {
          sum += a[k * 4 + row] * b[at + column * 4 + k];
        }
        out[column * 4 + row] = sum;
      }
    }
    return out;
  }
}
