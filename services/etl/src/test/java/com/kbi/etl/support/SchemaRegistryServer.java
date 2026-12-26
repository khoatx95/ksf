package com.kbi.etl.support;

import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.json.JsonMapper;

/** Apicurio Registry at the image of the deployment, which keeps its schemas in memory here. */
public final class SchemaRegistryServer {

  private static final String IMAGE =
      "apicurio/apicurio-registry:3.4.1@sha256:"
          + "b60915d376d026340cb677286017e4f1df9351a3e4f95acbe63e0d43ab7dd962";
  private static final int PORT = 8080;

  private static @Nullable SchemaRegistryServer shared;

  private final GenericContainer<?> container;

  private SchemaRegistryServer() {
    container =
        new GenericContainer<>(DockerImageName.parse(IMAGE))
            .withExposedPorts(PORT)
            .waitingFor(Wait.forHttp("/apis/registry/v3/system/info").forPort(PORT));
    container.start();
  }

  /** The registry shared by the tests of one JVM; started on first use. */
  public static synchronized SchemaRegistryServer shared() {
    if (shared == null) {
      shared = new SchemaRegistryServer();
    }
    return shared;
  }

  /** Points the application at this registry. */
  public void register(DynamicPropertyRegistry registry) {
    registry.add("etl.ingestion.registry-url", this::url);
  }

  private String url() {
    return "http://" + container.getHost() + ":" + container.getMappedPort(PORT);
  }

  /** The latest schema of a topic, as the registry gives it to readers. */
  public String latest(String topic) {
    return Objects.requireNonNull(
        RestClient.create(url())
            .get()
            .uri(
                "/apis/registry/v3/groups/etl/artifacts/{topic}/versions/branch=latest/content",
                topic)
            .retrieve()
            .body(String.class));
  }

  /** How many versions the schema of a topic has. */
  public int versions(String topic) {
    String page =
        Objects.requireNonNull(
            RestClient.create(url())
                .get()
                .uri("/apis/registry/v3/groups/etl/artifacts/{topic}/versions", topic)
                .retrieve()
                .body(String.class));
    return JsonMapper.shared().readTree(page).get("count").asInt();
  }
}
