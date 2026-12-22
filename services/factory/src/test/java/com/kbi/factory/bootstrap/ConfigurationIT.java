package com.kbi.factory.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.factory.bootstrap.properties.FeatureProperties;
import com.kbi.factory.bootstrap.properties.SecurityProperties;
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
  @EnableConfigurationProperties({SecurityProperties.class, FeatureProperties.class})
  static class BoundProperties {}

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
          .withUserConfiguration(BoundProperties.class);

  private static final String[] REQUIRED = {
    "factory.security.issuer=https://sso.test/realms/factory",
    "factory.security.jwk-set-uri=https://sso.test/keys",
    "factory.security.audience=factory-api"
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
