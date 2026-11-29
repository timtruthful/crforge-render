package crforgerender.effects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** What the effects bake writes beyond effects: a buff's scale on its carrier (docs/findings/unit-art-scale.md). */
class EffectTableTest {

  @Test
  void aBuffScalesItsCarrierByItsBakedPercentAndOtherwiseNot() {
    EffectTable table =
        EffectTable.parse(
            """
            {"ruins":[],"rows":{},"effects":{},"emitters":{},"buffScales":{"Pulse":80}}
            """);
    assertThat(table.buffScalePercent("Pulse")).isEqualTo(80);
    assertThat(table.buffScalePercent("Rage")).isZero();
  }

  @Test
  void aFilterBuffGrowsItsCarrierByItsBakedPercentAndABodyNodeRowIsKnown() {
    EffectTable table =
        EffectTable.parse(
            """
            {"ruins":[],"rows":{},"effects":{},"emitters":{},"filterScales":{"GrowthBoost":130},
             "bodyNodeRows":["Cannon"]}
            """);
    assertThat(table.filterScalePercent("GrowthBoost")).isEqualTo(130);
    assertThat(table.filterScalePercent("Pulse")).isZero();
    assertThat(table.drawsInBodyNode("Cannon")).isTrue();
    assertThat(table.drawsInBodyNode("Prince")).isFalse();
  }

  @Test
  void aBakeWithoutBuffScalesScalesNothing() {
    EffectTable table = EffectTable.parse("{\"ruins\":[],\"rows\":{},\"effects\":{},\"emitters\":{}}");
    assertThat(table.buffScalePercent("Pulse")).isZero();
  }

  @Test
  void aProjectilesOwnersAreGivenUnmodifiable() {
    EffectTable table =
        EffectTable.parse(
            """
            {"ruins":[],"emitters":{},"effects":{},
             "rows":{"Archer":{"CHARACTER":{"projectile":"Arrow"}}}}
            """);
    assertThat(table.owners("Arrow")).containsExactly("Archer");
    // One parse serves many battles (CrForgeRenderPlugin.Kept): no caller may change it.
    assertThatThrownBy(() -> table.owners("Arrow").add("Other")).isInstanceOf(UnsupportedOperationException.class);
  }
}
