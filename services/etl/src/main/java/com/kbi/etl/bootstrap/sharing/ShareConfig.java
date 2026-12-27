package com.kbi.etl.bootstrap.sharing;

import com.kbi.etl.adapter.in.scheduling.ShareScheduler;
import com.kbi.etl.adapter.in.web.controller.ShareController;
import com.kbi.etl.adapter.out.client.KeycloakRecipients;
import com.kbi.etl.adapter.out.contract.YamlPublishedCatalog;
import com.kbi.etl.adapter.out.contract.YamlShares;
import com.kbi.etl.adapter.out.metrics.MicrometerShareMetrics;
import com.kbi.etl.adapter.out.persistence.AccessLogAdapter;
import com.kbi.etl.adapter.out.persistence.AuditRows;
import com.kbi.etl.adapter.out.persistence.ShareStoreAdapter;
import com.kbi.etl.application.model.result.PublishedDataset;
import com.kbi.etl.application.port.in.ApplySharesUseCase;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.application.service.ports.SharePorts;
import com.kbi.etl.application.service.sharing.ShareApplier;
import com.kbi.etl.application.service.sharing.ShareRules;
import com.kbi.etl.application.service.sharing.ShareService;
import com.kbi.etl.bootstrap.HttpClients;
import com.kbi.etl.domain.model.Share;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.support.TransactionOperations;
import tools.jackson.databind.json.JsonMapper;

/**
 * The shares (PRD-026), present wherever {@code etl.sharing.keycloak} is set. With the feature off
 * they still run, and end every share.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty("etl.sharing.keycloak.admin-uri")
@EnableConfigurationProperties(SharingProperties.class)
@EnableScheduling
class ShareConfig {

  /** Short, so that a revocation soon after an outage is not refused. */
  private static final Duration PAUSE = Duration.ofSeconds(4);

  @Bean
  SharePorts sharePorts(
      SharingProperties properties,
      JdbcClient jdbc,
      TransactionOperations transactions,
      AuditRows audit,
      MeterRegistry registry,
      ObservationRegistry observations) {
    SharingProperties.Keycloak realm = Objects.requireNonNull(properties.keycloak());
    return new SharePorts(
        new ShareStoreAdapter(jdbc, transactions, audit),
        new KeycloakRecipients(
            HttpClients.restClient(realm.adminUri(), observations),
            HttpClients.breaker("sharing", PAUSE),
            new KeycloakRecipients.Realm(
                realm.tokenUri().toString(),
                realm.adminUri().toString(),
                realm.clientId(),
                realm.clientSecret())),
        new AccessLogAdapter(jdbc),
        new MicrometerShareMetrics(registry));
  }

  @Bean
  ApplySharesUseCase applyShares(
      SharePorts ports,
      AuditPorts audit,
      JsonMapper json,
      @Value("${etl.sharing.files}") Resource[] files,
      @Value("${etl.features.dashboards-and-sharing}") boolean isOn) {
    List<Share> shares = isOn ? new YamlShares(List.of(files), json).shares() : List.of();
    List<PublishedDataset> published =
        new YamlPublishedCatalog(new ClassPathResource("datasets.yaml"), json).datasets();
    shares.forEach(share -> ShareRules.check(share, published));
    return new ShareApplier(shares, ports, audit);
  }

  @Bean
  ShareScheduler shareScheduler(ApplySharesUseCase shares) {
    return new ShareScheduler(shares);
  }

  @Bean
  @ConditionalOnBooleanProperty("etl.features.dashboards-and-sharing")
  ShareController shareController(
      SharePorts ports, AuditPorts audit, ApplySharesUseCase applier, Clock clock) {
    return new ShareController(new ShareService(ports, audit, applier), clock);
  }
}
