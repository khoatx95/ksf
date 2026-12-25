package com.kbi.factory.bootstrap;

import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.kbi.factory.bootstrap.properties.FeatureProperties;
import org.junit.jupiter.api.Test;

class SandboxConfigTest {

  /** PRD-009 rollout: only submitted code is built. */
  @Test
  void refusesTheSandboxWithoutCodeSubmission() {
    assertThatIllegalStateException()
        .isThrownBy(() ->
            new SandboxConfig(
                new FeatureProperties(
                    true, true, true, true, true, true, true, false, true, false, false, false,
                    false, false)))
        .withMessageContaining("factory.features.code-submission");
  }
}
