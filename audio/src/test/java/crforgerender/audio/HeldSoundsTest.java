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
 * The sounds an area effect, a unit's `ContinuousEffect` and a buff hold while their owner is there,
 * and a buff's `DeathEffectOverride` (docs/provenance/audio.md, audio-017 to audio-020).
 */
class HeldSoundsTest {

  /** Earthquake's and GoblinCurse's shapes as the bake writes them, with a small sound table. */
  private static final String MANIFEST =
      String.join(
          "\n",
          "version\ttest",
          "row\tHut\tBUILDING\t-1\t0\t1000\t-\t-\t0\t-",
          "row\tKnight\tCHARACTER\t1200\t700\t1000\t-\t-\t0\t-",
          "moment\tQuake\tAEO.LoopingEffect\t0\t0\tq/deploy\t3800",
          "moment\tQuake\tAEO.OneShotEffect\t0\t1000\tq/pulse\t0",
          "moment\tQuake\tAEO.OneShotEffect\t0\t2000\tq/pulse\t0",
          "moment\tHut\tContinuousEffect\t0\t500\th/party\t0",
          "moment\tKnight\tDeathEffect\t0\t0\tk/die",
          "moment\tCurse\tBUFF.Effect\t0\t0\tc/cast",
          "moment\tCurse\tBUFF.ContinuousEffect\t0\t0\tc/aura",
          "moment\tCurse\tBUFF.TopEffect\t0\t100\tc/top",
          "moment\tRage\tBUFF.ContinuousEffect\t0\t0\tr/loop\t1000",
          "override\tCurse",
          "moment\tCurse\tBUFF.DeathEffectOverride\t0\t0\tc/transform",
          "override\tSilentCurse",
          event("q/deploy"),
          event("q/pulse"),
          event("h/party"),
          event("k/die"),
          event("c/cast"),
          event("c/aura"),
          event("c/top"),
          event("c/transform"),
          event("r/loop"));

  private static String event(String key) {
    return "event\t" + key + "\t0\tevent:/" + key + "\nchoice\t" + key + "\t0\t0\t100\t100\t-6\t0\ts/" + key
        + ".wav\t1\t48000\t100\nmix\t" + key + "\t0\t0\tbus:/SFX";
  }

  private static CueRules rules() throws IOException {
    return new CueRules(AudioManifest.read(new StringReader(MANIFEST)));
  }

