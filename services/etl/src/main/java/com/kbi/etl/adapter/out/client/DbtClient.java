package com.kbi.etl.adapter.out.client;

import com.kbi.etl.application.model.result.MartResult;
import com.kbi.etl.application.port.out.MartBuilder;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.DatasetName;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Asks the container that runs dbt to build the marts (PRD-022 FR-003). */
public final class DbtClient implements MartBuilder {

  private record Build(List<Mart> marts) {}

  private record Mart(
      String name,
      String owner,
      long refreshedWithinHours,
      List<String> failures,
      long rows,
      boolean held) {}

  private final RestClient http;

  /** Sends requests with the client, which waits as long as a build may take. */
  public DbtClient(RestClient http) {
    this.http = http;
  }

  @Override
  public List<MartResult> build(Set<DatasetName> held) {
    // As text its length is known, and the server of dbt reads nothing that comes in chunks.
    String request =
        held.stream()
            .map(dataset -> "\"" + dataset.value() + "\"")
            .sorted()
            .collect(Collectors.joining(",", "{\"held\":[", "]}"));
    Build build;
    try {
      build =
          http.post()
              .uri("/builds")
              .contentType(MediaType.APPLICATION_JSON)
              .body(request)
              .retrieve()
              .body(Build.class);
    } catch (RestClientException e) {
      throw new StepFailedException("The marts cannot be built; the log of dbt tells why", e);
    }
    if (build == null) {
      throw new StepFailedException("dbt gave no answer", null);
    }
    return build.marts().stream()
        .map(mart ->
            new MartResult(
                mart.name(),
                mart.owner(),
                Duration.ofHours(mart.refreshedWithinHours()),
                mart.failures(),
                mart.rows(),
                mart.held()))
        .toList();
  }
}
