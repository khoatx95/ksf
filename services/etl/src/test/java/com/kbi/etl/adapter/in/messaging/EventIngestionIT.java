package com.kbi.etl.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.adapter.out.contract.AsyncApiTopics;
import com.kbi.etl.adapter.out.validation.JsonSchemaChecks;
import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.domain.model.SourceName;
import com.kbi.etl.domain.model.SourceSchema;
import com.kbi.etl.support.EventTest;
import com.kbi.etl.support.KafkaBroker;
import com.kbi.etl.support.SchemaRegistryServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.JsonNode;

/** Webhooks and clickstream events from the request to the raw topic (PRD-018). */
class EventIngestionIT extends EventTest {

  private static final String ORDERS = "etl.raw-orders.v1";
  private static final String CLICKS = "etl.raw-web-clicks.v1";

  @Test
  @Tag("MSG-001")
  @Tag("MSG-003")
  @Tag("MSG-012")
  @DisplayName("PRD-018 FR-001 FR-005: a signed webhook is in its raw topic, unchanged")
  void storesSignedWebhookUnchanged() throws Exception {
    String source = sender("WEBHOOK", "orders", "orderingKey", "\"orderId\"");
    String body = "{ \"orderId\" : \"o-1\",\n\t\"note\":\"café \\u0000 1.50\", \"x\":1.50 }";

    webhook(source, SIGNING_KEY, Instant.now(), "msg_1", body)
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.accepted").value(1));

    var stored = kafka.records(ORDERS, source);
    assertThat(stored).hasSize(1);
    var event = stored.getFirst();
    assertThat(event.value()).isEqualTo(body);
    assertThat(event.key()).isEqualTo("o-1");
    assertThat(KafkaBroker.header(event, "event-id")).isEqualTo("msg_1");
    assertThat(Instant.parse(KafkaBroker.header(event, "received-at")))
        .isCloseTo(Instant.now(), within(1, ChronoUnit.MINUTES));
    assertThat(event.headers().lastHeader("trace-id")).isNotNull();
  }

  @Test
  @DisplayName("PRD-018 AC-001: a forged and a 6 minutes old webhook get 401 and write nothing")
  void refusesForgedAndOldWebhooks() throws Exception {
    String source = sender("WEBHOOK", "orders");
    String body = order("o-1", "PAID");
    String other = "whsec_" + Base64.getEncoder().encodeToString(new byte[24]);

    webhook(source, other, Instant.now(), "m", body)
        .andExpect(status().isUnauthorized())
        .andExpect(header().exists("WWW-Authenticate"))
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    webhook(source, SIGNING_KEY, Instant.now().minus(Duration.ofMinutes(6)), "m", body)
        .andExpect(status().isUnauthorized());
    webhook(source, SIGNING_KEY, Instant.now().plus(Duration.ofMinutes(6)), "m", body)
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post("/v1/events/webhooks/" + source)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isUnauthorized());

