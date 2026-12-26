package com.kbi.etl.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.etl.bootstrap.EtlApplication;
import com.kbi.etl.support.EventTest;
import com.kbi.etl.support.KafkaBroker;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/** The trace of a sender's request goes on in Kafka (PRD-018 FR-005). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    classes = EtlApplication.class,
    properties = {"etl.features.source-registry=true", "etl.vault.refresh-after=1s"})
@AutoConfigureTracing
class EventTracingIT extends EventTest {

  private static final String TRACE = "0af7651916cd43dd8448eb211c80319c";

  @LocalServerPort private int port;

  @Test
  @Tag("OBS-005")
  void carriesTheTraceIntoTheTopic() throws Exception {
    String source = sender("CLICKSTREAM", "web-clicks");
    try (HttpClient client = HttpClient.newHttpClient()) {
      HttpResponse<String> answer =
          client.send(
              HttpRequest.newBuilder(
                      URI.create("http://127.0.0.1:" + port + "/v1/events/clickstream/" + source))
                  .header("Content-Type", "application/json")
                  .header("X-Api-Key", CLIENT_KEY)
                  .header("traceparent", "00-" + TRACE + "-b7ad6b7169203331-01")
                  .POST(HttpRequest.BodyPublishers.ofString("[{\"id\":\"1\"}]"))
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      assertThat(answer.statusCode()).isEqualTo(202);
    }

    var event = kafka.records("etl.raw-web-clicks.v1", source).getFirst();
    assertThat(KafkaBroker.header(event, "trace-id")).isEqualTo(TRACE);
    assertThat(KafkaBroker.header(event, "traceparent")).startsWith("00-" + TRACE + "-");
  }
}
