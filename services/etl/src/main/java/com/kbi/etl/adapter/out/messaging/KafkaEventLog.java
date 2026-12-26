package com.kbi.etl.adapter.out.messaging;

import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.application.model.result.RawEvent;
import com.kbi.etl.application.port.out.EventLog;
import com.kbi.etl.domain.exception.EventsNotStoredException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;

/** Appends events to the raw topics of Kafka. */
public final class KafkaEventLog implements EventLog {

  /** The producer gives up earlier (delivery.timeout.ms); this only ends a wait without end. */
  private static final Duration LONGEST_WAIT = Duration.ofSeconds(20);

  private final KafkaTemplate<String, String> kafka;
  private final CircuitBreaker breaker;

  /** Sends with a producer that waits for all in-sync replicas. */
  public KafkaEventLog(KafkaTemplate<String, String> kafka, CircuitBreaker breaker) {
    this.kafka = kafka;
    this.breaker = breaker;
  }

  @Override
  public void append(List<RawEvent> events) {
    try {
      breaker.executeRunnable(() -> send(events));
    } catch (CallNotPermittedException e) {
      throw new EventsNotStoredException("Kafka did not answer lately", e);
    }
  }

  private void send(List<RawEvent> events) {
    try {
      CompletableFuture<?>[] sent =
          events.stream()
              .map(event -> kafka.send(message(event)))
              .toArray(CompletableFuture[]::new);
      CompletableFuture.allOf(sent).get(LONGEST_WAIT.toMillis(), TimeUnit.MILLISECONDS);
    } catch (KafkaException | ExecutionException | TimeoutException e) {
      throw new EventsNotStoredException("Kafka did not confirm the events", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new EventsNotStoredException("The service is stopping", e);
    }
  }

  private static ProducerRecord<String, String> message(RawEvent event) {
    ProducerRecord<String, String> message =
        new ProducerRecord<>(EventTopic.raw(event.dataset()), event.key(), event.body());
    header(message, "source", event.source().value());
    header(message, "received-at", event.receivedAt().toString());
    header(message, "trace-id", event.traceId());
    String id = event.id();
    if (id != null) {
      header(message, "event-id", id);
    }
    return message;
  }

  private static void header(ProducerRecord<String, String> message, String name, String value) {
    message.headers().add(name, value.getBytes(StandardCharsets.UTF_8));
  }
}