    assertThat(kafka.records(ORDERS, source)).isEmpty();
  }

  @Test
  void refusesSendersThatAreUnknownDisabledOrOfAnotherKind() throws Exception {
    String clicks = sender("CLICKSTREAM", "web-clicks");
    String disabled = sender("WEBHOOK", "orders", "enabled", "false");
    for (String source : List.of("nobody", "Not-A-Name", clicks, disabled)) {
      webhook(source, SIGNING_KEY, Instant.now(), "m", "{}").andExpect(status().isUnauthorized());
    }
    // An access token does not make anybody a sender.
    perform(
            post("/v1/events/clickstream/" + clicks)
                .contentType(MediaType.APPLICATION_JSON)
                .content("[{}]"),
            admin())
        .andExpect(status().isUnauthorized());
  }

  @Test
  @DisplayName("PRD-018 AC-002: a batch of 100 events is stored, a body of 2 MB gets 413")
  void storesBatchesUpToTheLimit() throws Exception {
    String source = sender("CLICKSTREAM", "web-clicks");
    String events =
        IntStream.range(0, 100)
            .mapToObj(n -> "{\"id\":\"c-" + n + "\", \"nested\":{\"list\":[1,{\"a\":\"]}\"}]}}")
            .collect(Collectors.joining(" , ", "[ ", " ]"));

    batch(source, CLIENT_KEY, events)
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.accepted").value(100));
    batch(source, CLIENT_KEY, "[{\"id\":\"" + "x".repeat(2 * 1024 * 1024) + "\"}]")
        .andExpect(status().isContentTooLarge());

    var stored = kafka.records(CLICKS, source);
    assertThat(stored).hasSize(100);
    assertThat(stored)
        .allSatisfy(event -> {
          assertThat(events).contains(event.value());
          assertThat(event.value())
              .contains("\"" + KafkaBroker.header(event, "event-id") + "\"")
              .endsWith("]}\"}]}}");
        });
  }

  @Test
  @DisplayName("PRD-018 NFR-003: an event as large as the limit is stored")
  void storesTheLargestEvent() throws Exception {
    String source = sender("WEBHOOK", "orders");
    String body = "{\"id\":\"" + "x".repeat(1024 * 1024 - 9) + "\"}";

    webhook(source, SIGNING_KEY, Instant.now(), "large", body).andExpect(status().isAccepted());

    assertThat(kafka.records(ORDERS, source))
        .extracting(ConsumerRecord::value)
        .containsExactly(body);
  }

  @Test
  @Tag("MSG-005")
  void refusesBatchesThatAreNoListOfObjects() throws Exception {
    String source = sender("CLICKSTREAM", "web-clicks");
    String many =
        IntStream.range(0, 1001).mapToObj(n -> "{}").collect(Collectors.joining(",", "[", "]"));
    for (String body : List.of("[]", "{}", "[1]", "[{},2]", "[{}", "[{}] []", "nonsense", many)) {
      batch(source, CLIENT_KEY, body)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_BATCH"));
    }
    mvc.perform(
            post("/v1/events/clickstream/" + source)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Api-Key", CLIENT_KEY)
                .content(new byte[] {'[', '{', '"', (byte) 0xC3, '"', ':', '1', '}', ']'}))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_ENCODING"));
    batch(source, "another-key", "[{}]").andExpect(status().isUnauthorized());

    assertThat(kafka.records(CLICKS, source)).isEmpty();
  }

  @Test
  @Tag("MSG-010")
  @DisplayName("PRD-018 AC-005: events of one key are in one partition, in the order received")
  void keepsTheOrderOfEachKey() throws Exception {
    String source = sender("WEBHOOK", "orders", "orderingKey", "\"orderId\"");
    for (int n = 0; n < 60; n++) {
      webhook(source, SIGNING_KEY, Instant.now(), "m-" + n, order("o-" + n % 6, "n" + n))
          .andExpect(status().isAccepted());
    }

    Map<String, List<ConsumerRecord<String, String>>> byKey =
        kafka.records(ORDERS, source).stream().collect(Collectors.groupingBy(ConsumerRecord::key));
    assertThat(byKey).hasSize(6);
    assertThat(byKey.values())
        .allSatisfy(events -> {
          assertThat(events)
              .extracting(ConsumerRecord::partition)
              .containsOnly(events.getFirst().partition());
          assertThat(events)
              .extracting(
                  event -> Integer.parseInt(KafkaBroker.header(event, "event-id").substring(2)))
              .hasSize(10)
              .isSorted();
        });
  }

  @Test
  @Tag("RES-010")
  @Tag("ABUSE-05")
  @DisplayName(
      "PRD-018 AC-007: request 601 of a key within a minute gets 429, another key does not")
  void limitsTheRequestsOfEachKey() throws Exception {
    String source = sender("CLICKSTREAM", "web-clicks");
    final String other = sender("CLICKSTREAM", "web-clicks");
    // Requests without the key do not use up its rate.
    batch(source, "guessed", "[{}]").andExpect(status().isUnauthorized());
    for (int n = 0; n < 600; n++) {
      batch(source, CLIENT_KEY, "[{\"id\":\"" + n + "\"}]").andExpect(status().isAccepted());
    }

    batch(source, CLIENT_KEY, "[{\"id\":\"600\"}]")
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists("Retry-After"))
        .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    batch(other, CLIENT_KEY, "[{\"id\":\"0\"}]").andExpect(status().isAccepted());
  }

  @Test
  @Tag("MSG-002")
  @Tag("CONTRACT-005")
  @DisplayName("PRD-018 FR-006: each topic has its schema in the registry, which its examples meet")
  void registersTheSchemaOfEachTopic() {
    AsyncApiTopics topics =
        new AsyncApiTopics(new ClassPathResource("contract/asyncapi.yaml"), json);
    JsonNode messages =
        json.valueToTree(new Yaml().<Object>load(contract("contract/asyncapi.yaml")))
            .requiredAt("/components/messages");

    assertThat(topics.topics()).hasSize(3);
    for (EventTopic topic : topics.topics()) {
      String schema = SchemaRegistryServer.shared().latest(topic.name());
      assertThat(json.readTree(schema)).isEqualTo(json.readTree(topic.schema()));
      // The service registers at every start and every second here, but only changes add versions.
      assertThat(SchemaRegistryServer.shared().versions(topic.name())).isEqualTo(1);
      JsonNode message =
          messages
              .valueStream()
              .filter(node -> node.get("name").asString().equals("com.kbi." + topic.name()))
              .findFirst()
              .orElseThrow();
      String example = message.requiredAt("/examples/0/payload").toString();
      assertThat(
              new JsonSchemaChecks()
                  .of(
                      new SourceSchema(
                          new SourceName("contract"), 1, schema, Instant.EPOCH, "contract"))
                  .apply(example))
          .isEmpty();
    }
  }

  @Test
  void refusesSourcesThatTheIngestionCouldNotServe() throws Exception {
    register(
            admin(),
            unique("no-topic"),
            definition(
                "type",
                "\"WEBHOOK\"",
                "endpoint",
                "null",
                "schedule",
                "null",
                "dataset",
                "\"unknown\"",
                "credentialPath",
                "\"etl/x\""))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_SOURCE"));
    register(
            admin(),
            unique("no-key"),
            definition("type", "\"WEBHOOK\"", "endpoint", "null", "schedule", "null"))
        .andExpect(status().isBadRequest());
  }

  private static String contract(String path) {
    try {
      return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
