package com.kbi.factory.bootstrap;

import com.kbi.factory.adapter.out.logging.AuditLogJournal;
import com.kbi.factory.adapter.out.metrics.MicrometerProjectMetrics;
import com.kbi.factory.adapter.out.metrics.MicrometerRunMetrics;
import com.kbi.factory.adapter.out.metrics.MicrometerScaffoldMetrics;
import com.kbi.factory.adapter.out.metrics.MicrometerStorageMetrics;
import com.kbi.factory.adapter.out.metrics.MicrometerSubmissionMetrics;
import com.kbi.factory.adapter.out.tracing.MicrometerTraceContext;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Tracer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ObservabilityConfig {

  @Bean
  AuditLogJournal auditJournal() {
    return new AuditLogJournal();
  }

  @Bean
  MicrometerTraceContext traceContext(Tracer tracer) {
    return new MicrometerTraceContext(tracer);
  }

  @Bean
  MicrometerProjectMetrics projectMetrics(MeterRegistry registry) {
    return new MicrometerProjectMetrics(registry);
  }

  @Bean
  MicrometerStorageMetrics storageMetrics(MeterRegistry registry) {
    return new MicrometerStorageMetrics(registry);
  }

  @Bean
  MicrometerRunMetrics runMetrics(MeterRegistry registry) {
    return new MicrometerRunMetrics(registry);
  }

  @Bean
  MicrometerScaffoldMetrics scaffoldMetrics(MeterRegistry registry) {
    return new MicrometerScaffoldMetrics(registry);
  }

  @Bean
  MicrometerSubmissionMetrics submissionMetrics(MeterRegistry registry) {
    return new MicrometerSubmissionMetrics(registry);
  }
}
