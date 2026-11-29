package crforgerender;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.math.Matrix4;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.LongSupplier;
import org.crforge.presentation.CardForm;
import org.crforge.presentation.CardFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.PresentContext;

/**
 * Paints the HUD's clips, with the frame's values in their named children
 * (docs/findings/hud.md). The client's anchors and rules are from a code read of 16.402.20, and
 * what was not read is listed in docs/parity/README.md.
 */
final class HudPainter {

  /** The HUD's file in the bake. */
  static final String UI = "hud_ui";

  /** The client's stage height in units for a view no taller than {@link #TALLEST} (16.402.20). */
  private static final float STAGE_UNITS = 1024;

  /** The tallest height-to-width share the client fits {@link #STAGE_UNITS} to (16.402.20). */
  private static final float TALLEST = 1.77f;

  /**
   * The stage's scale, in a view's pixels a stage unit, by the client's rule (16.402.20): the share
   * of the view's height to its width, held to {@link #TALLEST}, times its width over 1024. A view up
   * to 1.77 tall is 1024 units high; a taller one is 1024 / 1.77, 578.5, units wide. The client takes
   * the device's screen less its insets; the renderer takes the host's rectangle, which has none.
   *
   * @param viewWidth the view's width in pixels
   * @param viewHeight its height in pixels
   * @return pixels a stage unit, the scale every HUD clip, bar and deploy timer is drawn at
   */
  static float pixelsPerUnit(int viewWidth, int viewHeight) {
    float share = Math.min((float) viewHeight / viewWidth, TALLEST);
    return share * viewWidth / STAGE_UNITS;
  }

  /**
   * The stage's width in units, as the client keeps it: the view's width over the scale, cut to a
   * whole unit. The layout's anchors are placed by it.
   */
  static float stageWidth(int viewWidth, int viewHeight) {
    return (int) (viewWidth / pixelsPerUnit(viewWidth, viewHeight));
  }

  /** The stage's height in units, cut to a whole unit as the client keeps it. */
  static float stageHeight(int viewWidth, int viewHeight) {
    return (int) (viewHeight / pixelsPerUnit(viewWidth, viewHeight));
  }

  private static final int NESTING = 16;

  private static final int WHITE = 255;

  private static final int[] NO_TINT = {WHITE, WHITE, WHITE, WHITE, 0, 0, 0};

  /** An unplayable hand card's icon, at half brightness: not read, chosen by eye. */
  private static final int[] UNPLAYABLE_TINT = {128, 128, 128, WHITE, 0, 0, 0};

  private static final int ELIXIR_DIVIDERS = 9;

  /** How far right of the whole elixir's place the client puts the bar's tip (16.402.20). */
  private static final float TIP_PAST = 2;

  private static final int ALIGN_MASK = 3;

  private static final int ALIGN_RIGHT = 1;

  private static final int ALIGN_CENTRE = 2;

  private static final int FLAG_OUTLINE = 2;

  /**
   * The share of its box a card icon drawn without its card display fills, a chosen size: a card whose
   * display the bake has no frame for.
   */
  private static final float CARD_FILL = 0.94f;

  /** The frame clip a card display draws with no card (16.402.20, {@code FUN_00a0acc8}). */
  private static final String EMPTY_FRAME = "card_item_frame";

  /**
   * How many times {@link #EMPTY_FRAME}'s height the next card's box holds: the hand's set-up scales
   * the next card's display to the {@code nextCard1} box's height over 1.34 times the frame's measured
   * height (16.402.20, the code at {@code 0x009dab50} with {@code FUN_00a0a6bc}).
   */
  static final float NEXT_DISPLAY_SPAN = 1.34f;

  /** The share of an arriving card's way spent reaching past its slot (16.402.20: 1/3). */
  private static final float ARRIVAL_REACH = 1 / 3f;

  /**
   * How far past its slot an arriving card reaches, in its panel's units, which the renderer draws at
   * the stage's (16.402.20: 20).
   */
  static final float ARRIVAL_OVERSHOOT = 20;

  /** The share of an arriving card's way spent swinging back (16.402.20: 2/3). */
  private static final float ARRIVAL_SWING = 2 / 3f;

  /** A card's cost badge in the card area's units, and its clip's middle: not read, chosen by eye. */
  private static final float BADGE_SCALE = 0.6f;

  private static final float BADGE_MIDDLE = 61;

  /**
   * How far each hand card stands raised towards the arena: the client's move for a selected card, in
   * the panel's units (docs/parity/README.md, hand-input).
   */
  private final CardRaise raised;

  private final ArtLibrary library;

  private final ArtBatch batch;

  private final Function<ScArt.Atlas, Texture> textures;

  private final HudData data;

  private final Matrix4 projection = new Matrix4();

  private float[] points = new float[256];

  /** The hand cards the last paint drew, in pixels, for the viewer's presses on them. */
  private final List<HandInput.Cell> hand = new ArrayList<>();

  /** The drag being drawn, or null, and its card's fade. */
  private HandInput.Drag drag;

  private float dragFade = 1;

  /** The view's size while a paint runs, from which a cell's pixels follow. */
  private int viewWidth;

  private int viewHeight;

  /** The battle's time in milliseconds while a paint runs, the clock of a top diamond's own timelines. */
  private int hudTime;

  /** While a clip is measured rather than drawn: the least and most x its vertices reach. */
  private float[] measure;

  /** What a clip's named children show. */
  private interface Values {
    /** A named child's frame, or -1 for its own clock. */
    default int frame(String name, ScArt.Clip child) {
      return -1;
    }

    /** Whether a named child is left out. */
    default boolean hidden(String name) {
      return false;
    }

    /** What a text field shows, or null for nothing. */
    default String text(String parent, String name) {
      return null;
    }

    /** Moves a child of a clip, in the clip's units. {@code clipName} is the clip's own name. */
    default void place(ScArt art, int clipId, String clipName, String name, float[] local) {}

    /** A text field's fill colour, 0xAARRGGBB, from its authored one. */
    default int textColor(int authored) {
      return authored;
    }

    /** Takes a text field that marks where something goes rather than showing text. */
    default boolean marker(String name, ScArt.TextField field, float[] matrix) {
      return false;
    }

    /**
     * Draws something else in a named child's place, at its placement, colour and blend, as the client
     * swaps a clip's child for another ({@code FUN_01342a8c}); false to draw the child itself.
     */
    default boolean replace(String name, float[] matrix, int[] color, int blend) {
      return false;
    }
  }

  /** @param nanos the refreshes' clock, for a hand card's raise ({@link SubTickClock#nanos}) */
  HudPainter(
      ArtLibrary library,
      ArtBatch batch,
      Function<ScArt.Atlas, Texture> textures,
      HudData data,
      LongSupplier nanos) {
    raised = new CardRaise(nanos);
    this.library = library;
    this.batch = batch;
    this.textures = textures;
    this.data = data;
  }

  /**
   * Paints the HUD over the stage.
   *
   * @param hud what it shows
   * @param viewportWidth the rectangle's width in pixels
   * @param viewportHeight the rectangle's height in pixels
   * @param selectedSide the side whose card the host has selected, or {@link
   *     PresentContext#NO_SELECTION}
   * @param selectedSlot that card's hand slot, or {@link PresentContext#NO_SELECTION}
   */
  void paint(Hud hud, int viewportWidth, int viewportHeight, int selectedSide, int selectedSlot) {
    paint(hud, viewportWidth, viewportHeight, selectedSide, selectedSlot, null, 1, null);
  }

