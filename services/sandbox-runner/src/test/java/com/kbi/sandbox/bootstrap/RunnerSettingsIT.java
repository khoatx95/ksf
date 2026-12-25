package com.kbi.sandbox.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.util.unit.DataSize;

/** The settings of application.yaml with what an environment adds. */
class RunnerSettingsIT {

  private static final Map<String, String> REQUIRED =
      Map.of(
          "factory-url", "http://factory:8080",
          "identity.token-uri", "http://keycloak:8080/token",
          "identity.client-id", "sandbox-runner",
          "identity.client-secret", "a-secret",
          "mirror.url", "http://sandbox-mirror:8080",
          "mirror.container", "local-sandbox-mirror-1");

  private final ApplicationContextRunner context =
      new ApplicationContextRunner()
          .withInitializer(new ConfigDataApplicationContextInitializer())
          .withUserConfiguration(Settings.class);

  private static String[] values(Map<String, String> settings) {
    return settings.entrySet().stream()
        .map(entry -> "sandbox.runner." + entry.getKey() + "=" + entry.getValue())
        .toArray(String[]::new);
  }

  private ApplicationContextRunner with(String key, String value) {
    Map<String, String> settings = new LinkedHashMap<>(REQUIRED);
    settings.put(key, value);
    return context.withPropertyValues(values(settings));
  }

  @Test
  @Tag("CFG-001")
  void bindsTheDefaultsAndWhatTheEnvironmentNames() {
    context
        .withPropertyValues(values(REQUIRED))
        .run(running -> {
          RunnerProperties properties = running.getBean(RunnerProperties.class);
          assertThat(properties.limits().time()).isEqualTo(Duration.ofMinutes(15));
          assertThat(properties.limits().memory()).isEqualTo(DataSize.ofGigabytes(2));
          assertThat(properties.concurrency()).isOne();
          assertThat(properties.docker().runtime()).isEmpty();
          assertThat(properties.docker().buildImage()).contains("@sha256:");
          assertThat(properties.identity()).hasToString("Identity[sandbox-runner]");
        });
  }

  /** The names that the compose file gives the variables. */
  @Test
  @Tag("CFG-004")
  void takesEveryRequiredSettingFromItsEnvironmentVariable() {
    Map<String, Object> variables = new LinkedHashMap<>();
    REQUIRED.forEach((key, value) ->
        variables.put(
            "SANDBOX_RUNNER_" + key.replace('.', '_').replace('-', '_').toUpperCase(Locale.ROOT),
            value));
    context
        .withInitializer(running ->
            running
                .getEnvironment()
                .getPropertySources()
                .addFirst(new SystemEnvironmentPropertySource("test-systemEnvironment", variables)))
        .run(running ->
            assertThat(running.getBean(RunnerProperties.class).mirror().container())
                .isEqualTo("local-sandbox-mirror-1"));
  }

  @ParameterizedTest
  @CsvSource({
    "factory-url",
    "identity.token-uri",
    "identity.client-id",
    "identity.client-secret",
    "mirror.url",
    "mirror.container"
  })
  @Tag("CFG-002")
  @Tag("START-005")
  void doesNotStartWithoutEachRequiredSetting(String missing) {
    Map<String, String> settings = new LinkedHashMap<>(REQUIRED);
    settings.remove(missing);

    context.withPropertyValues(values(settings)).run(running -> assertThat(running).hasFailed());
  }

  /** PRD-009 NFR-001: no environment may allow more than 15 minutes. */
  @ParameterizedTest
  @CsvSource({
    "limits.time, 16m",
    "concurrency, 0",
    "concurrency, 9",
    "poll-interval, 1h",
    "scope, 'Not A Name'",
    "limits.processes, 1",
    "http.read-timeout, 1h"
  })
  @Tag("CFG-003")
  @Tag("START-005")
  void doesNotStartWithAnInvalidSetting(String key, String value) {
    with(key, value).run(running -> assertThat(running).hasFailed());
  }

  @Configuration(proxyBeanMethods = false)
  @EnableConfigurationProperties(RunnerProperties.class)
  static class Settings {}
}
