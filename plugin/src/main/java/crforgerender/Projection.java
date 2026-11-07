package crforgerender;

/**
 * The client's world-to-screen step, read on 16.402.20 (docs/findings/projectile-pose.md, "Height on
 * screen"): every game object's sprite is placed at its logic height through one helper, which
 * takes half the height off the screen's y. So a height shows half as far up the screen.
 */
final class Projection {

  private Projection() {}

  /** How far up the screen a height above the ground shows, both in game units. */
  static int lift(float height) {
    return (int) (height / 2);
  }
}
