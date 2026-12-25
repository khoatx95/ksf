package com.kbi.factory.adapter.out.client;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.kbi.factory.domain.model.RepositoryName;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

/**
 * GitHub's REST API, called as a GitHub App (DEC-024). Each repository is reached with an
 * installation token that GitHub limits to that repository (PRD-012 FR-006).
 */
public final class GitHubApi {

  static final String REPOSITORY = "/repos/{owner}/{name}";

  /** What publishing needs in a repository: the starter carries a workflow. */
  public static final Map<String, String> PUBLISHING =
      Map.of("contents", "write", "pull_requests", "write", "workflows", "write");

  /** What following the published code needs besides: reading checks and running them again. */
  public static final Map<String, String> FOLLOWING =
      Map.of(
          "contents",
          "write",
          "pull_requests",
          "write",
          "workflows",
          "write",
          "checks",
          "write",
          "actions",
          "write");

  /** An installation token lives for an hour; it is replaced well before that. */
  private static final Duration TOKEN_KEPT = Duration.ofMinutes(50);

  private final RestClient http;
  private final CircuitBreaker breaker;
  private final GitHubAppKey app;
  private final Clock clock;
  private final Map<String, String> permissions;
  private final Cache<RepositoryName, String> tokens =
      Caffeine.newBuilder().expireAfterWrite(TOKEN_KEPT).maximumSize(1000).build();

  /**
   * Calls GitHub with {@code http}, whose base URL is the API's and which must not follow a
   * redirect to another host, behind the circuit breaker, with tokens that may do what {@code
   * permissions} name.
   */
  public GitHubApi(
      RestClient http,
      CircuitBreaker breaker,
      GitHubAppKey app,
      Clock clock,
      Map<String, String> permissions) {
    this.http = http;
    this.breaker = breaker;
    this.app = app;
    this.clock = clock;
    this.permissions = Map.copyOf(permissions);
  }

  <T> T guarded(Supplier<T> call) {
    return breaker.executeSupplier(call);
  }

  /** A request about the repository; {@code path} begins with {@link #REPOSITORY}. */
  RestClient.RequestBodySpec request(
      RepositoryName repository, HttpMethod method, String path, Object... more) {
    final String token = tokens.get(repository, this::installationToken);
    Object[] variables = new Object[more.length + 2];
    variables[0] = repository.owner();
    variables[1] = repository.name();
    System.arraycopy(more, 0, variables, 2, more.length);
    return http.method(method)
        .uri(path, variables)
        .headers(headers -> headers.setBearerAuth(token));
  }

  /** Sends the body and returns the object GitHub answers with. */
  Map<String, Object> post(RepositoryName repository, String path, Map<String, Object> body) {
    return GitHubJson.required(
        request(repository, HttpMethod.POST, path)
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .retrieve()
            .body(GitHubJson.OBJECT));
  }

  private String installationToken(RepositoryName repository) {
    String identity = app.token(clock.instant());
    Map<String, Object> installation =
        GitHubJson.required(
            http.get()
                .uri(REPOSITORY + "/installation", repository.owner(), repository.name())
                .headers(headers -> headers.setBearerAuth(identity))
                .retrieve()
                .body(GitHubJson.OBJECT));
    if (!(installation.get("id") instanceof Number id)) {
      throw new IllegalStateException("GitHub named no installation");
    }
    return GitHubJson.text(
        GitHubJson.required(
            http.post()
                .uri("/app/installations/{id}/access_tokens", id.longValue())
                .headers(headers -> headers.setBearerAuth(identity))
                .contentType(MediaType.APPLICATION_JSON)
                .body(
                    Map.of("repositories", List.of(repository.name()), "permissions", permissions))
                .retrieve()
                .body(GitHubJson.OBJECT)),
        "token");
  }
}
