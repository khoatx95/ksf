package com.kbi.factory.bootstrap.webhooks;

import com.kbi.factory.adapter.in.scheduling.PublicationCheckScheduler;
import com.kbi.factory.adapter.in.web.controller.RunResultController;
import com.kbi.factory.adapter.out.client.GitHubApi;
import com.kbi.factory.adapter.out.client.GitHubChecks;
import com.kbi.factory.adapter.out.persistence.adapter.CheckFailureStoreAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.PublicationWatchAdapter;
import com.kbi.factory.adapter.out.persistence.repository.AuditEventRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunCheckFailureRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunPublicationRepository;
import com.kbi.factory.application.port.in.CheckPublicationsUseCase;
import com.kbi.factory.application.port.in.RecordResultUseCase;
import com.kbi.factory.application.port.out.CheckFailureStore;
import com.kbi.factory.application.port.out.CiHost;
import com.kbi.factory.application.port.out.GitHost;
import com.kbi.factory.application.port.out.PublicationStore;
import com.kbi.factory.application.port.out.PublicationWatch;
import com.kbi.factory.application.port.out.PullRequestHost;
import com.kbi.factory.application.port.out.RunStore;
import com.kbi.factory.application.service.PublicationCheckService;
import com.kbi.factory.application.service.ResultService;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.TrackingPorts;
import com.kbi.factory.application.service.ports.TrackingSettings;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The looks at pull requests and the reports of results (PRD-013): what follows a published run.
 * Nothing of it exists without the flag.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("factory.features.webhooks")
class TrackingConfig {

  @Bean
  CiHost ciHost(GitHubApi github) {
    return new GitHubChecks(github);
  }

  @Bean
  CheckFailureStore checkFailureStore(
      RunCheckFailureRepository failures,
      AuditEventRepository events,
      PlatformTransactionManager transactionManager) {
    return new CheckFailureStoreAdapter(
        failures, events, new TransactionTemplate(transactionManager));
  }

  @Bean
  PublicationWatch publicationWatch(
      RunPublicationRepository publications,
      AuditEventRepository events,
      PlatformTransactionManager transactionManager) {
    return new PublicationWatchAdapter(
        publications, events, new TransactionTemplate(transactionManager));
  }

  @Bean
  TrackingPorts trackingPorts(
      RunStore runs,
      PublicationWatch watch,
      CheckFailureStore failures,
      PullRequestHost pulls,
      GitHost git,
      CiHost ci) {
    return new TrackingPorts(runs, watch, failures, pulls, git, ci);
  }

  @Bean
  CheckPublicationsUseCase checkPublications(
      TrackingPorts ports, AuditPorts audit, WebhookProperties properties) {
    return new PublicationCheckService(
        ports, audit, new TrackingSettings(properties.staleAfter(), properties.batch()));
  }

  @Bean
  PublicationCheckScheduler publicationCheckScheduler(CheckPublicationsUseCase publications) {
    return new PublicationCheckScheduler(publications);
  }

  @Bean
  RecordResultUseCase recordResult(
      TrackingPorts ports, PublicationStore publications, AccessPorts access, AuditPorts audit) {
    return new ResultService(ports, publications, access, audit);
  }

  @Bean
  RunResultController runResultController(RecordResultUseCase results) {
    return new RunResultController(results);
  }
}
