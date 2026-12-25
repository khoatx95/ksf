package com.kbi.sandbox.adapter.out.docker;

import com.github.dockerjava.transport.DockerHttpClient;
import com.github.dockerjava.transport.DockerHttpClient.Request;
import com.github.dockerjava.transport.DockerHttpClient.Request.Method;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.function.Function;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Calls of the Docker Engine API. Every failed call is an outage of the sandbox. */
public final class DockerApi {

  private final JsonMapper json = JsonMapper.builder().build();
  private final EngineClient client;

  /** Calls the engine over the transport. */
  public DockerApi(DockerHttpClient http) {
    this.client = new EngineClient(http, json);
  }

  /** POSTs JSON and answers what the engine answered. */
  JsonNode post(String path, Object body) {
    byte[] bytes = json.writeValueAsBytes(body);
    Request request =
        Request.builder()
            .method(Method.POST)
            .path(path)
            .putHeader("Content-Type", "application/json")
            .body(new ByteArrayInputStream(bytes))
            .build();
    return client.send(request, client::tree);
  }

  /** POSTs nothing and reads the whole answer, which some calls stream until they are done. */
  void post(String path) {
    client.send(Request.builder().method(Method.POST).path(path).build(), EngineClient::drain);
  }

  /** Fails when the engine does not answer. */
  void ping() {
    client.send(Request.builder().method(Method.GET).path("/_ping").build(), EngineClient::drain);
  }

  JsonNode get(String path) {
    return client.send(Request.builder().method(Method.GET).path(path).build(), client::tree);
  }

  /** Whether the thing at the path exists. */
  boolean exists(String path) {
    return client.found(path);
  }

  /** Removes the thing at the path; one that is gone already is removed. */
  void delete(String path) {
    client.remove(path);
  }

  /** PUTs a tar archive. */
  void putArchive(String path, byte[] tar) {
    Request request =
        Request.builder()
            .method(Method.PUT)
            .path(path)
            .putHeader("Content-Type", "application/x-tar")
            .body(new ByteArrayInputStream(tar))
            .build();
    client.send(request, EngineClient::drain);
  }

  /** Reads a stream the engine answers, for as long as {@code reader} wants it. */
  <T> T stream(String path, Function<InputStream, T> reader) {
    return client.send(Request.builder().method(Method.GET).path(path).build(), reader);
  }

  /** A query parameter that filters by label. */
  static String labelFilter(String label) {
    String filter = "{\"label\":[\"" + label + "\"]}";
    return "filters=" + URLEncoder.encode(filter, StandardCharsets.UTF_8);
  }
}
