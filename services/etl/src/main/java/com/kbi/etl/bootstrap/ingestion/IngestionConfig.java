package com.kbi.etl.bootstrap.ingestion;

import com.kbi.etl.adapter.in.messaging.MqttSubscriber;
import com.kbi.etl.adapter.in.scheduling.TopicPreparer;
import com.kbi.etl.adapter.in.web.controller.EventController;
import com.kbi.etl.adapter.out.client.ApicurioSchemaRegistry;
import com.kbi.etl.adapter.out.client.DnsHostInspector;
import com.kbi.etl.adapter.out.crypto.HmacSignatures;
import com.kbi.etl.adapter.out.json.JacksonEventDocuments;
import com.kbi.etl.adapter.out.limit.BucketRequestRates;
import com.kbi.etl.adapter.out.messaging.KafkaEventLog;
import com.kbi.etl.adapter.out.messaging.KafkaTopicStore;
import com.kbi.etl.adapter.out.metrics.MicrometerEventMetrics;
import com.kbi.etl.adapter.out.persistence.CachedEventSources;
import com.kbi.etl.application.port.out.SecretStore;
import com.kbi.etl.application.port.out.SourceStore;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.application.port.out.TraceContext;
import com.kbi.etl.application.service.SourceEndpoints;
import com.kbi.etl.application.service.events.EventService;
import com.kbi.etl.application.service.events.MessageService;
import com.kbi.etl.application.service.events.TopicService;
import com.kbi.etl.application.service.ports.EventPorts;
import com.kbi.etl.bootstrap.CsrfProtection;
import com.kbi.etl.bootstrap.HttpClients;
import com.kbi.etl.domain.model.AllowedHosts;
import io.github.bucket4j.TimeMeter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.LoggingProducerListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

/** The ingestion of events (PRD-018). Nothing of it exists without its flag. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("etl.features.event-ingestion")
@EnableConfigurationProperties(IngestionProperties.class)
@EnableScheduling
class IngestionConfig {

  /** Shorter than the pause a sender is asked for, so a returned Kafka is used at once. */
  private static final Duration KAFKA_PAUSE = Duration.ofSeconds(4);

  /** Senders have no access token: the use case checks their signature or key instead. */
  @Bean
  @Order(2)
  SecurityFilterChain eventSecurity(HttpSecurity http) throws Exception {
    http.securityMatcher("/v1/events/**")
        .csrf(CsrfProtection::forBearerTokens)
        .sessionManagement(
            sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .logout(AbstractHttpConfigurer::disable)
        .requestCache(RequestCacheConfigurer::disable)
        .authorizeHttpRequests(requests -> requests.anyRequest().permitAll());
    return http.build();
  }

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
  EventController eventController(EventPorts ports, Clock clock) {
    return new EventController(new EventService(ports, clock));
  }

  @Bean
  MqttSubscriber mqttSubscriber(
      EventPorts ports,
      AllowedHosts allowed,
      Clock clock,
      IngestionProperties properties,
      SslBundles bundles) {
    String bundle = properties.sslBundle();
    return new MqttSubscriber(
        new MessageService(ports, new SourceEndpoints(allowed, new DnsHostInspector()), clock),
        bundle == null || bundle.isEmpty()
            ? null
            : bundles.getBundle(bundle).createSslContext().getSocketFactory());
  }

  @Bean
  TopicPreparer topicPreparer(
      TopicContract contract,
      KafkaAdmin admin,
      IngestionProperties properties,
      ObservationRegistry observations) {
    // Settings that were changed in the contract are changed in Kafka as well.
    admin.setModifyTopicConfigs(true);
    return new TopicPreparer(
        new TopicService(
            contract,
            new ApicurioSchemaRegistry(
                HttpClients.restClient(properties.registryUrl(), observations)),
            new KafkaTopicStore(admin, properties.replicas())));
  }
}
