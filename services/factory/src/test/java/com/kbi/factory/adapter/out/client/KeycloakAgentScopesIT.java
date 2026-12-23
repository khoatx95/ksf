package com.kbi.factory.adapter.out.client;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.status;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.kbi.factory.domain.exception.AgentAccessUnavailableException;
import com.kbi.factory.domain.model.ProjectId;
import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** The calls to Keycloak's Admin REST API, against a stand-in. */
class KeycloakAgentScopesIT {

  private static final ProjectId PROJECT =
      new ProjectId(UUID.fromString("7f1c2b9e-1111-4222-8333-944445555666"));
  private static final String ID = PROJECT.value().toString();
  private static final String SCOPE_PATH = "/admin/client-scopes/" + ID;
  private static final String ATTACH_PATH =
      "/admin/clients/agent-uuid/optional-client-scopes/" + ID;

  private final WireMockServer keycloak =
      new WireMockServer(WireMockConfiguration.options().dynamicPort());

  @BeforeEach
  void startKeycloak() {
    keycloak.start();
    startStubs();
  }

  @AfterEach
  void stopKeycloak() {
    keycloak.stop();
  }

  private static KeycloakAgentScopes scopes(String base, CircuitBreaker breaker) {
    JdkClientHttpRequestFactory requests =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(1))
                .build());
    requests.setReadTimeout(Duration.ofMillis(500));
    return new KeycloakAgentScopes(
        RestClient.builder().requestFactory(requests).build(),
        breaker,
        new KeycloakAgentScopes.Realm(
            base + "/token", base + "/admin", "factory-provisioner", "s3cret", "factory-agent"));
  }

  private KeycloakAgentScopes scopes() {
    return scopes(keycloak.baseUrl(), CircuitBreaker.ofDefaults("test"));
  }

  @Test
  @Tag("EXT-001")
  @Tag("EXT-002")
  @Tag("EXT-003")
  @Tag("EXT-004")
  @Tag("EXT-005")
  void createsTheScopeAndOffersItToTheAgentClient() {
    String scope = scopes().ensure(PROJECT, "Orders ${admin}");

    assertThat(scope).isEqualTo("project:" + ID);
    keycloak.verify(
        postRequestedFor(urlEqualTo("/token"))
            .withHeader("Content-Type", containing("application/x-www-form-urlencoded"))
            .withRequestBody(
                equalTo(
                    "grant_type=client_credentials&client_id=factory-provisioner"
                        + "&client_secret=s3cret")));
    keycloak.verify(
        postRequestedFor(urlEqualTo("/admin/client-scopes"))
            .withHeader("Authorization", equalTo("Bearer admin-token"))
            .withRequestBody(
                equalToJson(
                    """
                    {"id":"%s","name":"project:%s","protocol":"openid-connect","attributes":
                    {"include.in.token.scope":"true","display.on.consent.screen":"true",
                    "consent.screen.text":"Project Orders admin"}}
                    """
                        .formatted(ID, ID))));
    keycloak.verify(
        getRequestedFor(urlEqualTo("/admin/clients?clientId=factory-agent"))
            .withHeader("Authorization", equalTo("Bearer admin-token")));
    keycloak.verify(
        putRequestedFor(urlEqualTo(ATTACH_PATH))
            .withHeader("Authorization", equalTo("Bearer admin-token")));
  }

  @Test
  void leavesAnExistingScopeAndToleratesAnotherRequestCreatingIt() {
    keycloak.stubFor(get(urlEqualTo(SCOPE_PATH)).willReturn(okJson("{\"id\":\"" + ID + "\"}")));
    assertThat(scopes().ensure(PROJECT, "Orders")).isEqualTo("project:" + ID);
    keycloak.verify(0, postRequestedFor(urlEqualTo("/admin/client-scopes")));

    keycloak.stubFor(get(urlEqualTo(SCOPE_PATH)).willReturn(status(404)));
    keycloak.stubFor(post(urlEqualTo("/admin/client-scopes")).willReturn(status(409)));
    assertThat(scopes().ensure(PROJECT, "Orders")).isEqualTo("project:" + ID);
  }

  @Test
  @Tag("EXT-006")
  void reportsEveryFailureAsUnavailable() {
    for (String path : new String[] {"/token", SCOPE_PATH, "/admin/client-scopes", ATTACH_PATH}) {
      startStubs();
      keycloak.stubFor(any(urlEqualTo(path)).willReturn(status(403)));

      assertThatThrownBy(() -> scopes().ensure(PROJECT, "Orders"))
          .as(path)
          .isInstanceOf(AgentAccessUnavailableException.class);
    }
  }

  @Test
  @Tag("EXT-008")
  void refusesAnswersItCannotRead() {
    keycloak.stubFor(post(urlEqualTo("/token")).willReturn(okJson("not json")));
    assertThatThrownBy(() -> scopes().ensure(PROJECT, "Orders"))
        .isInstanceOf(AgentAccessUnavailableException.class);

    keycloak.stubFor(post(urlEqualTo("/token")).willReturn(okJson("{}")));
    assertThatThrownBy(() -> scopes().ensure(PROJECT, "Orders"))
        .isInstanceOf(AgentAccessUnavailableException.class);

    startStubs();
    keycloak.stubFor(get(urlPathEqualTo("/admin/clients")).willReturn(okJson("[]")));
    assertThatThrownBy(() -> scopes().ensure(PROJECT, "Orders"))
        .isInstanceOf(AgentAccessUnavailableException.class);
  }

  @Test
  @Tag("EXT-007")
  @Tag("RES-008")
  void stopsWaitingForSlowAnswer() {
    keycloak.stubFor(
        post(urlEqualTo("/token")).willReturn(aResponse().withStatus(200).withFixedDelay(5_000)));
    long started = System.nanoTime();

    assertThatThrownBy(() -> scopes().ensure(PROJECT, "Orders"))
        .isInstanceOf(AgentAccessUnavailableException.class);

    assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(4));
  }

  @Test
  @Tag("RES-005")
  @Tag("RES-006")
  void stopsCallingFailedProviderAndTriesAgainLater() {
    CircuitBreaker breaker =
        CircuitBreaker.of(
            "test",
            CircuitBreakerConfig.custom()
                .slidingWindowSize(2)
                .minimumNumberOfCalls(2)
                .waitDurationInOpenState(Duration.ofMillis(200))
                .permittedNumberOfCallsInHalfOpenState(1)
                .build());
    KeycloakAgentScopes scopes = scopes(keycloak.baseUrl(), breaker);
    keycloak.stubFor(post(urlEqualTo("/token")).willReturn(status(500)));
    for (int call = 0; call < 3; call++) {
      assertThatThrownBy(() -> scopes.ensure(PROJECT, "Orders"))
          .isInstanceOf(AgentAccessUnavailableException.class);
    }
    assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
    keycloak.verify(2, postRequestedFor(anyUrl()));

    startStubs();
    await()
        .atMost(Duration.ofSeconds(5))
        .ignoreException(AgentAccessUnavailableException.class)
        .until(() -> scopes.ensure(PROJECT, "Orders").startsWith("project:"));
    assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
  }

  @Test
  @Tag("RESOURCE-003")
  void reusesItsConnection() throws IOException {
    Set<Integer> connections = ConcurrentHashMap.newKeySet();
    HttpServer server =
        HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext(
        "/",
        exchange -> {
          connections.add(exchange.getRemoteAddress().getPort());
          exchange.getRequestBody().readAllBytes();
          String path = exchange.getRequestURI().getPath();
          String body =
              path.endsWith("/clients")
                  ? "[{\"id\":\"agent-uuid\"}]"
                  : "{\"access_token\":\"admin-token\"}";
          byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, bytes.length);
          try (var response = exchange.getResponseBody()) {
            response.write(bytes);
          }
        });
    server.start();
    try {
      KeycloakAgentScopes scopes =
          scopes(
              "http://127.0.0.1:" + server.getAddress().getPort(),
              CircuitBreaker.ofDefaults("test"));
      for (int call = 0; call < 10; call++) {
        scopes.ensure(PROJECT, "Orders");
      }

      assertThat(connections).hasSize(1);
    } finally {
      server.stop(0);
    }
  }

  private void startStubs() {
    keycloak.resetAll();
    keycloak.stubFor(
        post(urlEqualTo("/token")).willReturn(okJson("{\"access_token\":\"admin-token\"}")));
    keycloak.stubFor(get(urlEqualTo(SCOPE_PATH)).willReturn(status(404)));
    keycloak.stubFor(post(urlEqualTo("/admin/client-scopes")).willReturn(status(201)));
    keycloak.stubFor(
        get(urlPathEqualTo("/admin/clients")).willReturn(okJson("[{\"id\":\"agent-uuid\"}]")));
    keycloak.stubFor(put(urlEqualTo(ATTACH_PATH)).willReturn(status(204)));
  }
}
