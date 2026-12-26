package com.kbi.etl.adapter.in.web;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.etl.bootstrap.EtlApplication;
import com.kbi.etl.support.Infrastructure;
import com.kbi.etl.support.TokenIssuer;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Malformed requests are refused as client errors with problem details. Needs a real server:
 * multipart and query string parsing belong to the servlet container, which MockMvc replaces.
 */
@SpringBootTest(
    classes = EtlApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "etl.features.source-registry=true")
class MalformedRequestIT {

  @LocalServerPort private int port;

  @DynamicPropertySource
  static void infrastructure(DynamicPropertyRegistry registry) {
    Infrastructure.register(registry);
  }

  private HttpResponse<String> send(String method, String path, String contentType)
      throws IOException, InterruptedException {
    return send(method, path, contentType, "{}");
  }

  private HttpResponse<String> send(String method, String path, String contentType, String body)
      throws IOException, InterruptedException {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
            .header(
                "Authorization",
                "Bearer " + TokenIssuer.shared().token("malformed-" + UUID.randomUUID()))
            .header("Content-Type", contentType)
            .method(method, HttpRequest.BodyPublishers.ofString(body))
            .build();
    try (HttpClient client = HttpClient.newHttpClient()) {
      return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
  }

  @Test
  @Tag("API-006")
  void refusesMultipartBodiesAsUnsupportedMediaType() throws Exception {
    for (List<String> operation :
        List.of(List.of("POST", "/v1/sources"), List.of("PUT", "/v1/sources/orders"))) {
      HttpResponse<String> response =
          send(operation.get(0), operation.get(1), "multipart/form-data");
      assertThat(response.statusCode()).as("%s", operation).isEqualTo(415);
      assertThat(response.headers().firstValue("Content-Type"))
          .contains("application/problem+json");
    }
  }

  @Test
  @Tag("INPUT-04")
  void refusesInvalidOptionsWithAnyName() throws Exception {
    for (String name : List.of("a", "a\\\"b", "a]b", "a'b", "[")) {
      HttpResponse<String> response =
          send(
              "POST",
              "/v1/sources",
              "application/json",
              """
              {"name":"orders","definition":{"type":"WEBHOOK","dataset":"orders","owner":"data",
                "classification":"PUBLIC","enabled":true,"options":{"%s":"%s"}}}
              """
                  .formatted(name, "x".repeat(2001)));
      assertThat(response.statusCode()).as(name).isEqualTo(400);
      assertThat(response.body()).contains("INVALID_REQUEST");
    }
  }

  @Test
  @Tag("INPUT-01")
  void ignoresTheContentTypeOfReads() throws Exception {
    assertThat(send("GET", "/v1/sources", "multipart/form-data").statusCode()).isEqualTo(200);
  }

  @Test
  @Tag("INPUT-12")
  void refusesUnreadableQueryStringsAsInvalidRequests() throws Exception {
    for (String query : List.of("?limit=20&=", "?=&cursor=cursor")) {
      HttpResponse<String> response = send("GET", "/v1/sources" + query, "application/json");
      assertThat(response.statusCode()).as(query).isEqualTo(400);
      assertThat(response.headers().firstValue("Content-Type"))
          .contains("application/problem+json");
    }
  }

  @Test
  @Tag("INPUT-04")
  void refusesTheLongestCursorOfTheContractWithProblemDetails() throws Exception {
    HttpResponse<String> response =
        send("GET", "/v1/sources?cursor=" + "A".repeat(600), "application/json");

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.headers().firstValue("Content-Type")).contains("application/problem+json");
  }

  @Test
  @Tag("INPUT-02")
  void answersTooLargeInputWithStatusOverTheNetwork() throws Exception {
    URI sources = URI.create("http://127.0.0.1:" + port + "/v1/sources");
    byte[] tooLarge = "x".repeat(8 << 20).getBytes(UTF_8);

    // With its length declared and, as a stream, without it.
    for (HttpRequest.BodyPublisher body :
        List.of(
            HttpRequest.BodyPublishers.ofByteArray(tooLarge),
            HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(tooLarge)))) {
      HttpRequest request =
          HttpRequest.newBuilder(sources)
              .header("Authorization", "Bearer " + TokenIssuer.shared().token("large"))
              .header("Content-Type", "application/json")
              .POST(body)
              .build();
      try (HttpClient client = HttpClient.newHttpClient()) {
        assertThat(client.send(request, HttpResponse.BodyHandlers.ofString()).statusCode())
            .isEqualTo(413);
      }
    }
  }
}
