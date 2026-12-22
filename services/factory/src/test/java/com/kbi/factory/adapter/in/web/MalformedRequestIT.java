package com.kbi.factory.adapter.in.web;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.factory.bootstrap.FactoryApplication;
import com.kbi.factory.support.Database;
import com.kbi.factory.support.ObjectStorage;
import com.kbi.factory.support.TokenIssuer;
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
    classes = FactoryApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "factory.features.projects=true")
class MalformedRequestIT {

  @LocalServerPort private int port;

  @DynamicPropertySource
  static void infrastructure(DynamicPropertyRegistry registry) {
    Database.shared().register(registry);
    TokenIssuer.shared().register(registry);
    ObjectStorage.shared().register(registry);
  }

  private HttpResponse<String> send(String method, String path, String contentType)
      throws IOException, InterruptedException {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
            .header(
                "Authorization",
                "Bearer " + TokenIssuer.shared().token("malformed-" + UUID.randomUUID()))
            .header("Content-Type", contentType)
            .method(method, HttpRequest.BodyPublishers.ofString("{}"))
            .build();
    try (HttpClient client = HttpClient.newHttpClient()) {
      return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
  }

  @Test
  @Tag("API-006")
  void refusesMultipartBodiesAsUnsupportedMediaType() throws Exception {
    String project = "/v1/projects/" + UUID.randomUUID();
    for (List<String> operation :
        List.of(
            List.of("POST", "/v1/projects"),
            List.of("PATCH", project),
            List.of("PUT", project + "/members"))) {
      HttpResponse<String> response =
          send(operation.get(0), operation.get(1), "multipart/form-data");
      assertThat(response.statusCode()).as("%s", operation).isEqualTo(415);
      assertThat(response.headers().firstValue("Content-Type"))
          .contains("application/problem+json");
    }
  }

  @Test
  @Tag("INPUT-01")
  void ignoresTheContentTypeOfReads() throws Exception {
    assertThat(send("GET", "/v1/projects", "multipart/form-data").statusCode()).isEqualTo(200);
  }

  @Test
  @Tag("INPUT-12")
  void refusesUnreadableQueryStringsAsInvalidRequests() throws Exception {
    for (String query : List.of("?limit=20&=", "?=&cursor=cursor")) {
      HttpResponse<String> response = send("GET", "/v1/projects" + query, "application/json");
      assertThat(response.statusCode()).as(query).isEqualTo(400);
      assertThat(response.headers().firstValue("Content-Type"))
          .contains("application/problem+json");
    }
  }

  @Test
  @Tag("INPUT-04")
  void refusesTheLongestCursorOfTheContractWithProblemDetails() throws Exception {
    HttpResponse<String> response =
        send("GET", "/v1/projects?cursor=" + "A".repeat(600), "application/json");

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.headers().firstValue("Content-Type")).contains("application/problem+json");
  }

  @Test
  @Tag("INPUT-02")
  void answersTooLargeInputWithStatusOverTheNetwork() throws Exception {
    URI inputs =
        URI.create("http://127.0.0.1:" + port + "/v1/projects/" + UUID.randomUUID() + "/inputs");
    byte[] tooLarge = "x".repeat(8 << 20).getBytes(UTF_8);

    // With its length declared and, as a stream, without it.
    for (HttpRequest.BodyPublisher body :
        List.of(
            HttpRequest.BodyPublishers.ofByteArray(tooLarge),
            HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(tooLarge)))) {
      HttpRequest request =
          HttpRequest.newBuilder(inputs)
              .header("Authorization", "Bearer " + TokenIssuer.shared().token("large"))
              .header("Content-Type", "text/markdown")
              .POST(body)
              .build();
      try (HttpClient client = HttpClient.newHttpClient()) {
        assertThat(client.send(request, HttpResponse.BodyHandlers.ofString()).statusCode())
            .isEqualTo(413);
      }
    }
  }
}
