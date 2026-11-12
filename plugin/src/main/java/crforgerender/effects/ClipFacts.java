package crforgerender.effects;

/** What a run needs to know of a clip: the effects hold no art, so they can be tested without any. */
public interface ClipFacts {

  /** The clip's frames, at least 1. */
  int frames(String sc, String export);

  /** The clip's rate in frames a second, 0 for a clip with none. */
  int fps(String sc, String export);

  /**
   * Whether an entity's art is a set of directional clips, not one timeline: the client's character
   * graphics drops such a unit in only when its row has UseAnimator (docs/findings/deploy.md).
   */
  default boolean directional(org.crforge.presentation.EntityFrame entity) {
    return false;
  }
}
