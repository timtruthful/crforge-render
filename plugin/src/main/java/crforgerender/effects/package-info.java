/**
 * The game's 2D effects, played on the battle's tick clock. It knows nothing of the scene or of
 * drawing: the plugin's hook gives it ticks and paints the {@link crforgerender.effects.Part}s it
 * returns, so that it can be tested with no display and no art.
 */
package crforgerender.effects;