  /**
   * The text the client's battle screen shows at a tap on the arena with no card selected (16.402.20,
   * {@code FUN_00ce1120} through {@code FUN_0098cb54}): {@code floater_text} with {@link #NO_CARD_TEXT}
   * in {@link #NO_CARD_COLOR}, across the stage's middle at the tap's y, played once from its first
   * frame.
   *
   * @param y the tap's y on the stage, down from its top, in the stage's units
   * @param seconds how long ago the tap came up
   */
  record Floater(float y, float seconds) {

    /** The floater's frame now, at its clip's rate, or past its last once it has played out. */
    int frame(int fps) {
      return (int) (seconds * fps);
    }
  }

  /** The floater's clip (16.402.20: {@code FUN_0098cb54} makes it from sc/ui.sc). */
  static final String FLOATER = "floater_text";

  /** The floater's text at a tap with no card selected. */
  static final String NO_CARD_TEXT = "TID_NO_SPELL_SELECTED_TAP";

  /** Its text's fill colour, 0xAARRGGBB (16.402.20: {@code 0xffff3366}). */
  static final int NO_CARD_COLOR = 0xffff3366;

  /**
   * As the other, with a card dragged from the hand: drawn where the drag has it, at its fade, in
   * place of its slot's (docs/findings/hud.md, "The drag").
   *
   * @param drag the drag, or null for none
   * @param fade the dragged card's fade ({@link HandInput#fade}): its alpha and scale, 0 when hidden
   */
  void paint(
      Hud hud,
      int viewportWidth,
      int viewportHeight,
      int selectedSide,
      int selectedSlot,
      HandInput.Drag drag,
      float fade,
      Floater floater) {
    this.drag = drag;
    this.dragFade = fade;
    hand.clear();
    viewWidth = viewportWidth;
    viewHeight = viewportHeight;
    float perUnit = pixelsPerUnit(viewportWidth, viewportHeight);
    float stageWidth = stageWidth(viewportWidth, viewportHeight);
    float stageHeight = stageHeight(viewportWidth, viewportHeight);
    // The view's pixels at the stage's scale; the anchors take the stage's whole units.
    projection.setToOrtho(0, viewportWidth / perUnit, viewportHeight / perUnit, 0, -1, 1);
    batch.begin(projection);
    ScArt art = library.art(UI);
    int time = hud.tick() * ClipClock.TICK_MS;
    hudTime = time;
    float centre = stageWidth / 2;
    // In a replay the client takes these two layouts, side 0's view at the bottom.
    Hud.Panel bottom = hud.panels().get(0);
    Hud.Panel top = hud.panels().get(1);
    // The arena lies up the stage from the bottom panel and down it from the top one.
    export(
        art, "Replay_HUD_player_bottomMiddle", 0, centre, stageHeight, time,
        new PanelValues(bottom, hud.subTick(), -1, selectedIn(bottom, selectedSide, selectedSlot)));
    export(
        art, "Replay_HUD_enermy_topMiddle", 0, centre, 0, time,
        new PanelValues(top, hud.subTick(), 1, selectedIn(top, selectedSide, selectedSlot)));
    clock(art, hud, centre, time);
    export(art, "HUD_rightMiddle", 0, stageWidth, stageHeight / 2, time, new CrownValues(bottom, top));
    banner(art, hud, centre, stageHeight / 2, time);
    if (floater != null) {
      floater(art, floater, stageWidth, time);
    }
    batch.flush();
  }

  /**
   * The floater, by the client's placement (16.402.20, {@code FUN_0098cc2c}): its origin across the
   * stage's middle at the tap's y, then moved along x so what its middle frame draws lies within the
   * stage less a unit at each side, as the client keeps its text field's bounds; played from its first
   * frame to its last, then gone.
   */
  private void floater(ScArt art, Floater floater, float stageWidth, int time) {
    ScArt.Clip clip = art.export(FLOATER);
    if (clip == null || floater.frame(clip.fps()) >= clip.frameCount()) {
      return;
    }
    Values values =
        new Values() {
          @Override
          public String text(String parent, String name) {
            return data.label(NO_CARD_TEXT);
          }

          @Override
          public int textColor(int authored) {
            return NO_CARD_COLOR;
          }
        };
    measure = new float[] {Float.MAX_VALUE, -Float.MAX_VALUE};
    export(art, FLOATER, (clip.frameCount() - 1) / 2, stageWidth / 2, floater.y(), time, values);
    float[] reach = measure;
    measure = null;
    float x = stageWidth / 2 + floaterShift(reach[0], reach[1], stageWidth);
    export(art, FLOATER, floater.frame(clip.fps()), x, floater.y(), time, values);
  }

  /**
   * How far the client moves a floater along x to keep what it measured within the stage less a unit
   * at each side: right edge onto {@code width - 1} when it starts at 1 or more and runs past it, left
   * edge onto 1 when it starts before 1 (16.402.20, {@code FUN_0098cc2c}).
   *
   * @param left the measured left edge, in the stage's units
   * @param right the measured right edge
   * @param width the stage's width
   */
  static float floaterShift(float left, float right, float width) {
    if (left > right) {
      return 0;
    }
    if (left >= 1) {
      return right <= width - 1 ? 0 : width - 1 - right;
    }
    return 1 - left;
  }

  /** The hand cards the last paint drew, in pixels of its rectangle. */
  List<HandInput.Cell> hand() {
    return List.copyOf(hand);
  }

  /** The panel's selected slot, or {@link PresentContext#NO_SELECTION} when its side has none. */
  static int selectedIn(Hud.Panel panel, int selectedSide, int selectedSlot) {
    return panel.side() == selectedSide && selectedSlot >= 0 && selectedSlot < panel.hand().size()
        ? selectedSlot
        : PresentContext.NO_SELECTION;
  }

  /**
   * A cell of the hand's box in the view's pixels, columns from its left and rows from its bottom:
   * the bounds of its four corners placed by the marker's matrix on the stage, whose y runs down and
   * whose unit is {@link #pixelsPerUnit} pixels.
   *
   * @param m the marker's placement on the stage
   * @param left the cell's left edge, in the marker's units
   * @param top its top edge
   * @param right its right edge
   * @param bottom its bottom edge, below its top: the marker's y runs down
   * @return the pixel bounds: left, bottom, right, top
   */
  static float[] cellPixels(
      float[] m, float left, float top, float right, float bottom, int viewWidth, int viewHeight) {
    float perUnit = pixelsPerUnit(viewWidth, viewHeight);
    float minX = Float.POSITIVE_INFINITY;
    float maxX = Float.NEGATIVE_INFINITY;
    float minY = Float.POSITIVE_INFINITY;
    float maxY = Float.NEGATIVE_INFINITY;
    for (float[] corner : new float[][] {{left, top}, {right, top}, {left, bottom}, {right, bottom}}) {
      float x = (m[0] * corner[0] + m[2] * corner[1] + m[4]) * perUnit;
      float y = viewHeight - (m[1] * corner[0] + m[3] * corner[1] + m[5]) * perUnit;
      minX = Math.min(minX, x);
      maxX = Math.max(maxX, x);
      minY = Math.min(minY, y);
      maxY = Math.max(maxY, y);
    }
    return new float[] {minX, minY, maxX, maxY};
  }

