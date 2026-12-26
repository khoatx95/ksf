package com.kbi.etl.adapter.in.streaming;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.adapter.out.contract.AsyncApiTopics;
import com.kbi.etl.adapter.out.validation.JsonSchemaChecks;
import com.kbi.etl.support.Concurrently;
import com.kbi.etl.support.KafkaBroker;
import com.kbi.etl.support.StreamTest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Function;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;

class EventStreamIT extends StreamTest {

  private void accepted(String source, String id, String body) throws Exception {
    webhook(source, SIGNING_KEY, Instant.now(), id, body).andExpect(status().isAccepted());
  }

  private String orders() throws Exception {
    return sender("WEBHOOK", "orders", "orderingKey", "\"orderId\"");
  }

  @Test
  @Tag("MSG-002")
  @Tag("CONTRACT-005")
  @DisplayName("PRD-019 AC-001: an event is clean within 5 seconds, enriched and with times in UTC")
  void cleansAndEnriches() throws Exception {
    String devices = sender("WEBHOOK", "devices", "orderingKey", "\"deviceId\"");
    String device = unique("pump");
    accepted(
        devices,
        "d-1",
        "{\"deviceId\":\"%s\",\"site\":\"hall-2\",\"model\":\"CR-15\"}".formatted(device));
    clean("devices", devices, 1);
    String metered = sender("WEBHOOK", "device-readings", "orderingKey", "\"deviceId\"");
    String reading =
        """
        {"id":"r-1","deviceId":"%s","metric":"temperature","value":71.40,"unit":"Cel",
          "occurredAt":"2026-12-26T10:30:00+01:00"}
        """
            .formatted(device);

    accepted(metered, "r-1", reading);
    JsonNode event = clean("device-readings", metered, 1).getFirst();

    assertThat(event.get("specversion").asString()).isEqualTo("1.0");
    assertThat(event.get("id").asString()).isEqualTo("r-1");
    assertThat(event.get("source").asString()).isEqualTo("/etl/sources/" + metered);
    assertThat(event.get("type").asString()).isEqualTo("com.kbi.etl.clean-device-readings.v1");
    assertThat(event.get("subject").asString()).isEqualTo(device);
    assertThat(event.at("/data/occurredAt").asString()).isEqualTo("2026-12-26T09:30:00Z");
    assertThat(event.at("/data/device/site").asString()).isEqualTo("hall-2");
    ConsumerRecord<String, String> message =
        kafka.records("etl.clean-device-readings.v1", metered).getFirst();
    assertThat(message.value()).contains("\"value\":71.40,");
    assertThat(message.key()).isEqualTo(device);
    assertThat(KafkaBroker.header(message, "schema-version")).isNotEmpty().isNotEqualTo("unknown");
    assertThat(contract("etl.clean-device-readings.v1").apply(event.toString())).isEmpty();
  }

  private Function<String, List<String>> contract(String topic) {
    String schema =
        new AsyncApiTopics(new ClassPathResource("contract/asyncapi.yaml"), json)
            .topics().stream()
                .filter(entry -> entry.name().equals(topic))
                .findFirst()
                .orElseThrow()
                .schema();
    return new JsonSchemaChecks().of(schema);
  }

  @Test
  @Tag("MSG-005")
  @Tag("MSG-007")
  @DisplayName("PRD-019 AC-002: an invalid event between two valid ones is set aside, and only it")
  void setsInvalidEventsAside() throws Exception {
    String source = orders();
    accepted(source, "e-1", order("o-1", "PLACED"));
    String invalid = "{\"orderId\":\"o-1\", \"status\":\"SECRET-VALUE\"}";
    accepted(source, "e-2", invalid);
    accepted(source, "e-3", order("o-1", "PAID"));

    assertThat(clean("orders", source, 2))
        .extracting(event -> event.get("id").asString())
        .containsExactly("e-1", "e-3");
    List<ConsumerRecord<String, String>> letters = dead("orders", source, 1);
    assertThat(letters).hasSize(1);
    ConsumerRecord<String, String> letter = letters.getFirst();
    ConsumerRecord<String, String> raw = kafka.records("etl.raw-orders.v1", source).get(1);
    assertThat(letter.value()).isEqualTo(invalid);
    assertThat(KafkaBroker.header(letter, "error-code")).isEqualTo("SCHEMA_VIOLATED");
    assertThat(KafkaBroker.header(letter, "error-message"))
        .contains("enum at /status")
        .doesNotContain("SECRET-VALUE");
    assertThat(KafkaBroker.header(letter, "source-topic")).isEqualTo("etl.raw-orders.v1");
    assertThat(KafkaBroker.header(letter, "source-partition"))
        .isEqualTo(Integer.toString(raw.partition()));
    assertThat(KafkaBroker.header(letter, "source-offset")).isEqualTo(Long.toString(raw.offset()));
    assertThat(KafkaBroker.header(letter, "schema-version")).isNotEqualTo("unknown").isNotEmpty();
  }

  @Test
  void setsAsideWhatIsNoEvent() throws Exception {
    String source = sender("CLICKSTREAM", "web-clicks");
    String badTime =
        "{\"id\":\"c-1\",\"sessionId\":\"s\",\"action\":\"view\",\"page\":\"/\","
            + "\"occurredAt\":\"26.12.2026\"}";
    batch(source, CLIENT_KEY, "[{\"id\":\"c-1\",\"id\":\"c-1\"}," + badTime + "]")
        .andExpect(status().isAccepted());

    assertThat(dead("web-clicks", source, 2))
        .extracting(letter -> KafkaBroker.header(letter, "error-code"))
        .containsExactlyInAnyOrder("NOT_JSON", "SCHEMA_VIOLATED");
  }

