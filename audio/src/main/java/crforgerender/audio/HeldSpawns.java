package crforgerender.audio;

import java.util.Set;

/**
 * The units whose SpawnEffect the picture holds to their mark (docs/findings/deploy.md): 16.402.20's
 * character graphics spawn a held unit's SpawnEffect with its drop, once its deploy time run reaches the
 * mark its play handed it, not as it appears.
 *
 * @param held the units first told this tick whose SpawnEffect waits
 * @param released the units whose mark is reached this tick: their SpawnEffect sounds now
 */
public record HeldSpawns(Set<Integer> held, Set<Integer> released) {

  /** Nothing held: every unit's SpawnEffect sounds as it appears. */
  public static final HeldSpawns NONE = new HeldSpawns(Set.of(), Set.of());

  public HeldSpawns {
    held = Set.copyOf(held);
    released = Set.copyOf(released);
  }
}
