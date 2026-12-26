package com.kbi.etl.adapter.out.client;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.kbi.etl.bootstrap.HttpClients;
import com.kbi.etl.domain.exception.SecretUnavailableException;
import com.kbi.etl.domain.model.SecretReference;
import com.kbi.etl.support.MutableClock;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.micrometer.observation.ObservationRegistry;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/** How the Vault client behaves when Vault does not. */
class VaultSecretStoreIT {

  @RegisterExtension
  static final WireMockExtension VAULT =
      WireMockExtension.newInstance()
          .options(wireMockConfig().dynamicPort().dynamicHttpsPort())
          .build();

  private static final SecretReference PATH = new SecretReference("etl/sources/orders");

  private final MutableClock clock = new MutableClock();

  private VaultSecretStore store(CircuitBreaker breaker) {
    return store(breaker, "http://localhost:" + VAULT.getPort());
  }

  private VaultSecretStore store(CircuitBreaker breaker, String url) {
    VAULT.stubFor(
        post("/v1/auth/approle/login").willReturn(okJson("{\"auth\":{\"client_token\":\"t\"}}")));
    return new VaultSecretStore(
        HttpClients.restClient(URI.create(url), ObservationRegistry.NOOP),
        breaker,
        new VaultSecretStore.Access("secret", "role", "secret", Duration.ofMinutes(1)),
        Clock.systemUTC());
  }

  private void answer(ResponseDefinitionBuilder response) {
    VAULT.stubFor(get(urlPathMatching("/v1/secret/data/.*")).willReturn(response));
  }

  @Test
  @Tag("EXT-007")
  @Tag("RES-008")
  void givesUpOnSilence() {
    answer(aResponse().withFixedDelay(20_000));
    VaultSecretStore store = store(HttpClients.breaker("silent"));
    long start = System.nanoTime();
    assertThatThrownBy(() -> store.read(PATH)).isInstanceOf(SecretUnavailableException.class);
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(8));
  }

  @Test
  @Tag("EXT-008")
  void refusesUnreadableAnswers() {
    answer(okJson("{\"data\": 7"));
    assertThatThrownBy(() -> store(HttpClients.breaker("broken")).read(PATH))
        .isInstanceOf(SecretUnavailableException.class);
  }

  @Test
  @Tag("RES-005")
  @Tag("RES-006")
  void stopsAskingBrokenVaultAndRecovers() {
    CircuitBreaker breaker =
        CircuitBreaker.of(
            "test",
            CircuitBreakerConfig.from(HttpClients.breaker("defaults").getCircuitBreakerConfig())
                .clock(clock)
                .build());
    VaultSecretStore store = store(breaker);
    answer(serverError());
    for (int i = 0; i < 8; i++) {
      assertThatThrownBy(() -> store.read(PATH)).isInstanceOf(SecretUnavailableException.class);
    }
    VAULT.verify(5, getRequestedFor(urlPathMatching("/v1/secret/data/.*")));

    answer(okJson("{\"data\":{\"data\":{\"key\":\"v\"},\"metadata\":{\"version\":3}}}"));
    clock.advance(Duration.ofSeconds(31));
    assertThat(store.read(PATH).version()).isEqualTo(3);
  }

  @Test
  @Tag("DATA-09")
  void sendsNothingOverAnUntrustedCertificate() {
    VaultSecretStore store =
        store(HttpClients.breaker("untrusted"), "https://localhost:" + VAULT.getHttpsPort());
    assertThatThrownBy(() -> store.read(PATH))
        .isInstanceOf(SecretUnavailableException.class)
        .hasStackTraceContaining("SSLHandshakeException");
    VAULT.verify(0, postRequestedFor(urlPathMatching("/.*")));
  }
}