  /**
   * The clock. Moving into overtime the client plays the normal clip from `out_start` to `out_end`
   * and the overtime clip from `in_start` to `in_end`, hiding the normal clip's multiplier at once (a
   * code read of 16.402.20). The overtime clip stays on `in_end`, and the normal one is spent.
   */
  private void clock(ScArt art, Hud hud, float centre, int time) {
    String normal = "HUD_topRight_replay";
    String overtime = "HUD_topRight_replay_overtime";
    if (!hud.overtime()) {
      export(art, normal, 0, centre, 0, time, new TimerValues(hud, false));
      return;
    }
    ScArt.Clip out = art.export(normal);
    ScArt.Clip in = art.export(overtime);
    int[] frames = clockFrames(hud.overtimeAgeTicks(), out.label("out_start"), out.label("out_end"), in.label("in_start"), in.label("in_end"));
    if (frames[0] >= 0) {
      export(art, normal, frames[0], centre, 0, time, new TimerValues(hud, true));
    }
    export(art, overtime, frames[1], centre, 0, time, new TimerValues(hud, false));
  }

  /**
   * The clock's two frames, the normal clip's (or -1 once it reaches `out_end` and is spent) and the
   * overtime clip's, a given number of ticks after overtime began.
   */
  static int[] clockFrames(int ageTicks, int outStart, int outEnd, int inStart, int inEnd) {
    long played = (long) (ageTicks * (double) Hud.CLIP_FRAMES_A_TICK);
    int out = outStart + played >= outEnd ? -1 : (int) (outStart + played);
    int in = (int) Math.min(inEnd, inStart + played);
    return new int[] {out, in};
  }

  /**
   * The screen banner, at the stage's middle. The client places the 60 and 30 seconds' banners at the
   * arena's middle projected to the screen (a code read of 16.402.20), which on the renderer's flat
   * arena is the stage's middle; the rate's banner is placed by code not read, and takes the same
   * spot. Each is centred along x on what it draws, and its scale is 1: neither was read
   * (docs/parity/README.md, hud-banners).
   */
  private void banner(ScArt art, Hud hud, float x, float y, int time) {
    Hud.Banner banner = hud.banner();
    if (banner == null) {
      return;
    }
    ScArt.Clip clip = art.export(banner.clip());
    if (clip == null || banner.frame() >= clip.frameCount()) {
      return;
    }
    String rate = data.label("TID_ELIXIR_MULTIPLIER").replace("<num>", Integer.toString(banner.rate()));
    Values values =
        new Values() {
          @Override
          public int frame(String name, ScArt.Clip child) {
            return 0;
          }

          @Override
          public String text(String parent, String name) {
            if ("txt".equals(name)) {
              return rate;
            }
            return name.startsWith("TID_") ? data.label(name) : null;
          }
        };
    // Centred on what its middle frame draws: where the client puts the art's origin relative to the
    // screen's middle was not read (docs/parity/README.md, hud-banners).
    measure = new float[] {Float.MAX_VALUE, -Float.MAX_VALUE};
    export(art, banner.clip(), clip.frameCount() / 2, 0, y, time, values);
    float[] reach = measure;
    measure = null;
    float shift = reach[0] <= reach[1] ? (reach[0] + reach[1]) / 2 : 0;
    export(art, banner.clip(), banner.frame(), x - shift, y, time, values);
  }

  /**
   * Paints one entity's bar, in the projection of the arena already begun.
   *
   * @param bar the bar
   * @param own whether the bar's side is the one at the bottom of the view
   * @param matrix the clip units' placement in the arena
   * @param time the battle's time in milliseconds
   */
  void bar(Scene.Bar bar, boolean own, float[] matrix, int time) {
    HudData.BarRow row = data.bar(bar.name(), bar.kind());
    if (row == null) {
      return;
    }
    boolean damaged = bar.hitPoints() < bar.maxHitPoints();
    boolean tower = row.player().equals(row.playerNumber());
    String export;
    if (damaged || tower) {
      export = own ? row.player() : row.enemy();
    } else if (own) {
      // An undamaged bar of your own is hidden: the row's ShowOwnAlways is unset.
      return;
    } else {
      export = row.enemyNumber();
    }
    ScArt art = library.art(UI);
    Integer id = art.exports.get(export);
    if (id != null) {
      clip(art, id, barClipFrame(art.clips.get(id), bar.introMs()), matrix, NO_TINT, 0, time, "", new BarValues(bar), 0);
    }
  }

  /**
   * The frame a bar's clip is drawn on. Only a king tower's {@code Summoner} clips ({@code
   * hp_player_wizard}, {@code hp_enemy_wizard}) have more than one frame: 62, an intro that slides the
   * bar in under its mask and ends on {@code stop}. The King's controller holds them (16.402.20,
   * docs/findings/hud.md, "Health bars"): on frame 0 while the King sleeps, then played from frame 0 to
   * their last at the clip's own rate as it wakes. A bar the controller does not hold, and a clip of
   * one frame, is drawn on its {@code stop} label's frame, where it has one, else its first.
   *
   * @param clip the bar's clip, or null
   * @param introMs the bar's {@link Scene.Bar#introMs}
   */
  static int barClipFrame(ScArt.Clip clip, int introMs) {
    if (clip == null) {
      return 0;
    }
    int frames = clip.frameCount();
    if (introMs != Scene.Bar.NO_INTRO && frames > 1) {
      if (introMs < 0) {
        return 0;
      }
      return (int) Math.min(frames - 1, (long) introMs * clip.fps() / 1000);
    }
    int stop = clip.label(BAR_STOP);
    return stop >= 0 && stop < frames ? stop : 0;
  }

  /** The label a bar's clip ends its intro on. */
  static final String BAR_STOP = "stop";

  private void export(ScArt art, String name, int frame, float x, float y, int time, Values values) {
    Integer id = art.exports.get(name);
    if (id != null) {
      clip(art, id, frame, new float[] {1, 0, 0, 1, x, y}, NO_TINT, 0, time, "", values, 0);
    }
  }

  private void clip(
      ScArt art,
      int id,
      int frame,
      float[] parent,
      int[] parentColor,
      int parentMode,
      int time,
      String clipName,
      Values values,
      int depth) {
    ScArt.Clip clip = art.clips.get(id);
    if (clip == null || depth > NESTING) {
      return;
    }
    int[] placed = clip.frames()[frame];
    for (int i = 0; i < placed.length; i += 3) {
      int slot = placed[i];
      int object = clip.children()[slot];
      Integer maskKind = art.masks.get(object);
      if (maskKind != null) {
        mask(maskKind);
        continue;
      }
      String name = art.childName(id, slot);
      if (values.hidden(name) || ArtBatch.hidden(clip.blend(slot))) {
        continue;
      }
      float[] local = new float[6];
      System.arraycopy(art.matrices, placed[i + 1] * 6, local, 0, 6);
      values.place(art, id, clipName, name, local);
      float[] m = SceneRenderer.compose(parent, local, 0);
      int[] color = SceneRenderer.compose(parentColor, art.colors, placed[i + 2] * 7);
      int blend = ArtBatch.inherit(parentMode, clip.blend(slot));
      List<ScArt.Strip> strips = art.shapes.get(object);
      ScArt.TextField field = art.texts.get(object);
      if (strips != null) {
        for (ScArt.Strip strip : strips) {
          shape(art, strip, m, color, blend);
        }
      } else if (field != null) {
        if (!values.marker(name, field, m)) {
          String text = values.text(clipName, name);
          if (text != null && !text.isEmpty()) {
            text(text, field, values.textColor(field.color()), m, color);
          }
        }
      } else if (!values.replace(name, m, color, blend)) {
        ScArt.Clip child = art.clips.get(object);
        if (child != null && child.frameCount() > 0) {
          int own = values.frame(name, child);
          int childFrame =
              own >= 0 ? own : (int) ((long) time * child.fps() / 1000 % child.frameCount());
          clip(art, object, childFrame, m, color, blend, time, name, values, depth + 1);
        }
      }
    }
  }

