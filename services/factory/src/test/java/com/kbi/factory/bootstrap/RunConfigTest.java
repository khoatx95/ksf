package com.kbi.factory.bootstrap;

import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.kbi.factory.bootstrap.properties.FeatureProperties;
import org.junit.jupiter.api.Test;

/** A flag that could never take effect stops the start. */
class RunConfigTest {

  @Test
  void refusesScaffoldingWithoutTheConsole() {
    assertThatIllegalStateException()
        .isThrownBy(() ->
            new RunConfig(
                new FeatureProperties(
                    true, true, true, true, true, false, true, false, false, false, false, false,
                    false, false)))
        .withMessageContaining("factory.features.console");
  }
}
