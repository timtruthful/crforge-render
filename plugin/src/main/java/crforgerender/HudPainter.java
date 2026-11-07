package crforgerender;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.math.Matrix4;
import java.util.List;
import java.util.function.Function;
import org.crforge.presentation.CardFrame;

/**
 * Paints the HUD's clips, with the frame's values in their named children
 * (docs/findings/hud.md). The client's anchors and rules are from a code read of 16.402.20, and
 * what was not read is listed in docs/parity/README.md.
 */
final class HudPainter {

  /** The HUD's file in the bake. */
  private static final String UI = "hud_ui";

  /**
   * The stage's width in clip units. Not read: the client takes it from the device. It is chosen to
   * hold the replay layout, whose text reaches 289 from the centre.
   */
  static final float STAGE_WIDTH = 640;

  private static final int NESTING = 16;

  private static final int WHITE = 255;

  private static final int[] NO_TINT = {WHITE, WHITE, WHITE, WHITE, 0, 0, 0};

  /** An unplayable hand card's icon, at half brightness: not read, chosen by eye. */
  private static final int[] UNPLAYABLE_TINT = {128, 128, 128, WHITE, 0, 0, 0};

  private static final int ELIXIR_DIVIDERS = 9;

  /** The rate clip runs once at the client's clip rate, against 50 ms a tick. */
  private static final float RATE_FRAMES_A_TICK = 1.5f;

  private static final int ALIGN_MASK = 3;

  private static final int ALIGN_RIGHT = 1;

  private static final int ALIGN_CENTRE = 2;

  private static final int FLAG_OUTLINE = 2;

  private static final float CARD_FILL = 0.94f;

  /** A card's cost badge in the card area's units, and its clip's middle: not read, chosen by eye. */
  private static final float BADGE_SCALE = 0.6f;

  private static final float BADGE_MIDDLE = 61;

  private final ArtLibrary library;

  private final ArtBatch batch;

  private final Function<ScArt.Atlas, Texture> textures;

  private final HudData data;

  private final Matrix4 projection = new Matrix4();

  private float[] points = new float[256];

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

    /** Moves a child of a clip, in the clip's units. */
    default void place(ScArt art, int clipId, String name, float[] local) {}