  /**
   * A clip's mask modifier, as the client's stage draws a clip's mask (the {@code .sc} tags 38 to 40):
   * the children after its begin mark where those after its content's begin show, up to its end. A
   * measure leaves masks out.
   */
  private void mask(int kind) {
    if (measure != null) {
      return;
    }
    switch (kind) {
      case ScArt.MASK_BEGIN -> batch.clipMaskBegin();
      case ScArt.MASK_CONTENT -> batch.clipMaskContent();
      case ScArt.MASK_END -> batch.clipMaskEnd();
      default -> throw new IllegalStateException("modifier kind " + kind);
    }
  }

  private void shape(ScArt art, ScArt.Strip strip, float[] m, int[] color, int blend) {
    float[] p = strip.points();
    int count = p.length / 4;
    ensure(count);
    float mul = Color.toFloatBits(color[0], color[1], color[2], color[3]);
    float add = Color.toFloatBits(color[4], color[5], color[6], WHITE);
    for (int i = 0; i < count; i++) {
      vertex(i, m, p[4 * i], p[4 * i + 1], mul, add, p[4 * i + 2], p[4 * i + 3]);
    }
    if (measure == null) {
      batch.strip(textures.apply(art.atlases.get(strip.atlas())), blend, points, count);
    }
  }

  private void vertex(int i, float[] m, float x, float y, float mul, float add, float u, float v) {
    points[6 * i] = m[0] * x + m[2] * y + m[4];
    if (measure != null) {
      measure[0] = Math.min(measure[0], points[6 * i]);
      measure[1] = Math.max(measure[1], points[6 * i]);
    }
    points[6 * i + 1] = m[1] * x + m[3] * y + m[5];
    points[6 * i + 2] = mul;
    points[6 * i + 3] = add;
    points[6 * i + 4] = u;
    points[6 * i + 5] = v;
  }

  private void ensure(int count) {
    if (points.length < count * 6) {
      points = new float[count * 6];
    }
  }

  /**
   * Draws text in a field's box in the font the field names, the outline's layer under the fill's, in
   * the field's colours. A field naming a font the bake did not draw stays empty, not drawn in another.
   */
  private void text(String text, ScArt.TextField field, int fill, float[] m, int[] color) {
    HudData.Font font = data.font(field.font());
    if (font == null) {
      return;
    }
    float scale = (float) field.size() / font.size();
    float width = 0;
    for (char c : text.toCharArray()) {
      HudData.Glyph glyph = font.glyph(c);
      width += glyph == null ? 0 : glyph.advance() * scale;
    }
    float x =
        switch (field.align() & ALIGN_MASK) {
          case ALIGN_RIGHT -> field.right() - width;
          case ALIGN_CENTRE -> (field.left() + field.right() - width) / 2;
          default -> field.left();
        };
    float y = (field.top() + field.bottom() - (font.ascent() + font.descent()) * scale) / 2;
    if ((field.flags() & FLAG_OUTLINE) != 0 && field.outline() != 0) {
      glyphs(font, text, x, y, scale, m, field.outline(), color, true);
    }
    glyphs(font, text, x, y, scale, m, fill, color, false);
  }

  private void glyphs(
      HudData.Font font,
      String text,
      float startX,
      float y,
      float scale,
      float[] m,
      int argb,
      int[] tint,
      boolean outline) {
    Texture atlas = textures.apply(font.atlas());
    float atlasW = font.atlas().width();
    float atlasH = font.atlas().height();
    int mulR = ((argb >> 16) & 0xff) * tint[0] / WHITE;
    int mulG = ((argb >> 8) & 0xff) * tint[1] / WHITE;
    int mulB = (argb & 0xff) * tint[2] / WHITE;
    int mulA = ((argb >>> 24) & 0xff) * tint[3] / WHITE;
    float mul = Color.toFloatBits(mulR, mulG, mulB, mulA);
    float add = Color.toFloatBits(tint[4], tint[5], tint[6], WHITE);
    float pad = font.pad() * scale;
    float x = startX;
    ensure(4);
    for (char c : text.toCharArray()) {
      HudData.Glyph glyph = font.glyph(c);
      if (glyph == null) {
        continue;
      }
      float u0 = (outline ? glyph.outlineX() : glyph.fillX()) / atlasW;
      float v0 = (outline ? glyph.outlineY() : glyph.fillY()) / atlasH;
      float u1 = u0 + glyph.width() / atlasW;
      float v1 = v0 + glyph.height() / atlasH;
      float left = x - pad;
      float top = y - pad;
      float right = left + glyph.width() * scale;
      float bottom = top + glyph.height() * scale;
      vertex(0, m, left, top, mul, add, u0, v0);
      vertex(1, m, left, bottom, mul, add, u0, v1);
      vertex(2, m, right, top, mul, add, u1, v0);
      vertex(3, m, right, bottom, mul, add, u1, v1);
      if (measure == null) {
        batch.strip(atlas, ArtBatch.STRAIGHT, points, 4);
      }
      x += glyph.advance() * scale;
    }
  }

  /** A card's icon, fitted to a cell of a marker's box, with its cost when it is in the hand. */
  /**
   * A dragged card's placement on the stage: the marker's, scaled by the fade about the card's centre,
   * and moved so that centre is at the pointer plus the drag's offset times the fade
   * (16.402.20, {@code FUN_009e1fb8}).
   *
   * @param m the marker's placement on the stage
   * @param centreX the card's centre in the marker's units
   * @param centreY the same, down
   * @param drag the drag, in pixels, rows from the bottom
   * @param fade the card's fade
   */
  static float[] dragMatrix(
      float[] m, float centreX, float centreY, HandInput.Drag drag, float fade, int viewWidth, int viewHeight) {
    float perPixel = 1 / pixelsPerUnit(viewWidth, viewHeight);
    float atX = m[0] * centreX + m[2] * centreY + m[4];
    float atY = m[1] * centreX + m[3] * centreY + m[5];
    float toX = (drag.x() + drag.offsetX() * fade) * perPixel;
    float toY = (viewHeight - (drag.y() + drag.offsetY() * fade)) * perPixel;
    return new float[] {
      fade * m[0], fade * m[1], fade * m[2], fade * m[3], toX + fade * (m[4] - atX), toY + fade * (m[5] - atY)
    };
  }

  /**
   * Where a card's icon is drawn fitted to a cell of a marker's box: its centre on the stage, then its
   * width and height there; or null when the card has no icon to draw.
   */
  private float[] iconOnStage(
      CardFrame card, float[] m, float left, float top, float right, float bottom, boolean inHand) {
    float[] fitted = iconFit(card, left, top, right, bottom, inHand);
    if (fitted == null) {
      return null;
    }
    float[] placed = SceneRenderer.compose(m, fitted, 0);
    float centreX = (fitted[6] + fitted[8]) / 2;
    float centreY = (fitted[7] + fitted[9]) / 2;
    return new float[] {
      placed[0] * centreX + placed[2] * centreY + placed[4],
      placed[1] * centreX + placed[3] * centreY + placed[5],
      (float) Math.hypot(placed[0], placed[1]) * (fitted[8] - fitted[6]),
      (float) Math.hypot(placed[2], placed[3]) * (fitted[9] - fitted[7])
    };
  }

