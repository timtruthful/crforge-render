package crforgerender.audio;

import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.GdxRuntimeException;
import java.io.InputStream;

/**
 * A classpath file read through a given class loader, the one that loaded this module, where
 * libGDX's own classpath handle reads through the loader of libGDX's classes.
 *
 * <p>The two differ when crforge loads the plugin from its jar at launch ({@code --plugin <jar>}):
 * the jar is then a class loader below crforge's, so its baked sound is visible to this module's
 * classes but not to libGDX's, and a {@code Gdx.files.classpath} handle would find no file. On a
 * classpath that holds both, as the harness's, the two read the same file.
 */
final class OwnResource extends FileHandle {

  private final ClassLoader loader;

  /**
   * @param path the resource's path on the class path, with no leading slash
   * @param loader the loader to read it through
   */
  OwnResource(String path, ClassLoader loader) {
    super(path, FileType.Classpath);
    this.loader = loader;
  }

  /** A resource of this module's own class path. */
  static OwnResource of(String path) {
    return new OwnResource(path, OwnResource.class.getClassLoader());
  }

  private String resource() {
    return file.getPath().replace('\\', '/');
  }

  @Override
  public InputStream read() {
    InputStream in = loader.getResourceAsStream(resource());
    if (in == null) {
      throw new GdxRuntimeException("File not found: " + file + " (" + type + ")");
    }
    return in;
  }

  @Override
  public boolean exists() {
    return loader.getResource(resource()) != null;
  }

  @Override
  public FileHandle child(String name) {
    return new OwnResource(resource().isEmpty() ? name : resource() + "/" + name, loader);
  }

  @Override
  public FileHandle sibling(String name) {
    String parent = file.getParent();
    return new OwnResource(parent == null ? name : parent.replace('\\', '/') + "/" + name, loader);
  }

  @Override
  public FileHandle parent() {
    String parent = file.getParent();
    return new OwnResource(parent == null ? "" : parent.replace('\\', '/'), loader);
  }
}
