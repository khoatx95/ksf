package com.kbi.factory.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.factory.bootstrap.properties.FeatureProperties;
import com.kbi.factory.bootstrap.properties.RunProperties;
import com.kbi.factory.bootstrap.properties.SecurityProperties;
import com.kbi.factory.bootstrap.properties.StorageProperties;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.SystemEnvironmentPropertySource;

/** The typed settings: binding, validation and environment overrides. */
class ConfigurationIT {

  @Configuration(proxyBeanMethods = false)
  @EnableConfigurationProperties({
    SecurityProperties.class,
    FeatureProperties.class,
    StorageProperties.class,
    RunProperties.class
  })
  static class BoundProperties {}

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
          .withUserConfiguration(BoundProperties.class);

  private static final String[] REQUIRED = {
    "factory.security.issuer=https://sso.test/realms/factory",
    "factory.security.jwk-set-uri=https://sso.test/keys",
    "factory.security.audience=factory-api",
    "factory.storage.endpoint=http://store.test:8333",
    "factory.storage.region=us-east-1",
    "factory.storage.bucket=factory-artifacts",
    "factory.storage.access-key=access",
    "factory.storage.secret-key=very-secret",
    "factory.storage.max-input-bytes=1048576",
    "factory.storage.max-artifact-bytes=67108864",
    "factory.storage.purge-cron=0 17 * * * *",
    "factory.runs.max-attempts=3",
    "factory.runs.max-active=5",
    "factory.runs.lease=60s",
    "factory.runs.heartbeat-interval=15s",
    "factory.runs.max-step-duration=20m",
    "factory.runs.poll-interval=1s",
    "factory.runs.retry-delay=2s",
    "factory.runs.claim-ttl=15m",
    "factory.runs.claim-expiry-interval=10s"
  };

  @Test
  @Tag("CFG-001")
  void bindsSettingsAndTheirDefaults() {
    runner
        .withPropertyValues(REQUIRED)
        .run(context -> {
          SecurityProperties security = context.getBean(SecurityProperties.class);
          assertThat(security.issuer()).isEqualTo("https://sso.test/realms/factory");
          assertThat(context.getBean(FeatureProperties.class).projects()).isFalse();
          assertThat(context.getBean(FeatureProperties.class).specs()).isFalse();
          assertThat(context.getBean(FeatureProperties.class).runs()).isFalse();
          RunProperties runs = context.getBean(RunProperties.class);
          assertThat(runs.maxAttempts()).isEqualTo(3);
          assertThat(runs.maxActive()).isEqualTo(5);
          assertThat(runs.worker()).isTrue();
          StorageProperties storage = context.getBean(StorageProperties.class);
          assertThat(storage.maxInputBytes()).isEqualTo(1 << 20);
          assertThat(storage.maxArtifactBytes()).isEqualTo(64 << 20);
          assertThat(storage.toString()).doesNotContain("very-secret", "access");
        });
  }

  @Test
  @Tag("CFG-002")
  @Tag("START-005")
  void doesNotStartWithoutTheSignOnProvider() {
    runner.run(context -> assertThat(context).hasFailed());
  }

  @Test
  @Tag("CFG-003")
  void rejectsBlankAndUnreadableValues() {
    runner
        .withPropertyValues(REQUIRED)
        .withPropertyValues("factory.security.audience= ")
        .run(context -> assertThat(context).hasFailed());
    runner
        .withPropertyValues(REQUIRED)
        .withPropertyValues("factory.features.projects=perhaps")
        .run(context -> assertThat(context).hasFailed());
    runner
        .withPropertyValues(REQUIRED)
        .withPropertyValues("factory.storage.secret-key=")
        .run(context -> assertThat(context).hasFailed());
    runner
        .withPropertyValues(REQUIRED)
        .withPropertyValues("factory.storage.max-input-bytes=0")
        .run(context -> assertThat(context).hasFailed());
    // A lease this long would leave a dead worker's job waiting over 2 minutes (PRD-003 NFR-001).
    runner
        .withPropertyValues(REQUIRED)
        .withPropertyValues("factory.runs.lease=3m")
        .run(context -> assertThat(context).hasFailed());
  }

  @Test
  @Tag("CFG-004")
  void takesEnvironmentVariables() {
    runner
        .withPropertyValues(REQUIRED)
        .withInitializer(context ->
            context
                .getEnvironment()
                .getPropertySources()
                .addFirst(
                    new SystemEnvironmentPropertySource(
                        "test-systemEnvironment", Map.of("FACTORY_FEATURES_PROJECTS", "true"))))
        .run(context -> assertThat(context.getBean(FeatureProperties.class).projects()).isTrue());
  }
}
