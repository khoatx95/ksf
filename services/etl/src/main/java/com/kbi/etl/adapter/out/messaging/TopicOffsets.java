package com.kbi.etl.adapter.out.messaging;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.common.TopicPartition;

/** The offsets of topics at a time. */
record TopicOffsets(Admin admin, Set<TopicPartition> places) {

  /** Those of the topics that exist. */
  static TopicOffsets of(Admin admin, Collection<String> topics) {
    Set<String> existing = new HashSet<>(AdminClientAccess.get(admin.listTopics().names()));
    existing.retainAll(topics);
    Set<TopicPartition> places = new HashSet<>();
    AdminClientAccess.get(admin.describeTopics(existing).allTopicNames())
        .forEach((name, topic) ->
            topic
                .partitions()
                .forEach(part -> places.add(new TopicPartition(name, part.partition()))));
    return new TopicOffsets(admin, Set.copyOf(places));
  }

  Map<TopicPartition, Long> first() {
    return list(OffsetSpec.earliest());
  }

  Map<TopicPartition, Long> end() {
    return list(OffsetSpec.latest());
  }

  /** The first offset of each partition whose event came at the time or later; else the end. */
  Map<TopicPartition, Long> at(Instant time) {
    Map<TopicPartition, Long> offsets = new HashMap<>(end());
    list(OffsetSpec.forTimestamp(time.toEpochMilli()))
        .forEach((place, offset) -> {
          if (offset >= 0) {
            offsets.put(place, offset);
          }
        });
    return offsets;
  }

  private Map<TopicPartition, Long> list(OffsetSpec spec) {
    return AdminClientAccess.get(
            admin
                .listOffsets(
                    places.stream().collect(Collectors.toMap(place -> place, place -> spec)))
                .all())
        .entrySet()
        .stream()
        .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().offset()));
  }
}
