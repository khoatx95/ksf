package com.kbi.etl.adapter.in.messaging;

import com.kbi.etl.application.model.command.RawMessage;
import com.kbi.etl.application.model.result.EventTopic;
import com.kbi.etl.application.port.in.ArchiveEventsUseCase;
import com.kbi.etl.domain.model.DatasetName;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.LockSupport;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRebalanceListener;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.InterruptException;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.kafka.KafkaException;

/**
 * Reads the raw topics for the lake (PRD-021 FR-001). The lake knows how far it has them, so the
 * reader goes on from there after any failure; the offsets in Kafka only show that to others.
 */
public final class RawTopicReader implements SmartLifecycle {

  private static final Logger LOG = LoggerFactory.getLogger(RawTopicReader.class);
  private static final Duration POLL = Duration.ofSeconds(1);
  private static final Duration PAUSE = Duration.ofSeconds(5);
  private static final Duration SHUTDOWN = Duration.ofSeconds(15);

  private final ArchiveEventsUseCase archive;
  private final Map<String, Object> kafka;
  private final Duration interval;
  private final long maxBytes;
  private volatile @Nullable Thread thread;

  /**
   * Stores events after each interval, or sooner when they are this many bytes.
   *
   * @param kafka how to reach the brokers
   */
  public RawTopicReader(
      ArchiveEventsUseCase archive, Map<String, Object> kafka, Duration interval, long maxBytes) {
    this.archive = archive;
    this.kafka = new HashMap<>(kafka);
    this.kafka.put(ConsumerConfig.GROUP_ID_CONFIG, "etl-lakehouse");
    this.kafka.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
    this.kafka.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
    this.kafka.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG, "read_committed");
    this.kafka.put(ConsumerConfig.ALLOW_AUTO_CREATE_TOPICS_CONFIG, false);
    // A topic that is created later is noticed within this time.
    this.kafka.put(ConsumerConfig.METADATA_MAX_AGE_CONFIG, 30_000);
    this.interval = interval;
    this.maxBytes = maxBytes;
  }

  @Override
  public void start() {
    thread = Thread.ofPlatform().name("etl-archive").start(this::loop);
  }

  private void loop() {
    while (!Thread.currentThread().isInterrupted()) {
      try (Admin admin = Admin.create(kafka);
          Consumer<byte[], byte[]> consumer =
              new KafkaConsumer<>(
                  kafka, new ByteArrayDeserializer(), new ByteArrayDeserializer())) {
        new Session(consumer, admin).run();
      } catch (InterruptException e) {
        LOG.debug("The reader stops", e);
        Thread.currentThread().interrupt();
      } catch (RuntimeException e) {
        LOG.error("The raw topics cannot be written to the lake; trying again", e);
        LockSupport.parkNanos(PAUSE.toNanos());
      }
    }
  }

  @Override
  public void stop() {
    Thread stopping = thread;
    thread = null;
    if (stopping == null) {
      return;
    }
    stopping.interrupt();
    try {
      if (!stopping.join(SHUTDOWN)) {
        LOG.warn("The reader of the raw topics did not stop in time");
      }
    } catch (InterruptedException e) {
      LOG.warn("Interrupted while the reader stops", e);
      Thread.currentThread().interrupt();
    }
  }

  @Override
  public boolean isRunning() {
    return thread != null;
  }

  /** One membership in the group; what it holds is lost with it and read again. */
  private final class Session implements ConsumerRebalanceListener {

    private final Consumer<byte[], byte[]> consumer;
    private final Admin admin;
    private final Map<String, DatasetName> datasets = new HashMap<>();
    private final Map<String, String> topicIds = new HashMap<>();
    private final Map<String, List<RawMessage>> held = new HashMap<>();
    private long bytes;
    private long since;

    Session(Consumer<byte[], byte[]> consumer, Admin admin) {
      this.consumer = consumer;
      this.admin = admin;
      archive.datasets().forEach(dataset -> datasets.put(EventTopic.raw(dataset), dataset));
    }

    void run() {
      consumer.subscribe(datasets.keySet(), this);
      while (true) {
        for (ConsumerRecord<byte[], byte[]> message : consumer.poll(POLL)) {
          hold(message);
        }
        if (!held.isEmpty()
            && (bytes >= maxBytes || System.nanoTime() - since >= interval.toNanos())) {
          held.forEach((topic, messages) ->
              archive.archive(
                  dataset(topic), Objects.requireNonNull(topicIds.get(topic)), messages));
          consumer.commitSync();
          forget();
        }
      }
    }

    private DatasetName dataset(String topic) {
      return Objects.requireNonNull(datasets.get(topic));
    }

    private void hold(ConsumerRecord<byte[], byte[]> message) {
      if (held.isEmpty()) {
        since = System.nanoTime();
      }
      held.computeIfAbsent(message.topic(), topic -> new ArrayList<>())
          .add(RawMessages.read(dataset(message.topic()), message));
      bytes += Math.max(0, message.serializedValueSize());
    }

    private void forget() {
      held.clear();
      bytes = 0;
    }

    @Override
    public void onPartitionsRevoked(Collection<TopicPartition> partitions) {
      forget();
    }

    @Override
    public void onPartitionsAssigned(Collection<TopicPartition> partitions) {
      Map<String, Set<Integer>> topics = new HashMap<>();
      consumer
          .assignment()
          .forEach(place ->
              topics
                  .computeIfAbsent(place.topic(), topic -> new HashSet<>())
                  .add(place.partition()));
      topicIds.clear();
      topicIds.putAll(ids(topics.keySet()));
      topics.forEach((topic, places) ->
          archive
              .next(dataset(topic), Objects.requireNonNull(topicIds.get(topic)), places)
              .forEach((place, next) -> consumer.seek(new TopicPartition(topic, place), next)));
      // Nobody reads on from these offsets; they show how far the lake is (PRD-023 FR-003).
      consumer.commitSync();
    }

    private Map<String, String> ids(Set<String> topics) {
      Map<String, String> ids = new HashMap<>();
      try {
        admin
            .describeTopics(topics)
            .allTopicNames()
            .get(30, TimeUnit.SECONDS)
            .forEach((name, topic) -> ids.put(name, topic.topicId().toString()));
      } catch (InterruptedException e) {
        throw new InterruptException(e);
      } catch (ExecutionException | TimeoutException e) {
        throw new KafkaException("The topics cannot be described", e);
      }
      return ids;
    }
  }
}
