package crforgerender;

/**
 * The deploy ghost's placement marker, by the client's rule (16.402.20, the general ghost's update
 * {@code FUN_009e4eb4}; docs/findings/hud.md, "The deploy ghost"): one of {@code spell_placement_1x1}
 * to {@code _4x4}, which the ghost's slot {@code +0xa8} ({@code FUN_009e63d0}) makes, played from
 * {@code appear} to {@code appear_end} and stopped there, at the ghost's point.
 *
 * <p>The update shows it only for a play with units whose card's area radius (the card row's {@code
 * +0x180}) is 0 or less; a card with a radius builds an area indicator instead, not drawn. For a first
 * unit of a building, or of a row whose {@code SpawnPathfindMorph} row is one, its size {@code n} is that
 * building's tile size ({@code FUN_00ee07ec}), and the marker is {@code spell_placement_{c}x{c}} for
 * {@code c} the size clamped to 1 to 4, at scale {@code n / c}; else the 1x1 marker at scale 1.
 *
 * @param export the marker's clip
 * @param scale its scale in the arena's layer
 */
record PlacementMarker(String export, float scale) {

  /** The label the marker starts its play from. */
  static final String APPEAR = "appear";

  /** The label it stops on. */
  static final String APPEAR_END = "appear_end";

  /**
   * The marker a ghost shows, or null for none.
   *
   * @param area whether the card's area radius is above 0 ({@link HudData#area})
   * @param units how many units the ghost stands
   * @param tiles the first unit's row's tile size ({@link HudData#placementTiles}), 0 for none
   */
  static PlacementMarker of(boolean area, int units, int tiles) {
    if (area || units <= 0) {
      return null;
    }
    if (tiles <= 0) {
      return new PlacementMarker("spell_placement_1x1", 1);
    }
    int clamped = Math.max(1, Math.min(4, tiles));
    return new PlacementMarker("spell_placement_" + clamped + "x" + clamped, (float) tiles / clamped);
  }

  /**
   * The marker's frame a time after it was shown: from its clip's {@code appear} label at the clip's
   * rate, held on {@code appear_end} once it gets there (the client plays it without a loop, {@code
   * FUN_01341dd0} with 0).
   *
   * @param clip the marker's clip
   * @param seconds how long it has shown
   */
  static int frame(ScArt.Clip clip, float seconds) {
    int start = Math.max(0, clip.label(APPEAR));
    int end = clip.label(APPEAR_END);
    if (end < start) {
      end = clip.frameCount() - 1;
    }
    int frame = start + (int) (Math.max(0, seconds) * clip.fps());
    return Math.min(frame, end);
  }
}
