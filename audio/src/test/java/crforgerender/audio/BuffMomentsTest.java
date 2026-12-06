package crforgerender.audio;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import org.crforge.presentation.AttackFrame;
import org.crforge.presentation.CardFrame;
import org.crforge.presentation.DashTimerFrame;
import org.crforge.presentation.DeathCause;
import org.crforge.presentation.DeathFrame;
import org.crforge.presentation.DeployArea;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.ForcedAnimationFrame;
import org.crforge.presentation.MakerFrame;
import org.crforge.presentation.SideFrame;
import org.crforge.presentation.StatusFrame;
import org.crforge.presentation.StrikeFrame;
import org.crforge.presentation.TickFrame;
import org.junit.jupiter.api.Test;

/**
 * A buff's `HitEffect` and `RemoveEffect` sounds, on the moments the effects plugin draws them
 * (docs/provenance/audio.md, audio-028).
 */
class BuffMomentsTest {

  /** A Vines snare's shape as the bake writes it, a buff that hits, and one with no damage. */
  private static final String MANIFEST =
      String.join(
          "\n",
          "version\ttest",
          "moment\tSnare\tBUFF.RemoveEffect\t0\t0\tv/end\t0",
          "moment\tSnare\tBUFF.RemoveEffect\t1\t0\tv/end\t0",
          "hit\tSting\t100\t60\t0\t0",
          "moment\tSting\tBUFF.HitEffect\t0\t0\ts/hit\t0",
          "moment\tSting\tBUFF.HitEffect\t1\t0\ts/hit\t0",
          "hit\tOnce\t-1\t60\t0\t0",
          "moment\tOnce\tBUFF.HitEffect\t0\t0\ts/hit\t0",
          "hit\tHarmless\t100\t0\t0\t0",
          "moment\tHarmless\tBUFF.HitEffect\t0\t0\ts/hit\t0",
          "hit\tBite\t100\t0\t14\t0",
          "moment\tBite\tBUFF.HitEffect\t0\t0\ts/hit\t0",
          "hit\tQuake\t100\t60\t0\t1",
          "moment\tQuake\tBUFF.HitEffect\t0\t0\ts/hit\t0",
          event("v/end"),
          event("s/hit"));

  private static String event(String key) {
    return "event\t" + key + "\t0\tevent:/" + key + "\nchoice\t" + key + "\t0\t0\t100\t100\t-6\t0\ts/" + key
        + ".wav\t1\t48000\t100\nmix\t" + key + "\t0\t0\tbus:/SFX";
  }

  private static CueRules rules() throws IOException {
    return new CueRules(AudioManifest.read(new StringReader(MANIFEST)));
  }

