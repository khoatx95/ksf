package com.kbi.etl.adapter.out.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.kbi.etl.application.model.result.Secret;
import com.kbi.etl.application.port.out.SecretStore;
import com.kbi.etl.domain.exception.SecretMissingException;
import com.kbi.etl.domain.exception.SecretUnavailableException;
import com.kbi.etl.domain.model.SecretReference;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Reads credentials from HashiCorp Vault's key-value engine, version 2, with an AppRole. A read is
 * reused for {@code refreshAfter}, so a rotated credential is in use soon after (PRD-015 NFR-003).
 */
public final class VaultSecretStore implements SecretStore {

  private static final String SIGN_IN_HEADER = "X-Vault-Token";
  private static final int MAX_CREDENTIALS = 1000;

  private final RestClient http;
  private final CircuitBreaker breaker;
  private final Access access;
  private final Clock clock;
  private final Cache<String, Secret> secrets;
  private final AtomicReference<@Nullable String> token = new AtomicReference<>();

  /** Calls Vault behind the circuit breaker. */
  public VaultSecretStore(RestClient http, CircuitBreaker breaker, Access access, Clock clock) {
    this.http = http;
    this.breaker = breaker;
    this.access = access;
    this.clock = clock;
    this.secrets =
        Caffeine.newBuilder()
            .maximumSize(MAX_CREDENTIALS)
            .expireAfterWrite(access.refreshAfter())
            .build();
  }

  /** How the service signs in and which engine holds the credentials. */
  public record Access(String mount, String roleId, String secretId, Duration refreshAfter) {}

  @Override
  public Secret read(SecretReference reference) {
    return Objects.requireNonNull(secrets.get(reference.path(), this::fetch));
  }

  private Secret fetch(String path) {
    try {
      return breaker.executeSupplier(() -> fetchSignedIn(path));
    } catch (CallNotPermittedException | RestClientException e) {
      throw new SecretUnavailableException("The credential cannot be read from Vault", e);
    }
  }

  private Secret fetchSignedIn(String path) {
    String current = token.get();
    if (current != null) {
      try {
        return secret(path, current);
      } catch (HttpClientErrorException.Forbidden e) {
        // The token ended or was revoked: sign in again, once.
        token.set(null);
      }
    }
    String fresh = signIn();
    token.set(fresh);
    return secret(path, fresh);
  }

  private String signIn() {
    SignIn answer =
        http.post()
            .uri("/v1/auth/approle/login")
            .body(Map.of("role_id", access.roleId(), "secret_id", access.secretId()))
            .retrieve()
            .body(SignIn.class);
    if (answer == null) {
      throw new SecretUnavailableException("Vault gave no token", null);
    }
    return answer.auth().clientToken();
  }

  private Secret secret(String path, String vaultToken) {
    Read answer =
        http.get()
            .uri("/v1/" + access.mount() + "/data/" + path)
            .header(SIGN_IN_HEADER, vaultToken)
            .retrieve()
            .onStatus(
                status -> status.value() == HttpStatus.NOT_FOUND.value(),
                (request, response) -> {
                  throw new SecretMissingException();
                })
            .body(Read.class);
    if (answer == null) {
      throw new SecretUnavailableException("Vault gave no credential", null);
    }
    return new Secret(answer.data().data(), answer.data().metadata().version(), clock.instant());
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  private record SignIn(Auth auth) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  private record Auth(@JsonProperty("client_token") String clientToken) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  private record Read(Data data) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  private record Data(Map<String, String> data, Metadata metadata) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  private record Metadata(int version) {}
}
