package com.kbi.etl.bootstrap.extraction;

import com.kbi.etl.adapter.out.client.DnsHostInspector;
import com.kbi.etl.adapter.out.client.HttpRecordSource;
import com.kbi.etl.adapter.out.json.JacksonExtractionDocuments;
import com.kbi.etl.adapter.out.metrics.MicrometerExtractionMetrics;
import com.kbi.etl.application.port.out.LakeStore;
import com.kbi.etl.application.port.out.RecordChecks;
import com.kbi.etl.application.port.out.RecordSource;
import com.kbi.etl.application.port.out.SchemaStore;
import com.kbi.etl.application.port.out.SecretStore;
import com.kbi.etl.application.port.out.SourceStore;
import com.kbi.etl.application.service.SourceEndpoints;
import com.kbi.etl.application.service.extraction.ExtractionRunner;
import com.kbi.etl.application.service.ports.ExtractionPorts;
import com.kbi.etl.bootstrap.HttpClients;
import com.kbi.etl.domain.model.AllowedHosts;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** The batch extractor of PRD-017, which works on the jobs of REST and GraphQL sources. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("etl.features.batch-extraction")
@EnableConfigurationProperties(ExtractionProperties.class)
class ExtractionConfig {

  @Bean
  HttpRecordSource recordSource(
      ExtractionProperties properties,
      SslBundles bundles,
      SecretStore secrets,
      Clock clock,
      ObservationRegistry observations) {
    String bundle = properties.sslBundle();
    return new HttpRecordSource(
        HttpClients.sourceClient(
            bundle == null || bundle.isEmpty() ? null : bundles.getBundle(bundle), observations),
        secrets,
        clock,
        properties.retryDelay());
  }

  @Bean
  ExtractionRunner extractionRunner(
      ExtractionPorts ports, AllowedHosts allowed, Clock clock, ExtractionProperties properties) {
    return new ExtractionRunner(
        ports,
        new SourceEndpoints(allowed, new DnsHostInspector()),
        clock,
        new ExtractionRunner.Limits(
            properties.parallelPartitions(), Math.toIntExact(properties.chunkSize().toBytes())));
  }

  @Bean
  ExtractionPorts extractionPorts(
      SourceStore sources,
      SchemaStore schemas,
      RecordSource records,
      RecordChecks checks,
      LakeStore lake,
      JsonMapper json,
      MeterRegistry registry) {
    return new ExtractionPorts(
        sources,
        schemas,
        records,
        checks,
        lake,
        new JacksonExtractionDocuments(json),
        new MicrometerExtractionMetrics(registry));
  }
}
