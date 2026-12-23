package com.kbi.factory.adapter.out.client;

import com.kbi.factory.application.port.out.AgentScopes;
import com.kbi.factory.domain.exception.AgentAccessUnavailableException;
import com.kbi.factory.domain.model.ProjectId;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Keeps one Keycloak client scope per project, optional for the agent client, through the Admin
 * REST API (DEC-020). The scope's ID is the project's ID, so every step can be repeated.
 */
public final class KeycloakAgentScopes implements AgentScopes {

  private static final ParameterizedTypeReference<Map<String, Object>> OBJECT =
      new ParameterizedTypeReference<>() {};
  private static final ParameterizedTypeReference<List<Map<String, Object>>> OBJECTS =
      new ParameterizedTypeReference<>() {};

  private final RestClient http;
  private final CircuitBreaker breaker;
  private final Realm realm;

  /** Calls the realm with the client, behind the circuit breaker. */
  public KeycloakAgentScopes(RestClient http, CircuitBreaker breaker, Realm realm) {
    this.http = http;
    this.breaker = breaker;
    this.realm = realm;
  }

  @Override
  public String ensure(ProjectId projectId, String projectName) {
    try {
      return breaker.executeSupplier(() -> provision(projectId, projectName));
    } catch (CallNotPermittedException | RestClientException | IllegalStateException e) {
      throw new AgentAccessUnavailableException(e);
    }
  }

  private String provision(ProjectId projectId, String projectName) {
    String id = projectId.value().toString();
    String scope = "project:" + id;
    String token = token();
    if (!exists(token, id)) {
      create(token, id, scope, projectName);
    }
    http.put()
        .uri(admin("/clients/" + agentClient(token) + "/optional-client-scopes/" + id))
        .headers(headers -> headers.setBearerAuth(token))
        .retrieve()
        .toBodilessEntity();
    return scope;
  }

  private String token() {
    MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("grant_type", "client_credentials");
    form.add("client_id", realm.clientId());
    form.add("client_secret", realm.clientSecret());
    Map<String, Object> response =
        http.post()
            .uri(realm.tokenUri())
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(form)
            .retrieve()
            .body(OBJECT);
    if (response != null && response.get("access_token") instanceof String token) {
      return token;
    }
    throw new IllegalStateException("No access token in the token response");
  }

  private boolean exists(String token, String id) {
    return Boolean.TRUE.equals(
        http.get()
            .uri(admin("/client-scopes/" + id))
            .headers(headers -> headers.setBearerAuth(token))
            .exchange((request, response) -> {
              HttpStatusCode status = response.getStatusCode();
              if (status.is2xxSuccessful()) {
                return true;
              }
              if (status.isSameCodeAs(HttpStatus.NOT_FOUND)) {
                return false;
              }
              throw new IllegalStateException("Client scope lookup answered " + status);
            }));
  }

  private void create(String token, String id, String scope, String projectName) {
    // Keycloak reads ${...} in a consent text as a message key.
    String shown = "Project " + projectName.replaceAll("[${}]", "");
    Map<String, Object> representation =
        Map.of(
            "id",
            id,
            "name",
            scope,
            "protocol",
            "openid-connect",
            "attributes",
            Map.of(
                "include.in.token.scope", "true",
                "display.on.consent.screen", "true",
                "consent.screen.text", shown));
    http.post()
        .uri(admin("/client-scopes"))
        .headers(headers -> headers.setBearerAuth(token))
        .contentType(MediaType.APPLICATION_JSON)
        .body(representation)
        .retrieve()
        // Another request created it in the meantime.
        .onStatus(status -> status.isSameCodeAs(HttpStatus.CONFLICT), (request, response) -> {})
        .toBodilessEntity();
  }

  private String agentClient(String token) {
    List<Map<String, Object>> found =
        http.get()
            .uri(realm.adminUri() + "/clients?clientId={clientId}", realm.agentClientId())
            .headers(headers -> headers.setBearerAuth(token))
            .retrieve()
            .body(OBJECTS);
    if (found != null && found.size() == 1 && found.get(0).get("id") instanceof String id) {
      return id;
    }
    throw new IllegalStateException("The agent client is not in the realm");
  }

  private URI admin(String path) {
    return URI.create(realm.adminUri() + path);
  }

  /**
   * The realm and the factory's own account in it.
   *
   * @param tokenUri the token endpoint of the realm
   * @param adminUri the Admin REST API of the realm
   * @param clientId the factory's confidential client, whose service account manages clients
   * @param clientSecret its secret
   * @param agentClientId the public client agents use
   */
  public record Realm(
      String tokenUri,
      String adminUri,
      String clientId,
      String clientSecret,
      String agentClientId) {

    /** Without the secret, which must reach no log. */
    @Override
    public String toString() {
      return "Realm[" + adminUri + "]";
    }
  }
}
