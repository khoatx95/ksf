package com.kbi.factory.bootstrap.mcp;

import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.kbi.factory.bootstrap.properties.FeatureProperties;
import org.junit.jupiter.api.Test;

class McpConfigTest {

  @Test
  void refusesAgentsWithoutRuns() {
    assertThatIllegalStateException()
        .isThrownBy(() ->
            new McpConfig(
                new FeatureProperties(
                    true, false, false, true, false, false, false, false, false, false, false,
                    false, false, false)))
        .withMessageContaining("factory.features.runs");
  }
}
