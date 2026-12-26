package com.kbi.etl.bootstrap;

import com.kbi.etl.adapter.in.web.controller.AuditController;
import com.kbi.etl.adapter.in.web.controller.SchemaController;
import com.kbi.etl.adapter.in.web.controller.SourceController;
import com.kbi.etl.adapter.out.calendar.CronCalendar;
import com.kbi.etl.adapter.out.client.DnsHostInspector;
import com.kbi.etl.adapter.out.client.VaultSecretStore;
import com.kbi.etl.adapter.out.metrics.MicrometerSourceMetrics;
import com.kbi.etl.adapter.out.persistence.AuditRows;
import com.kbi.etl.adapter.out.persistence.SchemaStoreAdapter;
import com.kbi.etl.adapter.out.persistence.SourceStoreAdapter;
import com.kbi.etl.adapter.out.validation.JsonSchemaChecks;
import com.kbi.etl.application.port.in.ListAuditEventsUseCase;
import com.kbi.etl.application.port.out.RecordChecks;
import com.kbi.etl.application.port.out.SchemaStore;
import com.kbi.etl.application.port.out.SecretStore;
import com.kbi.etl.application.port.out.SourceStore;
import com.kbi.etl.application.port.out.TopicContract;
import com.kbi.etl.application.service.SchemaService;
import com.kbi.etl.application.service.SourceService;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.application.service.ports.SourcePorts;
import com.kbi.etl.bootstrap.properties.SourceProperties;
import com.kbi.etl.bootstrap.properties.VaultProperties;
import com.kbi.etl.domain.model.AllowedHosts;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** The source registry and the credentials it refers to, which later modules read as well. */
@Configuration(proxyBeanMethods = false)
class SourceConfig {

  @Bean
  SourceStoreAdapter sourceStore(
      JdbcClient jdbc, TransactionTemplate transactions, AuditRows audit, JsonMapper json) {
    return new SourceStoreAdapter(jdbc, transactions, audit, json);
  }

  @Bean
  VaultSecretStore secretStore(
      VaultProperties vault, Clock clock, ObservationRegistry observations) {
    return new VaultSecretStore(
        HttpClients.restClient(vault.url(), observations),
        HttpClients.breaker("vault"),
        new VaultSecretStore.Access(
            vault.mount(), vault.roleId(), vault.secretId(), vault.refreshAfter()),
        clock);
  }

  @Bean
  SourcePorts sourcePorts(SourceStore sources, SecretStore secrets, MeterRegistry registry) {
    return new SourcePorts(
        sources,
        secrets,
        new DnsHostInspector(),
        new CronCalendar(),
        new MicrometerSourceMetrics(registry));
  }

  @Bean
  SchemaStoreAdapter schemaStore(
      JdbcClient jdbc, TransactionTemplate transactions, AuditRows audit) {
    return new SchemaStoreAdapter(jdbc, transactions, audit);
  }

  @Bean
  JsonSchemaChecks recordChecks() {
    return new JsonSchemaChecks();
  }

  @Bean
  @ConditionalOnBooleanProperty("etl.features.source-registry")
  SchemaController schemaController(
      SourceStore sources,
      SchemaStore schemas,
      RecordChecks checks,
      AuditPorts audit,
      JsonMapper json) {
    SchemaService service = new SchemaService(sources, schemas, checks, audit);
    return new SchemaController(service, service, json);
  }

  @Bean
  AllowedHosts allowedHosts(SourceProperties sources) {
    return new AllowedHosts(sources.allowedHosts());
  }

  @Bean
  SourceService sourceService(
      SourcePorts ports, AllowedHosts allowed, TopicContract topics, AuditPorts audit) {
    return new SourceService(ports, allowed, topics, audit);
  }

  @Bean
  @ConditionalOnBooleanProperty("etl.features.source-registry")
  SourceController sourceController(SourceService service) {
    return new SourceController(service, service, service, service, service);
  }

  @Bean
  @ConditionalOnBooleanProperty("etl.features.source-registry")
  AuditController auditController(ListAuditEventsUseCase events) {
    return new AuditController(events);
  }
}
