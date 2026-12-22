package com.kbi.factory.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Replaces the stub steps with steps a test scripts. */
@TestConfiguration(proxyBeanMethods = false)
public class ScriptedStepsConfig {

  @Bean
  @Primary
  ScriptedSteps scriptedSteps() {
    return new ScriptedSteps();
  }
}
