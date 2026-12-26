package com.kbi.etl.e2e;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;

import com.kbi.etl.adapter.out.crypto.HmacSignatures;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Events pushed to the deployed container that takes them (PRD-018). */
class IngestionE2E {

  private static final String TOPIC = "etl.raw-orders.v1";

  private static String register(String type, String dataset) {
    String name = "e2e-x" + UUID.randomUUID().toString().substring(0, 12).replace("-", "");
    Stack.as(Stack.token("ADMIN"))
        .contentType(ContentType.JSON)
        .body(
            """
            {"name":"%s","definition":{"type":"%s","dataset":"%s","owner":"data-team@example.com",
              "classification":"INTERNAL","enabled":true,"orderingKey":"orderId",
              "credentialPath":"etl/e2e/sender"}}
            """
                .formatted(name, type, dataset))
        .post(Stack.setting("BASE_URL") + "/v1/sources")
        .then()
        .statusCode(201);
    return name;
  }

  private static Response send(String source, String key, String id, String body) {
    String seconds = Long.toString(Instant.now().getEpochSecond());
    return given()
        .contentType(ContentType.JSON)
        .header("webhook-id", id)
        .header("webhook-timestamp", seconds)
        .header(
            "webhook-signature",
            "v1," + new HmacSignatures().sign(id + "." + seconds + "." + body, key))
        .body(body)
        .post(Stack.setting("INGEST_URL") + "/v1/events/webhooks/" + source);
  }

  private static List<String> stored(String source) {
    Map<String, Object> settings =
        Map.of(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, Stack.setting("KAFKA"));
    List<String> events = new ArrayList<>();
    try (KafkaConsumer<String, String> consumer =
        new KafkaConsumer<>(settings, new StringDeserializer(), new StringDeserializer())) {
      List<TopicPartition> partitions =
          consumer.partitionsFor(TOPIC).stream()
              .map(info -> new TopicPartition(TOPIC, info.partition()))
              .toList();
      consumer.assign(partitions);
      consumer.seekToBeginning(partitions);
      Map<TopicPartition, Long> ends = consumer.endOffsets(partitions);
      while (ends.entrySet().stream()
          .anyMatch(end -> consumer.position(end.getKey()) < end.getValue())) {
        for (ConsumerRecord<String, String> event : consumer.poll(Duration.ofMillis(200))) {
          Header header = event.headers().lastHeader("source");
          if (header != null && source.equals(new String(header.value(), StandardCharsets.UTF_8))) {
            events.add(event.value());
          }
        }
      }
    }
    return events;
  }

  @Test
  @DisplayName(
      "PRD-018: a signed webhook is readable in its raw topic, a forged one changes nothing")
  void storesSignedWebhooksOnly() {
    String source = register("WEBHOOK", "orders");
    String key = Stack.setting("SENDER_SIGNING_KEY");
    String body = "{\"orderId\":\"o-1\", \"status\":\"PAID\"}";
    await()
        .atMost(Duration.ofSeconds(60))
        .until(() -> send(source, key, "msg-1", body).statusCode() == 202);

    assertThat(send(source, "AAAA", "msg-2", body).statusCode()).isEqualTo(401);

    assertThat(stored(source)).containsExactly(body);
  }

  @Test
  void takesBatchesOfKnownClients() {
    String source = register("CLICKSTREAM", "web-clicks");

    given()
        .contentType(ContentType.JSON)
        .header("X-Api-Key", Stack.setting("SENDER_KEY"))
        .body("[{\"id\":\"1\"},{\"id\":\"2\"}]")
        .post(Stack.setting("INGEST_URL") + "/v1/events/clickstream/" + source)
        .then()
        .statusCode(202)
        .body("accepted", equalTo(2));
  }
}
