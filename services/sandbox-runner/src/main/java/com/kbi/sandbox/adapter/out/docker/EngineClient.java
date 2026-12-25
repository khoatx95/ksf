package com.kbi.sandbox.adapter.out.docker;

import com.github.dockerjava.transport.DockerHttpClient;
import com.github.dockerjava.transport.DockerHttpClient.Request;
import com.github.dockerjava.transport.DockerHttpClient.Request.Method;
import com.kbi.sandbox.domain.exception.SandboxUnavailableException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.function.Function;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Sends requests over the transport and turns every failure into an outage of the sandbox. */
final class EngineClient {

  private static final int NOT_FOUND = 404;

  private final DockerHttpClient http;
  private final JsonMapper json;

  EngineClient(DockerHttpClient http, JsonMapper json) {
    this.http = http;
    this.json = json;
  }

  /** Sends the request and reads the answer with {@code reader}. */
  <T> T send(Request request, Function<InputStream, T> reader) {
    try (DockerHttpClient.Response response = execute(request)) {
      require(response.getStatusCode(), request.path(), response);
      try (InputStream body = response.getBody()) {
        return reader.apply(body);
      }
    } catch (IOException | UncheckedIOException e) {
      throw unavailable(request.path(), e);
    }
  }

  /** Whether the thing at the path exists. */
  boolean found(String path) {
    try (DockerHttpClient.Response response =
        execute(Request.builder().method(Method.GET).path(path).build())) {
      int status = response.getStatusCode();
      if (status == NOT_FOUND) {
        return false;
      }
      require(status, path, response);
      return true;
    } catch (UncheckedIOException e) {
      throw unavailable(path, e);
    }
  }

  /** Removes the thing at the path; one that is gone already is removed. */
  void remove(String path) {
    try (DockerHttpClient.Response response =
        execute(Request.builder().method(Method.DELETE).path(path).build())) {
      if (response.getStatusCode() != NOT_FOUND) {
        require(response.getStatusCode(), path, response);
      }
    } catch (UncheckedIOException e) {
      throw unavailable(path, e);
    }
  }

  /** Reads an answer as JSON; an empty one is an empty object. */
  JsonNode tree(InputStream body) {
    try {
      byte[] bytes = body.readAllBytes();
      return bytes.length == 0 ? json.createObjectNode() : json.readTree(bytes);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Reads an answer to its end and keeps none of it. */
  static Boolean drain(InputStream body) {
    try {
      body.transferTo(OutputStream.nullOutputStream());
      return true;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private DockerHttpClient.Response execute(Request request) {
    try {
      return http.execute(request);
    } catch (RuntimeException e) {
      // The transport wraps a failure to reach the engine in a plain RuntimeException.
      throw unavailable(request.path(), e);
    }
  }

  private static void require(int status, String path, DockerHttpClient.Response response) {
    if (status >= 200 && status < 300) {
      return;
    }
    String reason;
    try {
      reason = new String(response.getBody().readNBytes(500), StandardCharsets.UTF_8);
    } catch (IOException e) {
      reason = "no reason given";
    }
    throw new SandboxUnavailableException(
        "Docker answered " + status + " to " + withoutQuery(path) + ": " + reason);
  }

  private static SandboxUnavailableException unavailable(String path, Exception cause) {
    return new SandboxUnavailableException("Docker did not answer " + withoutQuery(path), cause);
  }

  private static String withoutQuery(String path) {
    int query = path.indexOf('?');
    return query < 0 ? path : path.substring(0, query);
  }
}
