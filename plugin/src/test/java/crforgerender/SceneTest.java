package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import crforgerender.effects.EffectTable;
import crforgerender.effects.Look;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.StringJoiner;
import java.util.TreeMap;
import java.util.function.ToIntFunction;
import org.crforge.presentation.ArenaProjection;
import org.crforge.presentation.AttackFrame;
import org.crforge.presentation.BattleStart;
import org.crforge.presentation.DashTimerFrame;
import org.crforge.presentation.DeployArea;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.ForcedAnimationFrame;
import org.crforge.presentation.MakerFrame;
import org.crforge.presentation.PlacementPreview;
import org.crforge.presentation.PresentContext;
import org.crforge.presentation.PresentationPlugin;
import org.crforge.presentation.StatusFrame;
import org.crforge.presentation.TickFrame;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SceneTest {

  /** A file with one directional unit, a timeline building, a projectile and a nested clip. */
  private static final String SC =
      """
      {"exports":{"u_idle1_1":1,"u_run1_1":2,"u_attack1_1":3,"u_enemy_idle1_1":1,"b":4,"p":5,"f":6,
        "n":7,"u_deploy1_1":2,"w":8,"q":9,"h":1},
       "matrices":[1,0,0,1,0,0],"colors":[255,255,255,255,0,0,0],
       "atlases":{"0":{"file":"a.png","width":8,"height":8}},
       "shapes":{"100":[[0,0,0,0,0,1,0,1,0,0,1,0,1]]},
       "clips":{
        "1":{"fps":24,"labels":{},"children":[100],"blend":[0],"frames":[[0,0,0]]},
        "2":{"fps":24,"labels":{},"children":[],"blend":[],"frames":[[],[],[],[]]},
        "3":{"fps":24,"labels":{"action_frame":14},"children":[],"blend":[],
          "frames":[[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[]]},
        "4":{"fps":24,"labels":{},"children":[],"blend":[],"frames":[[],[],[],[]]},
        "5":{"fps":24,"labels":{},"children":[100],"blend":[0],"frames":[[0,0,0],[0,0,0]]},
        "6":{"fps":20,"labels":{},"children":[100],"blend":[0],"frames":[[0,0,0],[0,0,0]]},
        "7":{"fps":24,"labels":{},"children":[6,100],"blend":[0,8],
          "frames":[[1,0,0],[0,0,0],[0,0,0],[1,0,0]]},
        "8":{"fps":24,"labels":{},"children":[6,6],"blend":[0,0],
          "frames":[[0,0,0],[0,0,0,1,0,0]]},
        "9":{"fps":60,"labels":{},"children":[100],"blend":[0],
          "frames":[[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0]]}}}
      """;

  private static final String ROSTER =
      """
      {"rows":{
        "Archer":{"kind":"CHARACTER","sc":"s","blue":"u","red":"u_enemy","scalePercent":87,
          "hitSpeedMs":900,"loadTimeMs":400,"deployTimeMs":1000,
          "blueClips":{"tokens":{"idle1":[1],"run1":[1],"attack1":[1]}},
          "redClips":{"tokens":{"idle1":[1]}}},
        "Hut":{"kind":"BUILDING","sc":"s","blue":"b","red":"b","blueClips":{"exact":"b"},
          "redClips":{"exact":"b"}},
        "Arrow":{"kind":"PROJECTILE","sc":"s","blue":"p","red":"p","blueClips":{"exact":"p"},
          "redClips":{"exact":"p"}},
        "Dart":{"kind":"PROJECTILE","sc":"s","blue":"q","red":"q","blueClips":{"exact":"q"},
          "redClips":{"exact":"q"},"speed":500,"scalePercent":50,"blueShadow":"h","redShadow":"h"},
        "Spear":{"kind":"PROJECTILE","sc":"s","blue":"q","red":"q","blueClips":{"exact":"q"},
          "redClips":{"exact":"q"},"speed":500,"use360Frames":true},
        "Log":{"kind":"PROJECTILE","sc":"s","blue":"q","red":"q","blueClips":{"exact":"q"},
          "redClips":{"exact":"q"},"speed":500,"flyingBody":true,"use360Frames":true},
        "Fixed":{"kind":"PROJECTILE","sc":"s","blue":"q","red":"q","blueClips":{"exact":"q"},
          "redClips":{"exact":"q"},"speed":500,"blueShadow":"h","redShadow":"h",
          "shadowDisableRotate":true},
        "Frost":{"kind":"AEO","components":{"OneShotEffect":{"loop":false,
          "blue":[{"sc":"s","export":"f","timeMs":100,"layer":"Above","scalePercent":100}],
          "red":[]}}},
        "Ground":{"kind":"AEO","components":{"ScaledEffect":{"loop":true,
          "blue":[{"sc":"s","export":"f","timeMs":0,"layer":"Base","scalePercent":87},
            {"sc":"s","export":"n","timeMs":0,"layer":"Base","scalePercent":100}],
          "red":[]}}}}}
      """;

  private static final ArtLibrary LIBRARY = library(List.of());

  /** The test file, with more exports of its one-frame clip. */
  private static ArtLibrary library(List<String> exports) {
    StringBuilder extra = new StringBuilder();
    exports.forEach(export -> extra.append('"').append(export).append("\":1,"));
    ScArt art = ScArt.parse(SC.replace("{\"exports\":{", "{\"exports\":{" + extra));
    return new ArtLibrary() {
      @Override
      public ScArt art(String sc) {
        return art;
      }

      @Override
      public byte[] atlas(String file) {
        throw new UnsupportedOperationException();
      }
    };
  }

  private static EntityFrame entity(
      int id, EntityKind kind, String name, int side, int x, int y, EntityState state, int aimX, int aimY) {
    return new EntityFrame(
        id, kind, side, name, x, y, 500, 50, 100, 0, 0, false, false, state, false, false, false, 0,
        0, 0, 100, aimX, aimY, 0, List.of(), false, EntityFrame.NO_LEVEL, AttackFrame.NONE,
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  private static EntityFrame unit(int id, int side, int x, int y, EntityState state) {
    return entity(id, EntityKind.TROOP, "Archer", side, x, y, state, 0, 0);
  }

  private static EntityFrame tower(int id) {
    return new EntityFrame(
        id, EntityKind.TOWER, 0, "PrincessTower", 3500, 6500, 1000, 100, 100, 0, 0, false, false,
        EntityState.NONE, false, false, false, 0, 0, 0, 0, 0, 0, 0, List.of(), false,
        EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
        ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
        DashTimerFrame.NONE);
  }

  private static TickFrame tick(int tick, EntityFrame... entities) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(entities), false, 0, List.of(), 0, 0, 0, 0, 0,
        List.of(), List.of(), List.of(), List.of(), List.of());
  }

  private static Scene.Units units() {
    return new Scene.Units(Roster.parse(ROSTER), LIBRARY);
  }

  private static Scene.Sprite first(TickFrame before, TickFrame after, float alpha, Scene.Units units) {
    return Scene.of(before, after, alpha, units, 0).items().get(0).sprite();
  }

  private static Scene.Sprite spriteOf(Scene scene, String row) {
    return scene.items().stream()
        .map(Scene.Item::sprite)
        .filter(sprite -> sprite != null && sprite.row().equals(row))
        .findFirst()
        .orElseThrow();
  }

  /** A row whose art is {@code d} for side 0 and {@code e} for side 1, with each token's digit count. */
  private static Scene.Units directional(Map<String, Integer> blue, Map<String, Integer> red) {
    List<String> exports = new ArrayList<>();
    String roster =
        "{\"rows\":{\"Archer\":{\"kind\":\"CHARACTER\",\"sc\":\"s\",\"blue\":\"d\",\"red\":\"e\","
            + "\"blueClips\":" + clips("d", blue, exports) + ",\"redClips\":" + clips("e", red, exports)
            + "}}}";
    return new Scene.Units(Roster.parse(roster), library(exports));
  }

  private static String clips(String export, Map<String, Integer> tokens, List<String> exports) {
    StringJoiner out = new StringJoiner(",", "{\"tokens\":{", "}}");
    tokens.forEach(
        (token, count) -> {
          StringJoiner digits = new StringJoiner(",", "[", "]");
          for (int digit = 1; digit <= count; digit++) {
            digits.add(Integer.toString(digit));
            exports.add(export + "_" + token + "_" + digit);
          }
          out.add("\"" + token + "\":" + digits);
        });
    return out.toString();
  }

  /** The clip a new unit of a side shows, in side 0's view. */
  private static String clipOf(Scene.Units units, int side, EntityState state, int headingX, int headingY) {
    TickFrame frame =
        tick(
            0,
            new EntityFrame(
                7, EntityKind.TROOP, side, "Archer", 0, 0, 500, 50, 100, 0, 0, false, false, state,
                false, false, false, 0, 0, headingX, headingY, 0, 0, 0, List.of(), false,
                EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
                ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE,
                false, 0, DashTimerFrame.NONE));
    units.tick(tick(0), 0);
    units.tick(frame, 0);
    return first(null, frame, 1f, units).clip();
  }

  /** A unit of side 0 standing with a heading. */
  private static EntityFrame heading(int id, int headingX, int headingY) {
    return new EntityFrame(
        id, EntityKind.TROOP, 0, "Archer", 1000 * id, 5000, 500, 50, 100, 0, 0, false, false,
        EntityState.STANDING, false, false, false, 0, 0, headingX, headingY, 0, 0, 0, List.of(),
        false, EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
        ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
        DashTimerFrame.NONE);
  }

  /**
   * Ticks to the right on tick 20: unit 7 settled there since tick 0, unit 8 changed there on tick
   * 20, and unit 9 changed there on tick 15 and held there by the limit, as it now heads left.
   */
  private static List<TickFrame> limitTicks() {
    return List.of(
        tick(0, heading(7, 100, 0), heading(8, 0, 100), heading(9, 0, 100)),
        tick(15, heading(7, 100, 0), heading(8, 0, 100), heading(9, 100, 0)),
        tick(20, heading(7, 100, 0), heading(8, 100, 0), heading(9, -100, 0)));
  }

  private static void assertShows(Scene scene, int id, String clip, boolean mirrored) {
    Scene.Sprite sprite =
        scene.items().stream()
            .map(Scene.Item::sprite)
            .filter(item -> item != null && item.id() == id)
            .findFirst()
            .orElseThrow();
    assertThat(sprite.clip()).as("unit %d's clip", id).isEqualTo(clip);
    assertThat(sprite.mirrored()).as("unit %d's mirror", id).isEqualTo(mirrored);
  }

  @Test
  @DisplayName("a refresh tweens between the two ticks, and ends exactly on the latest")
  void tween() {
    Scene.Units units = units();
    TickFrame before = tick(1, unit(7, 0, 1000, 2000, EntityState.MOVING));
    TickFrame after = tick(2, unit(7, 0, 1100, 2200, EntityState.MOVING));
    units.tick(before, 0);
    units.tick(after, 0);
    Scene.Sprite half = first(before, after, 0.5f, units);
    assertThat(half.x()).isEqualTo(1050f);
    assertThat(half.y()).isEqualTo(2100f);
    Scene.Sprite end = first(before, after, 1f, units);
    assertThat(end.x()).isEqualTo(1100f);
    assertThat(end.y()).isEqualTo(2200f);
  }

  @Test
  @DisplayName("a clip's frame holds between ticks: only the position tweens")
  void frameSnapsToTheTick() {
    Scene.Units units = units();
    TickFrame before = tick(1, unit(7, 0, 0, 0, EntityState.MOVING));
    TickFrame after = tick(2, unit(7, 0, 100, 0, EntityState.MOVING));
    units.tick(before, 0);
    units.tick(after, 0);
    assertThat(first(before, after, 0.1f, units).frame())
        .isEqualTo(first(before, after, 0.9f, units).frame());
  }

  @Test
  @DisplayName("an entity new at the tick has nothing to tween from, and deploying falls to idle")
  void newEntity() {
    Scene.Units units = units();
    TickFrame before = tick(1);
    TickFrame after = tick(2, unit(7, 0, 1000, 2000, EntityState.DEPLOYING));
    units.tick(before, 0);
    units.tick(after, 0);
    Scene.Sprite sprite = first(before, after, 0.25f, units);
    assertThat(sprite.x()).isEqualTo(1000f);
    assertThat(sprite.clip()).isEqualTo("u_idle1_1");
  }

  @Test
  @DisplayName("what has no art is a visible stand-in, never another unit's art")
  void placeholder() {
    Scene.Units units = units();
    TickFrame frame =
        tick(0, tower(1), entity(2, EntityKind.TROOP, "Unknown", 0, 0, 0, EntityState.MOVING, 0, 0));
    units.tick(frame, 0);
    List<Scene.Item> items = Scene.of(null, frame, 1f, units, 0).items();
    assertThat(items).allSatisfy(item -> assertThat(item.sprite()).isNull());
    assertThat(items).filteredOn(item -> item.placeholder() != null).extracting(item -> item.placeholder().name())
        .containsExactlyInAnyOrder("PrincessTower", "Unknown");
  }

  @Test
  @DisplayName("a state whose clip the row lacks falls back to idle on the side's own art")
  void missingClipFallsBack() {
    Scene.Units units = units();
    TickFrame frame = tick(0, unit(7, 1, 0, 0, EntityState.MOVING));
    units.tick(frame, 0);
    assertThat(first(null, frame, 1f, units).clip()).isEqualTo("u_enemy_idle1_1");
  }

  @Test
  @DisplayName("each state asks for the clip the client's state branch takes (docs/findings/state-clips.md)")
  void statesTakeTheClientsSlots() {
    Map<EntityState, String> wanted =
        Map.ofEntries(
            Map.entry(EntityState.STANDING, "idle1"),
            Map.entry(EntityState.MOVING, "run1"),
            Map.entry(EntityState.ATTACKING, "attack1"),
            Map.entry(EntityState.DASHING, "dash1"),
            Map.entry(EntityState.JUMPING, "jump1"),
            // Slot 1 where the renderer drew the run before #135.
            Map.entry(EntityState.SPAWN_PATHFIND, "idle1"),
            Map.entry(EntityState.INGAME_PATHFIND, "idle1"),
            Map.entry(EntityState.CLONE_SETUP, "idle1"),
            Map.entry(EntityState.ROUTE_FOLLOWING_ALTERNATE, "idle1"),
            // Slot 5, as deploying, and slot 17, the ability's idle.
            Map.entry(EntityState.MORPHING, "deploy1"),
            Map.entry(EntityState.CASTING, "ability1"),
            Map.entry(EntityState.ABILITY_FOLLOW_UP, "idle_ability1"));
    wanted.forEach(
        (state, token) ->
            assertThat(Scene.Units.action(unit(7, 0, 0, 0, state), false)).as(state.name()).isEqualTo(token));
  }

  private static EntityFrame charging(EntityState state, int progress) {
    return new EntityFrame(
        7, EntityKind.TROOP, 0, "Archer", 0, 0, 500, 50, 100, 0, 0, false, false, state, false, false, false,
        0, 0, 0, 100, 0, 0, 0, List.of(), false, 1, AttackFrame.NONE, progress,
        progress >= EntityFrame.CHARGE_COMPLETE, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER,
        List.of(), MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  @Test
  @DisplayName("a moving unit whose charge is complete shows its charge clip, or idle without one (slot 3)")
  void aCompleteChargeShowsTheChargeClip() {
    assertThat(Scene.Units.action(charging(EntityState.MOVING, 9999), false)).isEqualTo("run1");
    assertThat(Scene.Units.action(charging(EntityState.MOVING, 10000), false)).isEqualTo("charge1");
    assertThat(Scene.Units.action(charging(EntityState.ATTACKING, 10000), false)).isEqualTo("attack1");
    String withCharge = ROSTER.replace("\"run1\":[1],", "\"run1\":[1],\"charge1\":[1],");
    for (String roster : List.of(ROSTER, withCharge)) {
      Scene.Units units = new Scene.Units(Roster.parse(roster), library(List.of("u_charge1_1")));
      TickFrame frame = tick(0, charging(EntityState.MOVING, 10000));
      units.tick(frame, 0);
      assertThat(first(null, frame, 1f, units).clip()).isEqualTo(roster == ROSTER ? "u_idle1_1" : "u_charge1_1");
    }
  }

  @Test
  @DisplayName("the effects hook tells a charge clip only where the row's art has one (slot 3)")
  void theHookTellsAChargeClipOnlyWhereTheArtHasOne() {
    EffectTable table = EffectTable.parse("{\"ruins\":[],\"emitters\":{},\"rows\":{},\"effects\":{}}");
    String withCharge = ROSTER.replace("\"run1\":[1],", "\"run1\":[1],\"charge1\":[1],");
    for (String roster : List.of(ROSTER, withCharge)) {
      Scene.Units units = new Scene.Units(Roster.parse(roster), library(List.of("u_charge1_1")));
      EffectsHook hook = new EffectsHook(table, Roster.parse(roster), LIBRARY, units);
      TickFrame frame = tick(0, charging(EntityState.MOVING, 10000));
      units.tick(frame, 0);
      assertThat(hook.chargeClip(charging(EntityState.MOVING, 10000))).isEqualTo(roster != ROSTER);
    }
  }

  @Test
  @DisplayName("in-game pathfinding runs only for a row with IngamePathfindVisible")
  void ingamePathfindRunsOnlyWhereVisible() {
    EntityFrame pathfinding = unit(7, 0, 0, 0, EntityState.INGAME_PATHFIND);
    assertThat(Scene.Units.action(pathfinding, true)).isEqualTo("run1");
    assertThat(Scene.Units.action(pathfinding, false)).isEqualTo("idle1");
    String visible = ROSTER.replace("\"deployTimeMs\":1000,", "\"deployTimeMs\":1000,\"ingamePathfindVisible\":true,");
    for (String roster : List.of(ROSTER, visible)) {
      Scene.Units units = new Scene.Units(Roster.parse(roster), LIBRARY);
      TickFrame frame = tick(0, pathfinding);
      units.tick(frame, 0);
      assertThat(first(null, frame, 1f, units).clip()).isEqualTo(roster == ROSTER ? "u_idle1_1" : "u_run1_1");
    }
  }

  @Test
  @DisplayName("spawn pathfinding shows idle, not the run (the client's slot 1)")
  void spawnPathfindIdles() {
    Scene.Units units = units();
    TickFrame frame = tick(0, unit(7, 0, 0, 0, EntityState.SPAWN_PATHFIND));
    units.tick(frame, 0);
    assertThat(first(null, frame, 1f, units).clip()).isEqualTo("u_idle1_1");
  }

  @Test
  @DisplayName("a row with no clip for the state and no idle has no art: a stand-in, not another clip")
  void noIdleIsAStandIn() {
    String roster =
        ROSTER.replace(
            "\"redClips\":{\"tokens\":{\"idle1\":[1]}}}", "\"redClips\":{\"tokens\":{\"run1\":[1]}}}");
    Scene.Units units = new Scene.Units(Roster.parse(roster), LIBRARY);
    TickFrame frame = tick(0, unit(7, 1, 0, 0, EntityState.ATTACKING));
    units.tick(frame, 0);
    assertThat(Scene.of(null, frame, 1f, units, 0).items().get(0).placeholder().name())
        .isEqualTo("Archer");
  }

  @Test
  @DisplayName("a row is found by name and kind: an area effect never shows a character's art")
  void nameAndKind() {
    Scene.Units units = units();
    TickFrame frame = tick(0, entity(9, EntityKind.AREA_EFFECT, "Archer", 0, 0, 0, EntityState.NONE, 0, 0));
    units.tick(frame, 0);
    Scene.Item item = Scene.of(null, frame, 1f, units, 0).items().get(0);
    assertThat(item.sprite()).isNull();
    assertThat(item.placeholder().kind()).isEqualTo(EntityKind.AREA_EFFECT);
  }

  @Test
  @DisplayName("a side whose effect has no parts is a stand-in, never nothing on screen")
  void sideWithoutParts() {
    Scene.Units units = units();
    TickFrame frame = tick(0, entity(9, EntityKind.AREA_EFFECT, "Frost", 1, 0, 0, EntityState.NONE, 0, 0));
    units.tick(frame, 0);
    assertThat(Scene.of(null, frame, 1f, units, 0).items().get(0).placeholder().name()).isEqualTo("Frost");
  }

  @Test
  @DisplayName("a sprite names its entity's side")
  void spriteSide() {
    Scene.Units units = units();
    TickFrame frame = tick(0, unit(7, 1, 0, 0, EntityState.STANDING));
    units.tick(frame, 0);
    assertThat(first(null, frame, 1f, units).side()).isEqualTo(1);
  }

  @Test
  @DisplayName("a walk starts on a phase seeded by the trace, the same each run")
  void runPhaseIsTraceSeeded() {
    int[] frames = new int[2];
    for (int run = 0; run < 2; run++) {
      Scene.Units units = units();
      TickFrame frame = tick(5, unit(7, 0, 100, 200, EntityState.MOVING));
      units.tick(frame, 0);
      frames[run] = first(null, frame, 1f, units).frame();
    }
    assertThat(frames[0]).isEqualTo(frames[1]);
  }

  @Test
  @DisplayName("a unit a hook pulls stays on screen: its idle art, at its live place and heading")
  void pulledUnitDraws() {
    for (EntityState pulled :
        List.of(EntityState.FOLLOWING_REMOVED, EntityState.FOLLOWING_REMOVED_BUILDING)) {
      Scene.Units units = units();
      TickFrame before = tick(1, unit(7, 0, 1000, 2000, pulled));
      TickFrame after = tick(2, unit(7, 0, 1100, 2200, pulled));
      units.tick(before, 0);
      units.tick(after, 0);
      Scene.Sprite sprite = first(before, after, 0.5f, units);
      assertThat(sprite.clip()).isEqualTo("u_idle1_1");
      assertThat(sprite.x()).isEqualTo(1050f);
      assertThat(sprite.y()).isEqualTo(2100f);
      Scene.Units turning = directional(Map.of("idle1", 18), Map.of("idle1", 18));
      assertThat(clipOf(turning, 0, pulled, 100, 0)).isEqualTo("d_idle1_10");
      assertThat(clipOf(turning, 0, pulled, 0, -100)).isEqualTo("d_idle1_18");
    }
  }

  @Test
  @DisplayName("a timeline row plays its one clip, turned by nothing")
  void timelineBuilding() {
    Scene.Units units = units();
    TickFrame frame = tick(3, entity(9, EntityKind.BUILDING, "Hut", 0, 0, 0, EntityState.STANDING, 0, 0));
    units.tick(frame, 0);
    Scene.Sprite sprite = first(null, frame, 1f, units);
    assertThat(sprite.clip()).isEqualTo("b");
    assertThat(sprite.scale()).isEqualTo(40f);
  }

  @Test
  @DisplayName("a buff that scales its carrier multiplies the body, each instance told, and nothing else does")
  void buffScale() {
    ToIntFunction<String> scales = buff -> buff.equals("Pulse") ? 80 : 0;
    Scene.Units units = new Scene.Units(Roster.parse(ROSTER), LIBRARY, scales);
    EntityFrame plain = unit(1, 0, 0, 0, EntityState.STANDING);
    EntityFrame pulsed = withStatuses(plain, "Pulse", "Pulse", "Rage");
    TickFrame frame = tick(3, pulsed);
    units.tick(frame, 0);
    assertThat(first(null, frame, 1f, units).scale()).isCloseTo(40f * 0.87f * 0.8f * 0.8f, within(1e-4f));
    assertThat(units.buffFactor(withStatuses(plain, "Rage"))).isEqualTo(1f);
    EntityFrame dart = projectile("Dart", 0, 0, 0, 0, 0, 0);
    assertThat(units.buffFactor(withStatuses(dart, "Pulse"))).isEqualTo(1f);
    Scene.Units none = units();
    none.tick(frame, 0);
    assertThat(first(null, frame, 1f, none).scale()).isCloseTo(40f * 0.87f, within(1e-4f));
  }

  @Test
  @DisplayName("a filter buff grows by the smaller of its time left and spent, eased over the tick, the last one winning")
  void filterGrowthRule() {
    ToIntFunction<String> scales = buff -> buff.equals("Grow") ? 130 : buff.equals("Shrink") ? 80 : 0;
    // 100 ms in: a quarter of the 400 ms ramp, so 1 + 0.25 * 0.3.
    List<StatusFrame> early = List.of(new StatusFrame("Grow", 4900, 5000, 0));
    assertThat(Scene.Units.filterGrowth(early, null, 1f, scales)).isCloseTo(1.075f, within(1e-6f));
    // Not told before: eased from 0 by the frame's share.
    assertThat(Scene.Units.filterGrowth(early, null, 0.5f, scales)).isCloseTo(1.0375f, within(1e-6f));
    // Told before at 50 ms in: half-way between 50 and 100 ms.
    List<StatusFrame> before = List.of(new StatusFrame("Grow", 4950, 5000, 0));
    assertThat(Scene.Units.filterGrowth(early, before, 0.5f, scales)).isCloseTo(1 + 0.0025f * 75 * 0.3f, within(1e-6f));
    // Past the ramp and before the last 400 ms: full growth; the last 400 ms shrink back.
    assertThat(Scene.Units.filterGrowth(List.of(new StatusFrame("Grow", 2000, 5000, 0)), null, 1f, scales))
        .isCloseTo(1.3f, within(1e-6f));
    assertThat(Scene.Units.filterGrowth(List.of(new StatusFrame("Grow", 200, 5000, 0)), null, 1f, scales))
        .isCloseTo(1.15f, within(1e-6f));
    // The last filter buff told sets the nodes last; a buff with no filter Scale sets nothing.
    List<StatusFrame> both =
        List.of(new StatusFrame("Grow", 2000, 5000, 0), new StatusFrame("Shrink", 2000, 5000, 0), new StatusFrame("Rage", 10, 5000, 0));
    assertThat(Scene.Units.filterGrowth(both, null, 1f, scales)).isCloseTo(0.8f, within(1e-6f));
    // A buff that never runs out gives no growth by the same formula; none at all gives 1.
    assertThat(Scene.Units.filterGrowth(List.of(new StatusFrame("Grow", -1, -1, 0)), null, 1f, scales)).isEqualTo(1f);
    assertThat(Scene.Units.filterGrowth(List.of(), null, 1f, scales)).isEqualTo(1f);
  }

  @Test
  @DisplayName("a filter buff grows a directional body over its Scale, not its shadow, and not a body-node row")
  void filterGrowthOnTheBody() {
    ToIntFunction<String> growths = buff -> buff.equals("Grow") ? 130 : 0;
    Scene.Units units =
        new Scene.Units(Roster.parse(ROSTER), LIBRARY, buff -> 0, growths, row -> row.equals("Hut"));
    EntityFrame grown =
        withStatusFrames(unit(1, 0, 0, 0, EntityState.STANDING), new StatusFrame("Grow", 2000, 5000, 0));
    TickFrame frame = tick(3, grown);
    units.tick(frame, 0);
    assertThat(first(null, frame, 1f, units).scale()).isCloseTo(40f * 0.87f * 1.3f, within(1e-4f));
    EntityFrame hut =
        withStatusFrames(
            entity(9, EntityKind.BUILDING, "Hut", 0, 0, 0, EntityState.STANDING, 0, 0), new StatusFrame("Grow", 2000, 5000, 0));
    TickFrame huts = tick(3, hut);
    units.tick(huts, 0);
    assertThat(first(null, huts, 1f, units).scale()).isEqualTo(40f);
  }

  @Test
  @DisplayName("an attached character takes its carrier's buff factor up the chain, not past a lost carrier")
  void carrierBuffScale() {
    ToIntFunction<String> scales = buff -> buff.equals("Pulse") ? 80 : 0;
    Scene.Units units = new Scene.Units(Roster.parse(ROSTER), LIBRARY, scales);
    EntityFrame giant = withStatuses(unit(1, 0, 0, 0, EntityState.STANDING), "Pulse");
    EntityFrame rider = carriedBy(unit(2, 0, 0, 0, EntityState.STANDING), 1);
    EntityFrame pulsedRider = carriedBy(withStatuses(unit(3, 0, 0, 0, EntityState.STANDING), "Pulse"), 1);
    EntityFrame onRider = carriedBy(unit(4, 0, 0, 0, EntityState.STANDING), 3);
    EntityFrame lost = carriedBy(unit(5, 0, 0, 0, EntityState.STANDING), 77);
    EntityFrame looped = carriedBy(withStatuses(unit(6, 0, 0, 0, EntityState.STANDING), "Pulse"), 6);
    EntityFrame dart = withStatuses(projectile("Dart", 0, 0, 0, 0, 0, 0), "Pulse");
    EntityFrame onDart = carriedBy(unit(8, 0, 0, 0, EntityState.STANDING), dart.id());
    units.tick(tick(3, giant, rider, pulsedRider, onRider, lost, looped, dart, onDart), 0);
    assertThat(units.buffFactor(rider)).isCloseTo(0.8f, within(1e-6f));
    assertThat(units.buffFactor(pulsedRider)).isCloseTo(0.64f, within(1e-6f));
    assertThat(units.buffFactor(onRider)).isCloseTo(0.64f, within(1e-6f));
    assertThat(units.buffFactor(lost)).isEqualTo(1f);
    assertThat(units.buffFactor(looped)).isCloseTo(0.8f, within(1e-6f));
    assertThat(units.buffFactor(onDart)).isEqualTo(1f);
    // The carrier is the one the last tick told: once it leaves, its rider is let go.
    units.tick(tick(4, rider), 0);
    assertThat(units.buffFactor(rider)).isEqualTo(1f);
  }

  @Test
  @DisplayName("a carried character sorts at its carrier's place, up the chain, not past a lost carrier")
  void carriedSortsWithCarrier() {
    Scene.Units units = units();
    EntityFrame carrier = unit(1, 0, 100, 1000, EntityState.STANDING);
    EntityFrame rider = carriedBy(unit(2, 0, 200, 5000, EntityState.STANDING), 1);
    EntityFrame other = unit(3, 0, 300, 3000, EntityState.STANDING);
    TickFrame frame = tick(3, rider, other, carrier);
    units.tick(frame, 0);
    List<Float> xs =
        Scene.of(null, frame, 1f, units, 0).items().stream()
            .filter(item -> item.sprite() != null)
            .map(item -> item.sprite().x())
            .distinct()
            .toList();
    // Further first: the other unit, then the carrier and its rider at the carrier's place.
    assertThat(xs).containsExactly(300f, 100f, 200f);
    Map<Integer, EntityFrame> told = new TreeMap<>();
    EntityFrame onRider = carriedBy(unit(4, 0, 0, 0, EntityState.STANDING), 2);
    EntityFrame lost = carriedBy(unit(5, 0, 0, 0, EntityState.STANDING), 77);
    EntityFrame dart = projectile("Dart", 0, 0, 0, 0, 0, 0);
    EntityFrame onDart = carriedBy(unit(8, 0, 0, 0, EntityState.STANDING), dart.id());
    for (EntityFrame entity : List.of(carrier, rider, onRider, lost, dart, onDart)) {
      told.put(entity.id(), entity);
    }
    assertThat(Scene.sortHolder(rider, told)).isSameAs(carrier);
    assertThat(Scene.sortHolder(onRider, told)).isSameAs(carrier);
    assertThat(Scene.sortHolder(lost, told)).isSameAs(lost);
    assertThat(Scene.sortHolder(onDart, told)).isSameAs(onDart);
  }

  private static EntityFrame carriedBy(EntityFrame entity, int carrierId) {
    return new EntityFrame(
        entity.id(), entity.kind(), entity.side(), entity.name(), entity.x(), entity.y(), entity.radius(),
        entity.hitPoints(), entity.maxHitPoints(), entity.shield(), entity.maxShield(), entity.air(),
        entity.king(), entity.state(), entity.deploying(), entity.hidden(), entity.hasTarget(),
        entity.targetX(), entity.targetY(), entity.headingX(), entity.headingY(), entity.aimX(),
        entity.aimY(), entity.height(), entity.statuses(), entity.isClone(), entity.level(),
        entity.attack(), entity.chargeProgress(), entity.charging(), entity.forcedAnimation(), carrierId,
        List.of(), MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  private static EntityFrame withStatuses(EntityFrame entity, String... buffs) {
    List<StatusFrame> statuses = new ArrayList<>();
    for (String buff : buffs) {
      statuses.add(new StatusFrame(buff, 1000, 2000, entity.side()));
    }
    return new EntityFrame(
        entity.id(), entity.kind(), entity.side(), entity.name(), entity.x(), entity.y(), entity.radius(),
        entity.hitPoints(), entity.maxHitPoints(), entity.shield(), entity.maxShield(), entity.air(),
        entity.king(), entity.state(), entity.deploying(), entity.hidden(), entity.hasTarget(),
        entity.targetX(), entity.targetY(), entity.headingX(), entity.headingY(), entity.aimX(),
        entity.aimY(), entity.height(), statuses, false, entity.level(), AttackFrame.NONE,
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  private static EntityFrame withStatusFrames(EntityFrame entity, StatusFrame... statuses) {
    return new EntityFrame(
        entity.id(), entity.kind(), entity.side(), entity.name(), entity.x(), entity.y(), entity.radius(),
        entity.hitPoints(), entity.maxHitPoints(), entity.shield(), entity.maxShield(), entity.air(),
        entity.king(), entity.state(), entity.deploying(), entity.hidden(), entity.hasTarget(),
        entity.targetX(), entity.targetY(), entity.headingX(), entity.headingY(), entity.aimX(),
        entity.aimY(), entity.height(), List.of(statuses), false, entity.level(), AttackFrame.NONE,
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  private static EntityFrame projectile(String name, int side, int x, int y, int aimX, int aimY, int height) {
    return new EntityFrame(
        9, EntityKind.PROJECTILE, side, name, x, y, 0, 0, 0, 0, 0, false, false, EntityState.NONE, false,
        false, false, 0, 0, 0, 0, aimX, aimY, height, List.of(), false, EntityFrame.NO_LEVEL,
        AttackFrame.NONE, EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE,
        EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  @Test
  @DisplayName("a projectile turns along aim minus place, wherever it is in the arena")
  void projectileHeading() {
    Scene.Units units = units();
    TickFrame across = tick(0, projectile("Arrow", 0, 4000, 9000, 5000, 9000, 0));
    units.tick(across, 0);
    assertThat(first(null, across, 1f, units).angle()).isEqualTo(0f);
    TickFrame up = tick(1, projectile("Arrow", 0, 4000, 9000, 4000, 12000, 0));
    units.tick(up, 0);
    assertThat(first(null, up, 1f, units).angle()).isEqualTo(270f);
    units.tick(up, 1);
    assertThat(Scene.of(null, up, 1f, units, 1).items().get(0).sprite().angle()).isEqualTo(90f);
  }

  @Test
  @DisplayName("at its aim a projectile keeps its turn, and one that never moved has the client's start")
  void projectileHoldsHeading() {
    Scene.Units units = units();
    TickFrame still = tick(0, projectile("Arrow", 0, 4000, 9000, 4000, 9000, 0));
    units.tick(still, 0);
    assertThat(first(null, still, 1f, units).angle()).isEqualTo(-1f);
    TickFrame moving = tick(1, projectile("Arrow", 0, 4000, 9000, 5000, 9000, 0));
    units.tick(moving, 0);
    TickFrame there = tick(2, projectile("Arrow", 0, 5000, 9000, 5000, 9000, 0));
    units.tick(there, 0);
    assertThat(first(moving, there, 1f, units).angle()).isEqualTo(0f);
  }

  @Test
  @DisplayName("height: half of it lifts the art, it tweens, and the art grows with it")
  void projectileHeight() {
    Scene.Units units = units();
    TickFrame before = tick(0, projectile("Dart", 0, 0, 0, 1000, 0, 1000));
    TickFrame after = tick(1, projectile("Dart", 0, 100, 0, 1000, 0, 2000));
    units.tick(before, 0);
    units.tick(after, 0);
    List<Scene.Item> items = Scene.of(before, after, 0.5f, units, 0).items();
    Scene.Sprite body = items.get(1).sprite();
    assertThat(body.lift()).isEqualTo(750);
    assertThat(body.scale()).isEqualTo(40f * 0.5f * (1 + 1500 * 0.002f * 0.02f));
  }

  @Test
  @DisplayName("a shadow lies on the ground under the art, turned with it, at the row-free size")
  void projectileShadow() {
    Scene.Units units = units();
    TickFrame frame = tick(0, projectile("Dart", 0, 100, 200, 100, 1200, 2000));
    units.tick(frame, 0);
    List<Scene.Item> items = Scene.of(null, frame, 1f, units, 0).items();
    Scene.Sprite shadow = items.get(0).sprite();
    assertThat(shadow.clip()).isEqualTo("h");
    assertThat(shadow.lift()).isZero();
    assertThat(shadow.scale()).isEqualTo(40f);
    assertThat(shadow.angle()).isEqualTo(items.get(1).sprite().angle());
    assertThat(items.get(1).sprite().clip()).isEqualTo("q");
    Scene.Units other = units();
    TickFrame fixed = tick(0, projectile("Fixed", 0, 100, 200, 100, 1200, 2000));
    other.tick(fixed, 0);
    assertThat(Scene.of(null, fixed, 1f, other, 0).items().get(0).sprite().angle()).isZero();
  }

  @Test
  @DisplayName("a projectile turns to its heading in game units, as the client's atan2 of logic positions does")
  void projectileTurnInGameUnits() {
    // dx = dy is 45 degrees up the screen in side 0's view, not the 38.7 it runs at on screen
    // (docs/findings/aim-angles.md).
    assertThat(ProjectilePose.screenDegrees(100, 100, 0)).isEqualTo(315f);
    assertThat(ProjectilePose.screenDegrees(100, 100, 1)).isEqualTo(135f);
  }

  @Test
  @DisplayName("an ordinary export's frame is the slope: level in the middle, rising later, falling earlier")
  void slopeFrames() {
    assertThat(ProjectilePose.slopeFrame(0, 8)).isEqualTo(4);
    assertThat(ProjectilePose.slopeFrame(400, 8)).isGreaterThan(4);
    assertThat(ProjectilePose.slopeFrame(-400, 8)).isLessThan(4);
    assertThat(ProjectilePose.slopeFrame(1_000_000, 8)).isEqualTo(7);
    assertThat(ProjectilePose.slopeFrame(-1_000_000, 8)).isZero();
    Scene.Units units = units();
    TickFrame before = tick(0, projectile("Dart", 0, 0, 0, 1000, 0, 1000));
    TickFrame after = tick(1, projectile("Dart", 0, 100, 0, 1000, 0, 1400));
    units.tick(before, 0);
    units.tick(after, 0);
    assertThat(Scene.of(before, after, 1f, units, 0).items().get(1).sprite().frame())
        .isEqualTo(ProjectilePose.slopeFrame(400, 8));
  }

  @Test
  @DisplayName("a use360Frames export turns in the plane too, and its frame is the pitch, reversed for red")
  void spinFrames() {
    // Level flight is three quarters round, and one side runs the other way.
    assertThat(ProjectilePose.spinFrame(0, 500, 8, true)).isEqualTo(6);
    assertThat(ProjectilePose.spinFrame(0, 500, 8, false)).isEqualTo(1);
    assertThat(ProjectilePose.spinFrame(1_000_000, 500, 8, true)).isEqualTo(7);
    Scene.Units units = units();
    TickFrame blue = tick(0, projectile("Spear", 0, 0, 0, 1000, 0, 0));
    units.tick(blue, 0);
    Scene.Sprite shown = first(null, blue, 1f, units);
    assertThat(shown.angle()).isEqualTo(90f);
    assertThat(shown.frame()).isEqualTo(6);
    Scene.Units others = units();
    TickFrame red = tick(0, projectile("Spear", 1, 0, 0, 1000, 0, 0));
    others.tick(red, 0);
    assertThat(first(null, red, 1f, others).angle()).isEqualTo(270f);
  }

  @Test
  @DisplayName("a flying body keeps its clip playing and takes no pitch frame or spin offset")
  void flyingBody() {
    Scene.Units units = units();
    TickFrame frame = tick(0, projectile("Log", 0, 0, 0, 1000, 0, 0));
    units.tick(frame, 0);
    Scene.Sprite shown = first(null, frame, 1f, units);
    assertThat(shown.angle()).isEqualTo(0f);
    assertThat(shown.frame()).isZero();
  }

  @Test
  @DisplayName("a projectile's aim is a point: it turns from where it is, whichever side shot and whichever view")
  void projectileAimIsAPoint() {
    EntityFrame shot =
        entity(9, EntityKind.PROJECTILE, "Arrow", 1, 4000, 20000, EntityState.NONE, 5000, 19000);
    Scene.Units bottomZero = units();
    TickFrame frame = tick(0, shot);
    bottomZero.tick(frame, 0);
    assertThat(Scene.of(null, frame, 1f, bottomZero, 0).items().get(0).sprite().angle()).isEqualTo(45f);
    Scene.Units bottomOne = units();
    bottomOne.tick(frame, 1);
    assertThat(Scene.of(null, frame, 1f, bottomOne, 1).items().get(0).sprite().angle()).isEqualTo(225f);
  }

  @Test
  @DisplayName("the view flipped on a tick: the other side's art, turned, on the same clocks")
  void sameTickInTheOtherView() {
    Scene.Units units = units();
    TickFrame earlier = tick(2, unit(7, 0, 1000, 2000, EntityState.STANDING));
    TickFrame frame =
        tick(
            4,
            unit(7, 0, 1000, 2000, EntityState.STANDING),
            entity(9, EntityKind.PROJECTILE, "Arrow", 1, 4000, 20000, EntityState.NONE, 5000, 19000));
    units.tick(earlier, 0);
    units.tick(frame, 0);
    Scene before = Scene.of(earlier, frame, 1f, units, 0);
    assertThat(spriteOf(before, "Archer").clip()).isEqualTo("u_idle1_1");
    assertThat(spriteOf(before, "Arrow").angle()).isEqualTo(45f);

    units.flipView(1);
    Scene after = Scene.of(earlier, frame, 1f, units, 1);
    assertThat(spriteOf(after, "Archer").clip()).isEqualTo("u_enemy_idle1_1");
    assertThat(spriteOf(after, "Archer").mirrored()).isFalse();
    assertThat(spriteOf(after, "Arrow").angle()).isEqualTo(225f);
    assertThat(spriteOf(after, "Archer").timeMs()).isEqualTo(spriteOf(before, "Archer").timeMs());
    assertThat(spriteOf(after, "Arrow").timeMs()).isEqualTo(spriteOf(before, "Arrow").timeMs());

    Scene.Units turning = directional(Map.of("idle1", 18), Map.of("idle1", 18));
    EntityFrame right =
        new EntityFrame(
            7, EntityKind.TROOP, 0, "Archer", 0, 0, 500, 50, 100, 0, 0, false, false,
            EntityState.STANDING, false, false, false, 0, 0, 100, 0, 0, 0, 0, List.of(), false,
            EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
            ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
            DashTimerFrame.NONE);
    TickFrame later = tick(Facing.CHANGE_LIMIT_TICKS, right);
    turning.tick(tick(0, right), 0);
    turning.tick(later, 0);
    Scene.Sprite ownView = Scene.of(null, later, 1f, turning, 0).items().get(0).sprite();
    assertThat(ownView.clip()).isEqualTo("d_idle1_10");
    assertThat(ownView.mirrored()).isFalse();
    turning.flipView(1);
    Scene.Sprite otherView = Scene.of(null, later, 1f, turning, 1).items().get(0).sprite();
    assertThat(otherView.clip()).isEqualTo("e_idle1_9");
    assertThat(otherView.mirrored()).isTrue();
  }

  /** Whether all the plugin starts on is on the test classpath, which holds it only after a bake. */
  private static boolean artIsBaked() {
    return CrForgeRenderPlugin.class.getResource(ArtLibrary.Baked.ROOT + "roster.json") != null
        && CrForgeRenderPlugin.class.getResource(ArtLibrary.Baked.ROOT + "hud.json") != null
        && CrForgeRenderPlugin.class.getResource(ArtLibrary.Baked.ROOT + "effects.json") != null
        && CrForgeRenderPlugin.class.getResource(ArtLibrary.Baked.ROOT + "arena.json") != null;
  }

  @Test
  @DisplayName("flipping the view with no tick told shows the latest tick for the new view")
  void flipWhilePaused() {
    org.junit.jupiter.api.Assumptions.assumeTrue(artIsBaked());
    List<String> scenes = new ArrayList<>();
    CrForgeRenderPlugin.offline(null, scenes::add, tick -> false);
    try {
      CrForgeRenderPlugin plugin = new CrForgeRenderPlugin();
      plugin.battleStarted(new BattleStart(18000, 32000, 0, List.of(), 0, false));
      PresentContext sideZero = new PresentContext(0, 0, 720, 1280, 0, PresentContext.NO_SELECTION,
          PresentContext.NO_SELECTION, DeployArea.NONE, PlacementPreview.NONE);
      plugin.present(sideZero);
      plugin.tick(
          tick(
              0,
              unit(7, 0, 3000, 5000, EntityState.STANDING),
              entity(
                  9, EntityKind.PROJECTILE, "ArcherArrow", 1, 4000, 20000, EntityState.NONE, 5000,
                  19000)));
      plugin.present(sideZero);
      plugin.present(new PresentContext(0, 0, 720, 1280, 1, PresentContext.NO_SELECTION,
          PresentContext.NO_SELECTION, DeployArea.NONE, PlacementPreview.NONE));
      assertThat(scenes).hasSize(2);
      assertThat(scenes.get(0)).contains("clip=archer1_idle1_").contains("angle=45.0");
      assertThat(scenes.get(1)).contains("clip=archer1_enemy_idle1_").contains("angle=225.0");
    } finally {
      CrForgeRenderPlugin.offline(null, null);
    }
  }

  @Test
  @DisplayName("the plugin reports the camera each refresh drew with, so a drawn unit maps back to its spot")
  void reportsItsCamera() {
    org.junit.jupiter.api.Assumptions.assumeTrue(artIsBaked());
    CrForgeRenderPlugin.offline(null, scene -> {}, tick -> false);
    try {
      CrForgeRenderPlugin plugin = new CrForgeRenderPlugin();
      plugin.battleStarted(new BattleStart(18000, 32000, 0, List.of(), 0, false));
      PresentContext sideZero = new PresentContext(0, 0, 720, 1280, 0, PresentContext.NO_SELECTION,
          PresentContext.NO_SELECTION, DeployArea.NONE, PlacementPreview.NONE);
      plugin.present(sideZero);
      // Nothing is drawn before a tick: the host keeps its own mapping.
      assertThat(plugin.arenaProjection()).isNull();
      plugin.tick(tick(0, unit(7, 0, 3000, 5000, EntityState.STANDING)));
      plugin.present(sideZero);
      ArenaProjection bottom = plugin.arenaProjection();
      HudData.ReplayFraming framing = ArtLibrary.Baked.hud().replayFraming();
      assertThat(bottom).isEqualTo(ArenaCamera.of(framing, 18000, 32000, 720, 1280, 0).projection());
      // The unit's own pixel maps back to where it stands, not to the whole rectangle's mapping.
      assertThat(bottom.x(bottom.pixelX(3000))).isCloseTo(3000f, within(1f));
      assertThat(bottom.y(bottom.pixelY(5000))).isCloseTo(5000f, within(1f));
      assertThat(bottom.pixelX(3000)).isNotCloseTo(3000 * 720 / 18000f, within(1f));
      plugin.present(new PresentContext(0, 0, 720, 1280, 1, PresentContext.NO_SELECTION,
          PresentContext.NO_SELECTION, DeployArea.NONE, PlacementPreview.NONE));
      assertThat(plugin.arenaProjection())
          .isEqualTo(ArenaCamera.of(framing, 18000, 32000, 720, 1280, 1).projection());
      // A new battle drops the last one's camera until it has drawn.
      plugin.battleStarted(new BattleStart(18000, 32000, 0, List.of(), 0, false));
      assertThat(plugin.arenaProjection()).isNull();
    } finally {
      CrForgeRenderPlugin.offline(null, null);
    }
  }

  @Test
  @DisplayName("one flip turns what each unit shows, whatever its limit is doing, and two return the same text")
  void flipThereAndBack() {
    Scene.Units units = directional(Map.of("idle1", 18), Map.of("idle1", 18));
    limitTicks().forEach(frame -> units.tick(frame, 0));
    TickFrame latest = limitTicks().get(2);
    Scene before = Scene.of(null, latest, 1f, units, 0);
    for (int id : new int[] {7, 8, 9}) {
      assertShows(before, id, "d_idle1_10", false);
    }

    units.flipView(1);
    Scene flipped = Scene.of(null, latest, 1f, units, 1);
    for (int id : new int[] {7, 8, 9}) {
      assertShows(flipped, id, "e_idle1_9", true);
    }

    units.flipView(0);
    assertThat(Scene.of(null, latest, 1f, units, 0).text()).isEqualTo(before.text());
  }

  @Test
  @DisplayName("a flip leaves the limit alone: later ticks change when they would have with no flip")
  void flipLeavesTheLimit() {
    Scene.Units units = directional(Map.of("idle1", 18), Map.of("idle1", 18));
    limitTicks().forEach(frame -> units.tick(frame, 0));
    units.flipView(1);

    TickFrame next = tick(21, heading(7, -100, 0), heading(8, -100, 0), heading(9, -100, 0));
    units.tick(next, 1);
    Scene scene = Scene.of(null, next, 1f, units, 1);
    assertShows(scene, 7, "e_idle1_10", false);
    assertShows(scene, 8, "e_idle1_9", true);
    assertShows(scene, 9, "e_idle1_9", true);

    TickFrame fifteenPlusLimit =
        tick(25, heading(7, -100, 0), heading(8, -100, 0), heading(9, -100, 0));
    units.tick(fifteenPlusLimit, 1);
    scene = Scene.of(null, fifteenPlusLimit, 1f, units, 1);
    assertShows(scene, 8, "e_idle1_9", true);
    assertShows(scene, 9, "e_idle1_10", false);

    TickFrame twentyPlusLimit =
        tick(30, heading(7, -100, 0), heading(8, -100, 0), heading(9, -100, 0));
    units.tick(twentyPlusLimit, 1);
    assertShows(Scene.of(null, twentyPlusLimit, 1f, units, 1), 8, "e_idle1_10", false);
  }

  @Test
  @DisplayName("flipping the view there and back with no tick told returns the same scene")
  void flipTwiceWhilePaused() {
    org.junit.jupiter.api.Assumptions.assumeTrue(artIsBaked());
    List<String> scenes = new ArrayList<>();
    SubTickClock still =
        new SubTickClock() {
          @Override
          public void ticked() {}

          @Override
          public float alpha() {
            return 1f;
          }
        };
    CrForgeRenderPlugin.offline(still, scenes::add, tick -> false);
    try {
      CrForgeRenderPlugin plugin = new CrForgeRenderPlugin();
      plugin.battleStarted(new BattleStart(18000, 32000, 0, List.of(), 0, false));
      PresentContext sideZero = new PresentContext(0, 0, 720, 1280, 0, PresentContext.NO_SELECTION,
          PresentContext.NO_SELECTION, DeployArea.NONE, PlacementPreview.NONE);
      PresentContext sideOne = new PresentContext(0, 0, 720, 1280, 1, PresentContext.NO_SELECTION,
          PresentContext.NO_SELECTION, DeployArea.NONE, PlacementPreview.NONE);
      plugin.present(sideZero);
      limitTicks().forEach(plugin::tick);
      plugin.present(sideZero);
      plugin.present(sideOne);
      plugin.present(sideZero);
      assertThat(scenes).hasSize(3);
      assertThat(scenes.get(1)).isNotEqualTo(scenes.get(0));
      assertThat(scenes.get(2)).isEqualTo(scenes.get(0));
    } finally {
      CrForgeRenderPlugin.offline(null, null);
    }
  }

  @Test
  @DisplayName("a projectile standing on its aim keeps the way it moved")
  void projectileAtItsAim() {
    Scene.Units units = units();
    TickFrame before =
        tick(0, entity(9, EntityKind.PROJECTILE, "Arrow", 1, 4000, 20000, EntityState.NONE, 5000, 19000));
    units.tick(before, 0);
    TickFrame there =
        tick(1, entity(9, EntityKind.PROJECTILE, "Arrow", 1, 5000, 19000, EntityState.NONE, 5000, 19000));
    units.tick(there, 0);
    assertThat(first(before, there, 1f, units).angle()).isEqualTo(45f);
  }

  @Test
  @DisplayName("an effect's part starts at its time, and a one-shot ends with its clip")
  void effectPart() {
    Scene.Units units = units();
    for (int tick = 0; tick < 6; tick++) {
      TickFrame frame = tick(tick, entity(9, EntityKind.AREA_EFFECT, "Frost", 0, 0, 0, EntityState.NONE, 0, 0));
      units.tick(frame, 0);
      long sprites =
          Scene.of(null, frame, 1f, units, 0).items().stream().filter(i -> i.sprite() != null).count();
      // Starts at 100 ms, and the clip of 2 frames at 20 fps runs 100 ms.
      assertThat(sprites).isEqualTo(tick >= 2 && tick < 4 ? 1 : 0);
    }
  }

  @Test
  @DisplayName("an area's ScaledEffect parts keep the art's scale and their own, whatever its radius")
  void scaledEffectKeepsItsScale() {
    for (int radius : List.of(1000, 4000)) {
      Scene.Units units = units();
      TickFrame frame =
          tick(
              0,
              new EntityFrame(
                  9, EntityKind.AREA_EFFECT, 0, "Ground", 0, 0, radius, 50, 100, 0, 0, false, false,
                  EntityState.NONE, false, false, false, 0, 0, 0, 100, 0, 0, 0, List.of(), false,
                  EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
                  ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE,
                  false, 0, DashTimerFrame.NONE));
      units.tick(frame, 0);
      List<Float> scales =
          Scene.of(null, frame, 1f, units, 0).items().stream()
              .map(Scene.Item::sprite)
              .filter(sprite -> sprite != null)
              .map(Scene.Sprite::scale)
              .toList();
      // Client 16.402.20 gives the run no radius: 40 game units a clip unit, times the part's own.
      assertThat(scales).containsExactlyInAnyOrder(40f * 87 / 100, 40f);
    }
  }

  @Test
  @DisplayName("a nested clip's clock: shown throughout runs with the root, else from when it joined")
  void nestedClock() {
    ScArt art = ScArt.parse(SC);
    ScArt.Clip partial = art.export("n");
    assertThat(partial.shownForMs(0, 1)).isZero();
    assertThat(partial.shownForMs(0, 2)).isEqualTo(41);
    ScArt.Clip whole = art.export("p");
    assertThat(whole.shownForMs(0, 1)).isEqualTo(-1);
  }

  @Test
  @DisplayName("a child as long as its clip shows the clip's frame when it follows and is on throughout")
  void childFollowsItsClip() {
    ScArt art = ScArt.parse(SC);
    ScArt.Clip clip = art.export("w");
    ScArt.Clip child = art.export("f");
    assertThat(clip.childFrame(0, child, 1, 0, true)).isEqualTo(1);
    assertThat(clip.childFrame(0, child, 1, 0, false)).isZero();
    assertThat(clip.childFrame(1, child, 1, 50, true)).isZero();
  }

  @Test
  @DisplayName("a walk's children run on the clock of its frame, its phase included")
  void runClockHoldsThePhase() {
    boolean anyPhase = false;
    for (int id = 1; id <= 20; id++) {
      Scene.Units units = units();
      TickFrame frame = tick(5, unit(id, 0, 100, 200, EntityState.MOVING));
      units.tick(frame, 0);
      Scene.Sprite sprite = first(null, frame, 1f, units);
      assertThat(sprite.syncChildren()).isFalse();
      assertThat(sprite.timeMs() * 24 / 1000 % 4).isEqualTo(sprite.frame());
      anyPhase |= sprite.timeMs() > 0;
    }
    assertThat(anyPhase).isTrue();
  }

  @Test
  @DisplayName("an attack clip's frame comes from the attack timer: children as long as it follow it")
  void attackChildrenFollowTheFrame() {
    Scene.Units units = units();
    TickFrame frame = tick(5, unit(7, 0, 0, 0, EntityState.ATTACKING));
    units.tick(frame, 0);
    Scene.Sprite sprite = first(null, frame, 1f, units);
    assertThat(sprite.clip()).isEqualTo("u_attack1_1");
    assertThat(sprite.frame()).isEqualTo(2);
    assertThat(sprite.timeMs()).isZero();
    assertThat(sprite.syncChildren()).isTrue();
  }

  @Test
  @DisplayName("the wind-up fires on an attack's first tick when its load time is already in the stretch, then once a cycle")
  void windUpOnTheFirstTick() {
    EffectTable table =
        EffectTable.parse(
            """
            {"ruins":[],"emitters":{},
             "rows":{"Archer":{"CHARACTER":{"columns":{"AttackStartEffect":"windUp"}}}},
             "effects":{"windUp":{"parts":[{"sc":"s","export":"h","timeMs":0,"layer":"Above","scale":100}],
               "scale":100,"loop":false,"forcedMs":0,"follow":false}}}
            """);
    Scene.Units units = units();
    EffectsHook hook = new EffectsHook(table, Roster.parse(ROSTER), LIBRARY, units);
    List<Integer> fired = new ArrayList<>();
    // HitSpeed 900, LoadTime 400, action_frame 14 of 24: the stretch is a cycle's last 525 ms, and
    // the first tick's timer, 450, is already 75 into it, as its frame 2 shows.
    for (int at = 0; at <= 35; at++) {
      TickFrame frame = tick(at, unit(7, 0, 0, 0, EntityState.ATTACKING));
      units.tick(frame, 0);
      hook.tick(frame, 0);
      int shown = at;
      hook.paint(1f, 0, (layer, sprite) -> fired.add(shown));
    }
    assertThat(fired).containsExactly(0, 17, 35);
  }

  /** The ticks the wind-up shows on, for an Archer told on each tick from 0. */
  private static List<Integer> windUpTicks(List<EntityFrame> told) {
    EffectTable table =
        EffectTable.parse(
            """
            {"ruins":[],"emitters":{},
             "rows":{"Archer":{"CHARACTER":{"columns":{"AttackStartEffect":"windUp"}}}},
             "effects":{"windUp":{"parts":[{"sc":"s","export":"h","timeMs":0,"layer":"Above","scale":100}],
               "scale":100,"loop":false,"forcedMs":0,"follow":false}}}
            """);
    Scene.Units units = units();
    EffectsHook hook = new EffectsHook(table, Roster.parse(ROSTER), LIBRARY, units);
    List<Integer> fired = new ArrayList<>();
    for (int at = 0; at < told.size(); at++) {
      TickFrame frame = tick(at, told.get(at));
      units.tick(frame, 0);
      hook.tick(frame, 0);
      int shown = at;
      hook.paint(1f, 0, (layer, sprite) -> fired.add(shown));
    }
    return fired;
  }

  @Test
  @DisplayName("under a speed buff the wind-up follows the battle's faster timer, once a cycle")
  void windUpUnderASpeedBuff() {
    // The battle's timer steps 70 ms a tick from 470: the stretch from 375 into each 900 ms cycle is
    // entered at 470 (tick 0), 1310 (tick 12) and 2220 (tick 25); at 50 a tick it would be 0, 17, 35.
    List<EntityFrame> told = new ArrayList<>();
    for (int at = 0; at <= 30; at++) {
      told.add(AttackTimeTest.told(unit(7, 0, 0, 0, EntityState.ATTACKING), 470 + 70 * at, 900, 400));
    }
    assertThat(windUpTicks(told)).containsExactly(0, 12, 25);
  }

  @Test
  @DisplayName("through a retarget the wind-up follows the timer the battle kept, not one restarted")
  void windUpThroughARetarget() {
    // Attacking from 450 to the hit at 900 (tick 9), a tick retargeting, then attacking again with
    // the timer the battle kept going, 950: past the stretch, so no wind-up there, as a timer
    // restarted at the load time would give; the next is as the timer reaches 1275, on tick 18.
    List<EntityFrame> told = new ArrayList<>();
    for (int at = 0; at <= 20; at++) {
      EntityState state = at == 10 ? EntityState.STANDING : EntityState.ATTACKING;
      int timer = at < 10 ? 450 + 50 * at : at == 10 ? 900 : 950 + 50 * (at - 11);
      told.add(AttackTimeTest.told(unit(7, 0, 0, 0, state), timer, 900, 400));
    }
    assertThat(windUpTicks(told)).containsExactly(0, 18);
  }

  @Test
  @DisplayName("an attack clip shows the battle's timer through a retarget and a speed buff")
  void attackClipFollowsTheToldTimer() {
    Scene.Units units = units();
    // Back to attacking after a retarget, the battle's timer kept at 700: frame 8 of the wind-up,
    // where a timer restarted at the load time would show frame 2.
    TickFrame back = tick(6, AttackTimeTest.told(unit(7, 0, 0, 0, EntityState.ATTACKING), 700, 900, 400));
    units.tick(back, 0);
    assertThat(first(null, back, 1f, units).frame()).isEqualTo(8).isEqualTo(ClipClock.attackFrame(700, 900, 1000, 24, 14));
    // A buffed timer crossing the hit at 960 on the tick after: the clip is past its label as the
    // battle hits, where 50 ms a tick would still be winding up.
    TickFrame hit = tick(7, AttackTimeTest.told(unit(7, 0, 0, 0, EntityState.ATTACKING), 960, 900, 400));
    units.tick(hit, 0);
    assertThat(first(back, hit, 1f, units).frame()).isEqualTo(15);
  }

  /**
   * The ticks a footstep shows on, for a unit told on each tick from 0, its run clip two frames at
   * 20 fps, one a tick, each a label, so every tick of a run passes one. Both directions show it.
   */
  private static List<Integer> footstepTicks(String roster, List<EntityFrame> told) {
    EffectTable table =
        EffectTable.parse(
            """
            {"ruins":[],"emitters":{},
             "rows":{"Archer":{"CHARACTER":{"columns":{"MoveEffect":"step"}}}},
             "effects":{"step":{"parts":[{"sc":"s","export":"h","timeMs":0,"layer":"Above","scale":100}],
               "scale":100,"loop":false,"forcedMs":0,"follow":false}}}
            """);
    ScArt art =
        ScArt.parse(
            SC.replace("\"u_run1_1\":2", "\"u_run1_1\":2,\"u_run1_2\":2")
                .replace(
                    "\"2\":{\"fps\":24,\"labels\":{},\"children\":[],\"blend\":[],\"frames\":[[],[],[],[]]}",
                    "\"2\":{\"fps\":20,\"labels\":{\"action_frame1\":0,\"action_frame2\":1},\"children\":[],"
                        + "\"blend\":[],\"frames\":[[],[]]}"));
    ArtLibrary library =
        new ArtLibrary() {
          @Override
          public ScArt art(String sc) {
            return art;
          }

          @Override
          public byte[] atlas(String file) {
            throw new UnsupportedOperationException();
          }
        };
    Scene.Units units = new Scene.Units(Roster.parse(roster), library);
    EffectsHook hook = new EffectsHook(table, Roster.parse(roster), library, units);
    List<Integer> fired = new ArrayList<>();
    for (int at = 0; at < told.size(); at++) {
      TickFrame frame = tick(at, told.get(at));
      units.tick(frame, 0);
      hook.tick(frame, 0);
      int shown = at;
      hook.paint(1f, 0, (layer, sprite) -> fired.add(shown));
    }
    return fired;
  }

  @Test
  @DisplayName("a footstep fires as the run clip passes a label, and not as its clock restarts between two run states")
  void footstepsSkipARestart() {
    // Six ticks moving, then pathfinding, which a row with IngamePathfindVisible runs through: the
    // same clip, its clock restarted on tick 6 at a frame other than the one before, which is no
    // label passed.
    String roster = ROSTER.replace("\"deployTimeMs\":1000,", "\"deployTimeMs\":1000,\"ingamePathfindVisible\":true,");
    List<EntityFrame> told = new ArrayList<>();
    for (int at = 0; at <= 9; at++) {
      told.add(unit(7, 0, 0, 0, at < 6 ? EntityState.MOVING : EntityState.INGAME_PATHFIND));
    }
    assertThat(footstepTicks(roster, told)).containsExactly(1, 2, 3, 4, 5, 7, 8, 9);
  }

  @Test
  @DisplayName("a footstep fires as the run clip passes a label on the tick the unit turns, its run going on")
  void footstepsAcrossATurn() {
    // Two run directions: heading down the arena shows the first, across it the second, from tick 3.
    String roster = ROSTER.replace("\"run1\":[1]", "\"run1\":[1,2]");
    List<EntityFrame> told = new ArrayList<>();
    for (int at = 0; at <= 5; at++) {
      told.add(
          new EntityFrame(
              7, EntityKind.TROOP, 0, "Archer", 0, 0, 500, 50, 100, 0, 0, false, false, EntityState.MOVING,
              false, false, false, 0, 0, at < 3 ? 0 : 100, at < 3 ? 100 : 0, 0, 0, 0, List.of(),
              false, EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
              ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false,
              0, DashTimerFrame.NONE));
    }
    assertThat(footstepTicks(roster, told)).containsExactly(1, 2, 3, 4, 5);
  }

  @Test
  @DisplayName("a deploy clip's frame runs over DeployTime: children as long as it follow it")
  void deployChildrenFollowTheFrame() {
    String roster = ROSTER.replace("\"blueClips\":{\"tokens\":{\"idle1\"", "\"blueClips\":{\"tokens\":{\"deploy1\":[1],\"idle1\"");
    Scene.Units units = new Scene.Units(Roster.parse(roster), LIBRARY);
    units.tick(tick(0, unit(7, 0, 0, 0, EntityState.DEPLOYING)), 0);
    TickFrame frame = tick(10, unit(7, 0, 0, 0, EntityState.DEPLOYING));
    units.tick(frame, 0);
    Scene.Sprite sprite = first(null, frame, 1f, units);
    assertThat(sprite.clip()).isEqualTo("u_deploy1_1");
    assertThat(sprite.frame()).isEqualTo(2);
    assertThat(sprite.timeMs()).isEqualTo(500);
    assertThat(sprite.syncChildren()).isTrue();
  }

  @Test
  @DisplayName("a shield's art shows while the battle says one holds, and a top part over the body")
  void shieldAndTop() {
    String roster =
        ROSTER.replace(
            "\"redClips\":{\"tokens\":{\"idle1\":[1]}}}",
            "\"redClips\":{\"tokens\":{\"idle1\":[1]}},\"blueShield\":\"u_enemy\","
                + "\"blueShieldClips\":{\"tokens\":{\"idle1\":[1]}},\"blueTop\":\"b\"}");
    Scene.Units units = new Scene.Units(Roster.parse(roster), LIBRARY);
    EntityFrame shielded =
        new EntityFrame(
            7, EntityKind.TROOP, 0, "Archer", 0, 0, 500, 50, 100, 10, 10, false, false,
            EntityState.STANDING, false, false, false, 0, 0, 0, 100, 0, 0, 0, List.of(), false,
            EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
            ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
            DashTimerFrame.NONE);
    TickFrame frame = tick(0, shielded);
    units.tick(frame, 0);
    List<Scene.Item> items = Scene.of(null, frame, 1f, units, 0).items();
    assertThat(items.get(0).sprite().clip()).isEqualTo("u_enemy_idle1_1");
    assertThat(items.get(1).sprite().clip()).isEqualTo("b");
  }

  @Test
  @DisplayName("a flying row's art and bar lift by the height the battle tells, and not once it holds it down")
  void liftFollowsTheBattlesAir() {
    String roster =
        ROSTER.replace(
            "\"scalePercent\":87,", "\"scalePercent\":87,\"flyingHeight\":3000,\"blueTop\":\"b\",");
    Scene.Units units = new Scene.Units(Roster.parse(roster), LIBRARY);
    for (boolean air : new boolean[] {true, false}) {
      TickFrame frame =
          tick(
              0,
              leap(
                  new EntityFrame(
                      7, EntityKind.TROOP, 0, "Archer", 0, 0, 500, 50, 100, 0, 0, air, false,
                      EntityState.STANDING, false, false, false, 0, 0, 0, 100, 0, 0, 0, List.of(),
                      false, EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
                      ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE,
                      false, 0, DashTimerFrame.NONE),
                  air ? 3000 : 0,
                  DashTimerFrame.NONE));
      units.tick(frame, 0);
      List<Scene.Item> items = Scene.of(null, frame, 1f, units, 0).items();
      // The projection shows half the height.
      int lift = air ? 1500 : 0;
      assertThat(items.get(0).sprite().lift()).isEqualTo(lift);
      assertThat(items.get(1).sprite().lift()).isEqualTo(lift);
      assertThat(items.get(2).bar().lift()).isEqualTo(lift);
    }
  }

  @Test
  @DisplayName("a pick lands on a character's own art, body and top and stand-in, not its bar or a shot's art")
  void ownArtIsWhatAPickTakes() {
    String roster =
        ROSTER.replace(
            "\"scalePercent\":87,", "\"scalePercent\":87,\"flyingHeight\":3000,\"blueTop\":\"b\",");
    Scene.Units units = new Scene.Units(Roster.parse(roster), LIBRARY);
    EntityFrame flyer =
        leap(
            new EntityFrame(
                7, EntityKind.TROOP, 0, "Archer", 4000, 9000, 500, 50, 100, 0, 0, true, false,
                EntityState.STANDING, false, false, false, 0, 0, 0, 100, 0, 0, 0, List.of(), false,
                EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
                ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE,
                false, 0, DashTimerFrame.NONE),
            3000,
            DashTimerFrame.NONE);
    EntityFrame unknown =
        new EntityFrame(
            8, EntityKind.BUILDING, 1, "Unknown", 6000, 9000, 500, 50, 100, 0, 0, false, false,
            EntityState.NONE, false, false, false, 0, 0, 0, 0, 0, 0, 0, List.of(), false,
            EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
            ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
            DashTimerFrame.NONE);
    TickFrame frame = tick(0, flyer, unknown, projectile("Dart", 0, 4000, 8000, 4000, 9000, 1000));
    units.tick(frame, 0);
    Scene scene = Scene.of(null, frame, 1f, units, 0);
    List<Integer> own = new ArrayList<>();
    for (Scene.Item item : scene.items()) {
      boolean isOwn = scene.isOwnArt(item);
      if (item.bar() != null || item.silhouette() != null) {
        assertThat(isOwn).as("a bar or a shadow: %s", item).isFalse();
      } else if (item.sprite() != null) {
        assertThat(isOwn).as("%s", item.sprite()).isEqualTo(item.sprite().id() == 7);
        if (isOwn) {
          own.add(item.sprite().id());
          assertThat(item.sprite().lift()).isEqualTo(1500);
        }
      } else if (item.placeholder() != null) {
        assertThat(isOwn).as("%s", item.placeholder()).isEqualTo(item.placeholder().id() == 8);
        if (isOwn) {
          own.add(item.placeholder().id());
        }
      }
    }
    // The flyer's body and the top its row draws over it, and the building's stand-in.
    assertThat(own).containsExactlyInAnyOrder(7, 7, 8);
  }

  @Test
  @DisplayName("a shot at a flyer lands where the flyer is drawn: both lift by the same projection")
  void shotMeetsAFlyer() {
    String roster = ROSTER.replace("\"scalePercent\":87,", "\"scalePercent\":87,\"flyingHeight\":3000,");
    Scene.Units units = new Scene.Units(Roster.parse(roster), LIBRARY);
    EntityFrame flyer =
        leap(
            new EntityFrame(
                7, EntityKind.TROOP, 1, "Archer", 4000, 9000, 500, 50, 100, 0, 0, true, false,
                EntityState.STANDING, false, false, false, 0, 0, 0, 100, 0, 0, 0, List.of(), false,
                EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
                ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE,
                false, 0, DashTimerFrame.NONE),
            3000,
            DashTimerFrame.NONE);
    // The battle's homing shot ends at its target's place and height (ProjectileFlight.snapToTarget).
    EntityFrame shot = projectile("Dart", 0, 4000, 9000, 4000, 9000, 3000);
    TickFrame frame = tick(0, flyer, shot);
    units.tick(frame, 0);
    List<Scene.Item> items = Scene.of(null, frame, 1f, units, 0).items();
    Scene.Sprite flyerArt = sprite(items, "Archer");
    Scene.Sprite shotArt = sprite(items, "q");
    assertThat(shotArt.lift()).isEqualTo(flyerArt.lift()).isEqualTo(1500);
  }

  @Test
  @DisplayName("a stand-in shot shows at its height through the same projection, tweened, and nothing else lifts")
  void standInShotLifts() {
    Scene.Units units = units();
    EntityFrame flyer =
        new EntityFrame(
            8, EntityKind.TROOP, 1, "Unknown", 4000, 9000, 500, 50, 100, 0, 0, true, false,
            EntityState.STANDING, false, false, false, 0, 0, 0, 100, 0, 0, 0, List.of(), false,
            EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
            ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
            DashTimerFrame.NONE);
    TickFrame before = tick(0, flyer, projectile("NoArt", 0, 4000, 8000, 4000, 9000, 1000));
    TickFrame after = tick(1, flyer, projectile("NoArt", 0, 4000, 9000, 4000, 9000, 3000));
    units.tick(before, 0);
    units.tick(after, 0);
    List<Scene.Item> items = Scene.of(null, after, 1f, units, 0).items();
    assertThat(placeholder(items, "NoArt").lift()).isEqualTo(Projection.lift(3000)).isEqualTo(1500);
    assertThat(placeholder(items, "Unknown").lift()).isZero();
    assertThat(placeholder(Scene.of(before, after, 0.5f, units, 0).items(), "NoArt").lift())
        .isEqualTo(Projection.lift(2000));
  }

  private static Scene.Placeholder placeholder(List<Scene.Item> items, String name) {
    return items.stream()
        .map(Scene.Item::placeholder)
        .filter(p -> p != null && p.name().equals(name))
        .findFirst()
        .orElseThrow();
  }

  private static Scene.Sprite sprite(List<Scene.Item> items, String rowOrClip) {
    return items.stream()
        .map(Scene.Item::sprite)
        .filter(s -> s != null && (s.row().equals(rowOrClip) || s.clip().equals(rowOrClip)))
        .findFirst()
        .orElseThrow();
  }

  @Test
  @DisplayName("a side's directions come from its fullest token: a shorter idle does not halve its walk")
  void directionsFromTheFullestToken() {
    Map<String, Integer> full = Map.of("idle1", 18, "run1", 18);
    Map<String, Integer> shortIdle = Map.of("idle1", 9, "run1", 18);
    Scene.Units units = directional(full, shortIdle);
    assertThat(clipOf(units, 0, EntityState.MOVING, 100, 0)).isEqualTo("d_run1_10");
    assertThat(clipOf(units, 1, EntityState.MOVING, 100, 0)).isEqualTo("e_run1_10");
    assertThat(clipOf(units, 1, EntityState.MOVING, 0, -100)).isEqualTo("e_run1_18");
  }

  @Test
  @DisplayName("a token with fewer digits stops at its last, and never shows another direction's digit")
  void shorterTokenStopsAtItsLast() {
    Map<String, Integer> shortIdle = Map.of("idle1", 9, "run1", 18);
    Scene.Units dart = directional(Map.of("idle1", 18), shortIdle);
    assertThat(clipOf(dart, 1, EntityState.STANDING, 100, 0)).isEqualTo("e_idle1_9");
    Map<String, Integer> buffer = Map.of("idle1", 9, "ability1", 8, "attack1", 1);
    Scene.Units units = directional(buffer, Map.of("idle1", 9));
    assertThat(clipOf(units, 0, EntityState.CASTING, 100, 0)).isEqualTo("d_ability1_5");
    assertThat(clipOf(units, 0, EntityState.STANDING, 100, 0)).isEqualTo("d_idle1_5");
    assertThat(clipOf(units, 0, EntityState.CASTING, 0, -100)).isEqualTo("d_ability1_8");
    assertThat(clipOf(units, 0, EntityState.ATTACKING, 100, 0)).isEqualTo("d_attack1_1");
  }

  @Test
  @DisplayName("the same ticks give the same scene text")
  void deterministic() {
    String[] runs = new String[2];
    for (int run = 0; run < 2; run++) {
      Scene.Units units = units();
      TickFrame before = tick(1, unit(7, 0, 1000, 2000, EntityState.MOVING), tower(1));
      TickFrame after = tick(2, unit(7, 0, 1100, 2200, EntityState.ATTACKING), tower(1));
      units.tick(before, 0);
      units.tick(after, 0);
      runs[run] = Scene.of(before, after, 1f / 3, units, 0).text();
    }
    assertThat(runs[0]).isEqualTo(runs[1]);
  }

  @Test
  @DisplayName("ServiceLoader finds the plugin by the id the host logs")
  void serviceLoader() {
    assertThat(ServiceLoader.load(PresentationPlugin.class))
        .singleElement()
        .satisfies(plugin -> assertThat(plugin.id()).isEqualTo("crforge-render"));
  }

  @Test
  @DisplayName("without baked art the plugin refuses to start, so the host falls back")
  void noArtRefused() {
    // The test classpath holds the plugin's resources only when a bake ran; skip the claim then.
    org.junit.jupiter.api.Assumptions.assumeTrue(
        CrForgeRenderPlugin.class.getResource(ArtLibrary.Baked.ROOT + "roster.json") == null);
    assertThatThrownBy(
            () ->
                new CrForgeRenderPlugin()
                    .battleStarted(
                        new org.crforge.presentation.BattleStart(18000, 32000, 0, List.of(), 0, false)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("run the bake");
  }

  @Test
  void a_sprite_with_no_look_prints_as_a_record_did_so_scene_hashes_hold() {
    Scene.Sprite plain = new Scene.Sprite(7, 0, "Knight", "chr", "idle", 3, false, 1.5f, 2f, 0, 40f, 0f, 150, 1f, true);
    assertThat(plain.toString())
        .isEqualTo(
            "Sprite[id=7, side=0, row=Knight, sc=chr, clip=idle, frame=3, mirrored=false, x=1.5, y=2.0, lift=0,"
                + " scale=40.0, angle=0.0, timeMs=150, alpha=1.0, syncChildren=true]");
    Look cold = new Look(255, 255, 255, 250, 0, 50, 160, 1, 0, 0, 1, 0, 0);
    assertThat(plain.withLook(cold).toString())
        .isEqualTo(plain.toString().replace("syncChildren=true]", "syncChildren=true, look=" + cold + "]"));
  }

  @Test
  void a_beam_turns_its_clip_s_x_to_its_target_and_stretches_it_to_cover_the_way() {
    // 6400 game units up the screen at 40 a clip unit is 160 clip units, twice its width of 80.
    float[] up = SceneRenderer.beam(new crforgerender.effects.Reach(0, -6400, 80), 40, 1, 1, 0, 100, 200);
    // The clip's x maps to 80 game units up the arena a clip unit; its y keeps its scale, along the arena's x.
    assertThat(up[0]).isCloseTo(0f, org.assertj.core.data.Offset.offset(1e-3f));
    assertThat(up[1]).isCloseTo(80f, org.assertj.core.data.Offset.offset(1e-3f));
    assertThat(up[2]).isCloseTo(40f, org.assertj.core.data.Offset.offset(1e-3f));
    assertThat(up[3]).isCloseTo(0f, org.assertj.core.data.Offset.offset(1e-3f));
    assertThat(List.of(up[4], up[5])).containsExactly(100f, 200f);
    // Under a camera where a clip unit covers less across than along, the turn is taken in clip units:
    // a way of equal game units across and down is more clip units across, so turned under 45 degrees.
    float[] slant = SceneRenderer.beam(new crforgerender.effects.Reach(1000, 1000, -1), 40, 0.8f, 1, 0, 0, 0);
    double clipAngle = StrictMath.atan2(1000 / 40.0, 1000 / (40 * 0.8));
    assertThat(clipAngle).isLessThan(StrictMath.PI / 4);
    assertThat((double) slant[0]).isCloseTo(StrictMath.cos(clipAngle) * 40 * 0.8, org.assertj.core.data.Offset.offset(1e-3));
    assertThat((double) slant[1]).isCloseTo(-StrictMath.sin(clipAngle) * 40, org.assertj.core.data.Offset.offset(1e-3));
  }

  @Test
  void a_look_s_colour_is_the_clip_s_parent_colour_with_the_sprite_s_alpha() {
    Look cold = new Look(255, 200, 255, 250, 0, 50, 160, 1, 0, 0, 1, 0, 0);
    assertThat(SceneRenderer.lookColor(cold, 0.5f)).containsExactly(255, 200, 255, 125, 0, 50, 160);
  }

  @Test
  @DisplayName("a deploy ghost's unit stands in its side's idle art at its creation point, at the ghost's alpha")
  void ghost() {
    Scene.Units units = units();
    Scene.Sprite blue = units.ghost("Archer", 0, 4500, 6500, 3, 0.75f, null);
    assertThat(blue.clip()).isEqualTo("u_idle1_1");
    assertThat(blue.x()).isEqualTo(4500);
    assertThat(blue.y()).isEqualTo(6500);
    assertThat(blue.alpha()).isEqualTo(0.75f);
    assertThat(blue.id()).isEqualTo(Scene.Units.GHOST_ID);
    assertThat(units.ghost("Archer", 1, 4500, 25500, 3, 1f, null).clip()).isEqualTo("u_enemy_idle1_1");
    // A building's own clip; no ghost for a row with no 2D art of its own, or none at all.
    assertThat(units.ghost("Hut", 0, 9000, 6000, 3, 1f, null).clip()).isEqualTo("b");
    assertThat(units.ghost("Frost", 0, 9000, 6000, 3, 1f, null)).isNull();
    assertThat(units.ghost("Nobody", 0, 9000, 6000, 3, 1f, null)).isNull();
  }

  @Test
  @DisplayName("a deploy ghost's unit faces the other side's King tower")
  void ghostFacesTheLeader() {
    // Three directions, every one on the same export, so the facing shows in the clip index's mirror.
    String roster =
        ROSTER.replace("\"blueClips\":{\"tokens\":{\"idle1\":[1]", "\"blueClips\":{\"tokens\":{\"idle1\":[1,1,1]");
    Scene.Units units = new Scene.Units(Roster.parse(roster), LIBRARY);
    // Straight up the arena: the forward view, unmirrored.
    assertThat(units.ghost("Archer", 0, 9000, 6000, 3, 1f, new int[] {9000, 29000}).mirrored()).isFalse();
    // A King tower to the left on screen, from the bottom side: mirrored; to the right: not.
    assertThat(units.ghost("Archer", 0, 9000, 6000, 3, 1f, new int[] {1000, 6000}).mirrored()).isTrue();
    assertThat(units.ghost("Archer", 0, 9000, 6000, 3, 1f, new int[] {17000, 6000}).mirrored()).isFalse();
  }

  @Test
  @DisplayName("a ghost's leader is the other side's King tower, or none")
  void ghostLeader() {
    EntityFrame king =
        new EntityFrame(
            5, EntityKind.TOWER, 1, "KingTower", 9000, 29000, 1000, 4000, 4000, 0, 0, false, true,
            EntityState.STANDING, false, false, false, 0, 0, 0, 0, 0, 0, 0, List.of(), false,
            EntityFrame.NO_LEVEL, AttackFrame.NONE, EntityFrame.NO_CHARGE, false,
            ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(), MakerFrame.NONE, false, 0,
            DashTimerFrame.NONE);
    TickFrame frame = tick(0, king);
    assertThat(CrForgeRenderPlugin.leader(frame, 0)).containsExactly(9000, 29000);
    assertThat(CrForgeRenderPlugin.leader(frame, 1)).isNull();
    assertThat(CrForgeRenderPlugin.leader(null, 0)).isNull();
  }

  /** A Mega Knight-like row: idle, run and a jump1 whose 85 frames carry the dash labels. */
  private static Scene.Units leaper(int jumpHeight) {
    String sc =
        SC.replace("\"q\":9,", "\"q\":9,\"m_jump1_1\":10,\"m_idle1_1\":1,\"m_run1_1\":2,")
            .replace(
                "\"9\":{",
                "\"10\":{\"fps\":60,\"labels\":{\"charge_start\":0,\"charge_end\":13,"
                    + "\"jump_start\":14,\"jump_end\":53,\"recover_start\":54,\"recover_end\":84},"
                    + "\"children\":[],\"blend\":[],\"frames\":[[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[],[]]},\"9\":{");
    ScArt art = ScArt.parse(sc);
    ArtLibrary library =
        new ArtLibrary() {
          @Override
          public ScArt art(String file) {
            return art;
          }

          @Override
          public byte[] atlas(String file) {
            throw new UnsupportedOperationException();
          }
        };
    String roster =
        "{\"rows\":{\"Archer\":{\"kind\":\"CHARACTER\",\"sc\":\"s\",\"blue\":\"m\",\"red\":\"m\","
            + "\"hitSpeedMs\":1700,\"loadTimeMs\":1200,"
            + "\"dash\":{\"cooldownMs\":900,\"constantTimeMs\":800,\"landingTimeMs\":300,\"jumpHeight\":"
            + jumpHeight + "},"
            + "\"blueClips\":{\"tokens\":{\"idle1\":[1],\"run1\":[1],\"jump1\":[1]}},"
            + "\"redClips\":{\"tokens\":{\"idle1\":[1],\"run1\":[1],\"jump1\":[1]}}}}}";
    return new Scene.Units(Roster.parse(roster), library);
  }

  private static TickFrame dashTick(int tick, EntityState state, DashTimerFrame timers) {
    return dashTick(tick, state, 0, timers);
  }

  private static TickFrame dashTick(int tick, EntityState state, int height, DashTimerFrame timers) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(leap(unit(7, 0, 0, 0, state), height, timers)), false, 0, List.of(),
        0, 0, 0, 0, 0, List.of(), List.of(), List.of(), List.of(), List.of());
  }

  private static DashTimerFrame windUp(int ms) {
    return new DashTimerFrame(ms, 0, 0);
  }

  /** The entity as told, with a character height and dash timers (fork PR #23). */
  private static EntityFrame leap(EntityFrame e, int characterHeight, DashTimerFrame timers) {
    return new EntityFrame(
        e.id(), e.kind(), e.side(), e.name(), e.x(), e.y(), e.radius(), e.hitPoints(), e.maxHitPoints(),
        e.shield(), e.maxShield(), e.air(), e.king(), e.state(), e.deploying(), e.hidden(), e.hasTarget(),
        e.targetX(), e.targetY(), e.headingX(), e.headingY(), e.aimX(), e.aimY(), e.height(), e.statuses(),
        e.isClone(), e.level(), e.attack(), e.chargeProgress(), e.charging(), e.forcedAnimation(),
        e.carrierId(), e.animationParameters(), e.maker(), e.warping(), characterHeight, timers);
  }

  private static Scene.Sprite shown(Scene.Units units, TickFrame frame) {
    units.tick(frame, 0);
    return first(null, frame, 1f, units);
  }

  @Test
  @DisplayName("a dash shows the run variant by its told timers: charge in the wind-up, jump in flight, recover after")
  void aDashShowsTheVariantByItsLabels() {
    // The Mega Knight's timers as the fork tells them (fork PR #23's live drive): DashCooldown 900,
    // DashConstantTime 800, DashLandingTime 300.
    Scene.Units units = leaper(3000);
    assertThat(shown(units, dashTick(100, EntityState.MOVING, DashTimerFrame.NONE)).clip()).isEqualTo("m_run1_1");
    Scene.Sprite windUp = shown(units, dashTick(101, EntityState.MOVING, windUp(850)));
    assertThat(windUp.clip()).isEqualTo("m_jump1_1");
    assertThat(windUp.frame()).isEqualTo(13 * 50 / 900);
    assertThat(shown(units, dashTick(117, EntityState.MOVING, windUp(50))).frame()).isEqualTo(13 * 850 / 900);
    Scene.Sprite start =
        shown(units, dashTick(118, EntityState.DASHING, new DashTimerFrame(0, 750, 0)));
    assertThat(start.clip()).isEqualTo("m_jump1_1");
    assertThat(start.frame()).isEqualTo(14 + 50 * 39 / 800);
    assertThat(shown(units, dashTick(126, EntityState.DASHING, new DashTimerFrame(0, 350, 0))).frame())
        .isEqualTo(14 + 450 * 39 / 800);
    assertThat(shown(units, dashTick(134, EntityState.DASHING, new DashTimerFrame(0, -50, 100))).frame())
        .isEqualTo(54 + 30 * 100 / 300);
    assertThat(shown(units, dashTick(137, EntityState.DASHING, new DashTimerFrame(0, -50, 250))).frame())
        .isEqualTo(54 + 30 * 250 / 300);
    assertThat(shown(units, dashTick(138, EntityState.MOVING, new DashTimerFrame(0, -50, 0))).clip())
        .isEqualTo("m_run1_1");
  }

  @Test
  @DisplayName("a wind-up shows idle for a row without JumpHeight while its told timer runs, and ends as it is cleared")
  void aWindUpWithoutJumpHeightShowsIdle() {
    Scene.Units units = leaper(0);
    assertThat(shown(units, dashTick(101, EntityState.MOVING, windUp(850))).clip()).isEqualTo("m_idle1_1");
    assertThat(shown(units, dashTick(105, EntityState.MOVING, windUp(650))).clip()).isEqualTo("m_idle1_1");
    // The battle clears the timer before its dash (a target lost): the run shows again.
    assertThat(shown(units, dashTick(106, EntityState.MOVING, DashTimerFrame.NONE)).clip()).isEqualTo("m_run1_1");
  }

  @Test
  @DisplayName("a DASHING unit whose wind-up timer the dash's start reloaded shows its variant's charge frames")
  void aReloadedTimerShowsTheChargeInDashing() {
    // A row without DashLandingTime reloads its timer with DashCooldown at the dash's start.
    Scene.Units units = leaper(0);
    Scene.Sprite start = shown(units, dashTick(118, EntityState.DASHING, windUp(800)));
    assertThat(start.clip()).isEqualTo("m_jump1_1");
    assertThat(start.frame()).isEqualTo(13 * 100 / 900);
  }

  @Test
  @DisplayName("a character shows at half its told height, tweened between ticks, and its bar with it")
  void aCharacterShowsAtItsToldHeight() {
    Scene.Units units = leaper(3000);
    TickFrame before = dashTick(102, EntityState.DASHING, 1000, new DashTimerFrame(0, 650, 0));
    TickFrame after = dashTick(103, EntityState.DASHING, 1500, new DashTimerFrame(0, 600, 0));
    units.tick(before, 0);
    assertThat(first(null, before, 1f, units).lift()).isEqualTo(500);
    units.tick(after, 0);
    assertThat(first(before, after, 0.5f, units).lift()).isEqualTo(625);
    assertThat(first(before, after, 1f, units).lift()).isEqualTo(750);
    assertThat(units.lift(after.entities().get(0))).isEqualTo(750);
  }
}
