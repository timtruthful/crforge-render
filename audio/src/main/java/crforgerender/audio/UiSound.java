package crforgerender.audio;

/**
 * A sound of the client's interface that the picture works out and the ticks do not tell, such as the
 * deploy timer's tick and ding: a name the manifest's globals hold, and the side it is for.
 *
 * @param name the global's name in the manifest, such as {@code deploy_timer_tick:player}
 * @param side the side it is for, or -1 for the match's
 */
public record UiSound(String name, int side) {}
