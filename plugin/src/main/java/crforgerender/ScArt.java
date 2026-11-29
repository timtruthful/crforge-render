package crforgerender;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.Collections;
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

  /** A text field of the HUD's bake: its font's name, box in clip units, colours as 0xAARRGGBB and style. */
  record TextField(
      String font, int left, int top, int right, int bottom, int color, int outline, int flags, int align, int size) {}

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

    /** A clip with no named slots, for code written against the earlier five-component shape. */
    Clip(int fps, Map<String, Integer> labels, int[] children, int[] blends, int[][] frames) {
      this(fps, labels, children, blends, frames, Map.of());
    }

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

  final Map<String, Integer> exports;

  final Map<Integer, Clip> clips;

  final Map<Integer, List<Strip>> shapes;

  final Map<Integer, Atlas> atlases;

  final float[] matrices;

  final int[] colors;

  /** Each clip's children's names, in the HUD's bake only. */
  private final Map<Integer, String[]> names;

  /** Text fields by id, in the HUD's bake only. */
  final Map<Integer, TextField> texts;

  /** Each clip's reach on its first frame, left, top, right and bottom, in the HUD's bake only. */
  final Map<Integer, float[]> bounds;

  /**
   * The mask modifiers a clip may place among its children, by id, in the HUD's bake only: their kind,
   * {@link #MASK_BEGIN}, {@link #MASK_CONTENT} or {@link #MASK_END}.
   */
  final Map<Integer, Integer> masks;

  /** A modifier after which a clip's children draw its mask (the {@code .sc} tag 38). */
  static final int MASK_BEGIN = 38;

  /** A modifier after which a clip's children draw only where its mask covers (tag 39). */
  static final int MASK_CONTENT = 39;

  /** A modifier that ends a mask (tag 40). */
  static final int MASK_END = 40;

  private ScArt(JsonValue root) {
    // Filled here, then held unmodifiable: one parse can serve many battles (ArtLibrary.Baked).
    Map<String, Integer> exports = new HashMap<>();
    Map<Integer, Clip> clips = new HashMap<>();
    Map<Integer, List<Strip>> shapes = new HashMap<>();
    Map<Integer, Atlas> atlases = new HashMap<>();
    Map<Integer, String[]> names = new HashMap<>();
    Map<Integer, TextField> texts = new HashMap<>();
    Map<Integer, float[]> bounds = new HashMap<>();
    Map<Integer, Integer> masks = new HashMap<>();
    for (JsonValue export : root.get("exports")) {
      exports.put(export.name(), export.asInt());
    }
    matrices = root.get("matrices").asFloatArray();
    colors = root.get("colors").asIntArray();
    for (JsonValue clip : root.get("clips")) {
      clips.put(Integer.valueOf(clip.name()), clip(clip));
      if (clip.has("names")) {
        names.put(Integer.valueOf(clip.name()), clip.get("names").asStringArray());
      }
    }
    if (root.has("texts")) {
      for (JsonValue text : root.get("texts")) {
        int[] box = text.get("box").asIntArray();
        texts.put(
            Integer.valueOf(text.name()),
            new TextField(
                text.getString("font"),
                box[0], box[1], box[2], box[3],
                (int) text.getLong("color"), (int) text.getLong("outline"),
                text.getInt("flags"), text.getInt("align"), text.getInt("size")));
      }
      for (JsonValue reach : root.get("bounds")) {
        bounds.put(Integer.valueOf(reach.name()), reach.asFloatArray());
      }
    }
    if (root.has("masks")) {
      for (JsonValue mask : root.get("masks")) {
        masks.put(Integer.valueOf(mask.name()), mask.asInt());
      }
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
    this.exports = Collections.unmodifiableMap(exports);
    this.clips = Collections.unmodifiableMap(clips);
    this.shapes = Collections.unmodifiableMap(shapes);
    this.atlases = Collections.unmodifiableMap(atlases);
    this.names = Collections.unmodifiableMap(names);
    this.texts = Collections.unmodifiableMap(texts);
    this.bounds = Collections.unmodifiableMap(bounds);
    this.masks = Collections.unmodifiableMap(masks);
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

  /** The name of a clip's child, or an empty string. */
  String childName(int clip, int slot) {
    String[] of = names.get(clip);
    return of == null || slot >= of.length ? "" : of[slot];
  }

  /**
   * A named child's reach along x in its parent clip's units, on the first frame, before anything
   * moves it: left, 0, right, 0. Null for no such child or one with no reach.
   */
  float[] childReach(int clip, String name) {
    Clip parent = clips.get(clip);
    int[] placed = parent.frames()[0];
    for (int i = 0; i < placed.length; i += 3) {
      if (name.equals(childName(clip, placed[i]))) {
        float[] reach = bounds.get(parent.children()[placed[i]]);
        if (reach == null) {
          return null;
        }
        int m = placed[i + 1] * 6;
        float a = matrices[m];
        float tx = matrices[m + 4];
        float one = a * reach[0] + tx;
        float two = a * reach[2] + tx;
        return new float[] {Math.min(one, two), 0, Math.max(one, two), 0};
      }
    }
    return null;
  }

  /** The middle of a named child's reach along x in its parent's units, or 0. */
  float childCentre(int clip, String name) {
    float[] reach = childReach(clip, name);
    return reach == null ? 0 : (reach[0] + reach[2]) / 2;
  }

  /**
   * The top of an export's bounds on its first frame, in its own units, y down: the least y any point
   * of its shapes reaches, through every clip nested in it at their first frames too. NaN for an
   * export with no such point. The client reads a building's bounds this way when it makes the
   * building's bar, so a clip just made stands at its first frame (docs/findings/hud.md, tower bars).
   */
  float top(String export) {
    Integer id = exports.get(export);
    float[] least = {Float.POSITIVE_INFINITY};
    if (id != null) {
      top(id, new float[] {1, 0, 0, 1, 0, 0}, least, 0);
    }
    return least[0] == Float.POSITIVE_INFINITY ? Float.NaN : least[0];
  }

  private void top(int id, float[] m, float[] least, int depth) {
    List<Strip> strips = shapes.get(id);
    if (strips != null) {
      for (Strip strip : strips) {
        float[] p = strip.points();
        for (int k = 0; k < p.length; k += 4) {
          least[0] = Math.min(least[0], m[1] * p[k] + m[3] * p[k + 1] + m[5]);
        }
      }
      return;
    }
    Clip clip = clips.get(id);
    if (clip == null || clip.frames().length == 0 || depth >= MAX_DEPTH) {
      return;
    }
    int[] frame = clip.frames()[0];
    for (int i = 0; i < frame.length; i += 3) {
      int n = frame[i + 1] * 6;
      float a = matrices[n];
      float b = matrices[n + 1];
      float c = matrices[n + 2];
      float d = matrices[n + 3];
      float tx = matrices[n + 4];
      float ty = matrices[n + 5];
      // The child's placement, then the parent's.
      float[] placed = {
        m[0] * a + m[2] * b,
        m[1] * a + m[3] * b,
        m[0] * c + m[2] * d,
        m[1] * c + m[3] * d,
        m[0] * tx + m[2] * ty + m[4],
        m[1] * tx + m[3] * ty + m[5]
      };
      top(clip.children()[frame[i]], placed, least, depth + 1);
    }
  }

  /** How deep {@link #top} follows clips nested in clips. */
  private static final int MAX_DEPTH = 16;

  /** A clip by export, or null. */
  Clip export(String name) {
    Integer id = exports.get(name);
    return id == null ? null : clips.get(id);
  }
}
