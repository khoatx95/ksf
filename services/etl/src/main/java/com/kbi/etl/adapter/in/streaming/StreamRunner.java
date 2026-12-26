package com.kbi.etl.adapter.in.streaming;

import com.kbi.etl.application.port.in.CleanEventUseCase;
import com.kbi.etl.application.port.in.PrepareTopicsUseCase;
import java.time.Duration;
import java.util.Properties;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.streams.CloseOptions;
import org.apache.kafka.streams.KafkaStreams;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.errors.StreamsUncaughtExceptionHandler.StreamThreadExceptionResponse;
import org.jspecify.annotations.Nullable;
import org.rocksdb.RocksDB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Runs the processor. Each event, the ID that it leaves behind and its result become visible
 * together or not at all (PRD-019 FR-006).
 */
public class StreamRunner implements AutoCloseable {

  private static final Logger LOG = LoggerFactory.getLogger(StreamRunner.class);
  private static final Duration STOPPING = Duration.ofSeconds(15);

  private final CleanEventUseCase cleaner;
  private final PrepareTopicsUseCase topics;
  private final StreamSettings settings;
  private @Nullable KafkaStreams streams;

  /** Runs once the topics are there. */
  public StreamRunner(
      CleanEventUseCase cleaner, PrepareTopicsUseCase topics, StreamSettings settings) {
    this.cleaner = cleaner;
    this.topics = topics;
    this.settings = settings;
    // Fails the start if it cannot. Later, the first event that needs the state would wait for
    // ever.
    RocksDB.loadLibrary();
  }

  /** Starts the processor, and starts it anew after a failure that it could not handle. */
  @Scheduled(fixedDelayString = "${etl.streaming.check-interval}")
  public synchronized void check() {
    KafkaStreams current = streams;
    if (current != null && !current.state().hasCompletedShutdown()) {
      return;
    }
    if (!topics.isReady()) {
      return;
    }
    KafkaStreams started = new KafkaStreams(EventTopology.of(cleaner), properties());
    started.setUncaughtExceptionHandler(failure -> {
      LOG.error("The stream processor stops and is started anew", failure);
      return StreamThreadExceptionResponse.SHUTDOWN_CLIENT;
    });
    started.start();
    streams = started;
  }

  /** Whether events are processed, or will be once partitions are assigned. */
  public synchronized boolean isRunning() {
    KafkaStreams current = streams;
    return current != null && current.state().isRunningOrRebalancing();
  }

  private Properties properties() {
    Properties all = new Properties();
    all.putAll(settings.client());
    all.put(StreamsConfig.APPLICATION_ID_CONFIG, "etl-stream");
    all.put(StreamsConfig.PROCESSING_GUARANTEE_CONFIG, StreamsConfig.EXACTLY_ONCE_V2);
    all.put(StreamsConfig.STATE_DIR_CONFIG, settings.stateDirectory());
    all.put(StreamsConfig.NUM_STREAM_THREADS_CONFIG, settings.threads());
    all.put(StreamsConfig.REPLICATION_FACTOR_CONFIG, settings.replicas());
    all.put(StreamsConfig.ROCKSDB_CONFIG_SETTER_CLASS_CONFIG, StreamMemory.class);
    all.put(StreamsConfig.consumerPrefix(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG), "earliest");
    // Another instance takes the partitions of a lost one over after this time (NFR-003).
    all.put(StreamsConfig.consumerPrefix(ConsumerConfig.SESSION_TIMEOUT_MS_CONFIG), 20_000);
    // A dead letter is as large as a raw message and has more headers.
    all.put(StreamsConfig.producerPrefix(ProducerConfig.MAX_REQUEST_SIZE_CONFIG), 3 * 1024 * 1024);
    return all;
  }

  /** Leaves the group, so that the next instance need not wait for this one. */
  @Override
  public synchronized void close() {
    KafkaStreams current = streams;
    if (current != null) {
      current.close(
          CloseOptions.timeout(STOPPING)
              .withGroupMembershipOperation(CloseOptions.GroupMembershipOperation.LEAVE_GROUP));
      streams = null;
    }
  }
}
