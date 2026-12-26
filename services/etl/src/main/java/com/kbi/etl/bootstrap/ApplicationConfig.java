package com.kbi.etl.bootstrap;

import com.kbi.etl.adapter.out.logging.AuditLogJournal;
import com.kbi.etl.adapter.out.persistence.AuditRows;
import com.kbi.etl.adapter.out.persistence.AuditStoreAdapter;
import com.kbi.etl.adapter.out.tracing.MicrometerTraceContext;
import com.kbi.etl.application.port.out.AuditJournal;
import com.kbi.etl.application.port.out.AuditStore;
import com.kbi.etl.application.port.out.TraceContext;
import com.kbi.etl.application.service.AuditService;
import com.kbi.etl.application.service.ports.AuditPorts;
import io.micrometer.tracing.Tracer;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** What every module of the service shares: the clock and the audit trail. */
@Configuration(proxyBeanMethods = false)
class ApplicationConfig {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  AuditPorts auditPorts(AuditStore store, AuditJournal journal, TraceContext traces, Clock clock) {
    return new AuditPorts(store, journal, traces, clock);
  }

  @Bean
  AuditService auditService(AuditPorts ports) {
    return new AuditService(ports);
  }

  @Bean
  AuditLogJournal auditJournal() {
    return new AuditLogJournal();
  }

  @Bean
  MicrometerTraceContext traceContext(Tracer tracer) {
    return new MicrometerTraceContext(tracer);
  }

  @Bean
  AuditRows auditRows(JdbcClient jdbc) {
    return new AuditRows(jdbc);
  }

  @Bean
  AuditStoreAdapter auditStore(JdbcClient jdbc, AuditRows rows) {
    return new AuditStoreAdapter(jdbc, rows);
  }

  @Bean
  TransactionTemplate transactions(PlatformTransactionManager transactionManager) {
    return new TransactionTemplate(transactionManager);
  }
}
