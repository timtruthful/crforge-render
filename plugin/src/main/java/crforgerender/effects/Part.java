package crforgerender.effects;

/**
 * One clip's frame an effect shows at a refresh, in game units.
 *
 * @param id the owner's entity id, or -1 for none
 * @param side the owner's side
 * @param source the row of the effect that drew it
 * @param sc the clip's file
 * @param clip the clip
 * @param frame its frame
 * @param x where along the arena's width
 * @param y where along the arena's length
 * @param lift how far above the ground it shows
 * @param scale the share of the plugin's game units a clip unit covers: 1 is the art's own size
 * @param angle its turn in degrees, clockwise on screen
 * @param timeMs how long it has run, for its children's clocks
 * @param alpha how opaque it is, 0 to 1
 * @param layer the scene layer
 * @param reach a beam's way to its target, or null for none: the painter turns and stretches it
 */
public record Part(
    int id,
    int side,
    String source,
    String sc,
    String clip,
    int frame,
    float x,
    float y,
    int lift,
    float scale,
    float angle,
    int timeMs,
    float alpha,
    String layer,
    Reach reach) {}