  private static EntityFrame entity(int id, EntityKind kind, StatusFrame... statuses) {
    return new EntityFrame(
        id, kind, 0, "Knight", 0, 0, 0, 1, 1, 0, 0, false, false, EntityState.STANDING, false, false, false,
        0, 0, 0, 0, 0, 0, 0, List.of(statuses), false, EntityFrame.NO_LEVEL, AttackFrame.NONE,
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  private static EntityFrame troop(StatusFrame... statuses) {
    return entity(7, EntityKind.TROOP, statuses);
  }

  /** An instance on its visit: its whole time less its time left, over 50 ms. */
  private static StatusFrame status(String name, int visit) {
    return new StatusFrame(name, 2000 - visit * 50, 2000, 1);
  }

  private static TickFrame frame(int tick, List<DeathFrame> deaths, EntityFrame... entities) {
    return new TickFrame(
        tick, tick * 50, false, -1, List.of(entities), false, 1, List.of(side(0), side(1)), 0, 170000, 0, 0, 0,
        deaths, List.<StrikeFrame>of(), List.of(), List.of(), List.of());
  }

  private static TickFrame frame(int tick, EntityFrame... entities) {
    return frame(tick, List.of(), entities);
  }

  private static SideFrame side(int number) {
    return new SideFrame(number, 0, 0, 0, List.of(), CardFrame.NONE, List.of(), 0, DeployArea.NONE);
  }

  private static List<String> sounds(List<Cue> cues) {
    return cues.stream().filter(cue -> cue.kind() == Cue.Kind.SOUND).map(Cue::source).toList();
  }

  @Test
  void anInstanceThatGoesSoundsItsRemoveEffectOnce() throws IOException {
    CueRules rules = rules();
    rules.tick(frame(1, troop()));
    assertThat(sounds(rules.tick(frame(2, troop(status("Snare", 1)))))).isEmpty();
    assertThat(sounds(rules.tick(frame(3, troop(status("Snare", 2)))))).isEmpty();
    assertThat(sounds(rules.tick(frame(4, troop())))).containsExactly("BUFF.RemoveEffect:Snare");
    assertThat(sounds(rules.tick(frame(5, troop())))).isEmpty();
  }

  @Test
  void eachInstanceThatGoesSoundsAndOneThatStaysDoesNot() throws IOException {
    CueRules rules = rules();
    rules.tick(frame(1, troop()));
    rules.tick(frame(2, troop(status("Snare", 1), status("Snare", 1), status("Snare", 1))));
    assertThat(sounds(rules.tick(frame(3, troop(status("Snare", 2))))))
        .containsExactly("BUFF.RemoveEffect:Snare", "BUFF.RemoveEffect:Snare");
  }

  @Test
  void noRemovalSoundsAsTheCarrierDiesOrOnTheFirstTickTold() throws IOException {
    CueRules rules = rules();
    rules.tick(frame(1, troop(status("Snare", 1))));
    List<DeathFrame> death = List.of(new DeathFrame(7, "Knight", 0, 0, 0, DeathCause.KILLED));
    assertThat(sounds(rules.tick(frame(2, death, troop())))).doesNotContain("BUFF.RemoveEffect:Snare");

    CueRules fresh = rules();
    assertThat(sounds(fresh.tick(frame(1, troop())))).isEmpty();
  }

  @Test
  void aCarrierNoLongerToldSoundsNoRemoval() throws IOException {
    CueRules rules = rules();
    rules.tick(frame(1, troop()));
    rules.tick(frame(2, troop(status("Snare", 1))));
    assertThat(sounds(rules.tick(frame(3)))).isEmpty();
  }

  @Test
  void aHitSoundsEachHitFrequencyOverFiftyVisits() throws IOException {
    CueRules rules = rules();
    rules.tick(frame(1, troop()));
    List<Integer> hits = new ArrayList<>();
    // HitFrequency 100: a hit every 2 visits.
    for (int visit = 1; visit <= 6; visit++) {
      if (!sounds(rules.tick(frame(1 + visit, troop(status("Sting", visit))))).isEmpty()) {
        hits.add(visit);
      }
    }
    assertThat(hits).containsExactly(2, 4, 6);
  }

  @Test
  void theVisitThatSpendsAnInstanceHitsAsItGoes() throws IOException {
    CueRules rules = rules();
    rules.tick(frame(1, troop()));
    // 50 ms left on visit 39: the next visit, 40, spends it and is a hit.
    rules.tick(frame(2, troop(status("Sting", 39))));
    assertThat(sounds(rules.tick(frame(3, troop())))).containsExactly("BUFF.HitEffect:Sting");
  }

  @Test
  void aNegativeFrequencyHitsOnTheFirstVisitAlone() throws IOException {
    CueRules rules = rules();
    rules.tick(frame(1, troop()));
    assertThat(sounds(rules.tick(frame(2, troop(status("Once", 1)))))).containsExactly("BUFF.HitEffect:Once");
    assertThat(sounds(rules.tick(frame(3, troop(status("Once", 2)))))).isEmpty();
  }

  @Test
  void onlyARowWithDamageAndItsOwnTimingHits() {
    StatusFrame second = status("x", 2);
    assertThat(CueRules.hitDue(new AudioManifest.BuffHit(100, 0, 0, 0), EntityKind.TROOP, second, 0)).isFalse();
    assertThat(CueRules.hitDue(new AudioManifest.BuffHit(100, 0, 14, 0), EntityKind.TROOP, second, 0)).isFalse();
    assertThat(CueRules.hitDue(new AudioManifest.BuffHit(100, 0, 14, 0), EntityKind.TOWER, second, 0)).isTrue();
    assertThat(CueRules.hitDue(new AudioManifest.BuffHit(100, 60, 0, 1), EntityKind.TROOP, second, 0)).isFalse();
    assertThat(CueRules.hitDue(new AudioManifest.BuffHit(100, 60, 0, 0), EntityKind.TROOP, second, 0)).isTrue();
    assertThat(
            CueRules.hitDue(
                new AudioManifest.BuffHit(100, 60, 0, 0), EntityKind.TROOP, new StatusFrame("x", -1, -1, 1), 0))
        .isFalse();
    assertThat(CueRules.hitDue(null, EntityKind.TROOP, second, 0)).isFalse();
  }

  @Test
  void aHarmlessBuffSoundsNoHit() throws IOException {
    CueRules rules = rules();
    rules.tick(frame(1, troop()));
    assertThat(sounds(rules.tick(frame(2, troop(status("Harmless", 1)))))).isEmpty();
    assertThat(sounds(rules.tick(frame(3, troop(status("Harmless", 2)))))).isEmpty();
  }
}
