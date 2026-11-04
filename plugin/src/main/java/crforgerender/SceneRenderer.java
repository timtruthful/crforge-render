package crforgerender;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.PolygonSpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Matrix4;
import java.util.List;
import org.crforge.presentation.EntityKind;

/** Paints a {@link Scene} with libGDX, on the viewport the host has set up for the arena. */
final class SceneRenderer implements AutoCloseable {

  /**
   * Game units a clip's unit covers. Approximated (docs/parity/README.md, placement-scale): chosen so
   * that an Archer's body stands about a tile and a half tall, not read from the client.
   */
  private static final float GAME_UNITS_PER_CLIP_UNIT = 40f;

  private static final int TILE = 1000;

  /** Stand-in ground: the river's rows and the bridges' columns, from crforge's tile map. */
  private static final int RIVER_FROM = 15 * TILE;

  private static final int RIVER_TO = 17 * TILE;

  private static final int[][] BRIDGES = {{2500, 4500}, {13500, 15500}};

  private static final Color GROUND_LIGHT = new Color(0.42f, 0.56f, 0.34f, 1);

  private static final Color GROUND_DARK = new Color(0.39f, 0.53f, 0.32f, 1);

  private static final Color RIVER = new Color(0.25f, 0.47f, 0.69f, 1);

  private static final Color BRIDGE = new Color(0.5f, 0.42f, 0.32f, 1);

  /** Stand-ins take the colours the art does: blue for the side at the bottom of the view. */
  private static final Color BLUE = new Color(0.2f, 0.45f, 0.9f, 1);

  private static final Color RED = new Color(0.85f, 0.25f, 0.25f, 1);

  private final UnitArt art;

  private final PolygonSpriteBatch batch = new PolygonSpriteBatch(16384);

  private final ShapeRenderer shapes = new ShapeRenderer();

  private final Texture atlas;

  private final Matrix4 projection = new Matrix4();

  SceneRenderer(UnitArt art, byte[] atlasPng) {
    this.art = art;
    Pixmap pixmap = new Pixmap(atlasPng, 0, atlasPng.length);
    atlas = new Texture(pixmap);
    atlas.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
    pixmap.dispose();
  }

  void paint(Scene scene, int arenaWidth, int arenaHeight) {
    // The two sides' views are half a turn apart.
    if (scene.bottomSide() == 0) {
      projection.setToOrtho(0, arenaWidth, 0, arenaHeight, -1, 1);
    } else {
      projection.setToOrtho(arenaWidth, 0, arenaHeight, 0, -1, 1);
    }
    ground(arenaWidth, arenaHeight);
    Gdx.gl.glEnable(GL20.GL_BLEND);
    Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    for (Scene.Item item : scene.items()) {
      if (item.sprite() != null) {
        sprite(item.sprite(), scene.bottomSide());
      } else if (item.placeholder() != null) {
        placeholder(item.placeholder(), scene.bottomSide());
      } else {
        bar(item.bar(), scene.bottomSide());
      }
    }
    Gdx.gl.glDisable(GL20.GL_BLEND);
  }

  private void ground(int width, int height) {
    shapes.setProjectionMatrix(projection);
    shapes.begin(ShapeRenderer.ShapeType.Filled);
    for (int row = 0; row * TILE < height; row++) {
      for (int col = 0; col * TILE < width; col++) {
        shapes.setColor((row + col) % 2 == 0 ? GROUND_LIGHT : GROUND_DARK);
        shapes.rect(col * TILE, row * TILE, TILE, TILE);
      }
    }
    shapes.setColor(RIVER);
    shapes.rect(0, RIVER_FROM, width, RIVER_TO - RIVER_FROM);
    shapes.setColor(BRIDGE);
    for (int[] bridge : BRIDGES) {
      shapes.rect(bridge[0], RIVER_FROM, bridge[1] - bridge[0], RIVER_TO - RIVER_FROM);
    }
    shapes.end();
  }

