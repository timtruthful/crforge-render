package crforgerender.effects;

/**
 * A beam's reach to its target at a refresh (docs/findings/effects-colour.md, beams): the way from
 * where it is drawn to its target, on screen, in game units, and its clip's FlashWidth. The painter
 * turns the clip along it and, for a positive width, stretches the clip's x to cover it, in its own
 * camera's units.
 *
 * @param x across the screen, to the right
 * @param y down the screen
 * @param width the clip's FlashWidth: positive stretches, negative only turns
 */
public record Reach(float x, float y, int width) {}
