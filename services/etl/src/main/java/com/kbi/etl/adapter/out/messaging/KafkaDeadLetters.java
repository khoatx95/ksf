package com.kbi.etl.adapter.out.messaging;

import com.kbi.etl.application.model.result.DeadLetter;
import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.application.port.out.DeadLetters;
import com.kbi.etl.domain.exception.EventsUnavailableException;
import com.kbi.etl.domain.model.DatasetName;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.jspecify.annotations.Nullable;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.ConsumerFactory;

/** Reads dead letters from Kafka; their topics have one partition, so an offset names a letter. */
public final class KafkaDeadLetters implements DeadLetters {

  private static final Duration POLL = Duration.ofSeconds(5);

  private final ConsumerFactory<String, byte[]> consumers;

  /** Reads with a new consumer each time, as people read seldom. */
  public KafkaDeadLetters(ConsumerFactory<String, byte[]> consumers) {
    this.consumers = consumers;
  }

  @Override
  public List<DeadLetter> before(DatasetName dataset, @Nullable Long offset, int limit) {
    return reading(
        dataset,
        (consumer, place) -> {
          long first = consumer.beginningOffsets(List.of(place)).getOrDefault(place, 0L);
          long end = consumer.endOffsets(List.of(place)).getOrDefault(place, 0L);
          long until = offset == null ? end : Math.min(end, offset);
          Deque<DeadLetter> newest = new ArrayDeque<>();
          // Marks of transactions take offsets too, so a range can hold fewer letters.
          while (newest.size() < limit && until > first) {
            long from = Math.max(first, until - 2L * limit);
            List<DeadLetter> range = range(consumer, place, dataset, from, until);
            for (DeadLetter letter : range.reversed()) {
              newest.addLast(letter);
            }
            until = from;
          }
          return newest.stream().limit(limit).toList();
        });
  }

  @Override
  public Optional<DeadLetter> find(DatasetName dataset, long offset) {
    return reading(
        dataset,
        (consumer, place) -> {
          long first = consumer.beginningOffsets(List.of(place)).getOrDefault(place, 0L);
          long end = consumer.endOffsets(List.of(place)).getOrDefault(place, 0L);
          if (offset < first || offset >= end) {
            return Optional.empty();
          }
          return range(consumer, place, dataset, offset, offset + 1).stream().findFirst();
        });
  }

  private <T> T reading(
      DatasetName dataset, BiFunction<Consumer<String, byte[]>, TopicPartition, T> read) {
    TopicPartition place = new TopicPartition(EventTopic.dead(dataset), 0);
    try (Consumer<String, byte[]> consumer = consumers.createConsumer()) {
      consumer.assign(List.of(place));
      return read.apply(consumer, place);
    } catch (KafkaException e) {
      throw new EventsUnavailableException("Kafka does not answer", e);
    }
  }

  private static List<DeadLetter> range(
      Consumer<String, byte[]> consumer,
      TopicPartition place,
      DatasetName dataset,
      long from,
      long until) {
    List<DeadLetter> letters = new ArrayList<>();
    consumer.seek(place, from);
    while (consumer.position(place) < until) {
      long before = consumer.position(place);
      for (ConsumerRecord<String, byte[]> message : consumer.poll(POLL)) {
        if (message.offset() < until) {
          letters.add(letter(dataset, message));
        }
      }
      if (consumer.position(place) == before) {
        throw new EventsUnavailableException("Kafka does not answer", null);
      }
    }
    return letters;
  }

  private static DeadLetter letter(DatasetName dataset, ConsumerRecord<String, byte[]> message) {
    return new DeadLetter(
        dataset,
        message.offset(),
        Instant.ofEpochMilli(message.timestamp()),
        required(message, "error-code", "UNKNOWN"),
        required(message, "error-message", ""),
        Integer.parseInt(required(message, "source-partition", "0")),
        Long.parseLong(required(message, "source-offset", "0")),
        required(message, "schema-version", "unknown"),
        header(message, "source"),
        header(message, "event-id"),
        text(message.value()));
  }

  private static String required(
      ConsumerRecord<String, byte[]> message, String name, String otherwise) {
    return Objects.requireNonNullElse(header(message, name), otherwise);
  }

  private static @Nullable String header(ConsumerRecord<String, byte[]> message, String name) {
    Header header = message.headers().lastHeader(name);
    return header == null ? null : text(header.value());
  }

  private static @Nullable String text(byte @Nullable [] bytes) {
    if (bytes == null) {
      return null;
    }
    try {
      return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
    } catch (CharacterCodingException e) {
      return null;
    }
  }
}
