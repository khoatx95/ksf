package com.kbi.etl.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kbi.etl.support.EventTest;
import com.kbi.etl.support.KafkaBroker;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** What senders were told is kept, whatever happens to Kafka (PRD-018 AC-004). */
class BrokerRestartIT extends EventTest {

  private static final String ORDERS = "etl.raw-orders.v1";

  @Test
  @Tag("IDEM-002")
  @Tag("IDEM-006")
  @DisplayName("PRD-018 AC-004: each event answered 202 during a broker restart is there, once")
  void keepsWhatItAcknowledged() throws Exception {
    String source = sender("WEBHOOK", "orders", "options", "{\"rate.per-minute\":\"60000\"}");
    Set<String> accepted = ConcurrentHashMap.newKeySet();
    Set<String> refused = ConcurrentHashMap.newKeySet();
    Map<Integer, AtomicInteger> answers = new ConcurrentHashMap<>();
    AtomicBoolean running = new AtomicBoolean(true);
    AtomicInteger next = new AtomicInteger();
    try (ExecutorService senders = Executors.newFixedThreadPool(8)) {
      List<Future<?>> all = new ArrayList<>();
      for (int i = 0; i < 8; i++) {
        all.add(
            senders.submit(() -> {
              while (running.get()) {
                String id = "e-" + next.incrementAndGet();
                var answer =
                    webhook(source, SIGNING_KEY, Instant.now(), id, order(id, "PAID"))
                        .andReturn()
                        .getResponse();
                answers
                    .computeIfAbsent(answer.getStatus(), s -> new AtomicInteger())
                    .incrementAndGet();
                if (answer.getStatus() == 202) {
                  accepted.add(id);
                  // Stays below the highest limit, on any machine.
                  LockSupport.parkNanos(Duration.ofMillis(10).toNanos());
                } else {
                  refused.add(id);
                  assertThat(answer.getHeader("Retry-After"))
                      .as("%s %s", answer.getStatus(), answer.getContentAsString())
                      .isNotNull();
                  await().pollDelay(Duration.ofMillis(50)).until(() -> true);
                }
              }
              return null;
            }));
      }
      try {
        await().until(() -> accepted.size() > 200);
        kafka.stop();
        await().atMost(Duration.ofSeconds(60)).until(() -> answers.containsKey(503));
      } finally {
        kafka.start();
      }
      int before = accepted.size();
      await().atMost(Duration.ofSeconds(90)).until(() -> accepted.size() > before + 200);
      running.set(false);
      for (Future<?> sender : all) {
        sender.get(60, TimeUnit.SECONDS);
      }
    }

    // Repeating what was refused is safe, and stores it.
    for (String id : refused) {
      webhook(source, SIGNING_KEY, Instant.now(), id, order(id, "PAID"))
          .andExpect(status().isAccepted());
    }

    List<String> stored =
        kafka.records(ORDERS, source).stream()
            .map(event -> KafkaBroker.header(event, "event-id"))
            .toList();
    assertThat(stored.stream().filter(accepted::contains))
        .doesNotHaveDuplicates()
        .containsExactlyInAnyOrderElementsOf(accepted);
    assertThat(stored).containsAll(refused);
    assertThat(answers.keySet()).containsOnly(202, 503);
  }
}
