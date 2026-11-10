package crforgerender.effects;

/**
 * How a unit's art is recoloured and nudged at a refresh: the client's colour transform, a multiply and
 * an add per channel, 0 to 255, and a matrix in the clip's own units applied before its placement
 * (docs/findings/effects-colour.md).
 *
 * @param mulR red multiply
 * @param mulG green multiply
 * @param mulB blue multiply
 * @param mulA alpha multiply
 * @param addR red add
 * @param addG green add
 * @param addB blue add
 * @param a the matrix's x along the clip's x
 * @param b the matrix's y along the clip's x
 * @param c the matrix's x along the clip's y
 * @param d the matrix's y along the clip's y
 * @param tx added to x, in clip units
 * @param ty added to y, in clip units
 */
public record Look(
    int mulR,
    int mulG,
    int mulB,
    int mulA,
    int addR,
    int addG,
    int addB,
    float a,
    float b,
    float c,
    float d,
    float tx,
    float ty) {

  /** No change. */
  public static final Look NONE = new Look(255, 255, 255, 255, 0, 0, 0, 1, 0, 0, 1, 0, 0);

  /** A stretch along the clip's x alone, as a beam takes. */
  public static Look stretch(float x) {
    return new Look(255, 255, 255, 255, 0, 0, 0, x, 0, 0, 1, 0, 0);
  }

  /** Whether it changes nothing. */
  public boolean none() {
    return equals(NONE);
  }

  /**
   * This, then a filter's colour over it, as the client's filter combines into a part: multiplies
   * multiply, adds add and are held to 255 (16.402.20's filter update).
   *
   * @param filter the filter's frame: seven colour values
   * @param at where in the array its frame starts
   * @return the combined look, with this one's matrix
   */
  Look withColor(int[] filter, int at) {
    int r = addR + filter[at + 4];
    int g = addG + filter[at + 5];
    int bl = addB + filter[at + 6];
    return new Look(
        mulR * filter[at] / 255,
        mulG * filter[at + 1] / 255,
        mulB * filter[at + 2] / 255,
        mulA * filter[at + 3] / 255,
        Math.min(255, r),
        Math.min(255, g),
        Math.min(255, bl),
        a,
        b,
        c,
        d,
        tx,
        ty);
  }

  /**
   * This, with a matrix applied first in the clip's own space, as the client composes a hit's clip into
   * a part's matrix.
   *
   * @param m six values: a, b, c, d, tx, ty
   * @param at where in the array they start
   * @return the combined look, with this one's colour
   */
  Look withMatrix(float[] m, int at) {
    float na = a * m[at] + c * m[at + 1];
    float nb = b * m[at] + d * m[at + 1];
    float nc = a * m[at + 2] + c * m[at + 3];
    float nd = b * m[at + 2] + d * m[at + 3];
    float ntx = a * m[at + 4] + c * m[at + 5] + tx;
    float nty = b * m[at + 4] + d * m[at + 5] + ty;
    return new Look(mulR, mulG, mulB, mulA, addR, addG, addB, na, nb, nc, nd, ntx, nty);
  }
}
