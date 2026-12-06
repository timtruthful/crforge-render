package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.crforge.presentation.AttackFrame;
import org.crforge.presentation.DashTimerFrame;
import org.crforge.presentation.EntityFrame;
import org.crforge.presentation.EntityKind;
import org.crforge.presentation.EntityState;
import org.crforge.presentation.ForcedAnimationFrame;
import org.crforge.presentation.MakerFrame;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AttackTimeTest {

  /** A frame as the battle tells it, with its attack timing. */
  static EntityFrame told(EntityFrame entity, int timerMs, int hitSpeedMs, int loadTimeMs) {
    return new EntityFrame(
        entity.id(), entity.kind(), entity.side(), entity.name(), entity.x(), entity.y(), entity.radius(),
        entity.hitPoints(), entity.maxHitPoints(), entity.shield(), entity.maxShield(), entity.air(), entity.king(),
        entity.state(), entity.deploying(), entity.hidden(), entity.hasTarget(), entity.targetX(), entity.targetY(),
        entity.headingX(), entity.headingY(), entity.aimX(), entity.aimY(), entity.height(), entity.statuses(),
        entity.isClone(), 1, new AttackFrame(timerMs, 0, 0, hitSpeedMs, loadTimeMs, 0),
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  private static EntityFrame archer(EntityState state) {
    return new EntityFrame(
        1, EntityKind.TROOP, 0, "Archer", 0, 0, 500, 50, 100, 0, 0, false, false, state, false, false, true, 0,
        0, 0, 100, 0, 0, 0, List.of(), false, EntityFrame.NO_LEVEL, AttackFrame.NONE,
        EntityFrame.NO_CHARGE, false, ForcedAnimationFrame.NONE, EntityFrame.NO_CARRIER, List.of(),
        MakerFrame.NONE, false, 0, DashTimerFrame.NONE);
  }

  @Test
  @DisplayName("a frame that tells its attack timing gives the battle's timer and hit speed, whatever the ticks in state")
  void theToldTimerWins() {
    EntityFrame entity = told(archer(EntityState.ATTACKING), 1325, 1000, 400);
    assertThat(AttackTime.of(entity, 400, 900, 0)).isEqualTo(new AttackTime(1325, 1000));
    assertThat(AttackTime.told(entity)).isTrue();
  }

  @Test
  @DisplayName("a frame built without attack timing has the timer derived from the state's start")
  void aFrameWithoutTimingIsDerived() {
    EntityFrame entity = archer(EntityState.ATTACKING);
    assertThat(AttackTime.told(entity)).isFalse();
    assertThat(AttackTime.of(entity, 400, 900, 9)).isEqualTo(new AttackTime(900, 900));
  }

  @Test
  @DisplayName("the wind-up starts as the timer enters the stretch, and once a cycle")
  void windsUpOnEntering() {
    // Period 900, lead 525: the stretch is from 375 into a cycle.
    assertThat(new AttackTime(400, 900).windsUp(350, 525)).isTrue();
    assertThat(new AttackTime(450, 900).windsUp(400, 525)).isFalse();
    assertThat(new AttackTime(350, 900).windsUp(300, 525)).isFalse();
    assertThat(new AttackTime(400, 900).windsUp(-1, 525)).isTrue();
  }

  @Test
  @DisplayName("a buffed step that skips past a hit into the next stretch still winds up")
  void aLongStepIntoTheNextStretch() {
    assertThat(new AttackTime(1300, 900).windsUp(880, 525)).isTrue();
  }

  @Test
  @DisplayName("a timer the battle sets back into another cycle's stretch winds up again")
  void aTimerSetBack() {
    assertThat(new AttackTime(450, 900).windsUp(1350, 525)).isTrue();
    assertThat(new AttackTime(450, 900).windsUp(500, 525)).isFalse();
  }
}
