package com.kbi.factory.bootstrap;

import com.kbi.factory.adapter.out.persistence.adapter.CodeStoreAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.CodeUploadStoreAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.MainStoreAdapter;
import com.kbi.factory.adapter.out.persistence.repository.AuditEventRepository;
import com.kbi.factory.adapter.out.persistence.repository.CodeFileRepository;
import com.kbi.factory.adapter.out.persistence.repository.CodeUploadPartRepository;
import com.kbi.factory.adapter.out.persistence.repository.CodeUploadRepository;
import com.kbi.factory.adapter.out.persistence.repository.CodeVersionRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunMainFileRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunMainRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunRedoRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunRepository;
import com.kbi.factory.adapter.out.persistence.repository.SubmissionRequestRepository;
import com.kbi.factory.adapter.out.validation.JsonCodeDocumentReader;
import com.kbi.factory.application.port.out.CodeStore;
import com.kbi.factory.application.port.out.CodeUploadStore;
import com.kbi.factory.application.port.out.ContentDigester;
import com.kbi.factory.application.port.out.MainStore;
import com.kbi.factory.application.port.out.RunStore;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.application.port.out.SubmissionMetrics;
import com.kbi.factory.application.port.out.SubmissionStore;
import com.kbi.factory.application.service.CodeSubmissionService;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.CodePorts;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.bootstrap.properties.FeatureProperties;
import com.kbi.factory.bootstrap.properties.RunProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The code stage (PRD-008). The use case is there with the flag off too, for the uploads it must
 * still discard; only the tool that submits depends on the flag.
 */
@Configuration(proxyBeanMethods = false)
class CodeConfig {

  CodeConfig(FeatureProperties features) {
    // Code needs a scaffolded project, which needs an approved design, and an agent to send it.
    if (features.codeSubmission()
        && !(features.scaffolding() && features.designStages() && features.mcp())) {
      throw new IllegalStateException(
          "factory.features.code-submission needs factory.features.scaffolding,"
              + " design-stages and mcp");
    }
  }

  @Bean
  CodeStoreAdapter codeStore(
      SubmissionRequestRepository requests,
      SubmissionStore submissions,
      CodeVersionRepository versions,
      CodeFileRepository files,
      RunRepository runs,
      RunStore runStore,
      AuditEventRepository events,
      RunRedoRepository redos,
      PlatformTransactionManager transactionManager) {
    return new CodeStoreAdapter(
        requests,
        submissions,
        versions,
        files,
        runs,
        runStore,
        events,
        redos,
        new TransactionTemplate(transactionManager));
  }

  @Bean
  CodeUploadStoreAdapter codeUploadStore(
      CodeUploadRepository uploads,
      CodeUploadPartRepository parts,
      PlatformTransactionManager transactionManager) {
    return new CodeUploadStoreAdapter(uploads, parts, new TransactionTemplate(transactionManager));
  }

  @Bean
  CodePorts codePorts(
      CodeStore code,
      CodeUploadStore uploads,
      ScaffoldStore scaffolds,
      SubmissionStore submissions,
      ContentDigester digester,
      SubmissionMetrics metrics,
      MainStore mainStore) {
    return new CodePorts(
        code,
        uploads,
        new JsonCodeDocumentReader(),
        scaffolds,
        submissions,
        digester,
        metrics,
        mainStore);
  }

  @Bean
  CodeSubmissionService codeSubmissionService(
      RunPorts runs,
      CodePorts ports,
      AccessPorts access,
      AuditPorts audit,
      RunProperties properties,
      FeatureProperties features) {
    return new CodeSubmissionService(
        runs, ports, access, audit, properties.claimTtl(), features.sandbox());
  }

  @Bean
  MainStoreAdapter mainStore(
      RunMainRepository mains,
      RunMainFileRepository files,
      SubmissionRequestRepository requests,
      CodeVersionRepository versions,
      CodeFileRepository codeFiles,
      RunRepository runs,
      RunRedoRepository redos,
      AuditEventRepository events,
      PlatformTransactionManager transactionManager) {
    return new MainStoreAdapter(
        mains,
        files,
        new MainStoreAdapter.Rows(requests, versions, codeFiles, runs, redos, events),
        new TransactionTemplate(transactionManager));
  }
}
