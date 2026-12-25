package com.kbi.factory.bootstrap;

import com.kbi.factory.adapter.out.validation.SchemaSubmissionChecker;
import com.kbi.factory.application.port.out.ContentDigester;
import com.kbi.factory.application.port.out.MainStore;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.application.port.out.SubmissionChecker;
import com.kbi.factory.application.port.out.SubmissionMetrics;
import com.kbi.factory.application.port.out.SubmissionReader;
import com.kbi.factory.application.port.out.SubmissionStore;
import com.kbi.factory.application.service.DesignSubmissionService;
import com.kbi.factory.application.service.SpecSubmissionService;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.application.service.ports.SubmissionPorts;
import com.kbi.factory.bootstrap.properties.FeatureProperties;
import com.kbi.factory.bootstrap.properties.SubmissionProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The use cases of specs and designs (PRD-005). Their beans exist only with the flag on: without it
 * nothing loads a meta-schema or the parser.
 */
@Configuration(proxyBeanMethods = false)
class SubmissionConfig {

  SubmissionConfig(FeatureProperties features) {
    if (features.designStages() && !features.mcp()) {
      throw new IllegalStateException("factory.features.design-stages needs factory.features.mcp");
    }
  }

  @Bean
  @ConditionalOnBooleanProperty("factory.features.design-stages")
  SubmissionChecker submissionChecker() {
    return new SchemaSubmissionChecker();
  }

  @Bean
  @ConditionalOnBooleanProperty("factory.features.design-stages")
  SubmissionPorts submissionPorts(
      SubmissionStore store,
      SubmissionReader versions,
      SubmissionChecker checker,
      ContentDigester digester,
      SubmissionMetrics metrics,
      ScaffoldStore scaffolds,
      MainStore mainStore) {
    return new SubmissionPorts(store, versions, checker, digester, metrics, scaffolds, mainStore);
  }

  @Bean
  @ConditionalOnBooleanProperty("factory.features.design-stages")
  SpecSubmissionService specSubmissionService(
      RunPorts runs,
      SubmissionPorts ports,
      AccessPorts access,
      AuditPorts audit,
      SubmissionProperties limits) {
    return new SpecSubmissionService(runs, ports, access, audit, limits.maxBytes());
  }

  @Bean
  @ConditionalOnBooleanProperty("factory.features.design-stages")
  DesignSubmissionService designSubmissionService(
      RunPorts runs,
      SubmissionPorts ports,
      AccessPorts access,
      AuditPorts audit,
      SubmissionProperties limits) {
    return new DesignSubmissionService(runs, ports, access, audit, limits.maxBytes());
  }
}
