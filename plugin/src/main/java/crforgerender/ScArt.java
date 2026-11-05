package crforgerender;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One .sc file's art as the bake wrote it (tools/bake/bake_roster.py): clips of frames of placed
 * children, and shapes of triangle strips in the clip's own units, y down. It holds no graphics
 * object, so what is chosen to be drawn can be tested without a display.
 */
final class ScArt {

  /** One triangle strip: its atlas, then x, y, u, v per point. */
  record Strip(int atlas, float[] points) {}

  /** One atlas: its file, beside the .sc's bake. */
  record Atlas(String file, int width, int height) {}

  /**
   * One clip.
   *
   * @param fps its own rate
   * @param labels the frame of each label
   * @param children the object of each child slot
   * @param blends the blend of each child slot, empty for all normal
   * @param frames each frame's placed children: child slot, matrix index and colour index, in turn
   * @param namedSlots the child slots the plugin looks up by name
   */
  record Clip(
      int fps,
      Map<String, Integer> labels,
      int[] children,
      int[] blends,
      int[][] frames,
      Map<String, Integer> namedSlots) {

    int frameCount() {
      return frames.length;
    }

    /** The clip's length in milliseconds at its own rate. */
    int durationMs() {
      return fps == 0 ? 0 : frames.length * 1000 / fps;
    }

    /** The frame of a label, or -1 for none. */
    int label(String name) {
      return labels.getOrDefault(name, -1);
    }

    /** The child slot of a name, or -1 for none. */
    int named(String name) {
      return namedSlots.getOrDefault(name, -1);
    }

    int blend(int slot) {
      return slot < blends.length ? blends[slot] : 0;
    }

    /**
     * How long a child slot has been on the clip's display list at a frame, in milliseconds, or -1
     * if it is on for the whole clip, whose own clock then runs with the clip's. A closed form of
     * the client's per-instance clocks, whose history a tick-pure renderer cannot replay
     * (docs/parity/README.md, nested-clip-phase).
     */
    int shownForMs(int slot, int frame) {
      int first = frame;
      while (first > 0 && holds(first - 1, slot)) {
        first--;
      }
      if (first == 0) {
        int last = frame;
        while (last < frames.length - 1 && holds(last + 1, slot)) {
          last++;
        }
        if (last == frames.length - 1) {
          return -1;
        }
      }
      return fps == 0 ? 0 : (frame - first) * 1000 / fps;
    }

    /** How long a child slot's own clock has run at a frame, the clip having run {@code timeMs}. */
    int childTimeMs(int slot, int frame, int timeMs) {
      int shown = shownForMs(slot, frame);
      return shown < 0 ? timeMs : shown;
    }

    /**
     * The frame a child slot shows at a frame of this clip: its own clock's, or with {@code
     * syncChildren}, this clip's frame if the child is as long and on for the whole clip.
     */
    int childFrame(int slot, Clip child, int frame, int timeMs, boolean syncChildren) {
      if (syncChildren && child.frameCount() == frameCount() && shownForMs(slot, frame) < 0) {
        return frame;
      }
      return (int) ((long) childTimeMs(slot, frame, timeMs) * child.fps() / 1000 % child.frameCount());
    }

    private boolean holds(int frame, int slot) {
      int[] placed = frames[frame];
      for (int i = 0; i < placed.length; i += 3) {
        if (placed[i] == slot) {
          return true;
        }
      }
      return false;
    }
  }

  final Map<String, Integer> exports = new HashMap<>();

  final Map<Integer, Clip> clips = new HashMap<>();

  final Map<Integer, List<Strip>> shapes = new HashMap<>();

  final Map<Integer, Atlas> atlases = new HashMap<>();

  final float[] matrices;

  final int[] colors;

  private final Map<Integer, Float> reaches = new HashMap<>();

  private ScArt(JsonValue root) {
    for (JsonValue export : root.get("exports")) {
      exports.put(export.name(), export.asInt());
    }
    matrices = root.get("matrices").asFloatArray();
    colors = root.get("colors").asIntArray();
    for (JsonValue clip : root.get("clips")) {
      clips.put(Integer.valueOf(clip.name()), clip(clip));
    }
    for (JsonValue shape : root.get("shapes")) {
      List<Strip> strips = new ArrayList<>();
      for (JsonValue strip : shape) {
        float[] values = strip.asFloatArray();
        float[] points = new float[values.length - 1];
        System.arraycopy(values, 1, points, 0, points.length);
        strips.add(new Strip((int) values[0], points));
      }
      shapes.put(Integer.valueOf(shape.name()), List.copyOf(strips));
    }
    for (JsonValue atlas : root.get("atlases")) {
      atlases.put(
          Integer.valueOf(atlas.name()),
          new Atlas(atlas.getString("file"), atlas.getInt("width"), atlas.getInt("height")));
    }
  }

  private static Clip clip(JsonValue value) {
    Map<String, Integer> labels = new HashMap<>();
    for (JsonValue label : value.get("labels")) {
      labels.put(label.name(), label.asInt());
    }
    int[][] frames = new int[value.get("frames").size][];
    int index = 0;
    for (JsonValue frame : value.get("frames")) {
      frames[index++] = frame.asIntArray();
    }
    Map<String, Integer> named = new HashMap<>();
    JsonValue slots = value.get("named");
    if (slots != null) {
      for (JsonValue slot : slots) {
        named.put(slot.name(), slot.asInt());
      }
    }
    return new Clip(
        value.getInt("fps"),
        Map.copyOf(labels),
        value.get("children").asIntArray(),
        value.get("blend").asIntArray(),
        frames,
        Map.copyOf(named));
  }

  /**
   * Parses a bake's file.
   *
   * @param json the file's text
   * @return the art
   */
  static ScArt parse(String json) {
    return new ScArt(new JsonReader().parse(json));
  }

  /** A clip by export, or null. */
  Clip export(String name) {
    Integer id = exports.get(name);
    return id == null ? null : clips.get(id);
  }

  /**
   * The furthest any point of an export reaches from its origin along x, over every frame of it and
   * of the clips nested in it, in clip units: what a radius can be fitted to.
   */
  float halfWidth(String export) {
    Integer id = exports.get(export);
    return id == null ? 0 : reach(id);
  }

  private float reach(int id) {
    Float known = reaches.get(id);
    if (known != null) {
      return known;
    }
    Clip clip = clips.get(id);
    float furthest = 0;
    if (clip == null) {
      return furthest;
    }
    for (int[] frame : clip.frames()) {
      for (int i = 0; i < frame.length; i += 3) {
        int object = clip.children()[frame[i]];
        int m = frame[i + 1] * 6;
        float a = matrices[m];
        float c = matrices[m + 2];
        float tx = matrices[m + 4];
        List<Strip> strips = shapes.get(object);
        if (strips != null) {
          for (Strip strip : strips) {
            float[] p = strip.points();
            for (int k = 0; k < p.length; k += 4) {
              furthest = Math.max(furthest, Math.abs(a * p[k] + c * p[k + 1] + tx));
            }
          }
        } else if (object != id) {
          // A nested clip: its reach scaled by the placement. Bounded, since clips do not recurse.
          furthest = Math.max(furthest, Math.abs(tx) + Math.abs(a) * reach(object));
        }
      }
    }
    reaches.put(id, furthest);
    return furthest;
  }
}
