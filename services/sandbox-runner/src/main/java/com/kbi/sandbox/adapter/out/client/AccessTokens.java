package com.kbi.sandbox.adapter.out.client;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * The runner's access token, from the client credentials grant, kept until shortly before it ends.
 */
public final class AccessTokens {

  private static final Duration EARLY = Duration.ofSeconds(30);

  private final RestClient http;
  private final Account account;
  private final Clock clock;
  private final AtomicReference<@Nullable Held> held = new AtomicReference<>();

  /** Asks the identity provider as the account. */
  public AccessTokens(RestClient http, Account account, Clock clock) {
    this.http = http;
    this.account = account;
    this.clock = clock;
  }

  /** A token that is still valid. */
  public String token() {
    Held current = held.get();
    if (current != null && clock.instant().isBefore(current.until())) {
      return current.token();
    }
    Held fresh = request();
    held.set(fresh);
    return fresh.token();
  }

  private Held request() {
    MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("grant_type", "client_credentials");
    form.add("client_id", account.clientId());
    form.add("client_secret", account.clientSecret());
    Instant asked = clock.instant();
    TokenResponse response;
    try {
      response =
          http.post()
              .uri(URI.create(account.tokenUri()))
              .contentType(MediaType.APPLICATION_FORM_URLENCODED)
              .body(form)
              .retrieve()
              .body(TokenResponse.class);
    } catch (RestClientException e) {
      throw new SandboxUnavailableException("The identity provider gave no token", e);
    }
    if (response == null || response.accessToken() == null) {
      throw new SandboxUnavailableException("The identity provider gave no token");
    }
    Duration lifetime = Duration.ofSeconds(response.expiresIn()).minus(EARLY);
    return new Held(response.accessToken(), asked.plus(lifetime));
  }

  /**
   * The runner's confidential client at the identity provider.
   *
   * @param tokenUri the token endpoint of the realm
   * @param clientId the client
   * @param clientSecret its secret
   */
  public record Account(String tokenUri, String clientId, String clientSecret) {

    /** Without the secret, which must reach no log. */
    @Override
    public String toString() {
      return "Account[" + clientId + "]";
    }
  }

  private record TokenResponse(
      @JsonProperty("access_token") @Nullable String accessToken,
      @JsonProperty("expires_in") long expiresIn) {}

  private record Held(String token, Instant until) {

    @Override
    public String toString() {
      return "Held[until=" + until + "]";
    }
  }
}
