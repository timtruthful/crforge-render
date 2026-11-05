package crforgerender.harness;

import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What a sweep's scenes showed: per row, the refreshes it was on screen and the clips it used. */
final class Coverage {

  private static final Pattern SPRITE = Pattern.compile("^Sprite\\[id=\\d+, side=\\d, row=([^,]+), sc=[^,]+, clip=([^,]+),");

  private static final Pattern PLACEHOLDER = Pattern.compile("^Placeholder\\[id=\\d+, kind=(\\w+), name=([^,]+),");

  private final Map<String, Integer> shown = new TreeMap<>();

  private final Map<String, TreeSet<String>> clips = new TreeMap<>();

  private final Map<String, Integer> placeholders = new TreeMap<>();

  void read(String scene) {
    for (String line : scene.split("\n")) {
      Matcher sprite = SPRITE.matcher(line);
      if (sprite.find()) {
        shown.merge(sprite.group(1), 1, Integer::sum);
        clips.computeIfAbsent(sprite.group(1), row -> new TreeSet<>()).add(sprite.group(2));
        continue;
      }
      Matcher placeholder = PLACEHOLDER.matcher(line);
      if (placeholder.find()) {
        placeholders.merge(placeholder.group(1) + "\t" + placeholder.group(2), 1, Integer::sum);
      }
    }
  }

  /** Tab-separated: art rows with their refreshes and clips, then stand-ins by kind and name. */
  String table() {
    StringBuilder out = new StringBuilder();
    shown.forEach(
        (row, count) ->
            out.append("art\t")
                .append(row)
                .append('\t')
                .append(count)
                .append('\t')
                .append(String.join(",", clips.get(row)))
                .append('\n'));
    placeholders.forEach(
        (name, count) -> out.append("standin\t").append(name).append('\t').append(count).append('\n'));
    return out.toString();
  }
}