  /**
   * A card's icon's placement in a cell of a marker's box, fitted to it, then the icon's bounds; or
   * null when the card has no icon to draw.
   */
  private float[] iconFit(CardFrame card, float left, float top, float right, float bottom, boolean inHand) {
    if (card.name().isEmpty()) {
      return null;
    }
    HudData.Icon icon = data.icon(card.name());
    if (icon == null) {
      return null;
    }
    ScArt art = library.art(icon.sc());
    Integer id = art.exports.get(icon.export());
    float[] bounds = id == null ? null : art.bounds.get(id);
    if (bounds == null) {
      return null;
    }
    float[] display = displayFit(icon.frame(), left, top, right, bottom, inHand);
    float[] image = data.cardImage();
    if (display != null && image != null) {
      float[] inDisplay = iconInDisplay(bounds, image);
      float[] m = SceneRenderer.compose(display, inDisplay, 0);
      return new float[] {m[0], m[1], m[2], m[3], m[4], m[5], bounds[0], bounds[1], bounds[2], bounds[3]};
    }
    float width = bounds[2] - bounds[0];
    float height = bounds[3] - bounds[1];
    float fit = CARD_FILL * Math.min((right - left) / width, (bottom - top) / height);
    float x = (left + right) / 2 - fit * (bounds[0] + bounds[2]) / 2;
    float y = (top + bottom) / 2 - fit * (bounds[1] + bounds[3]) / 2;
    return new float[] {fit, 0, 0, fit, x, y, bounds[0], bounds[1], bounds[2], bounds[3]};
  }

  /**
   * Where a card's icon stands in its card display, as 16.402.20's card display sets it up ({@code
   * FUN_00a0bb28}): centred on the display's image box and scaled to its width.
   *
   * @param icon the icon's bounds in its own units: left, top, right, bottom
   * @param image the image box in the display's units, the same
   * @return the icon's placement in the display
   */
  static float[] iconInDisplay(float[] icon, float[] image) {
    float width = icon[2] - icon[0];
    float scale = width <= 0 ? 1 : (image[2] - image[0]) / width;
    float x = (image[0] + image[2]) / 2 - scale * (icon[0] + icon[2]) / 2;
    float y = (image[1] + image[3]) / 2 - scale * (icon[1] + icon[3]) / 2;
    return new float[] {scale, 0, 0, scale, x, y};
  }

  /**
   * Where a card's display stands in its box, for a card whose display draws a frame clip: its origin at
   * the box's middle, scaled so that {@link #EMPTY_FRAME}'s height is the box's for a hand card and
   * {@link #NEXT_DISPLAY_SPAN} times smaller for the next card; or null for a card with no frame clip,
   * which keeps its icon fitted to its box. As the hand is set up (16.402.20, the code at {@code
   * 0x009dab50}), the client places each card item at the middle of its quarter of the {@code cardArea}
   * box, scaled to the box's height over the item's measured height; the item is made with an empty
   * card descriptor ({@code FUN_009b25e8}), so its display holds {@code card_item_frame} alone then
   * ({@code FUN_00a0ab14}, {@code FUN_00a0acc8}), Believed the only child that reaches past it. It
   * places the next card's display at the middle of the {@code nextCard1} box, scaled to the box's
   * height over 1.34 times {@code card_item_frame}'s measured height ({@code FUN_00a0a6bc}). So every
   * card takes its box's one scale, and a taller frame (legendary, champion) reaches past its box.
   */
  private float[] displayFit(String frame, float left, float top, float right, float bottom, boolean inHand) {
    if (frame.isEmpty() || data.cardImage() == null) {
      return null;
    }
    ScArt ui = library.art(UI);
    Integer own = library.art(data.frameFile(frame)).exports.get(frame);
    Integer empty = ui.exports.get(EMPTY_FRAME);
    float[] bounds = empty == null ? null : ui.bounds.get(empty);
    if (own == null || bounds == null || bounds[3] <= bounds[1]) {
      return null;
    }
    float scale = displayScale(bottom - top, bounds[3] - bounds[1], inHand);
    return new float[] {scale, 0, 0, scale, (left + right) / 2, (top + bottom) / 2};
  }

  /**
   * A card display's scale in its box (16.402.20, the hand's set-up at {@code 0x009dab50}): the box's
   * height over the empty frame's for a hand card, over {@link #NEXT_DISPLAY_SPAN} times it for the next.
   *
   * @param boxHeight the box's height
   * @param frameHeight {@link #EMPTY_FRAME}'s height
   * @param inHand whether the display is a hand card's, else the next card's
   * @return the scale
   */
  static float displayScale(float boxHeight, float frameHeight, boolean inHand) {
    return boxHeight / frameHeight / (inHand ? 1 : NEXT_DISPLAY_SPAN);
  }

  /**
   * The frame a card display's frame clip stands on: label {@code "1"} while its card is selected and
   * {@code "0"} else, as the client's select and let-go send it there and stop (16.402.20, {@code
   * FUN_009e11b4} through the display's slot {@code 0x20}, {@code FUN_013424b0}); frame 0 for a clip
   * without the label.
   */
  static int frameOf(ScArt.Clip frame, boolean selected) {
    int at = frame.label(selected ? "1" : "0");
    return at >= 0 && at < frame.frameCount() ? at : 0;
  }

  /**
   * Where a card arriving in its hand slot is drawn, as a move of the stage applied to its drawing at
   * its slot (16.402.20, the card item's update {@code FUN_009e1408}): over {@link
   * Hud#ARRIVAL_SECONDS} its centre's x runs from the next card's to the slot's by the client's move
   * with reach 1/3, overshoot {@link #ARRIVAL_OVERSHOOT} and swing 2/3, while its centre's y and its
   * size run linearly from the next card's to the slot's over the first quarter of that time.
   *
   * @param from the card drawn at the next card's place: its centre on the stage, then its width and
   *     height
   * @param to the card drawn at its slot, the same
   * @param seconds how long since it arrived
   * @return the move, a placement on the stage
   */
  static float[] arrivalMatrix(float[] from, float[] to, float seconds) {
    float way = Math.clamp(seconds / Hud.ARRIVAL_SECONDS, 0f, 1f);
    float quarter = Math.clamp(4 * seconds / Hud.ARRIVAL_SECONDS, 0f, 1f);
    float x = Hud.move(from[0], to[0], way, ARRIVAL_REACH, ARRIVAL_OVERSHOOT, ARRIVAL_SWING);
    float y = from[1] + (to[1] - from[1]) * quarter;
    float scaleX = to[2] == 0 ? 1 : from[2] / to[2] + (1 - from[2] / to[2]) * quarter;
    float scaleY = to[3] == 0 ? 1 : from[3] / to[3] + (1 - from[3] / to[3]) * quarter;
    return new float[] {scaleX, 0, 0, scaleY, x - scaleX * to[0], y - scaleY * to[1]};
  }

  private void card(
      CardFrame card,
      float[] m,
      float left,
      float top,
      float right,
      float bottom,
      boolean inHand,
      boolean selected,
      float alpha) {
    card(card, m, left, top, right, bottom, inHand, selected, alpha, -1);
  }

