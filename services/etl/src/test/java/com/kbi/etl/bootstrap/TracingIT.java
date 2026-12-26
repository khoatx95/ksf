package com.kbi.etl.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.etl.support.Database;
import com.kbi.etl.support.Infrastructure;
import com.kbi.etl.support.TokenIssuer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The caller's W3C trace runs through the request into the audit trail, the log and problems
 * (DEC-013 K6, K11 Q2). Needs a real server: the trace comes from the servlet filter chain.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"etl.features.source-registry=true", "etl.sources.allowed-hosts=api.example.com"})
// Spring Boot propagates traces only while trace export is enabled; no endpoint is set, so none
// leaves.
@AutoConfigureTracing
@ExtendWith(OutputCaptureExtension.class)
class TracingIT {

  private static final String TRACE = "0af7651916cd43dd8448eb211c80319c";

  private final JsonMapper json = JsonMapper.builder().build();
  @LocalServerPort private int port;

  @DynamicPropertySource
  static void infrastructure(DynamicPropertyRegistry registry) {
    Infrastructure.register(registry);
  }

  private HttpRequest.Builder request(String path, String token) {
    return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
        .header("Authorization", "Bearer " + token)
        .header("Content-Type", "application/json")
        .header("traceparent", "00-" + TRACE + "-b7ad6b7169203331-01");
  }

  @Test
  @Tag("OBS-004")
  @Tag("OBS-006")
  @Tag("ERR-007")
  void carriesTheCallersTraceIntoTheAuditTrailLogAndProblems(CapturedOutput output)
      throws Exception {
    String admin = "traced-" + UUID.randomUUID();
    String token = TokenIssuer.shared().token(admin, "administrator");
    String name = "traced-x" + UUID.randomUUID().toString().substring(0, 8);
    try (HttpClient client = HttpClient.newHttpClient()) {
      HttpResponse<String> created =
          client.send(
              request("/v1/sources", token)
                  .POST(
                      HttpRequest.BodyPublishers.ofString(
                          """
                          {"name":"%s","definition":{"type":"REST_API",
                            "endpoint":"https://api.example.com/v1/orders","dataset":"orders",
                            "schedule":"0 * * * *","owner":"data-team@example.com",
                            "classification":"INTERNAL","enabled":true}}
                          """
                              .formatted(name)))
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(created.statusCode()).isEqualTo(201);
      assertThat(
              Database.shared()
                  .count(
                      "select count(*) from audit_event where target_resource = ?"
                          + " and trace_id = ?",
                      "source/" + name + "/1",
                      TRACE))
          .isEqualTo(1);

      HttpResponse<String> missing =
          client.send(
              request("/v1/sources/unknown", token).build(), HttpResponse.BodyHandlers.ofString());
      assertThat(json.readTree(missing.body()).get("traceId").asString()).isEqualTo(TRACE);

      String line =
          output
              .getAll()
              .lines()
              .filter(entry -> entry.contains("audit event") && entry.contains(name))
              .findFirst()
              .orElseThrow();
      JsonNode entry = json.readTree(line);
      assertThat(entry.at("/log/level").asString()).isEqualTo("INFO");
      assertThat(line)
          .contains("\"@timestamp\"", TRACE, "SOURCE_REGISTERED", admin, "\"name\":\"etl\"");
    }
  }
}
