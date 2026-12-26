package com.kbi.etl.adapter.out.connect;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.kbi.etl.application.port.out.Connectors;
import com.kbi.etl.domain.model.Capture;
import com.kbi.etl.domain.model.Source;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** Sets up connectors over the REST API of Kafka Connect. */
public final class KafkaConnectors implements Connectors {

  private static final String CONNECTOR = "/connectors/{name}";
  private static final ParameterizedTypeReference<Map<String, String>> SETTINGS =
      new ParameterizedTypeReference<>() {};
  private static final ParameterizedTypeReference<Set<String>> NAMES =
      new ParameterizedTypeReference<>() {};

  private final RestClient http;

  /** Calls a worker of Kafka Connect. */
  public KafkaConnectors(RestClient http) {
    this.http = http;
  }

  @Override
  public Set<String> names() {
    Set<String> names = http.get().uri("/connectors").retrieve().body(NAMES);
    return names == null ? Set.of() : names;
  }

  @Override
  public void run(Source source, Capture capture) {
    String name = source.name().value();
    Map<String, String> wanted = ConnectorSettings.of(source, capture);
    Map<String, String> current =
        found(() -> http.get().uri(CONNECTOR + "/config", name).retrieve().body(SETTINGS));
    if (!wanted.equals(current)) {
      http.put().uri(CONNECTOR + "/config", name).body(wanted).retrieve().toBodilessEntity();
      return;
    }
    Status status = status(name);
    if (status == null) {
      return;
    }
    if (status.connector().state().equals("STOPPED")) {
      http.put().uri(CONNECTOR + "/resume", name).retrieve().toBodilessEntity();
    } else if (status.hasFailed()) {
      // It reads its credential again, so one that was changed in Vault is in use after this.
      http.post()
          .uri(CONNECTOR + "/restart?includeTasks=true&onlyFailed=true", name)
          .retrieve()
          .toBodilessEntity();
    }
  }

  @Override
  public void stop(String name) {
    Status status = status(name);
    if (status != null && !status.connector().state().equals("STOPPED")) {
      http.put().uri(CONNECTOR + "/stop", name).retrieve().toBodilessEntity();
    }
  }

  @Override
  public boolean isRunning(String name) {
    Status status = status(name);
    return status != null && status.isRunning();
  }

  private @Nullable Status status(String name) {
    return found(() -> http.get().uri(CONNECTOR + "/status", name).retrieve().body(Status.class));
  }

  private static <T> @Nullable T found(Supplier<@Nullable T> call) {
    try {
      return call.get();
    } catch (HttpClientErrorException.NotFound e) {
      return null;
    }
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  private record Status(Part connector, List<Part> tasks) {

    private static final String RUNNING = "RUNNING";

    boolean isRunning() {
      return connector.state().equals(RUNNING)
          && !tasks.isEmpty()
          && tasks.stream().allMatch(task -> task.state().equals(RUNNING));
    }

    boolean hasFailed() {
      return Stream.concat(Stream.of(connector), tasks.stream())
          .anyMatch(part -> part.state().equals("FAILED"));
    }
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  private record Part(String state) {}
}