  /**
   * @param arrived for a hand card, how long ago in seconds its card came into its slot, whose top
   *     diamond plays its newest cycle from then; -1 for the next card, or a card there since before
   *     this run's first frame, whose cycles stand filled
   */
  private void card(
      CardFrame card,
      float[] m,
      float left,
      float top,
      float right,
      float bottom,
      boolean inHand,
      boolean selected,
      float alpha,
      float arrived) {
    HudData.Icon icon = card.name().isEmpty() ? null : data.icon(card.name());
    if (icon == null) {
      return;
    }
    CardForm form = Hud.form(card);
    String formFrame = icon.frame(form);
    float[] formDisplay =
        form == CardForm.BASIC || formFrame.isEmpty() ? null : displayFit(formFrame, left, top, right, bottom, inHand);
    float[] display;
    if (formDisplay != null) {
      // A play of the evolved or hero form: that form's frame by the card's rarity, with the form row's
      // icon in place of its masked card_image_evo child, at that child's placement and colour, and none
      // at the image box (16.402.20, FUN_00a0ab14 sets +0x30 for a form other than the base, then
      // FUN_00a0acc8 and FUN_00a0bb28).
      display = formDisplay;
      formFrame(card, icon, form, formFrame, SceneRenderer.compose(m, display, 0), inHand, selected, alpha);
    } else {
      float[] fitted = iconFit(card, left, top, right, bottom, inHand);
      if (fitted == null) {
        return;
      }
      ScArt art = library.art(icon.sc());
      Integer id = art.exports.get(icon.export());
      float[] placed = SceneRenderer.compose(m, fitted, 0);
      clip(art, id, 0, placed, faded(cardTint(card, inHand), alpha), 0, 0, "", new Values() {}, 0);
      display = displayFit(icon.frame(), left, top, right, bottom, inHand);
      if (display != null) {
        // The frame clip goes over the icon, which the display adds beneath it. The next card's
        // display is the same class, never selected.
        ScArt frameArt = library.art(data.frameFile(icon.frame()));
        int frameId = frameArt.exports.get(icon.frame());
        ScArt.Clip frame = frameArt.clips.get(frameId);
        if (frame != null) {
          clip(
              frameArt, frameId, frameOf(frame, selected), SceneRenderer.compose(m, display, 0), faded(NO_TINT, alpha),
              0, 0, "", new Values() {}, 0);
        }
      }
    }
    if (display != null) {
      topDiamond(card, icon, SceneRenderer.compose(m, display, 0), alpha, arrived);
    }
    if (display != null) {
      // The cost badge, the hand item's +0x1d8 piece and the next card display's +0xb0 piece:
      // card_item_elixir_ingame added at the display's origin, in its units (16.402.20, FUN_009b293c and
      // FUN_00a0a348 into FUN_00a085e8 with flag 0x8000, FUN_00a08470).
      badge(card, SceneRenderer.compose(m, display, 0), alpha);
    } else if (inHand) {
      // A card with no display keeps its badge at a chosen size and spot.
      badge(
          card,
          SceneRenderer.compose(
              m,
              new float[] {BADGE_SCALE, 0, 0, BADGE_SCALE, (left + right) / 2, bottom - BADGE_MIDDLE * BADGE_SCALE},
              0),
          alpha);
    }
  }

  /**
   * A card display of an evolved or hero play: its form's frame clip on its label, the form row's icon
   * drawn in place of the frame's {@link #FORM_ICON_CHILD} child, inside the frame's mask. The client
   * swaps that child for the icon ({@code FUN_01342a8c} copies the child's matrix and colour to the icon
   * and puts it in the child's slot), then sets the icon's scale to the child's ({@code FUN_0133cc04},
   * {@code FUN_0133c564}), so the icon stands where the child stood. The form row's icon is its own, or
   * the card's where it names none ({@code FUN_00f7e230}).
   */
  private void formFrame(
      CardFrame card,
      HudData.Icon icon,
      CardForm form,
      String frameName,
      float[] at,
      boolean inHand,
      boolean selected,
      float alpha) {
    HudData.Icon formIcon = data.icon(data.playedRow(card.name(), form));
    HudData.Icon shown = formIcon != null ? formIcon : icon;
    ScArt iconArt = library.art(shown.sc());
    Integer iconId = iconArt.exports.get(shown.export());
    ScArt frameArt = library.art(data.frameFile(frameName));
    int frameId = frameArt.exports.get(frameName);
    ScArt.Clip frame = frameArt.clips.get(frameId);
    if (frame == null) {
      return;
    }
    int[] tint = cardTint(card, inHand);
    clip(
        frameArt, frameId, frameOf(frame, selected), at, faded(NO_TINT, alpha), 0, 0, "",
        new Values() {
          @Override
          public boolean replace(String name, float[] matrix, int[] color, int blend) {
            if (!FORM_ICON_CHILD.equals(name)) {
              return false;
            }
            if (iconId != null) {
              clip(iconArt, iconId, 0, matrix, SceneRenderer.compose(color, tint, 0), blend, 0, "", new Values() {}, 0);
            }
            return true;
          }
        },
        0);
  }

  /**
   * A card display's battle top diamond, added over its frame and icon and under its cost badge at the
   * display's origin (16.402.20, {@code FUN_00a0b0a8}, the last piece the display's set-up {@code
   * FUN_00a0ab14} adds, before the hand item's badge; docs/findings/hud.md, "A battle top diamond"). An
   * evolution slot's diamond, {@code card_item_evolution_cycle}, shows the cycles of the card's evolved
   * play by the client's {@code FUN_00e08e40}: of its children {@code dark_elixir_cycle1} to {@code 5}
   * only the one for the evolved row's DarkElixirCost, on the frame of the count; its {@code cycle}
   * children up to the count stand on their last frame, filled, but the hand item plays the newest from
   * its first as its card arrives, where the next card's display stands it filled too. A hero slot's
   * diamond, {@code card_item_hero_top_in_game}, is an empty clip in 16.635.3.
   */
  private void topDiamond(CardFrame card, HudData.Icon icon, float[] at, float alpha, float arrived) {
    String top = icon.top(card);
    if (top.isEmpty()) {
      return;
    }
    ScArt art = library.art(data.frameFile(top));
    Integer id = art.exports.get(top);
    if (id == null) {
      return;
    }
    Values cycles = new CycleValues(card.evolutionNeed(), card.evolutionCount(), arrived);
    clip(art, id, 0, at, faded(NO_TINT, alpha), 0, hudTime, "", cycles, 0);
  }

  /**
   * What an evolution cycle diamond's children show (16.402.20, {@code FUN_00e08e40} and {@code
   * FUN_00e08fa4}): {@code dark_elixir_cycle<need>} alone, on the count's frame (held on its last), its
   * {@code cycle<k>} for {@code k} below the count on their last frame, and {@code cycle<count>} on its
   * last too, or played once from its first since {@code arrived} seconds ago when that is not -1. The
   * {@code evo_glow} under it plays its own timeline (Believed: the hand item restarts it only when it is
   * stopped, and the clip it is made in plays).
   */
  static final class CycleValues implements Values {
    private final int need;

    private final int count;

    private final float arrived;

    CycleValues(int need, int count, float arrived) {
      this.need = need;
      this.count = count;
      this.arrived = arrived;
    }

    @Override
    public boolean hidden(String name) {
      return name.startsWith(CYCLE_SET) && !name.equals(CYCLE_SET + need);
    }

    @Override
    public int frame(String name, ScArt.Clip child) {
      int last = child.frameCount() - 1;
      if (name.equals(CYCLE_SET + need)) {
        return Math.clamp(count, 0, last);
      }
      if (name.startsWith(CYCLE) && !name.startsWith(CYCLE_SET)) {
        int k = parse(name.substring(CYCLE.length()));
        if (k >= 1 && k < count) {
          return last;
        }
        if (k == count) {
          return arrived < 0 ? last : (int) Math.clamp((long) (arrived * child.fps()), 0, last);
        }
      }
      return -1;
    }