  private static EntityFrame entity(int id, EntityKind kind, String name, boolean deploying, String... buffs) {
    List<StatusFrame> statuses = new ArrayList<>();
    for (String buff : buffs) {
      statuses.add(new StatusFrame(buff, 1000, 2000, 1));
    }
    return new EntityFrame(
        id, kind, 0, name, 0, 0, 0, 1, 1, 0, 0, false, false, EntityState.STANDING, deploying, false, false,
        0, 0, 0, 0, 0, 0, 0, statuses, false, EntityFrame.NO_LEVEL, AttackFrame.NONE,
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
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
    return cues.stream().filter(cue -> cue.kind() == Cue.Kind.SOUND).map(Cue::event).toList();
  }

  @Test
  void anAreaSoundsAsItAppearsItsLaterPartsWhileItStaysAndItsLoopRepeats() throws IOException {
    CueRules rules = rules();
    rules.tick(frame(1));
    EntityFrame quake = entity(5, EntityKind.AREA_EFFECT, "Quake", false);
    assertThat(sounds(rules.tick(frame(2, quake)))).containsExactly("q/deploy");
    for (int tick = 3; tick < 22; tick++) {
      assertThat(sounds(rules.tick(frame(tick, quake)))).isEmpty();
    }
    // 1000 ms after tick 2 is tick 22.
    assertThat(sounds(rules.tick(frame(22, quake)))).containsExactly("q/pulse");
    for (int tick = 23; tick < 78; tick++) {
      rules.tick(frame(tick, quake));
    }
    // ForcedLength 3800 restarts the loop: tick 2 + 76.
    assertThat(sounds(rules.tick(frame(78, quake)))).containsExactly("q/deploy");
  }

  @Test
  void anAreaThatLeavesTakesItsLaterSoundsWithIt() throws IOException {
    CueRules rules = rules();
    rules.tick(frame(1));
    EntityFrame quake = entity(5, EntityKind.AREA_EFFECT, "Quake", false);
    rules.tick(frame(2, quake));
    List<String> after = new ArrayList<>();
    for (int tick = 3; tick < 100; tick++) {
      after.addAll(sounds(rules.tick(tick < 30 ? frame(tick, quake) : frame(tick))));
    }
    assertThat(after).containsExactly("q/pulse");
  }

  @Test
  void whatIsAlreadyThereOnTheFirstTickToldHoldsNoSound() throws IOException {
    CueRules rules = rules();
    EntityFrame quake = entity(5, EntityKind.AREA_EFFECT, "Quake", false);
    EntityFrame hut = entity(6, EntityKind.BUILDING, "Hut", false);
    EntityFrame cursed = entity(7, EntityKind.TROOP, "Knight", false, "Curse");
    List<String> all = new ArrayList<>();
    for (int tick = 1; tick < 40; tick++) {
      all.addAll(sounds(rules.tick(frame(tick, quake, hut, cursed))));
    }
    assertThat(all).isEmpty();
  }

  @Test
  void aUnitsContinuousEffectStartsOnceAsItLeavesDeploying() throws IOException {
    CueRules rules = rules();
    rules.tick(frame(1));
    rules.tick(frame(2, entity(6, EntityKind.BUILDING, "Hut", true)));
    assertThat(sounds(rules.tick(frame(3, entity(6, EntityKind.BUILDING, "Hut", true))))).isEmpty();
    EntityFrame up = entity(6, EntityKind.BUILDING, "Hut", false);
    List<String> after = new ArrayList<>();
    for (int tick = 4; tick < 40; tick++) {
      List<Cue> cues = rules.tick(frame(tick, up));
      if (!cues.isEmpty()) {
        // 500 ms after tick 4.
        assertThat(cues.get(0).tick()).isEqualTo(14);
      }
      after.addAll(sounds(cues));
    }
    assertThat(after).containsExactly("h/party");
  }

  @Test
  void aBuffSoundsAsItAppearsAndWhatItHoldsGoesWithIt() throws IOException {
    CueRules rules = rules();
    EntityFrame knight = entity(7, EntityKind.TROOP, "Knight", false);
    rules.tick(frame(1, knight));
    assertThat(sounds(rules.tick(frame(2, entity(7, EntityKind.TROOP, "Knight", false, "Curse")))))
        .containsExactly("c/cast", "c/aura");
    // The TopEffect's sound is due 100 ms later, but the buff has gone by then.
    assertThat(sounds(rules.tick(frame(3, knight)))).isEmpty();
    assertThat(sounds(rules.tick(frame(4, knight)))).isEmpty();
    // Put on again, it sounds again.
    EntityFrame cursed = entity(7, EntityKind.TROOP, "Knight", false, "Curse", "Curse");
    assertThat(sounds(rules.tick(frame(5, cursed)))).containsExactly("c/cast", "c/aura");
    assertThat(sounds(rules.tick(frame(6, cursed)))).isEmpty();
    assertThat(sounds(rules.tick(frame(7, cursed)))).containsExactly("c/top");
  }

  @Test
  void aRepeatingBuffThatGoesAndReturnsBeforeItsNextRepeatKeepsOneChain() throws IOException {
    CueRules rules = rules();
    EntityFrame knight = entity(7, EntityKind.TROOP, "Knight", false);
    rules.tick(frame(1, knight));
    EntityFrame raged = entity(7, EntityKind.TROOP, "Knight", false, "Rage");
    assertThat(sounds(rules.tick(frame(2, raged)))).containsExactly("r/loop");
    assertThat(sounds(rules.tick(frame(3, knight)))).isEmpty();
    assertThat(sounds(rules.tick(frame(4, raged)))).containsExactly("r/loop");
    List<String> later = new ArrayList<>();
    for (int tick = 5; tick <= 44; tick++) {
      later.addAll(sounds(rules.tick(frame(tick, raged))));
    }
    // One chain: repeats at tick 4 + 20 and 4 + 40, not also at 2 + 20.
    assertThat(later).containsExactly("r/loop", "r/loop");
  }

  @Test
  void aBuffsDeathOverrideReplacesTheDeathSoundEvenWhenSilent() throws IOException {
    CueRules rules = rules();
    rules.tick(frame(1));
    EntityFrame cursed = entity(7, EntityKind.TROOP, "Knight", false, "Curse");
    EntityFrame hushed = entity(8, EntityKind.TROOP, "Knight", false, "SilentCurse");
    EntityFrame plain = entity(9, EntityKind.TROOP, "Knight", false);
    rules.tick(frame(2, cursed, hushed, plain));
    rules.tick(frame(3, cursed, hushed, plain));
    rules.tick(frame(4, cursed, hushed, plain));
    List<DeathFrame> deaths =
        List.of(
            new DeathFrame(7, "Knight", 0, 0, 0, DeathCause.KILLED),
            new DeathFrame(8, "Knight", 0, 0, 0, DeathCause.KILLED),
            new DeathFrame(9, "Knight", 0, 0, 0, DeathCause.KILLED));
    assertThat(sounds(rules.tick(frame(5, deaths)))).containsExactly("c/transform", "k/die");
  }

  @Test
  void aScriptedBattlesCueLogIsHeld() throws IOException {
    CueRules rules = rules();
    CueLog log = new CueLog();
    EntityFrame quake = entity(5, EntityKind.AREA_EFFECT, "Quake", false);
    for (int tick = 1; tick <= 30; tick++) {
      List<EntityFrame> told = new ArrayList<>();
      if (tick >= 2 && tick < 25) {
        told.add(quake);
      }
      if (tick >= 3) {
        told.add(entity(6, EntityKind.BUILDING, "Hut", tick < 5));
      }
      if (tick >= 4 && tick < 20) {
        told.add(entity(7, EntityKind.TROOP, "Knight", false, tick >= 8 ? new String[] {"Curse"} : new String[0]));
      }
      List<DeathFrame> deaths =
          tick == 20 ? List.of(new DeathFrame(7, "Knight", 0, 0, 0, DeathCause.KILLED)) : List.of();
      rules.tick(frame(tick, deaths, told.toArray(new EntityFrame[0]))).forEach(log::add);
    }
    assertThat(log.text())
        .isEqualTo(
            String.join(
                "",
                "2 SOUND AEO.LoopingEffect:Quake 5 0 q/deploy once | 0 100 s/q/deploy.wav -6.0000 0.0000\n",
                "8 SOUND BUFF.Effect:Curse 7 0 c/cast once | 0 100 s/c/cast.wav -6.0000 0.0000\n",
                "8 SOUND BUFF.ContinuousEffect:Curse 7 0 c/aura once | 0 100 s/c/aura.wav -6.0000 0.0000\n",
                "10 SOUND BUFF.TopEffect:Curse 7 0 c/top once | 0 100 s/c/top.wav -6.0000 0.0000\n",
                "15 SOUND ContinuousEffect:Hut 6 0 h/party once | 0 100 s/h/party.wav -6.0000 0.0000\n",
                "20 SOUND BUFF.DeathEffectOverride:Curse 7 0 c/transform once | 0 100 s/c/transform.wav -6.0000"
                    + " 0.0000\n",
                "22 SOUND AEO.OneShotEffect:Quake 5 0 q/pulse once | 0 100 s/q/pulse.wav -6.0000 0.0000\n"));
  }
}
