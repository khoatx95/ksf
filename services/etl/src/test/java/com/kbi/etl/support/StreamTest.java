package com.kbi.etl.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

/** The whole application with the ingestion and the stream processor. */
@TestPropertySource(
    properties = {"etl.features.stream-processing=true", "etl.streaming.check-interval=200ms"})
public abstract class StreamTest extends EventTest {

  // Not deleted: the application goes on after the tests of a class.
  @TempDir(cleanup = CleanupMode.NEVER)
  static Path state;

  @DynamicPropertySource
  static void stream(DynamicPropertyRegistry registry) {
    registry.add("etl.streaming.state-directory", state::toString);
  }

  /** The clean events of a source, once there are as many. */
  protected List<JsonNode> clean(String dataset, String source, int expected) {
    return await()
        .atMost(Duration.ofSeconds(60))
        .until(
            () -> events("etl.clean-" + dataset + ".v1", source),
            events -> events.size() >= expected);
  }

  private List<JsonNode> events(String topic, String source) {
    return kafka.records(topic, source).stream()
        .map(message -> json.readTree(message.value()))
        .toList();
  }

  /** The dead letters of a source, once there are as many. */
  protected List<ConsumerRecord<String, String>> dead(String dataset, String source, int expected) {
    return await()
        .atMost(Duration.ofSeconds(60))
        .until(
            () -> kafka.records("etl.raw-" + dataset + ".v1.dlt", source),
            letters -> letters.size() >= expected);
  }

  /** Runs a job that needs no source, and returns the run when it ended. */
  protected JsonNode ran(String job, String kind, String options) throws Exception {
    putJson(
            admin(),
            "/v1/jobs/" + job,
            "{\"version\":0,\"kind\":\""
                + kind
                + "\",\"options\":"
                + options
                + ",\"schedule\":\"0 * * * *\",\"enabled\":true}")
        .andExpect(result ->
            // The second time it is there already.
            assertThat(result.getResponse().getStatus()).isIn(200, 409));
    String id =
        body(postJson(operator(), "/v1/jobs/" + job + "/runs", "{}")
                .andExpect(status().isCreated())
                .andReturn())
            .get("id")
            .asString();
    await()
        .atMost(Duration.ofMinutes(2))
        .pollInterval(Duration.ofMillis(200))
        .untilAsserted(() ->
            getPath(reader(), "/v1/runs/" + id).andExpect(jsonPath("$.run.finishedAt").exists()));
    return body(getPath(reader(), "/v1/runs/" + id).andReturn()).get("run");
  }
}
