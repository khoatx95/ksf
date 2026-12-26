package com.kbi.etl.adapter.out.messaging;

import com.kbi.etl.domain.exception.EventsUnavailableException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.common.KafkaFuture;
import org.springframework.kafka.KafkaException;

/** Opens admin clients of Kafka and waits for their answers. */
public final class AdminClientAccess {

  private static final Duration PATIENCE = Duration.ofSeconds(20);

  private final Map<String, Object> settings;

  /** Uses the settings of the application. */
  public AdminClientAccess(Map<String, Object> settings) {
    this.settings = Map.copyOf(settings);
  }

  <T> T ask(Function<Admin, T> question) {
    try (Admin admin = Admin.create(settings)) {
      return question.apply(admin);
    } catch (KafkaException e) {
      throw new EventsUnavailableException("Kafka does not answer", e);
    }
  }

  static <T> T get(KafkaFuture<T> answer) {
    try {
      return answer.get(PATIENCE.toMillis(), TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new EventsUnavailableException("Interrupted while Kafka was asked", e);
    } catch (ExecutionException | TimeoutException e) {
      throw new EventsUnavailableException("Kafka does not answer", e);
    }
  }
}
