package com.kbi.sandbox.adapter.out.client;

import com.kbi.sandbox.application.port.out.WorkQueue;
import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import com.kbi.sandbox.domain.model.BuildVerdict;
import com.kbi.sandbox.domain.model.BuildWork;
import com.kbi.sandbox.domain.model.Library;
import com.kbi.sandbox.domain.model.ProjectFile;
import com.kbi.sandbox.domain.model.ReviewOrder;
import java.net.URI;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** The builds of the factory, over its internal API, with the runner's own access token. */
public final class FactoryWorkQueue implements WorkQueue {

  /** A redirect is no answer: it is not followed, and a verdict sent to it is not delivered. */
  private static final RestClient.ResponseSpec.ErrorHandler REDIRECTED =
      (request, response) -> {
        throw new SandboxUnavailableException("The factory answered with a redirect");
      };

  private final RestClient http;
  private final String url;
  private final AccessTokens tokens;

  /** Calls the factory at {@code url}. */
  public FactoryWorkQueue(RestClient http, String url, AccessTokens tokens) {
    this.http = http;
    this.url = url;
    this.tokens = tokens;
  }

  @Override
  public Optional<BuildWork> claim(Collection<UUID> holding, int freeSlots) {
    try {
      Claimed claimed =
          http.post()
              .uri(URI.create(url + "/v1/internal/sandbox/claims"))
              .headers(headers -> headers.setBearerAuth(tokens.token()))
              .contentType(MediaType.APPLICATION_JSON)
              .body(Map.of("holding", List.copyOf(holding), "freeSlots", freeSlots))
              .retrieve()
              .onStatus(HttpStatusCode::is3xxRedirection, REDIRECTED)
              .body(Claimed.class);
      return Optional.ofNullable(claimed).map(Claimed::work);
    } catch (RestClientException | IllegalArgumentException e) {
      throw new SandboxUnavailableException("The factory gave no work", e);
    }
  }

  @Override
  public void report(UUID buildId, BuildVerdict verdict) {
    try {
      http.put()
          .uri(URI.create(url + "/v1/internal/sandbox/builds/" + buildId + "/result"))
          .headers(headers -> headers.setBearerAuth(tokens.token()))
          .contentType(MediaType.APPLICATION_JSON)
          .body(verdict)
          .retrieve()
          .onStatus(HttpStatusCode::is3xxRedirection, REDIRECTED)
          .toBodilessEntity();
    } catch (HttpClientErrorException e) {
      // The factory does not wait for this build any more: there is nobody to tell.
      if (!e.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
        throw new SandboxUnavailableException("The factory refused a verdict", e);
      }
    } catch (RestClientException e) {
      throw new SandboxUnavailableException("The factory took no verdict", e);
    }
  }

  /** The factory's answer to a claim. */
  private record Claimed(
      UUID buildId,
      List<ClaimedFile> files,
      @Nullable List<String> libraries,
      @Nullable ClaimedReview review) {

    private BuildWork work() {
      return new BuildWork(
          buildId,
          files.stream().map(file -> new ProjectFile(file.path(), file.text())).toList(),
          libraries == null ? List.of() : libraries.stream().map(Library::parse).toList(),
          review == null ? null : new ReviewOrder(review.rules()));
    }
  }

  private record ClaimedFile(String path, String text) {}

  private record ClaimedReview(List<String> rules) {}
}