    /** Takes a text field that marks where something goes rather than showing text. */
    default boolean marker(String name, ScArt.TextField field, float[] matrix) {
      return false;
    }
  }

  HudPainter(ArtLibrary library, ArtBatch batch, Function<ScArt.Atlas, Texture> textures, HudData data) {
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
   */
  void paint(Hud hud, int viewportWidth, int viewportHeight) {
    float stageHeight = STAGE_WIDTH * viewportHeight / viewportWidth;
    projection.setToOrtho(0, STAGE_WIDTH, stageHeight, 0, -1, 1);
    batch.begin(projection);
    ScArt art = library.art(UI);
    int time = hud.tick() * ClipClock.TICK_MS;
    float centre = STAGE_WIDTH / 2;
    // In a replay the client takes these two layouts, side 0's view at the bottom.
    Hud.Panel bottom = hud.panels().get(0);
    Hud.Panel top = hud.panels().get(1);
    export(art, "Replay_HUD_player_bottomMiddle", 0, centre, stageHeight, time, new PanelValues(bottom));
    export(art, "Replay_HUD_enermy_topMiddle", 0, centre, 0, time, new PanelValues(top));
    TimerValues timer = new TimerValues(hud);
    if (hud.overtime()) {
      String clip = "HUD_topRight_replay_overtime";
      export(art, clip, art.export(clip).label("in_end"), centre, 0, time, timer);
    } else {
      export(art, "HUD_topRight_replay", 0, centre, 0, time, timer);
    }
    export(art, "HUD_rightMiddle", 0, STAGE_WIDTH, stageHeight / 2, time, new CrownValues(bottom, top));
    batch.flush();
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
      clip(art, id, 0, matrix, NO_TINT, 0, time, "", new BarValues(bar), 0);
    }
  }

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
      int parentBlend,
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
      String name = art.childName(id, slot);
      if (values.hidden(name)) {
        continue;
      }
      float[] local = new float[6];
      System.arraycopy(art.matrices, placed[i + 1] * 6, local, 0, 6);
      values.place(art, id, name, local);
      float[] m = SceneRenderer.compose(parent, local, 0);
      int[] color = SceneRenderer.compose(parentColor, art.colors, placed[i + 2] * 7);
      int blend = clip.blend(slot) != 0 ? clip.blend(slot) : parentBlend;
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
            text(text, field, m, color);
          }
        }
      } else {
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

  private void shape(ScArt art, ScArt.Strip strip, float[] m, int[] color, int blend) {
    float[] p = strip.points();
    int count = p.length / 4;
    ensure(count);
    float mul = Color.toFloatBits(color[0], color[1], color[2], color[3]);
    float add = Color.toFloatBits(color[4], color[5], color[6], WHITE);
    for (int i = 0; i < count; i++) {
      vertex(i, m, p[4 * i], p[4 * i + 1], mul, add, p[4 * i + 2], p[4 * i + 3]);
    }
    batch.strip(textures.apply(art.atlases.get(strip.atlas())), blend, points, count);
  }

  private void vertex(int i, float[] m, float x, float y, float mul, float add, float u, float v) {
    points[6 * i] = m[0] * x + m[2] * y + m[4];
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
  private void text(String text, ScArt.TextField field, float[] m, int[] color) {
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
    glyphs(font, text, x, y, scale, m, field.color(), color, false);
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
      batch.strip(atlas, 0, points, 4);
      x += glyph.advance() * scale;
    }
  }

  /** A card's icon, fitted to a cell of a marker's box, with its cost when it is in the hand. */
  private void card(CardFrame card, float[] m, float left, float top, float right, float bottom, boolean inHand) {
    if (card.name().isEmpty()) {
      return;
    }
    HudData.Icon icon = data.icon(card.name());
    if (icon == null) {
      return;
    }
    ScArt art = library.art(icon.sc());
    Integer id = art.exports.get(icon.export());
    float[] bounds = id == null ? null : art.bounds.get(id);
    if (bounds == null) {
      return;
    }
    float width = bounds[2] - bounds[0];
    float height = bounds[3] - bounds[1];
    float fit = CARD_FILL * Math.min((right - left) / width, (bottom - top) / height);
    float x = (left + right) / 2 - fit * (bounds[0] + bounds[2]) / 2;
    float y = (top + bottom) / 2 - fit * (bounds[1] + bounds[3]) / 2;
    float[] placed = SceneRenderer.compose(m, new float[] {fit, 0, 0, fit, x, y}, 0);
    clip(art, id, 0, placed, cardTint(card, inHand), 0, 0, "", new Values() {}, 0);
    if (inHand) {
      float[] at =
          SceneRenderer.compose(
              m,
              new float[] {BADGE_SCALE, 0, 0, BADGE_SCALE, (left + right) / 2, bottom - BADGE_MIDDLE * BADGE_SCALE},
              0);
      ScArt ui = library.art(UI);
      Integer badgeId = ui.exports.get("card_item_elixir_ingame");
      if (badgeId != null) {
        String value = Integer.toString(card.cost());
        clip(
            ui, badgeId, 0, at, NO_TINT, 0, 0, "",
            new Values() {
              @Override
              public String text(String parent, String name) {
                return "count".equals(name) ? value : null;
              }
            },
            0);
      }
    }
  }

  /** A card icon's tint: dimmed for a hand card that cannot be played. The next card is never available. */
  static int[] cardTint(CardFrame card, boolean inHand) {
    return inHand && !card.available() ? UNPLAYABLE_TINT : NO_TINT;
  }

  /**
   * The requirement bar's frame, where frame n reaches n elixir: the cost of the hand's cheapest card.
   * The client's rule was not read, and a replay selects no card (docs/parity/README.md, hud-elixir).
   */
  static int requirementFrame(List<CardFrame> hand, int frames) {
    int cheapest =
        hand.stream().filter(card -> !card.name().isEmpty()).mapToInt(CardFrame::cost).min().orElse(0);
    return Math.clamp(cheapest, 0, frames - 1);
  }

  /**
   * Puts the bar's tip, whose art runs left of its origin, with its right edge on the fill's end, and
   * narrows it so that it stays on the bar. Not read (docs/parity/README.md, hud-elixir).
   *
   * @param local its placement in the bar's units
   * @param reach its authored reach along x in the bar's units
   * @param left the bar's left end
   * @param filled how far the fill reaches from there
   */
  static void placeTip(float[] local, float[] reach, float left, float filled) {
    float narrowed = Math.min(1, filled / (reach[2] - reach[0]));
    local[4] = left + filled - narrowed * (reach[2] - local[4]);
    local[0] *= narrowed;
  }

  /**
   * Fits the bar's flow, authored to cross the whole bar, to the share the fill covers. Not read
   * (docs/parity/README.md, hud-elixir).
   *
   * @param local its placement in the bar's units
   * @param left the bar's left end
   * @param share the share of the bar's width the fill covers
   */
  static void placeFlow(float[] local, float left, float share) {
    local[4] = left + (local[4] - left) * share;
    local[0] *= share;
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
      return "hpNumber".equals(parent) ? Integer.toString(bar.hitPoints()) : null;
    }
  }

  private final class TimerValues implements Values {
    private final Hud hud;

    TimerValues(Hud hud) {
      this.hud = hud;
    }

    @Override
    public boolean hidden(String name) {
      return "elixirRegen".equals(name) && hud.multiplier() == null;
    }

    @Override
    public int frame(String name, ScArt.Clip child) {
      if ("elixirRegen".equals(name)) {
        return Math.min(child.frameCount() - 1, (int) (hud.rateAgeTicks() * RATE_FRAMES_A_TICK));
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

  /** A panel: its elixir bar by the client's bar rule, its labels, and its cards in their areas. */
  private final class PanelValues implements Values {
    private final Hud.Panel panel;

    PanelValues(Hud.Panel panel) {
      this.panel = panel;
    }

    @Override
    public int frame(String name, ScArt.Clip child) {
      return switch (name) {
        case "bar_tip", "bar_flow" -> -1;
        case "elixirRequirementBar" -> requirementFrame(panel.hand(), child.frameCount());
        default -> 0;
      };
    }

    @Override
    public void place(ScArt art, int clipId, String name, float[] local) {
      boolean divider = name.length() == 2 && name.charAt(0) == 'd' && Character.isDigit(name.charAt(1));
      if (!divider && !name.startsWith("bar_")) {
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
      // The body keeps its origin and scales to (bar - end) * share; the end sits at its right edge.
      float endWidth = end[2] - end[0];
      float shown = (width - endWidth) * panel.fill();
      switch (name) {
        case "bar_body" -> {
          float full = body[2] - body[0];
          if (full > 0) {
            local[0] *= shown / full;
          }
        }
        case "bar_end" -> local[4] += left + shown - end[0];
        case "bar_tip" -> {
          float[] reach = art.childReach(clipId, name);
          if (reach != null) {
            placeTip(local, reach, left, shown + endWidth);
          }
        }
        case "bar_flow" -> placeFlow(local, left, (shown + endWidth) / width);
        default -> {}
      }
    }

    @Override
    public boolean marker(String name, ScArt.TextField field, float[] matrix) {
      if ("cardArea".equals(name)) {
        List<CardFrame> hand = panel.hand();
        float cell = (float) (field.right() - field.left()) / Math.max(hand.size(), 1);
        for (int i = 0; i < hand.size(); i++) {
          float left = field.left() + i * cell;
          card(hand.get(i), matrix, left, field.top(), left + cell, field.bottom(), true);
        }
        return true;
      }
      if ("nextCard1".equals(name)) {
        card(panel.next(), matrix, field.left(), field.top(), field.right(), field.bottom(), false);
        return true;
      }
      return false;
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
