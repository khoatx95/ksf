package com.kbi.etl.adapter.out.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.application.port.out.SchemaRegistry;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

/** Keeps the schemas in an Apicurio Registry (DEC-032 Q4). */
public final class ApicurioSchemaRegistry implements SchemaRegistry {

  private static final String GROUP = "etl";

  private final RestClient http;

  /** Calls the registry's API, version 3. */
  public ApicurioSchemaRegistry(RestClient http) {
    this.http = http;
  }

  @Override
  public String register(EventTopic topic) {
    Created created =
        http.post()
            .uri(
                "/apis/registry/v3/groups/{group}/artifacts"
                    + "?ifExists=FIND_OR_CREATE_VERSION&canonical=true",
                GROUP)
            .contentType(MediaType.APPLICATION_JSON)
            .body(
                new Artifact(
                    topic.name(),
                    "JSON",
                    new Version(new Content(topic.schema(), MediaType.APPLICATION_JSON_VALUE))))
            .retrieve()
            .body(Created.class);
    if (created == null) {
      throw new IllegalStateException("The schema registry gave no answer");
    }
    return created.version().version();
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  private record Created(CreatedVersion version) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  private record CreatedVersion(String version) {}

  private record Artifact(String artifactId, String artifactType, Version firstVersion) {}

  private record Version(Content content) {}

  private record Content(String content, String contentType) {}
}
