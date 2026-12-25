package com.kbi.sandbox.bootstrap;

import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.kbi.sandbox.application.port.out.WorkQueue;
import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import io.micrometer.observation.ObservationRegistry;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.web.client.RestClient;

/**
 * The runner's calls to the factory and the identity provider, made as the deployment makes them.
 */
class ClientTlsIT {

  /** Presents the certificate that WireMock makes for itself, which no client trusts. */
  private static final WireMockServer UNTRUSTED =
      new WireMockServer(WireMockConfiguration.options().dynamicPort().dynamicHttpsPort());

  private final ApplicationContextRunner context =
      new ApplicationContextRunner()
          .withInitializer(new ConfigDataApplicationContextInitializer())
          .withBean(RestClient.Builder.class, RestClient::builder)
          .withBean(ObservationRegistry.class, () -> ObservationRegistry.NOOP)
          .withUserConfiguration(Clients.class);

  @BeforeAll
  static void start() {
    UNTRUSTED.start();
  }

  @AfterAll
  static void stop() {
    UNTRUSTED.stop();
  }

  @Test
  @Tag("DATA-09")
  void sendsNothingOverAnUntrustedCertificate() {
    String https = "https://localhost:" + UNTRUSTED.httpsPort();

    context
        .withPropertyValues(
            "sandbox.runner.factory-url=" + https,
            "sandbox.runner.identity.token-uri=" + https + "/token",
            "sandbox.runner.identity.client-id=sandbox-runner",
            "sandbox.runner.identity.client-secret=a-secret",
            "sandbox.runner.mirror.url=http://sandbox-mirror:8080",
            "sandbox.runner.mirror.container=local-sandbox-mirror-1")
        .run(running ->
            assertThatThrownBy(() -> running.getBean(WorkQueue.class).claim(List.of(), 1))
                .isInstanceOf(SandboxUnavailableException.class)
                .hasStackTraceContaining("SSLHandshakeException"));

    UNTRUSTED.verify(0, anyRequestedFor(anyUrl()));
  }

  @Configuration(proxyBeanMethods = false)
  @EnableConfigurationProperties(RunnerProperties.class)
  @Import(ClientConfig.class)
  static class Clients {}
}
