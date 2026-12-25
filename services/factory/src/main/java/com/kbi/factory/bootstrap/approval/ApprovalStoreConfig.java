package com.kbi.factory.bootstrap.approval;

import com.kbi.factory.adapter.out.persistence.adapter.AlarmStoreAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.CodeDecisionStoreAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.ContactStoreAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.MailOutboxAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.RecoveryStoreAdapter;
import com.kbi.factory.adapter.out.persistence.adapter.ReminderStoreAdapter;
import com.kbi.factory.adapter.out.persistence.repository.AuditEventRepository;
import com.kbi.factory.adapter.out.persistence.repository.ClearedAlarmRepository;
import com.kbi.factory.adapter.out.persistence.repository.CodeDecisionRepository;
import com.kbi.factory.adapter.out.persistence.repository.MailOutboxRepository;
import com.kbi.factory.adapter.out.persistence.repository.PersonContactRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunJobRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunRedoRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunReminderRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunScaffoldRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunStepRepository;
import com.kbi.factory.adapter.out.persistence.repository.ScaffoldFileRepository;
import com.kbi.factory.application.port.out.RunStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Where code decisions, cleared alarms, reminders and mails are stored. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("factory.features.code-approval")
class ApprovalStoreConfig {

  @Bean
  CodeDecisionStoreAdapter codeDecisionStore(
      CodeDecisionRepository decisions,
      RunRepository runs,
      RunStore runStore,
      AuditEventRepository events,
      PlatformTransactionManager transactionManager) {
    return new CodeDecisionStoreAdapter(
        decisions, runs, runStore, events, new TransactionTemplate(transactionManager));
  }

  @Bean
  AlarmStoreAdapter alarmStore(
      ClearedAlarmRepository alarms,
      RunRepository runs,
      RunStore runStore,
      RunStepRepository steps,
      AuditEventRepository events,
      PlatformTransactionManager transactionManager) {
    return new AlarmStoreAdapter(
        alarms, runs, runStore, steps, events, new TransactionTemplate(transactionManager));
  }

  @Bean
  RecoveryStoreAdapter recoveryStore(
      RunStore runStore,
      RunJobRepository jobs,
      RunStepRepository steps,
      RunScaffoldRepository scaffolds,
      ScaffoldFileRepository files,
      RunRedoRepository redos,
      PlatformTransactionManager transactionManager) {
    return new RecoveryStoreAdapter(
        runStore,
        jobs,
        steps,
        scaffolds,
        files,
        redos,
        new TransactionTemplate(transactionManager));
  }

  @Bean
  ReminderStoreAdapter reminderStore(
      RunRepository runs,
      RunReminderRepository reminders,
      MailOutboxRepository mails,
      PlatformTransactionManager transactionManager) {
    return new ReminderStoreAdapter(
        runs, reminders, mails, new TransactionTemplate(transactionManager));
  }

  @Bean
  MailOutboxAdapter mailOutbox(
      MailOutboxRepository mails, PlatformTransactionManager transactionManager) {
    return new MailOutboxAdapter(mails, new TransactionTemplate(transactionManager));
  }

  @Bean
  ContactStoreAdapter contactStore(
      PersonContactRepository contacts, PlatformTransactionManager transactionManager) {
    return new ContactStoreAdapter(contacts, new TransactionTemplate(transactionManager));
  }
}
