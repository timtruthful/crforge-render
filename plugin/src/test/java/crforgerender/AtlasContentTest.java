package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** One texture for one atlas content, whatever names it is baked under ({@link SceneRenderer#contentKey}). */
class AtlasContentTest {

  @Test
  void theSameBytesHaveOneKeyAndOtherBytesAnother() {
    assertThat(SceneRenderer.contentKey(new byte[] {1, 2, 3}))
        .isEqualTo(SceneRenderer.contentKey(new byte[] {1, 2, 3}))
        .isNotEqualTo(SceneRenderer.contentKey(new byte[] {1, 2, 4}));
  }

  @Test
  void theEffectsBakesCopyOfARosterAtlasSharesItsKey() throws IOException {
    // The committed bakes, read from the checkout (the unit tests' classpath carries no art); skipped
    // on a clone that has only the git-lfs pointers.
    Path roster = Path.of("baked/roster/crforge-render", GameVersion.DATA_VERSION, "sc/chr_lumberjack_evolution_0.png");
    Path effects = Path.of("baked/effects/crforge-render", GameVersion.DATA_VERSION, "sc/fx_chr_lumberjack_evolution_0.png");
    assumeTrue(isPng(roster) && isPng(effects));
    assertThat(SceneRenderer.contentKey(Files.readAllBytes(effects)))
        .isEqualTo(SceneRenderer.contentKey(Files.readAllBytes(roster)));
  }

  private static boolean isPng(Path file) throws IOException {
    if (!Files.isRegularFile(file)) {
      return false;
    }
    byte[] head = new byte[4];
    try (var in = Files.newInputStream(file)) {
      return in.read(head) == 4 && head[1] == 'P' && head[2] == 'N' && head[3] == 'G';
    }
  }
}
