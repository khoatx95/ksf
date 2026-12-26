package com.kbi.etl.adapter.out.messaging;

import com.kbi.etl.application.port.out.EventBacklog;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.ToLongFunction;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;

/**
 * Asks Kafka by time. The marks of transactions have offsets too, so a count is no exact number.
 */
public final class KafkaBacklog implements EventBacklog {

  private final AdminClientAccess kafka;

  /** Asks with a client that is closed after each question. */
  public KafkaBacklog(AdminClientAccess kafka) {
    this.kafka = kafka;
  }

  @Override
  public Map<String, Long> waiting(String group, Collection<String> topics, Instant before) {
    return kafka.ask(admin -> {
      Map<TopicPartition, OffsetAndMetadata> taken =
          AdminClientAccess.get(
              admin.listConsumerGroupOffsets(group).partitionsToOffsetAndMetadata());
      if (taken.isEmpty()) {
        return Map.of();
      }
      TopicOffsets offsets = TopicOffsets.of(admin, topics);
      Map<TopicPartition, Long> first = offsets.first();
      return sums(
          offsets.at(before),
          place -> {
            OffsetAndMetadata next = taken.get(place);
            return Math.max(
                Objects.requireNonNull(first.get(place)), next == null ? 0 : next.offset());
          });
    });
  }

  @Override
  public Map<String, Long> since(Collection<String> topics, Instant time) {
    return kafka.ask(admin -> {
      TopicOffsets offsets = TopicOffsets.of(admin, topics);
      Map<TopicPartition, Long> before = offsets.at(time);
      return sums(offsets.end(), place -> Objects.requireNonNull(before.get(place)));
    });
  }

  private static Map<String, Long> sums(
      Map<TopicPartition, Long> until, ToLongFunction<TopicPartition> from) {
    Map<String, Long> sums = new HashMap<>();
    until.forEach((place, end) ->
        sums.merge(place.topic(), Math.max(0, end - from.applyAsLong(place)), Long::sum));
    return sums;
  }
}
