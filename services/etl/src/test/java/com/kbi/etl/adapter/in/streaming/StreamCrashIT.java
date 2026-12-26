package com.kbi.etl.adapter.in.streaming;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.etl.support.KafkaBroker;
import com.kbi.etl.support.StreamProcess;
import com.kbi.etl.support.StreamTest;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.common.errors.GroupIdNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

class StreamCrashIT extends StreamTest {

  private static final int EVENTS = 20_000;
  private static final int KEYS = 200;

  @TempDir private Path directory;

  @Test
  @Tag("MSG-010")
  @Tag("MSG-011")
  @DisplayName("PRD-019 AC-004: a killed instance leaves each clean event once and in key order")
  void survivesTheLossOfAnInstance() throws Exception {
    String source = sender("WEBHOOK", "orders", "orderingKey", "\"orderId\"");
    Process other = StreamProcess.start(kafka.address(), directory.resolve("other"));
    try {
      await()
          .atMost(Duration.ofSeconds(90))
          .ignoreExceptionsMatching(e -> e.getCause() instanceof GroupIdNotFoundException)
          .until(() -> kafka.instances("etl-stream").contains(StreamProcess.NAME));
      AtomicReference<Instant> killed = new AtomicReference<>();
      send(
          source,
          () -> {
            other.destroyForcibly();
            killed.set(Instant.now());
          });

      List<JsonNode> events =
          await()
              .atMost(Duration.ofMinutes(2))
              .pollInterval(Duration.ofSeconds(1))
              .until(() -> clean("orders", source, 1), found -> found.size() >= EVENTS);

      assertThat(Duration.between(killed.get(), Instant.now())).isLessThan(Duration.ofMinutes(2));
      Map<String, Integer> last = new HashMap<>();
      Set<String> ids = new HashSet<>();
      for (JsonNode event : events) {
        assertThat(ids.add(event.get("id").asString())).isTrue();
        int number = event.at("/data/amountCents").asInt();
        Integer before = last.put(event.get("subject").asString(), number);
        assertThat(before == null || before < number).isTrue();
      }
      assertThat(ids).hasSize(EVENTS);
    } finally {
      other.destroyForcibly();
    }
  }

  /** Sends 2,000 events in a second, and kills the other instance in the middle. */
  private void send(String source, Runnable kill) throws Exception {
    List<Future<?>> sent = new ArrayList<>();
    try (KafkaProducer<String, String> producer = kafka.producer()) {
      for (int i = 0; i < EVENTS; i++) {
        String key = "o-" + i % KEYS;
        String body =
            order(key, "PAID").replace("\"amountCents\":1,", "\"amountCents\":" + i + ",");
        sent.add(
            producer.send(
                KafkaBroker.message(
                    "etl.raw-orders.v1",
                    key,
                    body,
                    Instant.now(),
                    Map.of("source", source, "event-id", "e-" + i))));
        if (i % 200 == 0) {
          LockSupport.parkNanos(Duration.ofMillis(100).toNanos());
        }
        if (i == EVENTS / 2) {
          kill.run();
        }
      }
      for (Future<?> message : sent) {
        message.get(30, TimeUnit.SECONDS);
      }
    }
  }
}
