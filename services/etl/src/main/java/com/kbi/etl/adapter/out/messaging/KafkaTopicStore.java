package com.kbi.etl.adapter.out.messaging;

import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.application.port.out.TopicStore;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

/** Creates topics with Kafka's admin client. */
public final class KafkaTopicStore implements TopicStore {

  private final KafkaAdmin admin;
  private final int replicas;

  /** Keeps every topic on this many brokers. */
  public KafkaTopicStore(KafkaAdmin admin, int replicas) {
    this.admin = admin;
    this.replicas = replicas;
  }

  @Override
  public void create(EventTopic topic) {
    // One broker may be away: with 3 replicas, 2 confirm each event.
    int inSync = Math.max(1, replicas - 1);
    NewTopic created =
        TopicBuilder.name(topic.name())
            .partitions(topic.partitions())
            .replicas(replicas)
            .configs(topic.settings())
            .config(TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG, Integer.toString(inSync))
            .build();
    admin.createOrModifyTopics(created);
  }
}
