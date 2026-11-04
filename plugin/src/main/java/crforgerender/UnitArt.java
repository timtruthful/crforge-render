package crforgerender;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One unit's art as the bake wrote it (tools/bake/bake_unit.py): clips of frames of shapes, each
 * shape's triangle strips in the clip's own units, y down. It holds no graphics object, so what is
 * chosen to be drawn can be tested without a display.
 */
final class UnitArt {

  /** One shape placed in a frame. */
  record Draw(int shape, float a, float b, float c, float d, float tx, float ty) {}

  /** One clip: its frames, and the frame of each label. */
  record Clip(int fps, Map<String, Integer> labels, List<List<Draw>> frames) {

    /** The clip's length in milliseconds at its own rate. */
    int durationMs() {
      return frames.size() * 1000 / fps;
    }

    /** The frame of a label, or -1 for none. */
    int label(String name) {
      return labels.getOrDefault(name, -1);
    }
  }

  final int atlasWidth;

  final int atlasHeight;

  final String atlasFile;

  final int hitSpeedMs;

  final int loadTimeMs;

  final float scale;

  final String blueExport;

  final String redExport;

  /** Each shape's strips: x, y, u, v per point. */
  final List<List<float[]>> shapes;

  final Map<String, Clip> clips;

  private UnitArt(JsonValue root) {
    JsonValue atlas = root.get("atlas");
    atlasWidth = atlas.getInt("width");
    atlasHeight = atlas.getInt("height");
    atlasFile = atlas.getString("file");
    hitSpeedMs = root.getInt("hitSpeedMs");
    loadTimeMs = root.getInt("loadTimeMs");
    scale = root.getInt("scalePercent") / 100f;
    blueExport = root.getString("blueExport");
    redExport = root.getString("redExport");
    shapes = new ArrayList<>();
    for (JsonValue shape : root.get("shapes")) {
      List<float[]> strips = new ArrayList<>();
      for (JsonValue strip : shape) {
        strips.add(strip.asFloatArray());
      }
      shapes.add(strips);
    }
    clips = new HashMap<>();
    for (JsonValue clip : root.get("clips")) {
      clips.put(clip.name(), clip(clip));
    }
  }

  private static Clip clip(JsonValue value) {
    Map<String, Integer> labels = new HashMap<>();
    for (JsonValue label : value.get("labels")) {
      labels.put(label.name(), label.asInt());
    }
    List<List<Draw>> frames = new ArrayList<>();
    for (JsonValue frame : value.get("frames")) {
      List<Draw> draws = new ArrayList<>();
      for (JsonValue draw : frame) {
        float[] v = draw.asFloatArray();
        // Refused, not ignored: drawing a colour transform as none would show the wrong colour.
        for (int i = 7; i < 11; i++) {
          if (v[i] != 255) {
            throw new IllegalArgumentException("a colour transform in a frame: not handled yet");
          }
        }
        for (int i = 11; i < 14; i++) {
          if (v[i] != 0) {
            throw new IllegalArgumentException("a colour transform in a frame: not handled yet");
          }
        }
        draws.add(new Draw((int) v[0], v[1], v[2], v[3], v[4], v[5], v[6]));
      }
      frames.add(List.copyOf(draws));
    }
    return new Clip(value.getInt("fps"), Map.copyOf(labels), List.copyOf(frames));
  }

  /**
   * Parses a bake's unit.json.
   *
   * @param json the file's text
   * @return the unit's art
   */
  static UnitArt parse(String json) {
    return new UnitArt(new JsonReader().parse(json));
  }
}