    private static int parse(String digits) {
      try {
        return Integer.parseInt(digits);
      } catch (NumberFormatException e) {
        return -1;
      }
    }
  }

  /** The evolution cycle diamond's children: one set for each need, and each set's cycles. */
  static final String CYCLE_SET = "dark_elixir_cycle";

  static final String CYCLE = "cycle";

  /** The child of an evolved or hero frame the client puts the form's icon in (16.402.20, {@code FUN_00a0bb28}). */
  static final String FORM_ICON_CHILD = "card_image_evo";

  /**
   * A card's cost badge at a placement: {@code card_item_elixir_ingame} with its {@code count} field the
   * card's cost, or {@code TID_MANA_UNKNOWN} for a card row with Mirror or ManaCostFromSummonerMana
   * (16.402.20, {@code FUN_00a08170} and the hand's {@code FUN_00a08da4}, by {@code FUN_00f7ede4}).
   */
  private void badge(CardFrame card, float[] at, float alpha) {
    ScArt ui = library.art(UI);
    Integer badgeId = ui.exports.get("card_item_elixir_ingame");
    if (badgeId == null) {
      return;
    }
    String value = badgeText(card, data);
    clip(
        ui, badgeId, 0, at, faded(NO_TINT, alpha), 0, 0, "",
        new Values() {
          @Override
          public String text(String parent, String name) {
            return "count".equals(name) ? value : null;
          }
        },
        0);
  }

  /** A cost badge's text: {@code TID_MANA_UNKNOWN}'s for a card the bake marks, else the card's cost. */
  static String badgeText(CardFrame card, HudData data) {
    return data.manaUnknown(card.name()) ? data.label("TID_MANA_UNKNOWN") : Integer.toString(card.cost());
  }

  /** A tint at an alpha: its alpha multiplied. */
  static int[] faded(int[] tint, float alpha) {
    if (alpha >= 1) {
      return tint;
    }
    int[] faded = tint.clone();
    faded[3] = Math.round(tint[3] * Math.clamp(alpha, 0, 1));
    return faded;
  }

  /** A card icon's tint: dimmed for a hand card that cannot be played. The next card is never available. */
  static int[] cardTint(CardFrame card, boolean inHand) {
    return inHand && !card.available() ? UNPLAYABLE_TINT : NO_TINT;
  }

  /**
   * The bar's tip's x: where the client puts its origin when the whole elixir changes, the whole
   * elixir's share of the bar from the body's x, plus 2 (a code read of 16.402.20). Its art runs left
   * of its origin.
   *
   * @param left the body's x, the bar's left end
   * @param width the bar's width
   * @param whole the whole elixir
   */
  static float tipX(float left, float width, int whole) {
    return left + width * Math.clamp(whole, 0, Hud.MAX_WHOLE) / Hud.MAX_WHOLE + TIP_PAST;
  }

  /**
   * A clip played once from its first frame, a time after it started: its frame, held on the last.
   *
   * @param ageTicks the ticks since it started
   * @param subTick how far the refresh is towards the next tick
   * @param frames its frame count
   */
  static int onceFrame(int ageTicks, float subTick, int frames) {
    return (int) Math.clamp((long) ((ageTicks + (double) subTick) * Hud.CLIP_FRAMES_A_TICK), 0, frames - 1);
  }

  /**
   * A clip playing from its first frame and looping, a time after it started: its frame.
   *
   * @param ageTicks the ticks since it started
   * @param subTick how far the refresh is towards the next tick
   * @param frames its frame count
   */
  static int loopFrame(int ageTicks, float subTick, int frames) {
    return (int) Math.floorMod((long) ((ageTicks + (double) subTick) * Hud.CLIP_FRAMES_A_TICK), frames);
  }

  /** The client's rule for a health bar: frame 0 is full (a code read of 16.402.20). */
  static int barFrame(int hitPoints, int maxHitPoints, int frames) {
    int last = frames - 1;
    int hp = Math.clamp(hitPoints, 0, maxHitPoints);
    return Math.clamp((int) ((1f - (float) hp / maxHitPoints) * last), 0, last);
  }

  private final class BarValues implements Values {
    private final Scene.Bar bar;

    BarValues(Scene.Bar bar) {
      this.bar = bar;
    }

    @Override
    public int frame(String name, ScArt.Clip child) {
      return "bar".equals(name) ? barFrame(bar.hitPoints(), bar.maxHitPoints(), child.frameCount()) : -1;
    }

    @Override
    public boolean hidden(String name) {
      // A level's animation plays only as a level changes, and the API tells no level.
      return "downgrade".equals(name) || "chef_upgrade".equals(name);
    }

    @Override
    public String text(String parent, String name) {
      if ("level".equals(name)) {
        return levelText(bar.level());
      }
      return "hpNumber".equals(parent) ? Integer.toString(bar.hitPoints()) : null;
    }
  }

  /**
   * A bar's level badge: the level counted from 1 across rarities, as the client writes it (its level
   * index plus its rarity's offset plus 1, a code read of 16.402.20), or nothing for a frame with no
   * level. The client's gold recolour on a second condition is not drawn (docs/parity/README.md,
   * hud-names).
   */
  static String levelText(int level) {
    return level > EntityFrame.NO_LEVEL ? Integer.toString(level) : null;
  }

  private final class TimerValues implements Values {
    private final Hud hud;

    private final boolean leaving;

    /** @param leaving whether this is the normal clip moving out, whose multiplier is hidden */
    TimerValues(Hud hud, boolean leaving) {
      this.hud = hud;
      this.leaving = leaving;
    }

    @Override
    public boolean hidden(String name) {
      return "elixirRegen".equals(name) && (leaving || hud.multiplier() == null);
    }

    @Override
    public int frame(String name, ScArt.Clip child) {
      if ("elixirRegen".equals(name)) {
        return (int) Math.min(child.frameCount() - 1, (long) (hud.multiplierAgeTicks() * (double) Hud.CLIP_FRAMES_A_TICK));
      }
      return 0;
    }

    @Override
    public String text(String parent, String name) {
      if ("timeLeft".equals(parent)) {
        return hud.clock();
      }
      if ("elixir".equals(parent)) {
        return hud.multiplier();
      }
      if ("TID_TIME_LEFT".equals(parent)) {
        return data.label("TID_TIME_LEFT");
      }
      return "TID_OVERTIME".equals(parent) ? data.label("TID_OVERTIME") : null;
    }
  }

  private static final class CrownValues implements Values {
    private final Hud.Panel blue;

    private final Hud.Panel red;

    CrownValues(Hud.Panel blue, Hud.Panel red) {
      this.blue = blue;
      this.red = red;
    }

    @Override
    public int frame(String name, ScArt.Clip child) {
      return 0;
    }

    @Override
    public String text(String parent, String name) {
      if ("scorePlayer".equals(parent)) {
        return Integer.toString(blue.crowns());
      }
      return "scoreEnemy".equals(parent) ? Integer.toString(red.crowns()) : null;
    }
  }

  /**
   * A panel: its elixir bar by the client's rules, its labels, and its cards in their areas. The body
   * moves to each whole number, and the `ghost` under it follows the elixir. The tip plays once at
   * each change of the whole elixir, and the flow plays while the bar is full. The requirement bar is
   * hidden, as the client hides it in a replay (a code read of 16.402.20, docs/findings/hud.md).
   */
  private final class PanelValues implements Values {
    private final Hud.Panel panel;

    private final float subTick;

    /** The way to the arena along the stage's y: -1 up, from the bottom panel; 1 down, from the top. */
    private final int towardArena;

