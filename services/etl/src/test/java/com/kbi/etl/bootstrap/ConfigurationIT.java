package com.kbi.etl.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.etl.bootstrap.properties.FeatureProperties;
import com.kbi.etl.bootstrap.properties.SecurityProperties;
import com.kbi.etl.bootstrap.properties.SourceProperties;
import com.kbi.etl.bootstrap.properties.VaultProperties;
import java.util.List;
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
    SourceProperties.class,
    VaultProperties.class
  })
  static class BoundProperties {}

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
          .withUserConfiguration(BoundProperties.class);

  private static final String[] REQUIRED = {
    "etl.security.issuer=https://sso.test/realms/factory",
    "etl.security.jwk-set-uri=https://sso.test/keys",
    "etl.security.audience=etl-api",
    "etl.vault.url=http://vault.test:8200",
    "etl.vault.mount=secret",
    "etl.vault.role-id=role",
    "etl.vault.secret-id=very-secret",
    "etl.vault.refresh-after=60s"
  };

  @Test
  @Tag("CFG-001")
  void bindsSettingsAndTheirDefaults() {
    runner
        .withPropertyValues(REQUIRED)
        .run(context -> {
          assertThat(context.getBean(FeatureProperties.class).sourceRegistry()).isFalse();
          assertThat(context.getBean(SourceProperties.class).allowedHosts()).isEmpty();
          assertThat(context.getBean(VaultProperties.class).toString())
              .doesNotContain("very-secret");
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
    for (String broken :
        List.of(
            "etl.security.audience= ",
            "etl.features.source-registry=perhaps",
            "etl.vault.secret-id=",
            // A rotated credential must be in use within 5 minutes (PRD-015 NFR-003).
            "etl.vault.refresh-after=6m")) {
      runner
          .withPropertyValues(REQUIRED)
          .withPropertyValues(broken)
          .run(context -> assertThat(context).as(broken).hasFailed());
    }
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
                        "test-systemEnvironment",
                        Map.of("ETL_SOURCES_ALLOWED_HOSTS", "a.example.com,*.example.org"))))
        .run(context ->
            assertThat(context.getBean(SourceProperties.class).allowedHosts())
                .containsExactly("a.example.com", "*.example.org"));
  }
}
