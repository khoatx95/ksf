package com.kbi.etl.bootstrap.capture;

import com.kbi.etl.adapter.in.scheduling.CaptureSupervisor;
import com.kbi.etl.adapter.out.client.DnsHostInspector;
import com.kbi.etl.adapter.out.connect.KafkaConnectors;
import com.kbi.etl.adapter.out.contract.YamlCaptures;
import com.kbi.etl.adapter.out.metrics.MicrometerCaptureMetrics;
import com.kbi.etl.adapter.out.persistence.PostgresSourceDatabase;
import com.kbi.etl.application.port.in.PrepareTopicsUseCase;
import com.kbi.etl.application.port.out.SecretStore;
import com.kbi.etl.application.port.out.SourceStore;
import com.kbi.etl.application.service.SourceEndpoints;
import com.kbi.etl.application.service.capture.CaptureService;
import com.kbi.etl.application.service.ports.CapturePorts;
import com.kbi.etl.bootstrap.HttpClients;
import com.kbi.etl.domain.model.AllowedHosts;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.scheduling.annotation.EnableScheduling;
import tools.jackson.databind.json.JsonMapper;

/**
 * The supervisor of the connectors, wherever Kafka Connect is configured. It exists without the
 * flag as well, because it is what stops the connectors then.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty("etl.change-capture.connect-url")
@EnableConfigurationProperties(CaptureProperties.class)
@EnableScheduling
class CaptureConfig {

  @Bean
  CapturePorts capturePorts(
      SourceStore sources,
      SecretStore secrets,
      JsonMapper json,
      MeterRegistry registry,
      ObservationRegistry observations,
      CaptureProperties properties,
      @Value("classpath:captures/*.yaml") Resource[] captures) {
    String authorities = properties.caFile();
    return new CapturePorts(
        sources,
        secrets,
        new YamlCaptures(List.of(captures), json),
        new KafkaConnectors(HttpClients.restClient(properties.connectUrl(), observations)),
        new PostgresSourceDatabase(
            authorities == null || authorities.isEmpty() ? null : authorities),
        new MicrometerCaptureMetrics(registry));
  }

  @Bean
  CaptureSupervisor captureSupervisor(
      CapturePorts ports,
      AllowedHosts allowed,
      ObjectProvider<PrepareTopicsUseCase> topics,
      @Value("${etl.features.change-capture}") boolean isEnabled) {
    return new CaptureSupervisor(
        new CaptureService(ports, new SourceEndpoints(allowed, new DnsHostInspector()), isEnabled),
        () -> topics.stream().allMatch(PrepareTopicsUseCase::isReady));
  }
}