    /** The slot selected in this panel's hand, or {@link PresentContext#NO_SELECTION}. */
    private final int selectedSlot;

    /** Whether the next card's marker has been reached. */
    private boolean nextReached;

    /** The hand's cards arriving in their slots, drawn once the next card's place is known. */
    private final List<Runnable> arriving = new ArrayList<>();

    PanelValues(Hud.Panel panel, float subTick, int towardArena, int selectedSlot) {
      this.panel = panel;
      this.subTick = subTick;
      this.towardArena = towardArena;
      this.selectedSlot = selectedSlot;
    }

    @Override
    public boolean hidden(String name) {
      return switch (name) {
        case "elixirRequirementBar" -> true;
        case "bar_tip" -> panel.wholeAgeTicks() >= Hud.LONG_AGO;
        case "bar_flow" -> panel.fullAgeTicks() == Hud.NOT_FULL;
        default -> false;
      };
    }

    @Override
    public int frame(String name, ScArt.Clip child) {
      return switch (name) {
        case "bar_tip" -> onceFrame(panel.wholeAgeTicks(), subTick, child.frameCount());
        case "bar_flow" -> loopFrame(panel.fullAgeTicks(), subTick, child.frameCount());
        default -> 0;
      };
    }

    @Override
    public void place(ScArt art, int clipId, String clipName, String name, float[] local) {
      if ("elixirAmount".equals(clipName) && "txt".equals(name)) {
        // The client sets the number's text field's scales while the body moves, about the field's
        // own origin; the authored ones are 1.
        float pulse = panel.pulse(subTick);
        local[0] *= 1 + pulse;
        local[1] *= 1 + pulse;
        local[2] *= 1 - pulse;
        local[3] *= 1 - pulse;
        return;
      }
      boolean divider = name.length() == 2 && name.charAt(0) == 'd' && Character.isDigit(name.charAt(1));
      if (!divider && !name.startsWith("bar_") && !"ghost".equals(name)) {
        return;
      }
      float[] background = art.childReach(clipId, "bar_bg");
      float[] body = art.childReach(clipId, "bar_body");
      float[] end = art.childReach(clipId, "bar_end");
      if (background == null || body == null || end == null) {
        return;
      }
      float left = body[0];
      float width = background[2] - background[0];
      if (divider) {
        int index = name.charAt(1) - '0';
        local[4] += left + width * index / (ELIXIR_DIVIDERS + 1) - art.childCentre(clipId, name);
        return;
      }
      // The body keeps its origin and scales to (bar - end) * share; the end sits at its right edge,
      // which stays at the origin while the share is below 0. The ghost has no end and scales to
      // bar * share.
      float endWidth = end[2] - end[0];
      float shown = (width - endWidth) * panel.bodyShare(subTick);
      switch (name) {
        case "bar_body" -> {
          float full = body[2] - body[0];
          if (full > 0) {
            local[0] *= shown / full;
          }
        }
        case "bar_end" -> local[4] += left + Math.max(shown, 0) - end[0];
        case "ghost" -> {
          float[] ghost = art.childReach(clipId, name);
          if (ghost != null && ghost[2] > ghost[0]) {
            local[0] *= width * panel.ghostShare() / (ghost[2] - ghost[0]);
          }
        }
        case "bar_tip" -> local[4] = tipX(left, width, panel.wholeElixir());
        default -> {}
      }
    }

    @Override
    public boolean marker(String name, ScArt.TextField field, float[] matrix) {
      if ("cardArea".equals(name)) {
        List<CardFrame> hand = panel.hand();
        float cell = (float) (field.right() - field.left()) / Math.max(hand.size(), 1);
        int dragged = drag != null && drag.cell().side() == panel.side() ? drag.cell().slot() : -1;
        for (int i = 0; i < hand.size(); i++) {
          float left = field.left() + i * cell;
          // The cell the viewer presses is the slot's place, raised or not.
          float[] pixels = cellPixels(matrix, left, field.top(), left + cell, field.bottom(), viewWidth, viewHeight);
          HudPainter.this.hand.add(new HandInput.Cell(panel.side(), i, pixels[0], pixels[1], pixels[2], pixels[3]));
          float raise = raise(matrix, towardArena * raised.raise(panel.side(), i, hand.get(i).name(), i == selectedSlot));
          float arrival = panel.arrival(i, subTick);
          if (i != dragged && arrival >= 0) {
            // A card moving into its slot: drawn from the next card's place, which comes after it.
            CardFrame card = hand.get(i);
            float cardLeft = left;
            float[] cardMatrix = matrix.clone();
            arriving.add(() -> arrive(card, cardMatrix, cardLeft, field.top(), cardLeft + cell, field.bottom(), arrival));
          } else if (i != dragged) {
            card(
                hand.get(i), matrix, left, field.top() + raise, left + cell, field.bottom() + raise, true,
                i == selectedSlot, 1, panel.sinceArrival(i, subTick));
          }
        }
        if (nextReached) {
          drawArriving();
        }
        if (dragged >= 0 && dragged < hand.size() && dragFade > 0) {
          // The client puts the dragged card above its siblings, at the pointer plus its offset times
          // its fade, scaled by its fade about its own centre.
          float left = field.left() + dragged * cell;
          float[] placed =
              dragMatrix(matrix, left + cell / 2, (field.top() + field.bottom()) / 2, drag, dragFade, viewWidth, viewHeight);
          card(
              hand.get(dragged), placed, left, field.top(), left + cell, field.bottom(), true, true, dragFade,
              panel.sinceArrival(dragged, subTick));
        }
        return true;
      }
      if ("nextCard1".equals(name)) {
        card(panel.next(), matrix, field.left(), field.top(), field.right(), field.bottom(), false, false, 1);
        nextReached = true;
        nextBox = new float[] {field.left(), field.top(), field.right(), field.bottom()};
        nextMatrix = matrix.clone();
        drawArriving();
        return true;
      }
      return false;
    }

    /** Where the next card's box is, in its marker's units, and that marker's placement. */
    private float[] nextBox;

    private float[] nextMatrix;

    private void drawArriving() {
      for (Runnable card : arriving) {
        card.run();
      }
      arriving.clear();
    }

    /**
     * A card arriving in its slot, drawn by {@link #arrivalMatrix} from where it would stand in the
     * next card's box; at its slot when the panel has no such box.
     */
    private void arrive(CardFrame card, float[] m, float left, float top, float right, float bottom, float seconds) {
      float[] to = iconOnStage(card, m, left, top, right, bottom, true);
      float[] from =
          nextBox == null
              ? null
              : iconOnStage(card, nextMatrix, nextBox[0], nextBox[1], nextBox[2], nextBox[3], false);
      float[] placed = to == null || from == null ? m : SceneRenderer.compose(arrivalMatrix(from, to, seconds), m, 0);
      card(card, placed, left, top, right, bottom, true, false, 1, seconds);
    }

    /**
     * A move along the stage's y of {@code distance} panel units, which the panel draws at the stage's
     * scale, in the marker's own units: the marker may be scaled or flipped.
     */
    private float raise(float[] matrix, float distance) {
      return distance == 0 || matrix[3] == 0 ? 0 : distance / matrix[3];
    }

    @Override
    public String text(String parent, String name) {
      if ("elixirAmount".equals(parent)) {
        return Integer.toString(panel.wholeElixir());
      }
      if ("TID_NEXT_CARD".equals(parent) || "TID_NEXT_CARD".equals(name)) {
        return data.label("TID_NEXT_CARD");
      }
      return null;
    }
  }
}
