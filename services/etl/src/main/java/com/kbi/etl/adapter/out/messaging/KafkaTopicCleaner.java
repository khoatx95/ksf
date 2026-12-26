package com.kbi.etl.adapter.out.messaging;

import com.kbi.etl.application.port.out.TopicCleaner;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.apache.kafka.clients.admin.RecordsToDelete;
import org.apache.kafka.common.TopicPartition;

/** Moves the beginning of topics, or removes them. */
public final class KafkaTopicCleaner implements TopicCleaner {

  private final AdminClientAccess kafka;

  /** Asks with a client that is closed after each question. */
  public KafkaTopicCleaner(AdminClientAccess kafka) {
    this.kafka = kafka;
  }

  @Override
  public long expire(String topic, Instant before, boolean isDeleting) {
    return kafka.ask(admin -> {
      TopicOffsets offsets = TopicOffsets.of(admin, Set.of(topic));
      Map<TopicPartition, Long> first = offsets.first();
      Map<TopicPartition, RecordsToDelete> old = new HashMap<>();
      long events = 0;
      for (Map.Entry<TopicPartition, Long> until : offsets.at(before).entrySet()) {
        long found = until.getValue() - Objects.requireNonNull(first.get(until.getKey()));
        if (found > 0) {
          old.put(until.getKey(), RecordsToDelete.beforeOffset(until.getValue()));
          events += found;
        }
      }
      if (isDeleting && !old.isEmpty()) {
        AdminClientAccess.get(admin.deleteRecords(old).all());
      }
      return events;
    });
  }

  @Override
  public boolean hasOlder(Collection<String> topics, Instant time) {
    return kafka.ask(admin -> {
      TopicOffsets offsets = TopicOffsets.of(admin, topics);
      Map<TopicPartition, Long> first = offsets.first();
      return offsets.at(time).entrySet().stream()
          .anyMatch(place -> place.getValue() > Objects.requireNonNull(first.get(place.getKey())));
    });
  }

  @Override
  public void drop(String topic) {
    kafka.ask(admin -> {
      if (AdminClientAccess.get(admin.listTopics().names()).contains(topic)) {
        AdminClientAccess.get(admin.deleteTopics(List.of(topic)).all());
      }
      return true;
    });
  }
}
