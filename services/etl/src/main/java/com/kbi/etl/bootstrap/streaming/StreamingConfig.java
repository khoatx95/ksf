package com.kbi.etl.bootstrap.streaming;

import com.kbi.etl.adapter.in.streaming.StreamRunner;
import com.kbi.etl.adapter.in.streaming.StreamSettings;
import com.kbi.etl.adapter.in.web.controller.DeadLetterController;
import com.kbi.etl.adapter.out.json.JacksonEventFormats;
import com.kbi.etl.adapter.out.messaging.KafkaDeadLetters;
import com.kbi.etl.adapter.out.metrics.MicrometerStreamMetrics;
import com.kbi.etl.adapter.out.persistence.AuditRows;
import com.kbi.etl.adapter.out.persistence.ReplayStoreAdapter;
import com.kbi.etl.application.port.in.PrepareTopicsUseCase;
import com.kbi.etl.application.port.out.RecordChecks;
import com.kbi.etl.application.port.out.SourceStore;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.application.service.events.DeadLetterService;
import com.kbi.etl.application.service.events.EventCleaner;
import com.kbi.etl.application.service.events.SchemaVersions;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.application.service.ports.DeadLetterPorts;
import com.kbi.etl.application.service.ports.EventPorts;
import com.kbi.etl.application.service.ports.StreamPorts;
import com.kbi.etl.bootstrap.ingestion.IngestionProperties;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.transaction.support.TransactionTemplate;

/** The stream processor and its dead letters (PRD-019). Nothing of it exists without its flag. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("etl.features.stream-processing")
@EnableConfigurationProperties(StreamingProperties.class)
class StreamingConfig {

  @Bean
  EventCleaner eventCleaner(
      TopicContract contract,
      RecordChecks checks,
      SchemaVersions versions,
      MeterRegistry registry,
      Clock clock) {
    return new EventCleaner(
        new StreamPorts(
            contract, checks, new JacksonEventFormats(), new MicrometerStreamMetrics(registry)),
        versions,
        clock);
  }

  @Bean
  StreamRunner streamRunner(
      EventCleaner cleaner,
      PrepareTopicsUseCase topics,
      ConsumerFactory<?, ?> kafka,
      StreamingProperties properties,
      IngestionProperties ingestion) {
    return new StreamRunner(
        cleaner,
        topics,
        new StreamSettings(
            connection(kafka),
            properties.stateDirectory(),
            properties.threads(),
            ingestion.replicas()));
  }

  /** How to reach the brokers; the rest of the consumer's settings is not for the processor. */
  private static Map<String, Object> connection(ConsumerFactory<?, ?> kafka) {
    Map<String, Object> settings = new HashMap<>(kafka.getConfigurationProperties());
    settings
        .keySet()
        .removeIf(name ->
            !name.equals(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG)
                && !name.startsWith("security.")
                && !name.startsWith("ssl.")
                && !name.startsWith("sasl."));
    return settings;
  }

  @Bean
  DeadLetterController deadLetterController(
      TopicContract contract,
      ConsumerFactory<?, ?> kafka,
      JdbcClient jdbc,
      TransactionTemplate transactions,
      AuditRows rows,
      SourceStore sources,
      EventPorts events,
      AuditPorts audit) {
    Map<String, Object> reading = new HashMap<>(kafka.getConfigurationProperties());
    reading.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG, "read_committed");
    reading.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
    // A request waits no longer than this for each answer of Kafka.
    reading.put(ConsumerConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, 5000);
    reading.put(ConsumerConfig.REQUEST_TIMEOUT_MS_CONFIG, 4000);
    DeadLetterService service =
        new DeadLetterService(
            new DeadLetterPorts(
                contract,
                new KafkaDeadLetters(
                    new DefaultKafkaConsumerFactory<>(
                        reading, new StringDeserializer(), new ByteArrayDeserializer())),
                new ReplayStoreAdapter(jdbc, transactions, rows),
                sources),
            events,
            audit);
    return new DeadLetterController(service, service);
  }
}
