package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.crforge.presentation.AttackFrame;
import org.crforge.presentation.DashTimerFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.ForcedAnimationFrame;
import org.crforge.presentation.MakerFrame;
import org.crforge.presentation.TickFrame;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** A row that hides while it does not attack: the Tesla (docs/findings/hiding-buildings.md). */
class HidingTest {

  /** The Tesla's timeline as baked: 56 frames, and its labels on data 16.635.3. */
  private static final Map<String, Integer> LABELS =
      Map.of(
          "deploy", 0, "idle", 1, "appear_start", 2, "appear_end", 21, "hide_start", 22,
          "hide_end", 38);

  private static final int FRAMES = 56;

  private static final int HIDE_MS = 800;

  private static final int UP_MS = 800;

  private static ScArt.Clip clip() {
    return new ScArt.Clip(24, LABELS, new int[0], new int[0], new int[FRAMES][0]);
  }

  private static Scene.Units units() {
    StringBuilder frames = new StringBuilder();
    for (int frame = 0; frame < FRAMES; frame++) {
      frames.append(frame == 0 ? "[]" : ",[]");
    }
    StringBuilder labels = new StringBuilder();
    LABELS.forEach((name, frame) -> labels.append(labels.isEmpty() ? "" : ",").append('"').append(name).append("\":").append(frame));
    ScArt art =
        ScArt.parse(
            "{\"exports\":{\"t\":1},\"matrices\":[1,0,0,1,0,0],\"colors\":[255,255,255,255,0,0,0],"
                + "\"atlases\":{},\"shapes\":{},\"clips\":{\"1\":{\"fps\":24,\"labels\":{" + labels
                + "},\"children\":[],\"blend\":[],\"frames\":[" + frames + "]}}}");
    String roster =
        "{\"rows\":{\"Tesla\":{\"kind\":\"BUILDING\",\"sc\":\"s\",\"blue\":\"t\",\"red\":\"t\","
            + "\"blueClips\":{\"exact\":\"t\"},\"redClips\":{\"exact\":\"t\"},\"deployTimeMs\":1000,"
            + "\"hitSpeedMs\":1100,\"loadTimeMs\":700,\"hiding\":{\"hideTimeMs\":800,\"upTimeMs\":800}}}}";
    return new Scene.Units(
        Roster.parse(roster),
        new ArtLibrary() {
          @Override
          public ScArt art(String sc) {
            return art;
          }

          @Override
          public byte[] atlas(String file) {
            throw new UnsupportedOperationException();
          }
        });
  }

  /** One tick of a Tesla as the battle told it, and the battle's own hide counter then. */
  private record Told(int tick, EntityState state, boolean deploying, boolean hidden, int counter) {}

  /** The committed runs, by trace and entity, tick by tick. */
  private static Map<String, List<Told>> recorded() throws IOException {
    Map<String, List<Told>> series = new LinkedHashMap<>();
    try (BufferedReader in =
        new BufferedReader(
            new InputStreamReader(
                HidingTest.class.getResourceAsStream("tesla-hide-counter.txt"), StandardCharsets.UTF_8))) {
      for (String line = in.readLine(); line != null; line = in.readLine()) {
        if (line.startsWith("#") || line.isBlank()) {
          continue;
        }
        String[] f = line.split(" ");
        List<Told> ticks = series.computeIfAbsent(f[0] + " " + f[2], key -> new ArrayList<>());
        int first = Integer.parseInt(f[3]);
        int count = Integer.parseInt(f[4]);
        for (int i = 0; i < count; i++) {
          ticks.add(
              new Told(
                  first + i,
                  EntityState.valueOf(f[5]),
                  Boolean.parseBoolean(f[6]),
                  Boolean.parseBoolean(f[7]),
                  Integer.parseInt(f[8]) + i * Integer.parseInt(f[9])));
        }
      }
    }
    return series;
  }

