package crforgerender.harness;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A sweep's committed hashes, one file per battle in a folder of their own: {@code
 * traces/sweep.scenes/} for the scenes ({@link RenderReplay}) and {@code traces/sweep.cues/} for the
 * cues ({@link AudioReplay}). Each battle's file, {@code <battle>.sha256}, holds one line as {@code
 * sha256sum} writes it, {@code <sha256>  <battle>.json}, so {@code cat traces/sweep.scenes/*} reads
 * as the one file of lines the sweep held before.
 *
 * <p>One file a battle, not one line of a shared file, so two changes that move different battles
 * rewrite different files and merge without a conflict; a change that moves a battle still rewrites
 * that battle's file, and two that move the same battle still collide, as they must
 * (docs/validation.md).
 */
final class SweepHashes {

  static final String SUFFIX = ".sha256";

  private SweepHashes() {}

  /** The committed hashes in {@code folder}, by replay file ({@code sweep-01.json}), sorted. */
  static Map<String, String> read(Path folder) throws IOException {
    Map<String, String> hashes = new TreeMap<>();
    if (!Files.isDirectory(folder)) {
      return hashes;
    }
    try (var files = Files.list(folder)) {
      for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
        String fileName = file.getFileName().toString();
        if (!fileName.endsWith(SUFFIX)) {
          throw new IllegalStateException("not a battle's hash file (<battle>" + SUFFIX + "): " + file);
        }
        Map<String, String> one = lines(Files.readString(file));
        String battle = fileName.substring(0, fileName.length() - SUFFIX.length()) + ".json";
        if (one.size() != 1 || !one.containsKey(battle)) {
          throw new IllegalStateException(file + " must hold one line, <sha256>  " + battle);
        }
        hashes.putAll(one);
      }
    }
    return hashes;
  }

  /**
   * Writes each battle's file. On a run of every battle ({@code every}), also removes the file of any
   * battle that is no longer a replay of the sweep, so the folder is the sweep's battles and no other.
   */
  static void write(Path folder, Map<String, String> hashes, boolean every) throws IOException {
    Files.createDirectories(folder);
    if (every) {
      for (String stale : read(folder).keySet()) {
        if (!hashes.containsKey(stale)) {
          Files.delete(file(folder, stale));
        }
      }
    }
    for (Map.Entry<String, String> hash : hashes.entrySet()) {
      Files.writeString(file(folder, hash.getKey()), hash.getValue() + "  " + hash.getKey() + "\n");
    }
  }

  /**
   * What differs between the battles played and the committed hashes, one entry each: a battle whose
   * hash is not its committed one, and on a run of every battle, a committed battle that is no
   * replay of the sweep. Empty when they hold.
   */
  static List<String> differences(Map<String, String> played, Map<String, String> committed, boolean every) {
    List<String> wrong = new ArrayList<>();
    played.forEach(
        (name, sha) -> {
          String expected = committed.get(name);
          if (!sha.equals(expected)) {
            wrong.add(name + " " + sha + ", committed " + (expected == null ? "none" : expected));
          }
        });
    if (every) {
      for (String name : committed.keySet()) {
        if (!played.containsKey(name)) {
          wrong.add(name + " is committed but is no replay of the sweep");
        }
      }
    }
    return wrong;
  }

  /** Hashes by replay file, from {@code <sha256>  <file>} lines. */
  static Map<String, String> lines(String text) {
    Map<String, String> hashes = new TreeMap<>();
    for (String line : text.split("\n")) {
      if (line.isBlank()) {
        continue;
      }
      String[] parts = line.strip().split("\\s+");
      if (parts.length != 2 || parts[0].length() != 64) {
        throw new IllegalStateException("not a line of <sha256>  <file>: " + line);
      }
      hashes.put(parts[1], parts[0]);
    }
    return hashes;
  }

  private static Path file(Path folder, String battle) {
    return folder.resolve(battle.replaceFirst("\\.json$", "") + SUFFIX);
  }
}
