package com.kbi.etl.adapter.out.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.kbi.etl.application.model.result.Secret;
import com.kbi.etl.application.port.out.SecretStore;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.ExtractionSettings;
import com.kbi.etl.domain.model.SecretReference;
import com.kbi.etl.domain.model.Source;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/** Puts the credential of a source on its requests. */
final class SourceAccess {

  private static final Duration EARLY = Duration.ofSeconds(30);

  private final RestClient http;
  private final SecretStore secrets;
  private final Clock clock;
  private final Map<String, AccessGrant> grants = new ConcurrentHashMap<>();

  SourceAccess(RestClient http, SecretStore secrets, Clock clock) {
    this.http = http;
    this.secrets = secrets;
    this.clock = clock;
  }

  /** Adds the header that the settings ask for. */
  void authorize(HttpHeaders headers, Source source, ExtractionSettings.Access access) {
    SecretReference reference = source.definition().credential();
    if (reference == null) {
      return;
    }
    ExtractionSettings.Scheme scheme = access.scheme();
    if (scheme == ExtractionSettings.Scheme.BEARER) {
      headers.setBearerAuth(secrets.read(reference).field("token"));
    } else if (scheme == ExtractionSettings.Scheme.HEADER) {
      headers.set(access.header(), secrets.read(reference).field("key"));
    } else if (scheme == ExtractionSettings.Scheme.OAUTH2) {
      headers.setBearerAuth(grant(source, reference, access));
    }
  }

  /** Forgets an access token that the source refused. */
  void refused(Source source) {
    grants.remove(source.name().value());
  }

  private String grant(Source source, SecretReference reference, ExtractionSettings.Access access) {
    return grants
        .compute(
            source.name().value(),
            (name, held) ->
                held != null && held.until().isAfter(clock.instant())
                    ? held
                    : fetch(secrets.read(reference), access))
        .value();
  }

  /** The client credentials grant of OAuth 2.0 (RFC 6749, section 4.4). */
  private AccessGrant fetch(Secret secret, ExtractionSettings.Access access) {
    MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("grant_type", "client_credentials");
    String scope = access.scope();
    if (scope != null) {
      form.add("scope", scope);
    }
    Granted granted =
        http.post()
            .uri(Objects.requireNonNull(access.endpoint()))
            .headers(headers ->
                headers.setBasicAuth(secret.field("client_id"), secret.field("client_secret")))
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(form)
            .retrieve()
            .body(Granted.class);
    if (granted == null) {
      throw new StepFailedException("The OAuth endpoint gave no access token", null);
    }
    Duration life = Duration.ofSeconds(Objects.requireNonNullElse(granted.seconds(), 60L));
    return new AccessGrant(granted.value(), clock.instant().plus(life).minus(EARLY));
  }

  private record AccessGrant(String value, Instant until) {

    @Override
    public String toString() {
      return "AccessGrant[until=" + until + "]";
    }
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  private record Granted(
      @JsonProperty("access_token") String value,
      @JsonProperty("expires_in") @Nullable Long seconds) {

    @Override
    public String toString() {
      return "Granted[seconds=" + seconds + "]";
    }
  }
}
