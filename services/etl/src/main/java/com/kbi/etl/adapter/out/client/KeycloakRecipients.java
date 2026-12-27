package com.kbi.etl.adapter.out.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.kbi.etl.application.port.out.RecipientAccess;
import com.kbi.etl.domain.exception.RecipientsUnavailableException;
import com.kbi.etl.domain.model.DatasetName;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Gives a client of the realm the scopes of its datasets through the Admin REST API of Keycloak. It
 * looks after every scope that begins with {@code dataset:} and leaves all others alone.
 */
public final class KeycloakRecipients implements RecipientAccess {

  private static final String PREFIX = "dataset:";
  private static final String DEFAULT = "/default-client-scopes";
  private static final String OPTIONAL = "/optional-client-scopes";
  private static final ParameterizedTypeReference<List<Entry>> ENTRIES =
      new ParameterizedTypeReference<>() {};

  private final RestClient http;
  private final CircuitBreaker breaker;
  private final Realm realm;

  /**
   * The realm and the account of the service in it.
   *
   * @param adminUri the Admin REST API of the realm
   * @param clientId the confidential client whose service account manages clients
   */
  public record Realm(String tokenUri, String adminUri, String clientId, String clientSecret) {

    /** Without the secret, which must reach no log. */
    @Override
    public String toString() {
      return "Realm[" + adminUri + "]";
    }
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  private record Entry(String id, @Nullable String name) {

    boolean isDataset() {
      return name != null && name.startsWith(PREFIX);
    }
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  private record Access(@JsonProperty("access_token") String value) {}

  /** Calls the realm behind the circuit breaker. */
  public KeycloakRecipients(RestClient http, CircuitBreaker breaker, Realm realm) {
    this.http = http;
    this.breaker = breaker;
    this.realm = realm;
  }

  @Override
  public boolean allow(String client, Set<DatasetName> datasets) {
    try {
      return breaker.executeSupplier(() -> isAllowed(client, datasets));
    } catch (CallNotPermittedException | RestClientException | IllegalStateException e) {
      throw new RecipientsUnavailableException(e);
    }
  }

  private boolean isAllowed(String client, Set<DatasetName> datasets) {
    String token = token();
    List<Entry> found = entries(token, "/clients?clientId=" + client);
    if (found.isEmpty()) {
      return false;
    }
    String path = "/clients/" + found.getFirst().id();
    Set<String> missing =
        datasets.stream().map(name -> PREFIX + name.value()).collect(Collectors.toSet());
    for (Entry scope : entries(token, path + DEFAULT)) {
      if (scope.isDataset() && !missing.remove(scope.name())) {
        call(HttpMethod.DELETE, token, path + DEFAULT + "/" + scope.id());
      }
    }
    // One that the client can ask for would do as well.
    for (Entry scope : entries(token, path + OPTIONAL)) {
      if (scope.isDataset()) {
        call(HttpMethod.DELETE, token, path + OPTIONAL + "/" + scope.id());
      }
    }
    for (String name : missing) {
      call(HttpMethod.PUT, token, path + DEFAULT + "/" + scope(token, name));
    }
    return true;
  }

  /** The ID of the scope, which is made when the realm does not have it. */
  private String scope(String token, String name) {
    Optional<String> known = known(token, name);
    if (known.isPresent()) {
      return known.get();
    }
    http.post()
        .uri(URI.create(realm.adminUri() + "/client-scopes"))
        .headers(headers -> headers.setBearerAuth(token))
        .contentType(MediaType.APPLICATION_JSON)
        .body(
            Map.of(
                "name",
                name,
                "protocol",
                "openid-connect",
                "attributes",
                Map.of("include.in.token.scope", "true")))
        .retrieve()
        .toBodilessEntity();
    return known(token, name)
        .orElseThrow(() -> new IllegalStateException("The scope was not created"));
  }

  private Optional<String> known(String token, String name) {
    return entries(token, "/client-scopes").stream()
        .filter(scope -> name.equals(scope.name()))
        .map(Entry::id)
        .findFirst();
  }

  private String token() {
    MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("grant_type", "client_credentials");
    form.add("client_id", realm.clientId());
    form.add("client_secret", realm.clientSecret());
    Access access =
        http.post()
            .uri(URI.create(realm.tokenUri()))
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(form)
            .retrieve()
            .body(Access.class);
    if (access == null) {
      throw new IllegalStateException("No access token in the answer");
    }
    return access.value();
  }

  private List<Entry> entries(String token, String path) {
    List<Entry> entries =
        http.get()
            .uri(URI.create(realm.adminUri() + path))
            .headers(headers -> headers.setBearerAuth(token))
            .retrieve()
            .body(ENTRIES);
    return entries == null ? List.of() : entries;
  }

  private void call(HttpMethod method, String token, String path) {
    http.method(method)
        .uri(URI.create(realm.adminUri() + path))
        .headers(headers -> headers.setBearerAuth(token))
        .retrieve()
        .toBodilessEntity();
  }
}
