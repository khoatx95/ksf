package com.kbi.factory.bootstrap;

import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.kbi.factory.bootstrap.properties.FeatureProperties;
import org.junit.jupiter.api.Test;

class SubmissionConfigTest {

  @Test
  void refusesDesignStagesWithoutAgentAccess() {
    assertThatIllegalStateException()
        .isThrownBy(() ->
            new SubmissionConfig(
                new FeatureProperties(
                    true, true, true, false, true, false, false, false, false, false, false, false,
                    false, false)))
        .withMessageContaining("factory.features.mcp");
  }
}
