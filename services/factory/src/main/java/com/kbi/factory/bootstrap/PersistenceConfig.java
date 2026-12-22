package com.kbi.factory.bootstrap;

import com.kbi.factory.adapter.out.persistence.adapter.ArtifactStoreAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.InputStoreAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.ProjectStoreAdapter;
import com.kbi.factory.adapter.out.persistence.repository.ArtifactRepository;
import com.kbi.factory.adapter.out.persistence.repository.AuditEventRepository;
import com.kbi.factory.adapter.out.persistence.repository.InputVersionRepository;
import com.kbi.factory.adapter.out.persistence.repository.ProjectMemberRepository;
import com.kbi.factory.adapter.out.persistence.repository.ProjectRepository;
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
}
