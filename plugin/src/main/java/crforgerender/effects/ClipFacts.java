package crforgerender.effects;

/** What a run needs to know of a clip: the effects hold no art, so they can be tested without any. */
public interface ClipFacts {

  /** The clip's frames, at least 1. */
  int frames(String sc, String export);

  /** The clip's rate in frames a second, 0 for a clip with none. */
  int fps(String sc, String export);
}
