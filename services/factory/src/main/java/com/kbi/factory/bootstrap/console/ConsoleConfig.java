package com.kbi.factory.bootstrap.console;

import com.kbi.factory.adapter.in.scheduling.ChallengePurgeScheduler;
import com.kbi.factory.adapter.out.metrics.MicrometerDecisionMetrics;
import com.kbi.factory.adapter.out.validation.OpenApiContractComparer;
import com.kbi.factory.adapter.out.webauthn.WebAuthnPasskeyVerifier;
import com.kbi.factory.application.port.in.PurgeExpiredChallengesUseCase;
import com.kbi.factory.application.port.out.ContentDigester;
import com.kbi.factory.application.port.out.ContractComparer;
import com.kbi.factory.application.port.out.DecisionMetrics;
import com.kbi.factory.application.port.out.DecisionStore;
import com.kbi.factory.application.port.out.MainStore;
import com.kbi.factory.application.port.out.PasskeyStore;
import com.kbi.factory.application.port.out.PasskeyVerifier;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.application.port.out.SubmissionChecker;
import com.kbi.factory.application.port.out.SubmissionReader;
import com.kbi.factory.application.service.CodeDecisions;
import com.kbi.factory.application.service.DecisionService;
import com.kbi.factory.application.service.DesignReviewService;
import com.kbi.factory.application.service.PasskeyService;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.DecisionPorts;
import com.kbi.factory.application.service.ports.PasskeyPorts;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.bootstrap.properties.FeatureProperties;
import com.kbi.factory.domain.model.FactoryStep;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The design review and the decisions confirmed with passkeys (PRD-006). Nothing of it exists
 * without the flag.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("factory.features.console")
@EnableConfigurationProperties(ConsoleProperties.class)
class ConsoleConfig {

  ConsoleConfig(FeatureProperties features) {
    if (!features.designStages()) {
      throw new IllegalStateException(
          "factory.features.console needs factory.features.design-stages");
    }
  }

  @Bean
  PasskeyPorts passkeyPorts(
      PasskeyStore store, ConsoleProperties console, ContentDigester digester) {
    PasskeyVerifier verifier = new WebAuthnPasskeyVerifier(console.publicUrl());
    return new PasskeyPorts(store, verifier, digester);
  }

  @Bean
  DecisionPorts decisionPorts(
      DecisionStore store,
      SubmissionReader versions,
      SubmissionChecker checker,
      MeterRegistry registry) {
    ContractComparer comparer = new OpenApiContractComparer();
    DecisionMetrics metrics = new MicrometerDecisionMetrics(registry);
    return new DecisionPorts(store, versions, checker, comparer, metrics);
  }

  @Bean
  PasskeyService passkeyService(PasskeyPorts ports, Clock clock) {
    return new PasskeyService(ports, clock);
  }

  @Bean
  DecisionService decisionService(
      RunPorts runs,
      DecisionPorts ports,
      PasskeyPorts passkeys,
      AccessPorts access,
      AuditPorts audit,
      FeatureProperties features,
      ScaffoldStore scaffolds,
      ObjectProvider<CodeDecisions> code) {
    return new DecisionService(
        runs,
        ports,
        passkeys,
        access,
        audit,
        features.scaffolding() ? FactoryStep.SCAFFOLD : FactoryStep.DELIVER,
        scaffolds,
        code.getIfAvailable());
  }

  @Bean
  DesignReviewService designReviewService(
      RunPorts runs,
      DecisionPorts ports,
      AccessPorts access,
      ScaffoldStore scaffolds,
      MainStore mainStore) {
    return new DesignReviewService(runs, ports, access, scaffolds, mainStore);
  }

  @Bean
  ChallengePurgeScheduler challengePurgeScheduler(PurgeExpiredChallengesUseCase purge) {
    return new ChallengePurgeScheduler(purge);
  }
}
