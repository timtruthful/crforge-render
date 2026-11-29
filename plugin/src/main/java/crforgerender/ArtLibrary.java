package crforgerender;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import crforgerender.effects.EffectTable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Where a scene and its painter get art. The plugin's reads the bake's output from the classpath, a
 * file at a time as a battle asks for it, and holds a bounded number parsed. What is held changes
 * nothing that is shown, since a file parses the same each time.
 */
interface ArtLibrary {

  /** The art of a file, by its name in the bake. */
  ScArt art(String sc);

  /** The bytes of an atlas. */
  byte[] atlas(String file);

  /** The bytes of a 3D actor's texture, as the 3D bake wrote it. */
  default byte[] actorTexture(String file) {
    throw new IllegalStateException("no 3D textures in this library: " + file);
  }

  /** The bake's output on the classpath. */
  final class Baked implements ArtLibrary {

    static final String ROOT = "/crforge-render/" + GameVersion.DATA_VERSION + "/";

    private static final int FILES_HELD = 48;

    private final Map<String, ScArt> held =
        new LinkedHashMap<>(16, 0.75f, true) {
          @Override
          protected boolean removeEldestEntry(Map.Entry<String, ScArt> eldest) {
            return size() > FILES_HELD;
          }
        };

    static Roster roster() {
      return Roster.parse(new String(resource(ROOT + "roster.json"), StandardCharsets.UTF_8));
    }

    /** The HUD bake's tables. */
    static HudData hud() {
      return HudData.parse(new String(resource(ROOT + "hud.json"), StandardCharsets.UTF_8));
    }

    /**
     * The 3D bake's actors, by row name, or none when it has not run: those rows then draw as
     * stand-ins (docs/parity/README.md, 3d-forms), and the plugin says so once.
     */
    static Map<String, Actor3d> actors() {
      Map<String, Actor3d> actors = new TreeMap<>();
      try (InputStream in = Baked.class.getResourceAsStream(ROOT + "3d-manifest.json")) {
        if (in == null) {
          System.err.println(
              "crforge-render: no 3D bake, so 3D forms draw as stand-ins: run ./gradlew :plugin:bake3d");
          return actors;
        }
        JsonValue manifest = new JsonReader().parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        for (String name : manifest.get("actors").asStringArray()) {
          actors.put(
              name,
              Actor3d.parse(new String(resource(ROOT + "3d/" + name + ".json"), StandardCharsets.UTF_8)));
        }
      } catch (IOException e) {
        throw new IllegalStateException("cannot read the 3D bake", e);
      }
      return actors;
    }

    /**
     * The 3D rows whose prefab holds no model node (the 3D bake's {@code noModel}): the client loads
     * the prefab and draws nothing of it (docs/findings/3d-more-actors.md, "No model node").
     */
    static Set<String> modelless() {
      try (InputStream in = Baked.class.getResourceAsStream(ROOT + "3d-manifest.json")) {
        if (in == null) {
          return Set.of();
        }
        JsonValue manifest = new JsonReader().parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        JsonValue rows = manifest.get("noModel");
        return rows == null ? Set.of() : Set.of(rows.asStringArray());
      } catch (IOException e) {
        throw new IllegalStateException("cannot read the 3D bake", e);
      }
    }

    @Override
    public byte[] actorTexture(String file) {
      return resource(ROOT + "3d/" + file);
    }

    static EffectTable effects() {
      return EffectTable.parse(new String(resource(ROOT + "effects.json"), StandardCharsets.UTF_8));
    }

    static Arena arena() {
      return Arena.parse(new String(resource(ROOT + "arena.json"), StandardCharsets.UTF_8));
    }

    @Override
    public ScArt art(String sc) {
      ScArt art = held.get(sc);
      if (art == null) {
        art =
            ScArt.parse(
                new String(resource(ROOT + "sc/" + sc + ".json"), StandardCharsets.UTF_8));
        held.put(sc, art);
      }
      return art;
    }

    @Override
    public byte[] atlas(String file) {
      return resource(ROOT + "sc/" + file);
    }

    private static byte[] resource(String path) {
      try (InputStream in = Baked.class.getResourceAsStream(path)) {
        if (in == null) {
          throw new IllegalStateException(
              "no baked art at " + path + ": the jar carries the art committed under plugin/baked"
                  + " (git lfs pull downloads it); to regenerate it, run the bake, ./gradlew :plugin:bake");
        }
        return in.readAllBytes();
      } catch (IOException e) {
        throw new IllegalStateException("cannot read " + path, e);
      }
    }
  }
}
