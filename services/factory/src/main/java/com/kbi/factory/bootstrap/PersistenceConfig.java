package com.kbi.factory.bootstrap;

import com.kbi.factory.adapter.out.persistence.adapter.ArtifactStoreAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.AuditStoreAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.ClaimStoreAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.InputStoreAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.JobStoreAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.ProjectStoreAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.RunStoreAdapter;
import com.kbi.factory.adapter.out.persistence.repository.ArtifactRepository;
import com.kbi.factory.adapter.out.persistence.repository.AuditEventRepository;
import com.kbi.factory.adapter.out.persistence.repository.InputVersionRepository;
import com.kbi.factory.adapter.out.persistence.repository.ProjectMemberRepository;
import com.kbi.factory.adapter.out.persistence.repository.ProjectRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunClaimRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunJobRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunStepRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunTransitionRepository;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
@EntityScan("com.kbi.factory.adapter.out.persistence.entity")
@EnableJpaRepositories("com.kbi.factory.adapter.out.persistence.repository")
class PersistenceConfig {

  @Bean
  ProjectStoreAdapter projectStore(
      ProjectRepository projects,
      ProjectMemberRepository members,
      AuditEventRepository events,
      PlatformTransactionManager transactionManager) {
    return new ProjectStoreAdapter(
        projects, members, events, new TransactionTemplate(transactionManager));
  }

  @Bean
  InputStoreAdapter inputStore(
      InputVersionRepository versions,
      AuditEventRepository events,
      PlatformTransactionManager transactionManager) {
    return new InputStoreAdapter(versions, events, new TransactionTemplate(transactionManager));
  }

  @Bean
  ArtifactStoreAdapter artifactStore(
      ArtifactRepository artifacts,
      AuditEventRepository events,
      PlatformTransactionManager transactionManager) {
    return new ArtifactStoreAdapter(artifacts, events, new TransactionTemplate(transactionManager));
  }

  @Bean
  RunStoreAdapter runStore(
      RunRepository runs,
      RunTransitionRepository transitions,
      RunJobRepository jobs,
      RunStepRepository steps,
      RunClaimRepository claims,
      AuditEventRepository events,
      PlatformTransactionManager transactionManager) {
    return new RunStoreAdapter(
        runs,
        transitions,
        jobs,
        steps,
        claims,
        events,
        new TransactionTemplate(transactionManager));
  }

  @Bean
  JobStoreAdapter jobStore(
      RunJobRepository jobs,
      RunStepRepository steps,
      PlatformTransactionManager transactionManager) {
    return new JobStoreAdapter(jobs, steps, new TransactionTemplate(transactionManager));
  }

  @Bean
  ClaimStoreAdapter claimStore(
      RunClaimRepository claims, PlatformTransactionManager transactionManager) {
    return new ClaimStoreAdapter(claims, new TransactionTemplate(transactionManager));
  }

  @Bean
  AuditStoreAdapter auditStore(
      AuditEventRepository events, PlatformTransactionManager transactionManager) {
    return new AuditStoreAdapter(events, new TransactionTemplate(transactionManager));
  }
}
