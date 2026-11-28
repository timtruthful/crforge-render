package crforgerender;

/**
 * How far between the last two ticks a refresh is. The presentation API carries no time on purpose,
 * and gives no share of a tick either, so a window's run measures it itself (docs/parity/README.md,
 * sub-tick-time) and an offline run sets it.
 */
public interface SubTickClock {

  /** A tick was told. */
  void ticked();

  /** The share of the way from the previous tick to the latest, 0 to 1. */
  float alpha();

  /**
   * When this refresh is, in nanoseconds on a monotonic clock, for what the plugin times by its
   * refreshes as the client times it by its frames: the deploy-area overlay's fades and hold, a hand
   * card's raise, the no-card floater. A window's run reads the wall clock. An offline run counts
   * the ticks told and the share of the tick, 50 ms a tick, so that what it paints does not depend
   * on how fast it runs.
   */
  default long nanos() {
    return System.nanoTime();
  }

  /** A window's run: the wall time since the last tick, over a tick at normal speed. */
  final class Wall implements SubTickClock {

    private static final long TICK_NANOS = ClipClock.TICK_MS * 1_000_000L;

    private long lastTick = System.nanoTime();

    @Override
    public void ticked() {
      lastTick = System.nanoTime();
    }

    @Override
    public float alpha() {
      return Math.min(1f, (float) (System.nanoTime() - lastTick) / TICK_NANOS);
    }
  }
}
