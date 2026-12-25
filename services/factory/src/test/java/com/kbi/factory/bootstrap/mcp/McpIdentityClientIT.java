package com.kbi.factory.bootstrap.mcp;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.kbi.factory.application.port.out.AgentScopes;
import com.kbi.factory.bootstrap.properties.FeatureProperties;
import com.kbi.factory.domain.exception.AgentAccessUnavailableException;
import com.kbi.factory.domain.model.ProjectId;
import io.micrometer.observation.ObservationRegistry;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Where the identity provider client, as {@link McpConfig} builds it, refuses to send a call. */
class McpIdentityClientIT {

  private static final ProjectId PROJECT =
      new ProjectId(UUID.fromString("7f1c2b9e-1111-4222-8333-944445555666"));
  private static final String TOKEN = "{\"access_token\":\"admin-token\"}";

  // HTTPS uses WireMock's own self-signed certificate, which the JDK does not trust.
  private final WireMockServer provider =
      new WireMockServer(options().dynamicPort().dynamicHttpsPort());
  private final WireMockServer elsewhere = new WireMockServer(options().dynamicPort());

  @BeforeEach
  void startServers() {
    provider.start();
    elsewhere.start();
    provider.stubFor(post(urlEqualTo("/token")).willReturn(okJson(TOKEN)));
    elsewhere.stubFor(post(urlEqualTo("/token")).willReturn(okJson(TOKEN)));
  }

  @AfterEach
  void stopServers() {
    provider.stop();
    elsewhere.stop();
  }

  private static AgentScopes scopes(String base) {
    return new McpConfig(
            new FeatureProperties(
                true, true, true, true, false, false, false, false, false, false, false, false,
                false, false))
        .agentScopes(
            new IdentityProperties(
                base + "/token", base + "/admin", "factory-provisioner", "s3cret"),
            new McpProperties(
                "http://localhost:8080",
                "factory-mcp",
                "factory-agent",
                Duration.ofMinutes(60),
                120),
            ObservationRegistry.NOOP);
  }

  @Test
  @Tag("DATA-09")
  void sendsNothingOverAnUntrustedCertificate() {
    AgentScopes scopes = scopes("https://localhost:" + provider.httpsPort());

    assertThatThrownBy(() -> scopes.ensure(PROJECT, "Orders"))
        .isInstanceOf(AgentAccessUnavailableException.class)
        .hasStackTraceContaining("SSLHandshakeException");

    provider.verify(0, anyRequestedFor(anyUrl()));
  }

  @Test
  @Tag("INPUT-11")
  void followsNoRedirectToAnotherServer() {
    // 307 keeps the method and the body, so following it would hand over the client secret.
    provider.stubFor(
        post(urlEqualTo("/token"))
            .willReturn(
                aResponse()
                    .withStatus(307)
                    .withHeader("Location", elsewhere.baseUrl() + "/token")));
    AgentScopes scopes = scopes("http://localhost:" + provider.port());

    assertThatThrownBy(() -> scopes.ensure(PROJECT, "Orders"))
        .isInstanceOf(AgentAccessUnavailableException.class);

    elsewhere.verify(0, anyRequestedFor(anyUrl()));
  }
}
