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
