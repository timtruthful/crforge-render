package crforgerender;

/**
 * Poses a 3D actor at a clip's frame, on the processor: each node's local transform from the clip
 * or its rest pose, multiplied down the node tree, then each vertex skinned by its four joints'
 * world matrix times inverse bind matrix (glTF 2.0, "Skins"). Then the prefab's model node places
 * and scales it, and the actor turns about its vertical axis.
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
      local[i] = trs(node.t(), 0, node.r(), 0, node.s(), 0);
    }
    if (clip != null) {
      if (frame < 0 || frame >= clip.frames()) {
        throw new IllegalArgumentException("frame " + frame + " of a clip of " + clip.frames());
      }
      for (int k = 0; k < clip.nodes().length; k++) {
        float[] v = clip.trs()[k];
        int at = frame * 10;
        local[clip.nodes()[k]] = trs(v, at, v, at + 3, v, at + 7);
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
      float x = (m[0] * px + m[4] * py + m[8] * pz + m[12]) * scale[0] + offset[0];
      float y = (m[1] * px + m[5] * py + m[9] * pz + m[13]) * scale[1] + offset[1];
      float z = (m[2] * px + m[6] * py + m[10] * pz + m[14]) * scale[2] + offset[2];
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
   * The yaw that turns an actor's face to a heading on the ground, given in the view's terms: x to
   * the viewer's right, y away from the viewer (up the screen). The camera looks along its forward
   * with its up up the screen, so the view's right is forward times up, and away is the ground's
   * part of up.
   *
   * @return degrees, from 0 to 360
   */
  static float yaw(Actor3d actor, float viewX, float viewY) {
    float[] f = actor.cameraForward;
    float[] u = actor.cameraUp;
    float rightX = f[1] * u[2] - f[2] * u[1];
    float rightY = f[2] * u[0] - f[0] * u[2];
    float rightLength = (float) Math.sqrt(rightX * rightX + rightY * rightY);
    float upLength = (float) Math.sqrt(u[0] * u[0] + u[1] * u[1]);
    if (rightLength == 0 || upLength == 0) {
      throw new IllegalStateException("a camera looking straight down or level has no ground axes");
    }
    rightX /= rightLength;
    rightY /= rightLength;
    float upX = u[0] / upLength;
    float upY = u[1] / upLength;
    float x = viewX * rightX + viewY * upX;
    float y = viewX * rightY + viewY * upY;
    double turn =
        StrictMath.toDegrees(StrictMath.atan2(y, x) - StrictMath.atan2(actor.faceY, actor.faceX));
    double degrees = ((turn % 360) + 360) % 360;
    return (float) degrees;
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
