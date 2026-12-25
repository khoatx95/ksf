package com.kbi.factory.bootstrap.console;

import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.kbi.factory.bootstrap.properties.FeatureProperties;
import org.junit.jupiter.api.Test;

class ConsoleConfigTest {

  @Test
  void refusesTheConsoleWithoutDesignStages() {
    assertThatIllegalStateException()
        .isThrownBy(() ->
            new ConsoleConfig(
                new FeatureProperties(
                    true, true, true, false, false, true, false, false, false, false, false, false,
                    false, false)))
        .withMessageContaining("factory.features.design-stages");
  }
}
