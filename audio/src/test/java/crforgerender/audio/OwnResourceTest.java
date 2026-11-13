package crforgerender.audio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.Files.FileType;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.GdxRuntimeException;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A plugin jar crforge loads at launch is a class loader below crforge's: its sound is found
 * through the plugin's loader, which libGDX's own classpath handle does not read through.
 */
class OwnResourceTest {

  private static final byte[] SOUND = {'R', 'I', 'F', 'F', 1, 2, 3, 4};

  @Test
  void readsThroughTheLoaderItIsGivenWhereLibGdxsClasspathHandleFindsNothing(@TempDir Path root)
      throws IOException {
    Files.createDirectories(root.resolve("sound-pack/1.0"));
    Files.write(root.resolve("sound-pack/1.0/hit.wav"), SOUND);
    try (URLClassLoader plugin =
        new URLClassLoader(new URL[] {root.toUri().toURL()}, OwnResource.class.getClassLoader())) {
      FileHandle own = new OwnResource("sound-pack/1.0/hit.wav", plugin);
      assertThat(own.exists()).isTrue();
      assertThat(own.readBytes()).isEqualTo(SOUND);
      assertThat(own.length()).isEqualTo(SOUND.length);
      assertThat(own.extension()).isEqualTo("wav");
      assertThat(own.type()).isEqualTo(FileType.Classpath);
      assertThat(own.sibling("hit.wav").readBytes()).isEqualTo(SOUND);
      assertThat(own.parent().child("hit.wav").readBytes()).isEqualTo(SOUND);

      // libGDX reads a classpath file through its own classes' loader, which the plugin is below.
      FileHandle libGdxs = new FileHandle("sound-pack/1.0/hit.wav", FileType.Classpath) {};
      assertThat(libGdxs.exists()).isFalse();
    }
  }

  @Test
  void aMissingFileIsNotFound(@TempDir Path root) throws IOException {
    try (URLClassLoader plugin = new URLClassLoader(new URL[] {root.toUri().toURL()}, null)) {
      FileHandle own = new OwnResource("sound-pack/1.0/none.wav", plugin);
      assertThat(own.exists()).isFalse();
      assertThatThrownBy(own::read).isInstanceOf(GdxRuntimeException.class);
    }
  }
}