  private static TickFrame tick(Told told) {
    EntityFrame tesla =
        new EntityFrame(
            8, EntityKind.BUILDING, 1, "Tesla", 3000, 22000, 500, 400, 462, 0, 0, false, false,
            told.state(), told.deploying(), told.hidden(), true, 3500, 6500, 0, 0, 0, 0, 0,
            List.of(), false, EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
            ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
            DashTimerFrame.NONE);
    return new TickFrame(
        told.tick(), told.tick() * 50, false, -1, List.of(tesla), false, 0, List.of(), 0, 0, 0, 0, 0,
        List.of(), List.of(), List.of(), List.of(), List.of());
  }

  private static Scene.Sprite body(Scene scene) {
    return scene.items().stream()
        .map(Scene.Item::sprite)
        .filter(sprite -> sprite != null && sprite.row().equals("Tesla"))
        .findFirst()
        .orElseThrow();
  }

  @Test
  @DisplayName("the counter stepped from the states told is the battle's, every tick of every Tesla on the traces")
  void counterIsTheBattles() throws IOException {
    Map<String, List<Told>> series = recorded();
    assertThat(series).hasSize(22);
    for (Map.Entry<String, List<Told>> entry : series.entrySet()) {
      Scene.Units units = units();
      for (Told told : entry.getValue()) {
        TickFrame frame = tick(told);
        units.tick(frame, 0);
        assertThat(units.hideCounter(8)).as("%s at tick %d", entry.getKey(), told.tick()).isEqualTo(told.counter());
        Scene.Sprite body = body(Scene.of(null, frame, 1f, units, 0));
        assertThat(body.frame())
            .as("%s's frame at tick %d", entry.getKey(), told.tick())
            .isEqualTo(Hiding.frame(told.counter(), HIDE_MS, UP_MS, clip()));
        assertThat(body.syncChildren()).isTrue();
      }
    }
  }

  @Test
  @DisplayName("roster-battle's Tesla, with nothing in range, stands up while it deploys, goes down once, and stays down")
  void nothingNearStaysDown() throws IOException {
    Scene.Units units = units();
    List<Integer> shown = new ArrayList<>();
    List<Told> ticks = recorded().get("roster-battle 5000008");
    for (Told told : ticks) {
      TickFrame frame = tick(told);
      units.tick(frame, 0);
      shown.add(body(Scene.of(null, frame, 1f, units, 0)).frame());
    }
    // Ticks 302 to 320 deploying, 321 to 335 going down, 336 on hidden to the end of its life.
    assertThat(ticks.get(0).tick()).isEqualTo(302);
    assertThat(shown.subList(0, 19)).containsOnly(22);
    assertThat(shown.subList(19, 34)).containsExactly(23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35, 36, 37);
    assertThat(shown.subList(34, shown.size())).hasSize(486).containsOnly(38);
  }

  @Test
  @DisplayName("the client's rule: down through hide_start to hide_end, up through appear_start to appear_end")
  void rule() {
    ScArt.Clip clip = clip();
    assertThat(Hiding.frame(0, HIDE_MS, UP_MS, clip)).isEqualTo(22);
    assertThat(Hiding.frame(400, HIDE_MS, UP_MS, clip)).isEqualTo(30);
    assertThat(Hiding.frame(799, HIDE_MS, UP_MS, clip)).isEqualTo(37);
    assertThat(Hiding.frame(800, HIDE_MS, UP_MS, clip)).isEqualTo(38);
    assertThat(Hiding.frame(850, HIDE_MS, UP_MS, clip)).isEqualTo(3);
    assertThat(Hiding.frame(1550, HIDE_MS, UP_MS, clip)).isEqualTo(19);
    // Coming back up from part-way down runs the way down backwards.
    assertThat(Hiding.frame(-400, HIDE_MS, UP_MS, clip)).isEqualTo(30);
    assertThat(Hiding.has(clip)).isTrue();
  }

  @Test
  @DisplayName("a tick that says hidden puts the counter where the battle has it; waiting to deploy holds it")
  void hiddenResyncs() {
    Scene.Units units = units();
    units.tick(tick(new Told(10, EntityState.STANDING, false, true, 0)), 0);
    assertThat(units.hideCounter(8)).isEqualTo(HIDE_MS);
    Scene.Units waiting = units();
    waiting.tick(tick(new Told(10, EntityState.WAITING_TO_DEPLOY, true, true, 0)), 0);
    assertThat(waiting.hideCounter(8)).isZero();
  }
}
