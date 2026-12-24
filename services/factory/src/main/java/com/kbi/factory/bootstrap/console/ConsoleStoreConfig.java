package com.kbi.factory.bootstrap.console;

import com.kbi.factory.adapter.out.persistence.adapter.DecisionStoreAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.PasskeyStoreAdapter;
import com.kbi.factory.adapter.out.persistence.repository.AuditEventRepository;
import com.kbi.factory.adapter.out.persistence.repository.PasskeyChallengeRepository;
import com.kbi.factory.adapter.out.persistence.repository.PasskeyRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunDecisionRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunRepository;
import com.kbi.factory.application.port.out.RunStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Where the console's passkeys and decisions are stored. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("factory.features.console")
class ConsoleStoreConfig {

  @Bean
  PasskeyStoreAdapter passkeyStore(
      PasskeyRepository passkeys,
      PasskeyChallengeRepository challenges,
      PlatformTransactionManager transactionManager) {
    return new PasskeyStoreAdapter(
        passkeys, challenges, new TransactionTemplate(transactionManager));
  }

  @Bean
  DecisionStoreAdapter decisionStore(
      RunDecisionRepository decisions,
      RunRepository runs,
      RunStore runStore,
      AuditEventRepository events,
      PlatformTransactionManager transactionManager) {
    return new DecisionStoreAdapter(
        decisions, runs, runStore, events, new TransactionTemplate(transactionManager));
  }
}
