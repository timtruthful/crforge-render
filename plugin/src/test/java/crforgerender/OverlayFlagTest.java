package crforgerender;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class OverlayFlagTest {

  private static final HudData.CardDeploy TROOP =
      new HudData.CardDeploy(true, false, false, false, false, false, false);

  private static final HudData.CardDeploy MINER =
      new HudData.CardDeploy(true, false, false, false, true, false, false);

  @Test
  void withNoHoldTheFlagFollowsTheSelectedCard() {
    OverlayFlag flag = new OverlayFlag();
    assertThat(flag.update(TROOP, 0.1f)).isTrue();
    assertThat(flag.update(MINER, 0.1f)).isFalse();
    assertThat(flag.update(TROOP, 0.1f)).isTrue();
    assertThat(flag.update(null, 0.1f)).isFalse();
  }

  @Test
  void aTowerOfTheOtherSideFallingShowsItForThreeSecondsCardOrNone() {
    OverlayFlag flag = new OverlayFlag();
    flag.died("PrincessTower", true, false);
    assertThat(flag.held()).isTrue();
    // No card selected, and then a card that would hide it: the hold keeps the flag set.
    assertThat(flag.update(null, 1)).isTrue();
    assertThat(flag.update(MINER, 1)).isTrue();
    // The hold runs out in this refresh: the overlay still fades in, and the flag clears after it.
    assertThat(flag.update(null, 1)).isTrue();
    assertThat(flag.held()).isFalse();
    assertThat(flag.update(null, 1)).isFalse();
  }

  @Test
  void theHoldRunsOutBeforeTheCardTakesTheFlagAgain() {
    OverlayFlag flag = new OverlayFlag();
    flag.died("KingTower", true, false);
    assertThat(flag.update(MINER, 2.5f)).isTrue();
    assertThat(flag.update(MINER, 1)).isTrue();
    assertThat(flag.update(MINER, 0.1f)).isFalse();
  }

  @Test
  void theViewersOwnTowerOrARowWithoutNoDeploySizesHoldsNothing() {
    OverlayFlag flag = new OverlayFlag();
    flag.died("PrincessTower", true, true);
    flag.died("Tesla", false, false);
    assertThat(flag.held()).isFalse();
    assertThat(flag.update(null, 0.1f)).isFalse();
  }

  @Test
  void aCaptureTowerHoldsItOnEitherSide() {
    OverlayFlag flag = new OverlayFlag();
    flag.died(OverlayFlag.CAPTURE_TOWER, true, true);
    assertThat(flag.held()).isTrue();
    // Still only with its no-deploy sizes.
    OverlayFlag other = new OverlayFlag();
    other.died(OverlayFlag.CAPTURE_TOWER, false, true);
    assertThat(other.held()).isFalse();
  }

  @Test
  void aNewBattleClearsTheHold() {
    OverlayFlag flag = new OverlayFlag();
    flag.died("PrincessTower", true, false);
    flag.reset();
    assertThat(flag.held()).isFalse();
    assertThat(flag.update(null, 0.1f)).isFalse();
  }
}
