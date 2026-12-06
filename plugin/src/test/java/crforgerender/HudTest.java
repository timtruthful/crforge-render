package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.ArrayList;
import java.util.List;
import org.crforge.presentation.AbilityFrame;
import org.crforge.presentation.CardForm;
import org.crforge.presentation.CardFrame;
import org.crforge.presentation.DeployArea;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.SideFrame;
import org.crforge.presentation.TickFrame;
import org.junit.jupiter.api.Test;

class HudTest {

  private static final CardFrame KNIGHT = new CardFrame("Knight", 3, 11, false, true, 0, 0, false,
      false);

  private static SideFrame side(int side, int elixir, int crowns) {
    return new SideFrame(
        side, elixir, elixir / 10_000, crowns, List.of(KNIGHT, CardFrame.NONE), KNIGHT, List.<AbilityFrame>of(), 0,
        DeployArea.NONE);
  }

  private static TickFrame frame(int tick, int leftMs, int rate, boolean overtime) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(), overtime, rate,
        List.of(side(0, 50_000, 1), side(1, 100_000, 2)), overtime ? 1 : 0, leftMs, 0, 0, 0,
        List.of(), List.of(), List.of(), List.of(), List.of());
  }

  /** The banners' lengths in frames, as sc/ui.sc holds them. */
  private static final java.util.Map<String, Integer> BANNER_FRAMES =
      java.util.Map.of(Hud.BANNER_60, 71, Hud.BANNER_30, 80, Hud.BANNER_RATE, 80);

  private static Hud.Tracker tracker() {
    return new Hud.Tracker(clip -> BANNER_FRAMES.getOrDefault(clip, 0));
  }

  @Test
  void clockRoundsUpAndPadsItsSeconds() {
    Hud.Tracker tracker = tracker();
    assertThat(tracker.of(frame(0, 180_000, 1, false), 0).clock()).isEqualTo("3:00");
    assertThat(tracker.of(frame(1, 179_950, 1, false), 0).clock()).isEqualTo("3:00");
    assertThat(tracker.of(frame(2, 179_000, 1, false), 0).clock()).isEqualTo("2:59");
    assertThat(tracker.of(frame(3, 9_001, 1, false), 0).clock()).isEqualTo("0:10");
    assertThat(tracker.of(frame(4, 0, 1, false), 0).clock()).isEqualTo("0:00");
  }

  @Test
  void multiplierIsHiddenAtTheOpeningRate() {
    Hud.Tracker tracker = tracker();
    assertThat(tracker.of(frame(0, 1000, 1, false), 0).multiplier()).isNull();
    assertThat(tracker.of(frame(1, 1000, 2, false), 0).multiplier()).isEqualTo("x2");
    assertThat(tracker.of(frame(2, 1000, 3, true), 0).multiplier()).isEqualTo("x3");
  }

  @Test
  void rateAgeCountsFromTheChangeButNotFromTheFirstFrame() {
    Hud.Tracker tracker = tracker();
    assertThat(tracker.of(frame(100, 1000, 2, false), 0).rateAgeTicks()).isGreaterThan(1000);
    assertThat(tracker.of(frame(101, 1000, 3, false), 0).rateAgeTicks()).isZero();
    assertThat(tracker.of(frame(104, 1000, 3, false), 0).rateAgeTicks()).isEqualTo(3);
  }

  @Test
  void overtimeAgeCountsFromOvertimesStartAndRestartsTheMultipliersClip() {
    Hud.Tracker tracker = tracker();
    tracker.of(frame(0, 5_000, 2, false), 0);
    tracker.of(frame(1, 1_000, 2, false), 0);
    Hud start = tracker.of(frame(2, 120_000, 2, true), 0);
    assertThat(start.overtimeAgeTicks()).isZero();
    assertThat(start.rateAgeTicks()).isGreaterThan(1000);
    // The client hides the old clip's multiplier and shows the new one's from its first frame.
    assertThat(start.multiplierAgeTicks()).isZero();
    assertThat(tracker.of(frame(6, 119_800, 2, true), 0).overtimeAgeTicks()).isEqualTo(4);
    // A battle first seen in overtime shows the clock settled.
    assertThat(tracker().of(frame(9, 100_000, 2, true), 0).overtimeAgeTicks()).isGreaterThan(1000);
  }

  @Test
  void theClockMovesBetweenItsClipsByTheirLabels() {
    // HUD_topRight_replay runs out_start 0 to out_end 14, the overtime clip in_start 0 to in_end 14.
    assertThat(HudPainter.clockFrames(0, 0, 14, 0, 14)).containsExactly(0, 0);
    assertThat(HudPainter.clockFrames(4, 0, 14, 0, 14)).containsExactly(6, 6);
    assertThat(HudPainter.clockFrames(9, 0, 14, 0, 14)).containsExactly(13, 13);
    // At out_end the normal clip is spent and the overtime clip holds in_end.
    assertThat(HudPainter.clockFrames(10, 0, 14, 0, 14)).containsExactly(-1, 14);
    assertThat(HudPainter.clockFrames(Hud.LONG_AGO, 0, 14, 0, 14)).containsExactly(-1, 14);
  }

  @Test
  void bannersStartAsTheClockCrosses60And30SecondsLeft() {
    Hud.Tracker tracker = tracker();
    assertThat(tracker.of(frame(0, 61_000, 2, false), 0).banner()).isNull();
    Hud sixty = tracker.of(frame(1, 60_000, 2, false), 0);
    assertThat(sixty.banner()).isEqualTo(new Hud.Banner(Hud.BANNER_60, 0, 0));
    assertThat(tracker.of(frame(11, 59_500, 2, false), 0).banner().frame()).isEqualTo(15);
    // 71 frames at 30 a second is 48 ticks: then it has played out.
    assertThat(tracker.of(frame(49, 57_600, 2, false), 0).banner()).isNull();
    assertThat(tracker.of(frame(50, 30_001, 2, false), 0).banner()).isNull();
    assertThat(tracker.of(frame(51, 30_000, 2, false), 0).banner().clip()).isEqualTo(Hud.BANNER_30);
  }

  @Test
  void overtimesStartIsNoCrossing() {
    Hud.Tracker tracker = tracker();
    tracker.of(frame(0, 50, 2, false), 0);
    assertThat(tracker.of(frame(1, 120_000, 2, true), 0).banner()).isNull();
    assertThat(tracker.of(frame(2, 61_000, 2, true), 0).banner()).isNull();
    assertThat(tracker.of(frame(3, 60_000, 2, true), 0).banner().clip()).isEqualTo(Hud.BANNER_60);
  }

  @Test
  void aNewRatesBannerWaitsForTheBannerBeforeIt() {
    Hud.Tracker tracker = tracker();
    tracker.of(frame(0, 60_050, 1, false), 0);
    // At 60 seconds left the rate doubles: the 60 seconds' banner plays first, then the rate's.
    assertThat(tracker.of(frame(1, 60_000, 2, false), 0).banner().clip()).isEqualTo(Hud.BANNER_60);
    assertThat(tracker.of(frame(48, 57_650, 2, false), 0).banner().clip()).isEqualTo(Hud.BANNER_60);
    Hud rate = tracker.of(frame(49, 57_600, 2, false), 0);
    assertThat(rate.banner()).isEqualTo(new Hud.Banner(Hud.BANNER_RATE, 0, 2));
    assertThat(rate.text()).contains("banner print_elixir_speed 0 2");
  }

  @Test
  void aNewRateShowsItsBannerAtOnceWhenNoneIsPlaying() {
    Hud.Tracker tracker = tracker();
    tracker.of(frame(0, 100_000, 2, true), 0);
    assertThat(tracker.of(frame(1, 99_950, 3, true), 0).banner()).isEqualTo(new Hud.Banner(Hud.BANNER_RATE, 0, 3));
  }

  @Test
  void theSameTickSeenTwiceStartsNothingTwice() {
    Hud.Tracker tracker = tracker();
    tracker.of(frame(0, 61_000, 2, false), 0);
    tracker.of(frame(1, 60_000, 2, false), 0);
    Hud again = tracker.of(frame(1, 60_000, 2, false), 1);
    assertThat(again.banner()).isEqualTo(new Hud.Banner(Hud.BANNER_60, 0, 0));
  }

  @Test
  void levelBadgeShowsTheLevelAndNothingForAFrameWithout() {
    assertThat(HudPainter.levelText(11)).isEqualTo("11");
    assertThat(HudPainter.levelText(1)).isEqualTo("1");
    assertThat(HudPainter.levelText(org.crforge.presentation.EntityFrame.NO_LEVEL)).isNull();
  }

  @Test
  void panelsPutTheViewsBottomSideFirst() {
    Hud bottomZero = tracker().of(frame(0, 1000, 1, false), 0);
    assertThat(bottomZero.panels()).extracting(Hud.Panel::side).containsExactly(0, 1);
    Hud bottomOne = tracker().of(frame(0, 1000, 1, false), 1);
    assertThat(bottomOne.panels()).extracting(Hud.Panel::side).containsExactly(1, 0);
  }

  private static TickFrame elixir(int tick, int bottom, int top) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(), false, 1,
        List.of(side(0, bottom, 0), side(1, top, 0)), 0, 1000, 0, 0, 0, List.of(), List.of(),
        List.of(), List.of(), List.of());
  }

  @Test
  void ghostFollowsTheElixirInHundredths() {
    Hud hud = tracker().of(elixir(0, 50_099, 100_000), 0);
    assertThat(hud.panels().get(0).ghostShare()).isEqualTo(0.5f);
    assertThat(hud.panels().get(1).ghostShare()).isEqualTo(1f);
    assertThat(tracker().of(elixir(0, 123_456, -5), 0).panels())
        .extracting(Hud.Panel::ghostShare)
        .containsExactly(1f, 0f);
  }

  @Test
  void bodyRestsOnTheWholeElixirWhenNothingChanged() {
    Hud.Tracker tracker = tracker();
    Hud first = tracker.of(elixir(0, 57_000, 100_000), 0);
    assertThat(first.panels().get(0).wholeAgeTicks()).isEqualTo(Hud.LONG_AGO);
    assertThat(first.panels().get(0).bodyShare(0.5f)).isEqualTo(0.5f);
    assertThat(first.panels().get(1).bodyShare(0)).isEqualTo(1f);
    assertThat(first.panels().get(0).pulse(0)).isZero();
    // Elixir that does not cross a whole number leaves the body where it is.
    Hud later = tracker.of(elixir(1, 59_000, 100_000), 0);
    assertThat(later.panels().get(0).bodyShare(0)).isEqualTo(0.5f);
  }

  @Test
  void bodyMovesPastTheNewWholeNumberAndSettlesOnIt() {
    Hud.Tracker tracker = tracker();
    tracker.of(elixir(0, 59_000, 0), 0);
    Hud.Panel changed = tracker.of(elixir(1, 60_000, 0), 0).panels().get(0);
    assertThat(changed.wholeAgeTicks()).isZero();
    assertThat(changed.bodyShare(0)).isCloseTo(0.5f, within(1e-6f));
    Hud.Panel moving = tracker.of(elixir(2, 61_000, 0), 0).panels().get(0);
    // 0.05 s of 0.255 s: within the first quarter, the run to 0.62, past 0.6 by a fifth of a step.
    assertThat(moving.bodyShare(0)).isCloseTo(0.5f + 0.12f * (0.05f / 0.255f) / 0.25f, within(1e-5f));
    assertThat(moving.bodyShare(0.2755f)).isCloseTo(0.62f, within(1e-4f));
    Hud.Panel done = tracker.of(elixir(7, 62_000, 0), 0).panels().get(0);
    assertThat(done.bodyShare(0)).isEqualTo(0.6f);
    assertThat(done.pulse(0)).isZero();
  }

  @Test
  void settleRunsPastThenSwingsBackAndRests() {
    assertThat(Hud.settle(0.4f, 0.5f, -1)).isEqualTo(0.4f);
    assertThat(Hud.settle(0.4f, 0.5f, 0)).isEqualTo(0.4f);
    assertThat(Hud.settle(0.4f, 0.5f, 0.25f)).isCloseTo(0.52f, within(1e-6f));
    // A quarter turn of the swing later it crosses the whole number.
    assertThat(Hud.settle(0.4f, 0.5f, 0.5f)).isCloseTo(0.5f, within(1e-6f));
    // A half turn: below it, by the reach left, two thirds of the fifth.
    assertThat(Hud.settle(0.4f, 0.5f, 0.75f)).isCloseTo(0.5f - 0.02f / 3, within(1e-6f));
    assertThat(Hud.settle(0.4f, 0.5f, 1)).isEqualTo(0.5f);
    // Downwards the reach is below the target.
    assertThat(Hud.settle(0.5f, 0.4f, 0.25f)).isCloseTo(0.38f, within(1e-6f));
  }

  @Test
  void bodyStartsOneWholeNumberBelowTheNewOneEvenWhenElixirIsSpent() {
    Hud.Tracker tracker = tracker();
    tracker.of(elixir(0, 70_000, 0), 0);
    Hud.Panel spent = tracker.of(elixir(1, 30_000, 0), 0).panels().get(0);
    assertThat(spent.bodyShare(0)).isCloseTo(0.2f, within(1e-6f));
    Hud.Panel empty = tracker.of(elixir(2, 0, 0), 0).panels().get(0);
    assertThat(empty.bodyShare(0)).isCloseTo(-0.1f, within(1e-6f));
  }

  @Test
  void aStepBackToBeforeAChangeSettlesTheBar() {
    Hud.Tracker tracker = tracker();
    tracker.of(elixir(0, 59_000, 99_000), 0);
    tracker.of(elixir(10, 60_000, 100_000), 0);
    Hud.Panel back = tracker.of(elixir(5, 60_000, 100_000), 0).panels().get(0);
    assertThat(back.wholeAgeTicks()).isEqualTo(Hud.LONG_AGO);
    assertThat(back.bodyShare(0)).isEqualTo(0.6f);
    assertThat(tracker.of(elixir(5, 60_000, 100_000), 0).panels().get(1).fullAgeTicks()).isEqualTo(Hud.LONG_AGO);
    assertThat(HudPainter.onceFrame(-3, 0, 25)).isZero();
    assertThat(HudPainter.loopFrame(-3, 0, 30)).isBetween(0, 29);
  }

  @Test
  void numberStretchesAlongAndSquashesWhileTheBodyMoves() {
    Hud.Tracker tracker = tracker();
    tracker.of(elixir(0, 59_000, 0), 0);
    Hud.Panel changed = tracker.of(elixir(1, 60_000, 0), 0).panels().get(0);
    // A sixth of the way is half a turn of the sine left from 1.5 turns: sin(2.5 pi) = 1.
    float sixth = 0.255f / 6 / Hud.TICK_SECONDS;
    assertThat(changed.pulse(sixth)).isCloseTo(0.08f, within(1e-5f));
    assertThat(changed.pulse(0)).isCloseTo(0, within(1e-6f));
  }

  @Test
  void flowStartsWhenTheBarFillsAndStopsWhenItIsSpent() {
    Hud.Tracker tracker = tracker();
    Hud first = tracker.of(elixir(0, 99_000, 100_000), 0);
    assertThat(first.panels().get(0).fullAgeTicks()).isEqualTo(Hud.NOT_FULL);
    assertThat(first.panels().get(1).fullAgeTicks()).isEqualTo(Hud.LONG_AGO);
    Hud filled = tracker.of(elixir(1, 99_990, 100_000), 0);
    assertThat(filled.panels().get(0).fullAgeTicks()).isEqualTo(Hud.NOT_FULL);
    filled = tracker.of(elixir(2, 100_000, 100_000), 0);
    assertThat(filled.panels().get(0).fullAgeTicks()).isZero();
    assertThat(tracker.of(elixir(5, 100_000, 100_000), 0).panels().get(0).fullAgeTicks()).isEqualTo(3);
    assertThat(tracker.of(elixir(6, 40_000, 100_000), 0).panels().get(0).fullAgeTicks()).isEqualTo(Hud.NOT_FULL);
  }

  @Test
  void noMatchMeansNoHud() {
    TickFrame none = new TickFrame(0, 0, false, -1, List.of(), false, 0, List.of(), 0, 0, 0, 0, 0,
        List.of(), List.of(), List.of(), List.of(), List.of());
    assertThat(tracker().of(none, 0)).isNull();
  }

  @Test
  void healthBarFrameZeroIsFullAndTheLastIsEmpty() {
    assertThat(HudPainter.barFrame(100, 100, 100)).isZero();
    assertThat(HudPainter.barFrame(50, 100, 100)).isEqualTo(49);
    assertThat(HudPainter.barFrame(0, 100, 100)).isEqualTo(99);
    assertThat(HudPainter.barFrame(-5, 100, 100)).isEqualTo(99);
  }

  private static CardFrame card(String name, int cost, boolean available) {
    return new CardFrame(name, cost, 11, false, available, 0, 0, false, false);
  }

  @Test
  void onlyAHandCardThatCannotBePlayedIsDimmed() {
    CardFrame unplayable = card("Knight", 3, false);
    assertThat(HudPainter.cardTint(KNIGHT, true)).startsWith(255, 255, 255, 255);
    assertThat(HudPainter.cardTint(unplayable, true)).startsWith(128, 128, 128, 255);
    // The next card is never available, which says nothing about how it looks.
    assertThat(HudPainter.cardTint(unplayable, false)).startsWith(255, 255, 255, 255);
  }

  private static final float BAR_LEFT = -1.45f;

  @Test
  void aCardsIconStandsCentredInTheDisplaysImageBoxAtItsWidth() {
    // 16.402.20's FUN_00a0bb28: the icon centred on card_item_image's image bounds, scaled to their width.
    float[] icon = {-118, -150, 118, 150};
    float[] image = {-60, -72, 59, 73.6f};
    float[] placed = HudPainter.iconInDisplay(icon, image);
    assertThat(placed[0]).isCloseTo(119f / 236, within(1e-6f));
    assertThat(placed[3]).isEqualTo(placed[0]);
    assertThat(placed[0] * icon[0] + placed[4]).isCloseTo(-60f, within(1e-4f));
    assertThat(placed[0] * icon[2] + placed[4]).isCloseTo(59f, within(1e-4f));
    assertThat(placed[3] * (icon[1] + icon[3]) / 2 + placed[5]).isCloseTo(0.8f, within(1e-4f));
  }

  @Test
  void aHandCardsDisplayFillsItsCellWithTheEmptyFrameAndTheNextCardsItsBoxOver134() {
    // 16.402.20's hand set-up (0x009dab50): an item to the cardArea box's height over its own, the
    // next card's display to the nextCard1 box's height over 1.34 times card_item_frame's.
    assertThat(HudPainter.displayScale(80, 160.35f, true)).isCloseTo(80 / 160.35f, within(1e-6f));
    assertThat(HudPainter.displayScale(80, 160.35f, false)).isCloseTo(80 / (160.35f * 1.34f), within(1e-6f));
  }

  @Test
  void theFrameStandsOnLabelOneWhileSelectedAndZeroElse() {
    ScArt.Clip frame =
        new ScArt.Clip(60, java.util.Map.of("0", 0, "1", 1, "3", 2), new int[0], new int[0], new int[3][0]);
    assertThat(HudPainter.frameOf(frame, true)).isEqualTo(1);
    assertThat(HudPainter.frameOf(frame, false)).isZero();
    ScArt.Clip unlabelled = new ScArt.Clip(60, java.util.Map.of(), new int[0], new int[0], new int[1][0]);
    assertThat(HudPainter.frameOf(unlabelled, true)).isZero();
  }

  @Test
  void theBakeCarriesEachCardsFrameByItsRarityAndTheImageBox() {
    assumeTrue(CrForgeRenderPlugin.class.getResource(ArtLibrary.Baked.ROOT + "hud.json") != null);
    HudData hud = ArtLibrary.Baked.hud();
    assertThat(hud.icon("Knight").frame()).isEqualTo("card_item_frame");
    assertThat(hud.icon("Princess").frame()).isEqualTo("card_item_frame_legendary");
    assertThat(hud.icon("ArcherQueen").frame()).isEqualTo("card_item_frame_champion");
    assertThat(hud.cardImage()).containsExactly(new float[] {-60.0261f, -71.8795f, 59.2503f, 73.5795f}, within(1e-4f));
    ScArt ui = new ArtLibrary.Baked().art("hud_ui");
    assertThat(ui.clips.get(ui.exports.get("card_item_frame")).label("1")).isEqualTo(1);
  }

  @Test
  void eachFormsFrameIsBakedByTheCardsRarityAndTheHeroFramesFromTheirOwnFile() {
    assumeTrue(CrForgeRenderPlugin.class.getResource(ArtLibrary.Baked.ROOT + "hud.json") != null);
    HudData hud = ArtLibrary.Baked.hud();
    // card_forms.toml's EvoForm and HeroForm rows by the card's rarity (16.402.20, FUN_00a0acc8).
    assertThat(hud.icon("Knight").frame(CardForm.EVOLVED)).isEqualTo("card_item_frame_evolution");
    assertThat(hud.icon("Knight").frame(CardForm.HERO)).isEqualTo("card_item_frame_hero");
    assertThat(hud.icon("Knight").frame(CardForm.BASIC)).isEqualTo("card_item_frame");
    assertThat(hud.icon("Princess").frame(CardForm.EVOLVED)).isEqualTo("card_item_frame_evolution_legendary");
    assertThat(hud.icon("ElectroWizard").frame(CardForm.HERO)).isEqualTo("card_item_frame_hero_legendary");
    // A card with no such row has no such frame.
    assertThat(hud.icon("Archer").frame(CardForm.HERO)).isEmpty();
    assertThat(hud.frameFile("card_item_frame_hero")).isEqualTo("hud_ui_card_items");
    assertThat(hud.frameFile("card_item_frame_evolution")).isEqualTo(HudPainter.UI);
    assertThat(hud.frameFile("card_item_frame")).isEqualTo(HudPainter.UI);
  }

  @Test
  void anEvolvedFrameKeepsItsMaskAroundTheChildTheFormsIconTakes() {
    assumeTrue(CrForgeRenderPlugin.class.getResource(ArtLibrary.Baked.ROOT + "hud.json") != null);
    for (String[] frame :
        new String[][] {{"hud_ui", "card_item_frame_evolution"}, {"hud_ui_card_items", "card_item_frame_hero"}}) {
      ScArt art = new ArtLibrary.Baked().art(frame[0]);
      int id = art.exports.get(frame[1]);
      ScArt.Clip clip = art.clips.get(id);
      // Frame 0 in order: the mask's begin, its shape, its content's begin, card_image_evo, its end.
      int[] placed = clip.frames()[0];
      List<String> order = new ArrayList<>();
      for (int i = 0; i < placed.length; i += 3) {
        int object = clip.children()[placed[i]];
        Integer kind = art.masks.get(object);
        order.add(kind != null ? "mask" + kind : art.childName(id, placed[i]));
      }
      assertThat(order.subList(0, 5)).containsExactly("mask38", "", "mask39", HudPainter.FORM_ICON_CHILD, "mask40");
      assertThat(clip.label("1")).isEqualTo(1);
    }
  }

  @Test
  void aCostBadgeShowsTheUnknownTextForAMirrorRowAndTheCostElse() {
    HudData data =
        HudData.parse(
            "{\"bars\":{},\"units\":{},\"cards\":{"
                + "\"Mirror\":{\"sc\":\"hud_ui_spells\",\"export\":\"mirror\",\"mirror\":true,\"manaUnknown\":true},"
                + "\"Knight\":{\"sc\":\"hud_ui_spells\",\"export\":\"knight\"}},"
                + "\"labels\":{\"TID_MANA_UNKNOWN\":\"?\"},\"fonts\":{},\"holdsOverlay\":[],"
                + "\"dragObjectAlpha\":50,\"replayFraming\":{\"height\":1200,\"offset\":250}}");
    assertThat(HudPainter.badgeText(new CardFrame("Mirror", 4, 11, false, true, 0, 0, false, false), data)).isEqualTo("?");
    assertThat(HudPainter.badgeText(KNIGHT, data)).isEqualTo("3");
    // With no frame files named, every frame is the HUD's own file's.
    assertThat(data.frameFile("card_item_frame_hero")).isEqualTo(HudPainter.UI);
  }

  @Test
  void aCardsFormIsEvolvedOrHeroAsTheForkTellsItAndAHeroPlayReadsItsHeroRow() {
    assertThat(Hud.form(KNIGHT)).isEqualTo(CardForm.BASIC);
    assertThat(Hud.form(new CardFrame("Knight", 3, 11, false, true, 0, 0, true, false))).isEqualTo(CardForm.EVOLVED);
    assertThat(Hud.form(new CardFrame("Knight", 3, 11, false, true, 0, 0, false, true))).isEqualTo(CardForm.HERO);
    assertThat(Hud.form(CardFrame.NONE)).isEqualTo(CardForm.BASIC);
    HudData data =
        HudData.parse(
            "{\"bars\":{},\"units\":{},\"cards\":{"
                + "\"Giant\":{\"sc\":\"hud_ui_spells\",\"export\":\"giant\",\"hero\":\"Giant_hero\","
                + "\"deploy\":{\"summons\":true,\"ownTroops\":true}},"
                + "\"Giant_hero\":{\"sc\":\"hud_ui_spells\",\"export\":\"giant_hero\",\"deploy\":{\"summons\":true}}},"
                + "\"labels\":{},\"fonts\":{},\"holdsOverlay\":[],"
                + "\"dragObjectAlpha\":50,\"replayFraming\":{\"height\":1200,\"offset\":250}}");
    assertThat(data.deploy("Giant", CardForm.HERO))
        .isEqualTo(new HudData.CardDeploy(true, false, false, false, false, false, false));
    assertThat(data.deploy("Giant", CardForm.EVOLVED)).isEqualTo(data.deploy("Giant", CardForm.BASIC));
  }

  @Test
  void barTipGoesTwoPastTheWholeElixirsPlace() {
    assertThat(HudPainter.tipX(BAR_LEFT, 400, 6)).isCloseTo(BAR_LEFT + 240 + 2, within(1e-4f));
    assertThat(HudPainter.tipX(BAR_LEFT, 400, 0)).isCloseTo(BAR_LEFT + 2, within(1e-4f));
    assertThat(HudPainter.tipX(BAR_LEFT, 400, 12)).isCloseTo(BAR_LEFT + 402, within(1e-4f));
  }

  @Test
  void barTipPlaysOnceAndHoldsItsLastFrame() {
    assertThat(HudPainter.onceFrame(0, 0, 25)).isZero();
    assertThat(HudPainter.onceFrame(2, 0.5f, 25)).isEqualTo(3);
    assertThat(HudPainter.onceFrame(Hud.LONG_AGO, 0.9f, 25)).isEqualTo(24);
  }

  @Test
  void barFlowLoopsFromItsFirstFrame() {
    assertThat(HudPainter.loopFrame(0, 0, 30)).isZero();
    assertThat(HudPainter.loopFrame(20, 0, 30)).isZero();
    assertThat(HudPainter.loopFrame(21, 0, 30)).isEqualTo(1);
    assertThat(HudPainter.loopFrame(Hud.LONG_AGO, 0.5f, 30)).isBetween(0, 29);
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
                + "},\"holdsOverlay\":[],\"dragObjectAlpha\":50,\"replayFraming\":{\"height\":1200,\"offset\":250}}");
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
    assertThat(Atlases.ATLAS_BYTES_HELD - bytes).isGreaterThanOrEqualTo(400L * 1024 * 1024);
  }

  @Test
  void anEvolvedPlayOfACardWhoseListIsInTheTomlReadsItsEvolvedRow() {
    // #146: Knight's, Giant's and Mirror's EvolvedSpells come from the TOML overrides alone, and
    // Giant_EV1's and Mirror_EV1's CSV rows are placeholders naming Knight.
    assumeTrue(CrForgeRenderPlugin.class.getResource(ArtLibrary.Baked.ROOT + "hud.json") != null);
    HudData hud = ArtLibrary.Baked.hud();
    assertThat(hud.deployTimer("Knight", true)).isEqualTo(hud.deployTimer("Knight_EV1", false));
    // Giant_EV1 summons from its list alone: the own side reads it, the other side SummonCharacter, blank.
    HudData.DeployTimer giant = hud.deployTimer("Giant", true);
    assertThat(giant.player()).isEqualTo("Giant_EV1");
    assertThat(giant.enemy()).isNull();
    assertThat(hud.deployTimer("Giant", false).player()).isEqualTo("Giant");
    // Mirror_EV1 summons nothing.
    assertThat(hud.deployTimer("Mirror", true)).isNull();
    // A card whose TOML list names only its hero row has no evolved row: it reads its own.
    assertThat(hud.deployTimer("Goblins", true)).isEqualTo(hud.deployTimer("Goblins", false));
  }

  @Test
  void aTowersBarTakesItsSidesOffsetAndTheReplayFramingIsRead() {
    // KingTower and PrincessTower on 16.635.3; client_globals' REPLAY_BACKGROUND_Y_SIZE and _OFFSET.
    HudData data =
        HudData.parse(
            "{\"bars\":{},\"units\":{"
                + "\"KingTower\":{\"bar\":\"Summoner\",\"offsetY\":0,\"offsetYBlue\":170,\"offsetYRed\":-30},"
                + "\"PrincessTower\":{\"bar\":\"Tower\",\"offsetY\":0,\"offsetYBlue\":62,\"offsetYRed\":-12},"
                + "\"Tesla\":{\"bar\":\"\",\"offsetY\":-15,\"offsetYBlue\":0,\"offsetYRed\":0}},"
                + "\"cards\":{},\"labels\":{},\"fonts\":{},\"holdsOverlay\":[],\"dragObjectAlpha\":50,\"replayFraming\":{\"height\":1200,\"offset\":250}}");
    assertThat(data.sideOffsetY("KingTower", true)).isEqualTo(170);
    assertThat(data.sideOffsetY("KingTower", false)).isEqualTo(-30);
    assertThat(data.sideOffsetY("PrincessTower", true)).isEqualTo(62);
    assertThat(data.sideOffsetY("PrincessTower", false)).isEqualTo(-12);
    // HealthBarOffsetY is added on either side.
    assertThat(data.sideOffsetY("Tesla", false)).isEqualTo(-15);
    assertThat(data.sideOffsetY("NoSuchRow", true)).isZero();
    assertThat(data.replayFraming()).isEqualTo(new HudData.ReplayFraming(1200, 250));
  }

  @Test
  void aCardsDeployColumnsAreReadAndTheOverlaysFlagFollowsTheSelectedCard() {
    HudData data =
        HudData.parse(
            "{\"bars\":{},\"units\":{},\"cards\":{"
                + "\"Knight\":{\"sc\":\"hud_ui_spells\",\"export\":\"knight\",\"deploy\":{\"summons\":true}},"
                + "\"Rage\":{\"sc\":\"hud_ui_spells\",\"export\":\"rage\","
                + "\"deploy\":{\"summons\":true,\"radius\":true,\"enemySide\":true}},"
                + "\"RoyalRecruits\":{\"sc\":\"hud_ui_spells\",\"export\":\"recruits\","
                + "\"deploy\":{\"summons\":true,\"fullLane\":true}},"
                + "\"Fireball\":{\"sc\":\"hud_ui_spells\",\"export\":\"fireball\"}},"
                + "\"labels\":{},\"fonts\":{},\"holdsOverlay\":[],\"dragObjectAlpha\":50,\"replayFraming\":{\"height\":1200,\"offset\":250}}");
    assertThat(data.deploy("RoyalRecruits", CardForm.BASIC))
        .isEqualTo(new HudData.CardDeploy(true, false, false, false, false, false, true));
    assertThat(data.deploy("Fireball", CardForm.BASIC)).isEqualTo(HudData.CardDeploy.NONE);
    assertThat(data.deploy("NoSuchCard", CardForm.BASIC)).isEqualTo(HudData.CardDeploy.NONE);
    // Shown for a troop, kept by Rage, cleared by Fireball, kept cleared by Rage, cleared with none.
    boolean shown = OverlayFlag.shown(false, data.deploy("Knight", CardForm.BASIC));
    assertThat(shown).isTrue();
    shown = OverlayFlag.shown(shown, data.deploy("Rage", CardForm.BASIC));
    assertThat(shown).isTrue();
    shown = OverlayFlag.shown(shown, data.deploy("Fireball", CardForm.BASIC));
    assertThat(shown).isFalse();
    assertThat(OverlayFlag.shown(shown, data.deploy("Rage", CardForm.BASIC))).isFalse();
    assertThat(OverlayFlag.shown(true, null)).isFalse();
  }

  @Test
  void anEvolvedPlayReadsItsEvolvedRowAndTheHoldsAndTheDragAlphaAreRead() {
    HudData data =
        HudData.parse(
            "{\"bars\":{},\"units\":{},\"cards\":{"
                + "\"Giant\":{\"sc\":\"hud_ui_spells\",\"export\":\"giant\",\"evolved\":\"Giant_EV1\","
                + "\"deploy\":{\"summons\":true,\"ownTroops\":true}},"
                + "\"Giant_EV1\":{\"sc\":\"hud_ui_spells\",\"export\":\"giant_ev\",\"deploy\":{\"summons\":true}},"
                + "\"Knight\":{\"sc\":\"hud_ui_spells\",\"export\":\"knight\",\"deploy\":{\"summons\":true}}},"
                + "\"labels\":{},\"fonts\":{},\"holdsOverlay\":[\"KingTower\",\"PrincessTower\"],"
                + "\"dragObjectAlpha\":50,\"replayFraming\":{\"height\":1200,\"offset\":250}}");
    assertThat(data.deploy("Giant", CardForm.BASIC))
        .isEqualTo(new HudData.CardDeploy(true, false, false, false, false, true, false));
    assertThat(data.deploy("Giant", CardForm.EVOLVED))
        .isEqualTo(new HudData.CardDeploy(true, false, false, false, false, false, false));
    // A card without an evolved row reads its own, evolved or not.
    assertThat(data.deploy("Knight", CardForm.EVOLVED)).isEqualTo(data.deploy("Knight", CardForm.BASIC));
    assertThat(data.holdsOverlay("PrincessTower")).isTrue();
    assertThat(data.holdsOverlay("Tesla")).isFalse();
    assertThat(data.dragObjectAlpha()).isEqualTo(0.5f);
  }

  @Test
  void theSelectedCardIsTheSidesCardInItsSlot() {
    TickFrame frame = frame(0, 180_000, 1, false);
    assertThat(CrForgeRenderPlugin.selectedCard(frame, 1, 0)).isEqualTo("Knight");
    assertThat(CrForgeRenderPlugin.selectedCard(frame, 1, 1)).isEmpty();
    assertThat(CrForgeRenderPlugin.selectedCard(frame, 1, 5)).isEmpty();
    assertThat(CrForgeRenderPlugin.selectedCard(frame, 2, 0)).isEmpty();
  }

  @Test
  void barRowsLeftOutFallBackToTheirOwnSize() {
    // A king tower takes its own Summoner row, which the bake keeps with its mask; a tower naming
    // neither Summoner nor Tower takes Tower.
    assertThat(HudData.barRow("Summoner", EntityKind.TOWER)).isEqualTo("Summoner");
    assertThat(HudData.barRow("Tower", EntityKind.TOWER)).isEqualTo("Tower");
    assertThat(HudData.barRow(null, EntityKind.TOWER)).isEqualTo("Tower");
    // A tower row naming no bar takes the row of its size its hit points chose in the bake.
    assertThat(HudData.barRow("Small", EntityKind.TOWER)).isEqualTo("Small");
    assertThat(HudData.barRow("High", EntityKind.TOWER)).isEqualTo("High");
    assertThat(HudData.barRow("Small_EV1", EntityKind.TROOP)).isEqualTo("Small");
    assertThat(HudData.barRow("Shield_small", EntityKind.TROOP)).isEqualTo("Small");
    assertThat(HudData.barRow("High_2_Segments", EntityKind.TROOP)).isEqualTo("High");
    // A row the bake keeps only for its offset names no bar.
    assertThat(HudData.barRow("", EntityKind.BUILDING)).isEqualTo("Medium");
    assertThat(HudData.barRow(null, EntityKind.BUILDING)).isEqualTo("Medium");
  }

  @Test
  void aBarClipIsDrawnOnItsStopFrameWhereItHasOne() {
    // The Summoner clips' intro ends on `stop`, frame 61 of 62; the other bars have one frame.
    int none = Scene.Bar.NO_INTRO;
    ScArt.Clip summoner = new ScArt.Clip(60, java.util.Map.of("stop", 61), new int[0], new int[0], new int[62][0]);
    assertThat(HudPainter.barClipFrame(summoner, none)).isEqualTo(61);
    ScArt.Clip tower = new ScArt.Clip(60, java.util.Map.of(), new int[0], new int[0], new int[1][0]);
    assertThat(HudPainter.barClipFrame(tower, none)).isZero();
    ScArt.Clip pastEnd = new ScArt.Clip(60, java.util.Map.of("stop", 9), new int[0], new int[0], new int[2][0]);
    assertThat(HudPainter.barClipFrame(pastEnd, none)).isZero();
    assertThat(HudPainter.barClipFrame(null, none)).isZero();
  }

  @Test
  void aKingTowersBarPlaysItsIntroAsTheKingWakes() {
    // The King's controller holds the bar's clips: frame 0 asleep, then frame 0 to the last at the
    // clip's rate from the wake, and the last from then on.
    ScArt.Clip summoner = new ScArt.Clip(30, java.util.Map.of("stop", 61), new int[0], new int[0], new int[62][0]);
    assertThat(HudPainter.barClipFrame(summoner, Scene.Bar.ASLEEP)).isZero();
    assertThat(HudPainter.barClipFrame(summoner, 0)).isZero();
    assertThat(HudPainter.barClipFrame(summoner, 1000)).isEqualTo(30);
    assertThat(HudPainter.barClipFrame(summoner, 2033)).isEqualTo(60);
    assertThat(HudPainter.barClipFrame(summoner, 2034)).isEqualTo(61);
    assertThat(HudPainter.barClipFrame(summoner, 600_000)).isEqualTo(61);
    // A clip of one frame has no intro to play, whatever the controller says.
    ScArt.Clip tower = new ScArt.Clip(30, java.util.Map.of(), new int[0], new int[0], new int[1][0]);
    assertThat(HudPainter.barClipFrame(tower, Scene.Bar.ASLEEP)).isZero();
  }

  @Test
  void aCardsTopDiamondIsItsSlotsForm() {
    HudData.Icon icon =
        new HudData.Icon(
            "hud_ui_spells", "knight", "card_item_frame", "card_item_frame_evolution", "card_item_frame_hero",
            "card_item_evolution_cycle", "card_item_hero_top_in_game");
    // An evolution slot's card, whatever its next play: the evolution diamond.
    assertThat(icon.top(new CardFrame("Knight", 3, 11, false, true, 0, 2, false, false)))
        .isEqualTo("card_item_evolution_cycle");
    assertThat(icon.top(new CardFrame("Knight", 3, 11, false, true, 2, 2, true, false)))
        .isEqualTo("card_item_evolution_cycle");
    // A hero slot's card, told by its hero play.
    assertThat(icon.top(new CardFrame("Knight", 3, 11, false, true, 0, 0, false, true)))
        .isEqualTo("card_item_hero_top_in_game");
    // Neither slot.
    assertThat(icon.top(new CardFrame("Knight", 3, 11, false, true, 0, 0, false, false))).isEmpty();
    assertThat(new HudData.Icon("hud_ui_spells", "knight", "card_item_frame").top(
            new CardFrame("Knight", 3, 11, false, true, 0, 2, false, false)))
        .isEmpty();
  }

  @Test
  void anEvolutionDiamondShowsItsNeedsSetOnTheCountsFrame() {
    ScArt.Clip set = new ScArt.Clip(60, java.util.Map.of(), new int[0], new int[0], new int[3][0]);
    ScArt.Clip cycle = new ScArt.Clip(60, java.util.Map.of(), new int[0], new int[0], new int[100][0]);
    // Need 2, count 1, settled: only dark_elixir_cycle2, on frame 1, its cycle1 filled.
    HudPainter.CycleValues settled = new HudPainter.CycleValues(2, 1, -1);
    assertThat(settled.hidden("dark_elixir_cycle2")).isFalse();
    assertThat(settled.hidden("dark_elixir_cycle1")).isTrue();
    assertThat(settled.hidden("dark_elixir_cycle5")).isTrue();
    assertThat(settled.hidden("evo_glow")).isFalse();
    assertThat(settled.frame("dark_elixir_cycle2", set)).isEqualTo(1);
    assertThat(settled.frame("cycle1", cycle)).isEqualTo(99);
    assertThat(settled.frame("cycle2", cycle)).isEqualTo(-1);
    assertThat(settled.frame("evo_glow", cycle)).isEqualTo(-1);
    // The count is held on the set's last frame.
    assertThat(new HudPainter.CycleValues(2, 7, -1).frame("dark_elixir_cycle2", set)).isEqualTo(2);
    // A hand card that arrived half a second ago plays its newest cycle from its first frame, at 60 a
    // second; those before it stand filled.
    HudPainter.CycleValues arriving = new HudPainter.CycleValues(2, 2, 0.5f);
    assertThat(arriving.frame("cycle2", cycle)).isEqualTo(30);
    assertThat(arriving.frame("cycle1", cycle)).isEqualTo(99);
    assertThat(new HudPainter.CycleValues(2, 2, 5f).frame("cycle2", cycle)).isEqualTo(99);
    // Count 0: the set's first frame, no cycle.
    assertThat(new HudPainter.CycleValues(2, 0, 0.1f).frame("dark_elixir_cycle2", set)).isZero();
    assertThat(new HudPainter.CycleValues(2, 0, 0.1f).frame("cycle1", cycle)).isEqualTo(-1);
  }

  @Test
  void aSlotsCardHasBeenThereSinceItArrived() {
    Hud.Panel panel =
        new Hud.Panel(
            0, 0, 0, 0, List.of(CardFrame.NONE, CardFrame.NONE), CardFrame.NONE, Hud.LONG_AGO, Hud.NOT_FULL,
            List.of(20, Hud.LONG_AGO));
    assertThat(panel.sinceArrival(0, 0.5f)).isCloseTo(20.5f * Hud.TICK_SECONDS, within(1e-5f));
    assertThat(panel.sinceArrival(1, 0)).isEqualTo(-1);
    assertThat(panel.sinceArrival(2, 0)).isEqualTo(-1);
  }

  /** The camera's art units a game unit along the arena (docs/parity/README.md, camera). */
  private static final float ART_ALONG = ArenaCamera.ART_PER_UNIT_Y;

  @Test
  void theFarKingsBarSitsOnItsArtAndClearOfTheTopPanel() {
    // KingTower has no AttachedCharacter, so the client reads no clip and its anchor is 0
    // (docs/findings/hud.md, tower bars). The far King on side 1 seen from side 0, at y 29000:
    // HealthBarOffsetYRed -30 puts the bar 30 clip units up the screen from the tower's place.
    float along = 1 / ART_ALONG / Scene.Units.GAME_UNITS_PER_CLIP_UNIT;
    Scene.Bar far = new Scene.Bar(1, "KingTower", EntityKind.TOWER, 1, 9000, 29000, 0, 0, 2400, 2400, 11);
    float y = SceneRenderer.towerBarY(far, 0, -30, along);
    assertThat((y - 29000) * ART_ALONG).isCloseTo(30f, within(0.01f));
    // The own King at y 3000: HealthBarOffsetYBlue 170 puts it 170 down, below the arena's near edge.
    Scene.Bar own = new Scene.Bar(2, "KingTower", EntityKind.TOWER, 0, 9000, 3000, 0, 0, 2400, 2400, 11);
    float ownY = SceneRenderer.towerBarY(own, 0, 170, along);
    assertThat((3000 - ownY) * ART_ALONG).isCloseTo(170f, within(0.01f));
    assertThat(ownY).isLessThan(0);
    // Seen from side 1 the screen is turned: the far King is side 0's, and up the screen is -y.
    Scene.Bar turned = new Scene.Bar(2, "KingTower", EntityKind.TOWER, 0, 9000, 3000, 0, 0, 2400, 2400, 11);
    assertThat((3000 - SceneRenderer.towerBarY(turned, 1, -30, along)) * ART_ALONG).isCloseTo(30f, within(0.01f));
    // A princess tower has a troop and reads its clip: StarTower_base_red's top -65 and -12 put it 77 up.
    Scene.Bar princess = new Scene.Bar(3, "PrincessTower", EntityKind.TOWER, 1, 3500, 25500, 0, -65, 1400, 1400, 11);
    assertThat((SceneRenderer.towerBarY(princess, 0, -12, along) - 25500) * ART_ALONG).isCloseTo(77f, within(0.01f));
    // In the replay window at 9:16, the far bar's place is 250 - (y - 32000) art units below the top,
    // a share of the view's 1200; Replay_HUD_enermy_topMiddle reaches 151 stage units down from the
    // top (sc/ui.sc, 16.635.3), a share of the stage's height by the client's rule.
    float fromTop = (250 - (y - 32000) * ART_ALONG) / 1200;
    float panel = 151.01f * HudPainter.pixelsPerUnit(720, 1280) / 1280;
    assertThat(fromTop).isGreaterThan(panel);
  }
  /** The stage takes the client's size: 1024 units high, or 1024 / 1.77 wide on a taller view. */
  @Test
  void stageSize() {
    // At 9:16 the view is taller than 1.77, so its width holds 1024 / 1.77 units.
    assertThat(HudPainter.pixelsPerUnit(720, 1280)).isCloseTo(1.77f * 720 / 1024, within(1e-5f));
    assertThat(HudPainter.stageWidth(720, 1280)).isEqualTo(578f);
    assertThat(HudPainter.stageHeight(720, 1280)).isEqualTo(1028f);
    // The replay layout's reach of 289 from the centre fits the narrowest stage.
    assertThat(HudPainter.stageWidth(720, 1600) / 2).isGreaterThanOrEqualTo(289f);
    // A view at 3:4 is 1024 units high.
    assertThat(HudPainter.pixelsPerUnit(1536, 2048)).isCloseTo(2f, within(1e-5f));
    assertThat(HudPainter.stageWidth(1536, 2048)).isEqualTo(768f);
    assertThat(HudPainter.stageHeight(1536, 2048)).isEqualTo(1024f);
    // The scale goes with the view's size alone, not its pixels' count.
    assertThat(HudPainter.stageHeight(1080, 1920)).isEqualTo(HudPainter.stageHeight(720, 1280));
  }

  /** A HUD clip unit covers the game units its stage unit spans across and along the view. */
  @Test
  void clipUnitInGameUnits() {
    // A 720x1280 view is 578.5 stage units wide and 1028.4 high; a camera showing 8000 game units
    // across and 16000 along gives 8000 / 578.5 and 16000 / 1028.4 game units a stage unit.
    float[] unit = SceneRenderer.perClipUnit(4000, 8000, 720, 1280);
    assertThat(unit[0]).isCloseTo(8000f / 578.5f, within(0.02f));
    assertThat(unit[1]).isCloseTo(16000f / 1028.4f, within(0.02f));
    // At 3:4 the stage is exactly 768 x 1024 units.
    float[] fourThirds = SceneRenderer.perClipUnit(3840, 5120, 1536, 2048);
    assertThat(fourThirds[0]).isCloseTo(7680f / 768f, within(1e-4f));
    assertThat(fourThirds[1]).isCloseTo(10240f / 1024f, within(1e-4f));
  }

  private static final CardFrame ARCHERS = new CardFrame("Archers", 3, 11, false, true, 0, 0, false,
      false);

  private static TickFrame hands(int tick, CardFrame bottomSlot1, CardFrame topSlot0) {
    SideFrame bottom =
        new SideFrame(0, 50_000, 5, 0, List.of(KNIGHT, bottomSlot1), KNIGHT, List.<AbilityFrame>of(), 0,
            DeployArea.NONE);
    SideFrame top = new SideFrame(1, 50_000, 5, 0, List.of(topSlot0, KNIGHT), KNIGHT, List.<AbilityFrame>of(), 0,
        DeployArea.NONE);
    return new TickFrame(tick, tick * 50, false, -1, List.of(), false, 1, List.of(bottom, top), 0, 100_000, 0, 0, 0,
        List.of(), List.of(), List.of(), List.of(), List.of());
  }

  @Test
  void aCardComingIntoASlotArrivesAndSoundsAndTheFirstFrameIsSettled() {
    Hud.Tracker tracker = tracker();
    Hud first = tracker.of(hands(10, KNIGHT, KNIGHT), 0);
    assertThat(first.panels().get(0).arrival(1, 0)).isEqualTo(-1f);
    assertThat(tracker.arrivalSounds()).isEmpty();
    Hud played = tracker.of(hands(11, ARCHERS, KNIGHT), 0);
    assertThat(tracker.arrivalSounds()).containsExactly(new crforgerender.audio.UiSound(Hud.ARRIVAL_SOUND, 0));
    assertThat(played.panels().get(0).arrival(1, 0)).isEqualTo(0f);
    assertThat(played.panels().get(0).arrival(0, 0)).isEqualTo(-1f);
    assertThat(played.text()).contains(" arrive 1 0");
    // 0.375 s is 7.5 ticks: under way at 7, over by 8.
    Hud later = tracker.of(hands(18, ARCHERS, KNIGHT), 0);
    assertThat(tracker.arrivalSounds()).isEmpty();
    assertThat(later.panels().get(0).arrival(1, 0)).isCloseTo(0.35f, within(1e-5f));
    assertThat(later.panels().get(0).arrival(1, 0.5f)).isEqualTo(-1f);
    assertThat(tracker.of(hands(19, ARCHERS, KNIGHT), 0).text()).doesNotContain("arrive");
  }

  @Test
  void anEmptiedSlotArrivesNothingAndAStepBackSettles() {
    Hud.Tracker tracker = tracker();
    tracker.of(hands(10, KNIGHT, KNIGHT), 0);
    // The top panel (side 1) is listed second when side 0 is at the bottom.
    Hud emptied = tracker.of(hands(11, KNIGHT, CardFrame.NONE), 0);
    assertThat(tracker.arrivalSounds()).isEmpty();
    assertThat(emptied.panels().get(1).arrival(0, 0)).isEqualTo(-1f);
    Hud refilled = tracker.of(hands(12, KNIGHT, ARCHERS), 0);
    assertThat(tracker.arrivalSounds()).containsExactly(new crforgerender.audio.UiSound(Hud.ARRIVAL_SOUND, 1));
    assertThat(refilled.panels().get(1).arrival(0, 0)).isEqualTo(0f);
    assertThat(tracker.of(hands(5, KNIGHT, ARCHERS), 0).panels().get(1).arrival(0, 0)).isEqualTo(-1f);
  }

  @Test
  void anArrivingCardMovesFromTheNextCardsPlaceToItsSlotByTheClientsMove() {
    float[] from = {100, 500, 40, 50};
    float[] to = {300, 400, 80, 100};
    // At its start the card at its slot is drawn at the next card's centre and size.
    float[] start = HudPainter.arrivalMatrix(from, to, 0);
    assertThat(start[0] * to[0] + start[4]).isCloseTo(100f, within(1e-3f));
    assertThat(start[3] * to[1] + start[5]).isCloseTo(500f, within(1e-3f));
    assertThat(start[0]).isCloseTo(0.5f, within(1e-6f));
    assertThat(start[3]).isCloseTo(0.5f, within(1e-6f));
    // Its y and size arrive over the first quarter; its x reaches past by 20 units at a third of the way.
    float third = Hud.ARRIVAL_SECONDS / 3;
    float[] reached = HudPainter.arrivalMatrix(from, to, third);
    assertThat(reached[0]).isCloseTo(1f, within(1e-6f));
    assertThat(reached[0] * to[0] + reached[4]).isCloseTo(300f + HudPainter.ARRIVAL_OVERSHOOT, within(1e-2f));
    assertThat(reached[3] * to[1] + reached[5]).isCloseTo(400f, within(1e-3f));
    float[] quarter = HudPainter.arrivalMatrix(from, to, Hud.ARRIVAL_SECONDS / 8);
    assertThat(quarter[3]).isCloseTo(0.75f, within(1e-6f));
    assertThat(quarter[3] * to[1] + quarter[5]).isCloseTo(450f, within(1e-3f));
    float[] done = HudPainter.arrivalMatrix(from, to, Hud.ARRIVAL_SECONDS);
    assertThat(done).containsExactly(new float[] {1, 0, 0, 1, 0, 0}, within(1e-4f));
  }

  @Test
  void theFloaterKeepsWithinTheStageLessAUnitAtEachSide() {
    assertThat(HudPainter.floaterShift(100, 400, 578)).isZero();
    assertThat(HudPainter.floaterShift(100, 700, 578)).isEqualTo(577f - 700f);
    assertThat(HudPainter.floaterShift(-50, 300, 578)).isEqualTo(51f);
    assertThat(HudPainter.floaterShift(Float.MAX_VALUE, -Float.MAX_VALUE, 578)).isZero();
    HudPainter.Floater floater = new HudPainter.Floater(400, 1.5f);
    assertThat(floater.frame(60)).isEqualTo(90);
  }
}
