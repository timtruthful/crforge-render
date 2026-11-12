package crforgerender;

import java.util.ArrayList;
import java.util.List;
import org.crforge.presentation.PresentationPlugin;

/**
 * Where each character's own art was last painted, so that a pick lands on the art and not only on
 * the ground point under it (docs/parity/README.md, host-input). The painter opens a box for each of
 * a character's own items as it paints it, in paint order, and stretches it over every point it
 * draws; a pick takes the last painted box holding the point, the art on top.
 *
 * <p>A box is the bounds of the item's drawn shapes, in game units on the arena, as the painter's
 * orthographic matrix takes them: lift included, so a flyer's box is where its body shows. Bounds,
 * not pixels: a clear corner of a shape's rectangle counts as drawn.
 */
final class DrawnArt {

  /** What a pick on no character's art answers: the host then picks on its own. */
  static final int NO_ENTITY = PresentationPlugin.NO_ENTITY;

  private final List<float[]> boxes = new ArrayList<>();

  private final List<Integer> ids = new ArrayList<>();

  private float[] open;

  /** A paint starts: the last one's boxes go. */
  void clear() {
    boxes.clear();
    ids.clear();
    open = null;
  }

  /** The painter starts an item of a character's own art. */
  void open(int id) {
    close();
    open = new float[] {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
    ids.add(id);
    boxes.add(open);
  }

  /** The item is painted; a box that took no point is dropped. */
  void close() {
    if (open != null && open[0] > open[2]) {
      boxes.remove(boxes.size() - 1);
      ids.remove(ids.size() - 1);
    }
    open = null;
  }

  /** A point the open item draws, in game units; nothing when no item is open. */
  void extend(float x, float y) {
    if (open == null) {
      return;
    }
    open[0] = Math.min(open[0], x);
    open[1] = Math.min(open[1], y);
    open[2] = Math.max(open[2], x);
    open[3] = Math.max(open[3], y);
  }

  /**
   * The character whose art was painted last at a point of the arena, or {@link #NO_ENTITY}.
   *
   * @param x the point along the arena's width, in game units
   * @param y along its length
   */
  int at(float x, float y) {
    for (int i = boxes.size() - 1; i >= 0; i--) {
      float[] box = boxes.get(i);
      if (x >= box[0] && x <= box[2] && y >= box[1] && y <= box[3]) {
        return ids.get(i);
      }
    }
    return NO_ENTITY;
  }
}
