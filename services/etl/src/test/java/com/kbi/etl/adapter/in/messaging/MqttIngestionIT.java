package com.kbi.etl.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.support.EventTest;
import com.kbi.etl.support.KafkaBroker;
import com.kbi.etl.support.MqttBroker;
import com.kbi.etl.support.VaultServer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** MQTT messages from a broker over TLS to the raw topic (PRD-018 FR-003). */
class MqttIngestionIT extends EventTest {

  private static final MqttBroker BROKER = MqttBroker.shared();
  private static final String TOPIC = "etl.raw-device-readings.v1";

  private String device(String filter, String password) throws Exception {
    String path = "etl/sources/" + unique("mqtt");
    VaultServer.shared().put(path, "username=" + MqttBroker.USER, "password=" + password);
    return registered(
        "devices",
        "type",
        "\"MQTT\"",
        "endpoint",
        "\"" + BROKER.endpoint() + "\"",
        "schedule",
        "null",
        "dataset",
        "\"device-readings\"",
        "orderingKey",
        "\"deviceId\"",
        "credentialPath",
        "\"" + path + "\"",
        "options",
        "{\"mqtt.topic\":\"" + filter + "\"}");
  }

  private static byte[] reading(int number) {
    return ("{\"id\":\"r-" + number + "\",\"deviceId\":\"pump-7\"}")
        .getBytes(StandardCharsets.UTF_8);
  }

  private String subscribed(String topic) throws Exception {
    String source = device(topic + "/+", MqttBroker.PASSWORD);
    await()
        .atMost(Duration.ofSeconds(20))
        .until(() -> BROKER.logged("Sending SUBACK to etl-" + source, "") > 0);
    return source;
  }

  private List<String> stored(String source) {
    return kafka.records(TOPIC, source).stream().map(ConsumerRecord::value).toList();
  }

  @Test
  @Tag("MSG-004")
  @Tag("MSG-008")
  @DisplayName("PRD-018 FR-003: messages are stored in order, and none that cannot be kept blocks")
  void storesMessages() throws Exception {
    String topic = unique("plant");
    String source = subscribed(topic);

    BROKER.publish(topic + "/a", reading(1), new byte[] {(byte) 0xC3, 1}, reading(2));

    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() -> assertThat(stored(source)).hasSize(2));
    assertThat(kafka.records(TOPIC, source))
        .extracting(ConsumerRecord::key, event -> KafkaBroker.header(event, "event-id"))
        .containsExactly(tuple("pump-7", "r-1"), tuple("pump-7", "r-2"));
  }

  @Test
  @Tag("MSG-006")
  @Tag("MSG-011")
  @DisplayName("PRD-018 AC-003: a message that arrives while Kafka is down is stored after it")
  void storesMessagesAfterKafkaReturns() throws Exception {
    String topic = unique("plant");
    String source = subscribed(topic);
    kafka.stop();
    try {
      BROKER.publish(topic + "/a", reading(1), reading(2), reading(3));
      // The first message fails, the connection is dropped, and the broker delivers again.
      await()
          .atMost(Duration.ofSeconds(60))
          .until(() -> BROKER.logged("as etl-" + source, "") >= 3);
    } finally {
      kafka.start();
    }

    await()
        .atMost(Duration.ofSeconds(90))
        .ignoreExceptions()
        .untilAsserted(() -> assertThat(stored(source)).hasSize(3));
    assertThat(stored(source))
        .containsExactly(
            new String(reading(1), StandardCharsets.UTF_8),
            new String(reading(2), StandardCharsets.UTF_8),
            new String(reading(3), StandardCharsets.UTF_8));
  }

  @Test
  @Tag("RESOURCE-005")
  @DisplayName("PRD-018 NFR-002: what arrives while nobody listens is stored when somebody does")
  void leavesAndReturnsWithoutLosingMessages() throws Exception {
    String topic = unique("plant");
    String source = subscribed(topic);
    String definition =
        json.writeValueAsString(
            body(getPath(reader(), "/v1/sources/" + source).andReturn()).get("definition"));

    change(admin(), source, 1, definition.replace("\"enabled\":true", "\"enabled\":false"))
        .andExpect(status().isOk());
    await()
        .atMost(Duration.ofSeconds(20))
        .until(() -> BROKER.logged("Client etl-" + source, "disconnected") > 0);
    BROKER.publish(topic + "/a", reading(1));
    assertThat(stored(source)).isEmpty();
    change(admin(), source, 2, definition).andExpect(status().isOk());

    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() -> assertThat(stored(source)).hasSize(1));
  }

  @Test
  void oneSourceThatCannotSignInStopsNoOther() throws Exception {
    String topic = unique("plant");
    device(topic + "/+", "wrong");
    String source = subscribed(topic);

    BROKER.publish(topic + "/a", reading(1));

    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() -> assertThat(stored(source)).hasSize(1));
  }
}
