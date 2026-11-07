package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.ArrayList;
import java.util.List;
import org.crforge.presentation.AbilityFrame;
import org.crforge.presentation.CardFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.SideFrame;
import org.crforge.presentation.TickFrame;
import org.junit.jupiter.api.Test;

class HudTest {

  private static final CardFrame KNIGHT = new CardFrame("Knight", 3, 11, false, true, 0, 0, false);

  private static SideFrame side(int side, int elixir, int crowns) {
    return new SideFrame(
        side, elixir, elixir / 10_000, crowns, List.of(KNIGHT, CardFrame.NONE), KNIGHT, List.<AbilityFrame>of(), 0);
  }

  private static TickFrame frame(int tick, int leftMs, int rate, boolean overtime) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(), overtime, rate,
        List.of(side(0, 50_000, 1), side(1, 100_000, 2)), overtime ? 1 : 0, leftMs, 0, 0, 0);
  }

  @Test
  void clockRoundsUpAndPadsItsSeconds() {
    Hud.Tracker tracker = new Hud.Tracker();
    assertThat(tracker.of(frame(0, 180_000, 1, false), 0).clock()).isEqualTo("3:00");
    assertThat(tracker.of(frame(1, 179_950, 1, false), 0).clock()).isEqualTo("3:00");
    assertThat(tracker.of(frame(2, 179_000, 1, false), 0).clock()).isEqualTo("2:59");
    assertThat(tracker.of(frame(3, 9_001, 1, false), 0).clock()).isEqualTo("0:10");
    assertThat(tracker.of(frame(4, 0, 1, false), 0).clock()).isEqualTo("0:00");
  }

  @Test
  void multiplierIsHiddenAtTheOpeningRate() {
    Hud.Tracker tracker = new Hud.Tracker();
    assertThat(tracker.of(frame(0, 1000, 1, false), 0).multiplier()).isNull();
    assertThat(tracker.of(frame(1, 1000, 2, false), 0).multiplier()).isEqualTo("x2");
    assertThat(tracker.of(frame(2, 1000, 3, true), 0).multiplier()).isEqualTo("x3");
  }

  @Test
  void rateAgeCountsFromTheChangeButNotFromTheFirstFrame() {
    Hud.Tracker tracker = new Hud.Tracker();
    assertThat(tracker.of(frame(100, 1000, 2, false), 0).rateAgeTicks()).isGreaterThan(1000);
    assertThat(tracker.of(frame(101, 1000, 3, false), 0).rateAgeTicks()).isZero();
    assertThat(tracker.of(frame(104, 1000, 3, false), 0).rateAgeTicks()).isEqualTo(3);
  }

  @Test
  void panelsPutTheViewsBottomSideFirst() {
    Hud bottomZero = new Hud.Tracker().of(frame(0, 1000, 1, false), 0);
    assertThat(bottomZero.panels()).extracting(Hud.Panel::side).containsExactly(0, 1);
    Hud bottomOne = new Hud.Tracker().of(frame(0, 1000, 1, false), 1);
    assertThat(bottomOne.panels()).extracting(Hud.Panel::side).containsExactly(1, 0);
  }

  @Test
  void elixirFillsItsShareOfTheBar() {
    Hud hud = new Hud.Tracker().of(frame(0, 1000, 1, false), 0);
    assertThat(hud.panels().get(0).fill()).isEqualTo(0.5f);
    assertThat(hud.panels().get(1).fill()).isEqualTo(1f);
  }

  @Test
  void noMatchMeansNoHud() {
    TickFrame none = new TickFrame(0, 0, false, -1, List.of(), false, 0, List.of(), 0, 0, 0, 0, 0);
    assertThat(new Hud.Tracker().of(none, 0)).isNull();
  }

  @Test
  void healthBarFrameZeroIsFullAndTheLastIsEmpty() {
    assertThat(HudPainter.barFrame(100, 100, 100)).isZero();
    assertThat(HudPainter.barFrame(50, 100, 100)).isEqualTo(49);
    assertThat(HudPainter.barFrame(0, 100, 100)).isEqualTo(99);
    assertThat(HudPainter.barFrame(-5, 100, 100)).isEqualTo(99);
  }

  private static CardFrame card(String name, int cost, boolean available) {
    return new CardFrame(name, cost, 11, false, available, 0, 0, false);
  }

  @Test
  void onlyAHandCardThatCannotBePlayedIsDimmed() {
    CardFrame unplayable = card("Knight", 3, false);
    assertThat(HudPainter.cardTint(KNIGHT, true)).startsWith(255, 255, 255, 255);
    assertThat(HudPainter.cardTint(unplayable, true)).startsWith(128, 128, 128, 255);
    // The next card is never available, which says nothing about how it looks.
    assertThat(HudPainter.cardTint(unplayable, false)).startsWith(255, 255, 255, 255);
  }

  @Test
  void requirementBarReachesTheCheapestCardInHand() {
    List<CardFrame> hand = List.of(card("Golem", 8, false), CardFrame.NONE, card("Knight", 3, true));
    assertThat(HudPainter.requirementFrame(hand, 11)).isEqualTo(3);
    assertThat(HudPainter.requirementFrame(List.of(CardFrame.NONE), 11)).isZero();
    assertThat(HudPainter.requirementFrame(List.of(card("Dear", 12, false)), 11)).isEqualTo(10);
  }

  /** The replay panel's bar_tip: its art from -53.99 to -0.01 in its own units, placed at 111.75. */
  private static final float[] TIP = {0.8f, 0, 0, 0.558f, 111.75f, 0.5f};

  private static final float[] TIP_REACH = {0.8f * -53.99f + 111.75f, 0, 0.8f * -0.01f + 111.75f, 0};

  private static final float BAR_LEFT = -1.45f;

  @Test
  void barTipsRightEdgeSitsOnTheFillsEnd() {
    float[] local = TIP.clone();
    HudPainter.placeTip(local, TIP_REACH, BAR_LEFT, 300);
    assertThat(local[0]).isEqualTo(0.8f);
    assertThat(local[0] * -0.01f + local[4]).isCloseTo(BAR_LEFT + 300, within(0.01f));
    assertThat(local[5]).isEqualTo(0.5f);
  }

  @Test
  void barTipNarrowsToStayOnTheBarWhenTheFillIsShorterThanIt() {
    float[] local = TIP.clone();
    HudPainter.placeTip(local, TIP_REACH, BAR_LEFT, 10);
    assertThat(local[0] * -0.01f + local[4]).isCloseTo(BAR_LEFT + 10, within(0.01f));
    assertThat(local[0] * -53.99f + local[4]).isCloseTo(BAR_LEFT, within(0.01f));
  }

  @Test
  void barFlowCrossesOnlyTheFilledShareOfTheBar() {
    float[] full = {1.021f, 0, 0, 0.8f, 38.8f, 1};
    HudPainter.placeFlow(full, BAR_LEFT, 1);
    assertThat(full).containsExactly(1.021f, 0, 0, 0.8f, 38.8f, 1);
    float[] half = {1.021f, 0, 0, 0.8f, 38.8f, 1};
    HudPainter.placeFlow(half, BAR_LEFT, 0.5f);
    assertThat(half[0]).isEqualTo(0.5105f);
    assertThat(half[4]).isCloseTo(BAR_LEFT + (38.8f - BAR_LEFT) / 2, within(0.001f));
    assertThat(half[3]).isEqualTo(0.8f);
  }

  private static String font(String atlas, float advance) {
    return "{\"size\":56,\"ascent\":45,\"descent\":12,\"pad\":6,\"atlas\":{\"file\":\""
        + atlas
        + "\",\"width\":1024,\"height\":512},\"glyphs\":{\"3\":{\"advance\":"
        + advance
        + ",\"w\":46,\"h\":69,\"fill\":[0,0],\"outline\":[46,0]}}}";
  }

  @Test
  void aFontIsFoundByTheNameAFieldGivesAndAnUnbakedOneByNone() {
    HudData data =
        HudData.parse(
            "{\"bars\":{},\"units\":{},\"cards\":{},\"labels\":{},\"fonts\":{\"Supercell-Magic\":"
                + font("hud_font_magic.png", 30.5f)
                + ",\"SC CCBackBeat\":"
                + font("hud_font_backbeat.png", 22.5f)
                + "}}");
    assertThat(data.font("Supercell-Magic").atlas().file()).isEqualTo("hud_font_magic.png");
    assertThat(data.font("Supercell-Magic").glyph('3').advance()).isEqualTo(30.5f);
    assertThat(data.font("SC CCBackBeat").atlas().file()).isEqualTo("hud_font_backbeat.png");
    assertThat(data.font("SC CCBackBeat").glyph('3').advance()).isEqualTo(22.5f);
    assertThat(data.font("SC CCBackBeat").glyph('4')).isNull();
    assertThat(data.font("Helvetica")).isNull();
  }

  @Test
  void aTextFieldKeepsTheFontItNames() {
    ScArt art =
        ScArt.parse(
            "{\"exports\":{},\"matrices\":[],\"colors\":[],\"clips\":{},\"shapes\":{},\"atlases\":{},"
                + "\"bounds\":{},\"texts\":{\"7\":{\"font\":\"SC CCBackBeat\",\"box\":[1,2,3,4],"
                + "\"color\":4294967295,\"outline\":4278190080,\"flags\":2,\"align\":1,\"size\":16}}}");
    assertThat(art.texts.get(7).font()).isEqualTo("SC CCBackBeat");
    assertThat(art.texts.get(7).size()).isEqualTo(16);
  }

  @Test
  void theHudsOwnAtlasesLeaveUnitArtWhatItHadBefore() {
    // The test classpath holds the plugin's resources only when a bake ran; skip the claim otherwise.
    assumeTrue(CrForgeRenderPlugin.class.getResource(ArtLibrary.Baked.ROOT + "hud.json") != null);
    ArtLibrary.Baked library = new ArtLibrary.Baked();
    HudData hud = ArtLibrary.Baked.hud();
    List<ScArt.Atlas> held = new ArrayList<>(library.art("hud_ui").atlases.values());
    held.addAll(library.art("hud_ui_spells").atlases.values());
    held.add(hud.font("Supercell-Magic").atlas());
    held.add(hud.font("SC CCBackBeat").atlas());
    long bytes = held.stream().mapToLong(atlas -> 4L * atlas.width() * atlas.height()).sum();
    assertThat(SceneRenderer.ATLAS_BYTES_HELD - bytes).isGreaterThanOrEqualTo(400L * 1024 * 1024);
  }

  @Test
  void barRowsLeftOutFallBackToTheirOwnSize() {
    assertThat(HudData.barRow("Summoner", EntityKind.TOWER)).isEqualTo("Tower");
    assertThat(HudData.barRow("Small_EV1", EntityKind.TROOP)).isEqualTo("Small");
    assertThat(HudData.barRow("Shield_small", EntityKind.TROOP)).isEqualTo("Small");
    assertThat(HudData.barRow("High_2_Segments", EntityKind.TROOP)).isEqualTo("High");
    // A row the bake keeps only for its offset names no bar.
    assertThat(HudData.barRow("", EntityKind.BUILDING)).isEqualTo("Medium");
    assertThat(HudData.barRow(null, EntityKind.BUILDING)).isEqualTo("Medium");
  }
}
