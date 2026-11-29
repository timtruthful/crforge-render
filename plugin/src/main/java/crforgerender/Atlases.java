package crforgerender;

import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The atlases on the graphics side: one texture per atlas content, the least recently drawn let go
 * first once more than a bound is held. What is held changes no pixel, only how often an atlas let
 * go is decoded again.
 *
 * <p>A renderer makes its own, which goes with it. An offline run of many battles can keep one
 * across their plugins ({@link CrForgeRenderPlugin#keepAcrossBattles}), so that a battle does not
 * decode again what the last one drew: the textures belong to the GL context, which outlives the
 * plugins.
 */
final class Atlases implements AutoCloseable {

  /**
   * RGBA bytes of atlases held on the graphics side, the HUD's own among them on every paint; the
   * least recently drawn go first.
   */
  static final long ATLAS_BYTES_HELD = 720L * 1024 * 1024;

  private final ArtLibrary library;

  private final long bytesHeld;

  /** The atlases on the graphics side, by their content ({@link #contentKey}), least recently drawn first. */
  private final Map<String, Texture> textures = new LinkedHashMap<>(16, 0.75f, true);

  /**
   * Each atlas file's content key, by file name. The effects bake carries some of the roster bake's
   * atlases again under another name ({@code fx_chr_lumberjack_evolution_0.png} is {@code
   * chr_lumberjack_evolution_0.png}, byte for byte), and one texture serves both names.
   */
  private final Map<String, String> contents = new HashMap<>();

  private long bytes;

  /** How many atlases were decoded, and their bytes as RGBA, for a run's report. */
  private int decoded;

  private long decodedBytes;

  /**
   * Holds {@link #ATLAS_BYTES_HELD} unless the system property {@code crforgerender.atlasMegabytes}
   * names another: the roster sweep, whose battles draw more than the default holds, sets it so as
   * not to decode the same atlases over and over (docs/validation.md).
   */
  Atlases(ArtLibrary library) {
    this(library, Long.getLong("crforgerender.atlasMegabytes", ATLAS_BYTES_HELD >> 20) << 20);
  }

  Atlases(ArtLibrary library, long bytesHeld) {
    this.library = library;
    this.bytesHeld = bytesHeld;
  }

  /** The texture of an atlas, decoded from the library unless its content is held. */
  Texture texture(ScArt.Atlas atlas) {
    byte[] png = null;
    String key = contents.get(atlas.file());
    if (key == null) {
      png = library.atlas(atlas.file());
      key = contentKey(png);
      contents.put(atlas.file(), key);
    }
    Texture texture = textures.get(key);
    if (texture == null) {
      if (png == null) {
        png = library.atlas(atlas.file());
      }
      Pixmap pixmap = new Pixmap(png, 0, png.length);
      texture = new Texture(pixmap);
      texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
      pixmap.dispose();
      textures.put(key, texture);
      bytes += 4L * texture.getWidth() * texture.getHeight();
      decoded++;
      decodedBytes += 4L * texture.getWidth() * texture.getHeight();
    }
    return texture;
  }

  /** What identifies an atlas's content: the SHA-256 of its file's bytes. */
  static String contentKey(byte[] file) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Lets go of the least recently drawn atlases, between paints. A later draw loads them again. */
  void release() {
    Iterator<Map.Entry<String, Texture>> eldest = textures.entrySet().iterator();
    while (bytes > bytesHeld && eldest.hasNext()) {
      Texture texture = eldest.next().getValue();
      bytes -= 4L * texture.getWidth() * texture.getHeight();
      texture.dispose();
      eldest.remove();
    }
  }

  /** How many atlases were decoded so far, and how many megabytes they came to as RGBA. */
  String decodedText() {
    return decoded + " atlases decoded, " + (decodedBytes >> 20) + " MB as RGBA";
  }

  @Override
  public void close() {
    textures.values().forEach(Texture::dispose);
    textures.clear();
    bytes = 0;
  }
}