  private void sprite(Scene.Sprite sprite, int bottomSide) {
    UnitArt.Clip clip = art.clips.get(sprite.clip());
    List<UnitArt.Draw> draws = clip.frames().get(sprite.frame());
    float unit = GAME_UNITS_PER_CLIP_UNIT * art.scale;
    // A clip's y runs down the screen, and its x across it, whichever way the arena is turned.
    float screenX = bottomSide == 0 ? unit : -unit;
    float screenY = bottomSide == 0 ? -unit : unit;
    float mirror = sprite.mirrored() ? -1 : 1;
    float white = Color.WHITE_FLOAT_BITS;
    batch.setProjectionMatrix(projection);
    batch.enableBlending();
    batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    batch.begin();
    for (UnitArt.Draw draw : draws) {
      for (float[] strip : art.shapes.get(draw.shape())) {
        int points = strip.length / 4;
        float[] vertices = new float[points * 5];
        for (int i = 0; i < points; i++) {
          float x = strip[4 * i];
          float y = strip[4 * i + 1];
          float placedX = draw.a() * x + draw.c() * y + draw.tx();
          float placedY = draw.b() * x + draw.d() * y + draw.ty();
          vertices[5 * i] = sprite.x() + placedX * mirror * screenX;
          vertices[5 * i + 1] = sprite.y() + placedY * screenY;
          vertices[5 * i + 2] = white;
          vertices[5 * i + 3] = strip[4 * i + 2];
          vertices[5 * i + 4] = strip[4 * i + 3];
        }
        short[] triangles = new short[(points - 2) * 3];
        for (int i = 0; i < points - 2; i++) {
          triangles[3 * i] = (short) i;
          triangles[3 * i + 1] = (short) (i + 1);
          triangles[3 * i + 2] = (short) (i + 2);
        }
        batch.draw(atlas, vertices, 0, vertices.length, triangles, 0, triangles.length);
      }
    }
    batch.end();
  }

  private void placeholder(Scene.Placeholder placeholder, int bottomSide) {
    shapes.setProjectionMatrix(projection);
    shapes.begin(ShapeRenderer.ShapeType.Filled);
    Color color = placeholder.side() == bottomSide ? BLUE : RED;
    float x = placeholder.x();
    float y = placeholder.y();
    if (placeholder.kind() == EntityKind.PROJECTILE) {
      shapes.setColor(Color.WHITE);
      shapes.circle(x, y, 160, 12);
    } else if (placeholder.kind() == EntityKind.AREA_EFFECT) {
      shapes.setColor(color.r, color.g, color.b, 0.35f);
      shapes.circle(x, y, Math.max(placeholder.radius(), 300), 24);
    } else {
      float half = Math.max(placeholder.radius(), 400);
      shapes.setColor(color);
      shapes.rect(x - half, y - half, 2 * half, 2 * half);
      if (placeholder.hp() >= 0) {
        float above = bottomSide == 0 ? 1 : -1;
        float barY = y + above * (half + 60);
        shapes.setColor(Color.BLACK);
        shapes.rect(x - half, barY, 2 * half, above * 180);
        shapes.setColor(Color.LIME);
        shapes.rect(x - half, barY, 2 * half * placeholder.hp(), above * 180);
      }
    }
    shapes.end();
  }

  private void bar(Scene.Bar bar, int bottomSide) {
    // Above the unit as the viewer sees it: half a turn of the view turns the arena's y round.
    float above = bottomSide == 0 ? 1 : -1;
    float x = bar.x() - 500;
    float y = bar.y() + above * 1500;
    shapes.setProjectionMatrix(projection);
    shapes.begin(ShapeRenderer.ShapeType.Filled);
    shapes.setColor(Color.BLACK);
    shapes.rect(x, y, 1000, 150 * above);
    shapes.setColor(bar.side() == bottomSide ? BLUE : RED);
    shapes.rect(x, y, 1000 * bar.hp(), 150 * above);
    shapes.end();
  }

  @Override
  public void close() {
    batch.dispose();
    shapes.dispose();
    atlas.dispose();
  }
}
