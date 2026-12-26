package com.kbi.etl.bootstrap.ingestion;

import com.kbi.etl.adapter.in.scheduling.TopicPreparer;
import com.kbi.etl.adapter.out.client.ApicurioSchemaRegistry;
import com.kbi.etl.adapter.out.crypto.HmacSignatures;
import com.kbi.etl.adapter.out.json.JacksonEventDocuments;
import com.kbi.etl.adapter.out.limit.BucketRequestRates;
import com.kbi.etl.adapter.out.messaging.KafkaEventLog;
import com.kbi.etl.adapter.out.messaging.KafkaTopicStore;
import com.kbi.etl.adapter.out.metrics.MicrometerEventMetrics;
import com.kbi.etl.adapter.out.persistence.CachedEventSources;
import com.kbi.etl.application.port.in.PrepareTopicsUseCase;
import com.kbi.etl.application.port.out.SecretStore;
import com.kbi.etl.application.port.out.SourceStore;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.application.port.out.TraceContext;
import com.kbi.etl.application.service.events.SchemaVersions;
import com.kbi.etl.application.service.events.TopicService;
import com.kbi.etl.application.service.ports.EventPorts;
import com.kbi.etl.bootstrap.HttpClients;
import io.github.bucket4j.TimeMeter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.LoggingProducerListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import tools.jackson.databind.json.JsonMapper;

/**
 * What the ingestion, the capture and the processing of events share: Kafka and the topics of the
 * contract.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression(
    "${etl.features.event-ingestion:false} or ${etl.features.stream-processing:false}"
        + " or ${etl.features.change-capture:false}")
@EnableConfigurationProperties(IngestionProperties.class)
@EnableScheduling
class EventConfig {

  /** Shorter than the pause a sender is asked for, so a returned Kafka is used at once. */
  private static final Duration KAFKA_PAUSE = Duration.ofSeconds(4);

  /** The listener of Spring's default would write keys and events to the log. */
  @Bean
  LoggingProducerListener<Object, Object> producerListener() {
    LoggingProducerListener<Object, Object> listener = new LoggingProducerListener<>();
    listener.setIncludeContents(false);
    return listener;
  }

  @Bean
  EventPorts eventPorts(
      SourceStore sources,
      SecretStore secrets,
      JsonMapper json,
      KafkaTemplate<String, String> kafka,
      MeterRegistry registry,
      TraceContext traces) {
    return new EventPorts(
        new CachedEventSources(sources),
        secrets,
        new HmacSignatures(),
        new JacksonEventDocuments(json),
        new BucketRequestRates(TimeMeter.SYSTEM_NANOTIME),
        new KafkaEventLog(kafka, HttpClients.breaker("kafka", KAFKA_PAUSE)),
        new MicrometerEventMetrics(registry),
        traces);
  }

  @Bean
  SchemaVersions schemaVersions() {
    return new SchemaVersions();
  }

  @Bean
  TopicService topicService(
      TopicContract contract,
      KafkaAdmin admin,
      IngestionProperties properties,
      SchemaVersions versions,
      ObservationRegistry observations) {
    // Settings that were changed in the contract are changed in Kafka as well.
    admin.setModifyTopicConfigs(true);
    return new TopicService(
        contract,
        new ApicurioSchemaRegistry(HttpClients.restClient(properties.registryUrl(), observations)),
        new KafkaTopicStore(admin, properties.replicas()),
        versions);
  }

  @Bean
  TopicPreparer topicPreparer(PrepareTopicsUseCase topics) {
    return new TopicPreparer(topics);
  }
}
