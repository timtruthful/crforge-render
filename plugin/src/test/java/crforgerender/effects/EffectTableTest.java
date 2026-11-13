package crforgerender.effects;

import static org.assertj.core.api.Assertions.assertThat;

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
  void aBakeWithoutBuffScalesScalesNothing() {
    EffectTable table = EffectTable.parse("{\"ruins\":[],\"rows\":{},\"effects\":{},\"emitters\":{}}");
    assertThat(table.buffScalePercent("Pulse")).isZero();
  }
}