  @Test
  @Tag("MSG-009")
  @Tag("IDEM-001")
  @Tag("IDEM-002")
  @Tag("IDEM-003")
  @Tag("IDEM-005")
  @DisplayName("PRD-019 AC-003: an event that is sent 3 times appears once, also without a key")
  void dropsRepeatedEvents() throws Exception {
    for (String key : List.of("\"orderId\"", "null")) {
      String source = sender("WEBHOOK", "orders", "orderingKey", key);
      Callable<Void> send =
          () -> {
            accepted(source, "e-1", order("o-1", "PAID"));
            return null;
          };
      Concurrently.run(List.of(send, send));
      // The same ID with other contents is a repetition too: the first one counts.
      accepted(source, "e-1", order("o-1", "CANCELLED"));
      accepted(source, "e-2", order("o-1", "SHIPPED"));

      await()
          .atMost(Duration.ofSeconds(60))
          .until(() ->
              clean("orders", source, 1).stream()
                  .anyMatch(event -> event.get("id").asString().equals("e-2")));
      assertThat(clean("orders", source, 2))
          .extracting(event -> event.get("id").asString() + event.at("/data/status").asString())
          .containsExactlyInAnyOrder("e-1PAID", "e-2SHIPPED");
    }
  }

  @Test
  @Tag("IDEM-004")
  @DisplayName("PRD-019 NFR-002: an ID counts as seen for 24 hours")
  void forgetsAfterOneDay() throws Exception {
    String source = orders();
    Instant now = Instant.now();
    for (Duration age : List.of(Duration.ofHours(25), Duration.ofHours(2), Duration.ZERO)) {
      kafka.send(
          "etl.raw-orders.v1",
          "o-1",
          order("o-1", "PAID"),
          now.minus(age),
          Map.of("source", source, "event-id", "e-1"));
    }
    accepted(source, "e-2", order("o-1", "PAID"));

    await()
        .atMost(Duration.ofSeconds(60))
        .until(() ->
            clean("orders", source, 1).stream()
                .anyMatch(event -> event.get("id").asString().equals("e-2")));
    assertThat(clean("orders", source, 3))
        .extracting(event -> event.get("id").asString())
        .containsExactly("e-1", "e-1", "e-2");
  }

  @Test
  @DisplayName("PRD-019 NFR-001: at 1,000 events per second, 95% are clean within 5 seconds")
  void keepsUp() throws Exception {
    String source = orders();
    int perSecond = 1000;
    int seconds = 20;
    AtomicReference<Exception> failure = new AtomicReference<>();
    CompletableFuture<List<Duration>> delays = delays(source, perSecond * seconds);
    try (KafkaProducer<String, String> producer = kafka.producer()) {
      Instant start = Instant.now();
      for (int i = 0; i < perSecond * seconds; i++) {
        Instant due = start.plusMillis(i * 1000L / perSecond);
        while (Instant.now().isBefore(due)) {
          LockSupport.parkNanos(200_000);
        }
        var unused =
            producer.send(
                KafkaBroker.message(
                    "etl.raw-orders.v1",
                    "o-" + i % 500,
                    order("o-" + i % 500, "PAID"),
                    Instant.now(),
                    Map.of(
                        "source", source, "event-id", "e-" + i, "received-at", Instant.now() + "")),
                (metadata, problem) -> {
                  if (problem != null) {
                    failure.set(problem);
                  }
                });
      }
    }
    assertThat(failure.get()).isNull();
    List<Duration> sorted = delays.get(60, TimeUnit.SECONDS).stream().sorted().toList();
    assertThat(sorted).hasSize(perSecond * seconds);
    assertThat(sorted.get(sorted.size() * 95 / 100)).isLessThan(Duration.ofSeconds(5));
  }

  /**
   * How long each clean event of the source took until it could be read. Measured here and not by
   * the metric, which also counts the events of other tests.
   */
  private CompletableFuture<List<Duration>> delays(String source, int expected) {
    KafkaConsumer<String, String> consumer = kafka.consumer();
    List<TopicPartition> partitions =
        consumer.partitionsFor("etl.clean-orders.v1").stream()
            .map(info -> new TopicPartition(info.topic(), info.partition()))
            .toList();
    consumer.assign(partitions);
    consumer.seekToEnd(partitions);
    // The end is only looked up when it is asked for.
    partitions.forEach(consumer::position);
    return CompletableFuture.supplyAsync(() -> {
      try (consumer) {
        List<Duration> delays = new ArrayList<>();
        Instant deadline = Instant.now().plusSeconds(80);
        while (delays.size() < expected && Instant.now().isBefore(deadline)) {
          ConsumerRecords<String, String> events = consumer.poll(Duration.ofMillis(100));
          Instant now = Instant.now();
          for (ConsumerRecord<String, String> event : events) {
            if (KafkaBroker.header(event, "source").equals(source)) {
              Instant received = Instant.parse(KafkaBroker.header(event, "received-at"));
              delays.add(Duration.between(received, now));
            }
          }
        }
        return delays;
      }
    });
  }
}
