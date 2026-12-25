package com.kbi.factory.bootstrap.approval;

import com.kbi.factory.adapter.in.scheduling.ReminderScheduler;
import com.kbi.factory.adapter.in.web.controller.CodeApprovalController;
import com.kbi.factory.adapter.in.web.controller.ReminderController;
import com.kbi.factory.adapter.in.web.security.ConsoleCallers;
import com.kbi.factory.adapter.in.web.security.ContactInterceptor;
import com.kbi.factory.adapter.out.mail.SmtpMailSender;
import com.kbi.factory.application.port.in.DeliverMailUseCase;
import com.kbi.factory.application.port.in.RememberContactUseCase;
import com.kbi.factory.application.port.in.SendRemindersUseCase;
import com.kbi.factory.application.port.out.AlarmStore;
import com.kbi.factory.application.port.out.CodeDecisionStore;
import com.kbi.factory.application.port.out.ContactStore;
import com.kbi.factory.application.port.out.MailOutbox;
import com.kbi.factory.application.port.out.MailSender;
import com.kbi.factory.application.port.out.RecoveryStore;
import com.kbi.factory.application.port.out.ReminderStore;
import com.kbi.factory.application.service.ClearAlarmService;
import com.kbi.factory.application.service.CodeDecisions;
import com.kbi.factory.application.service.MailDeliveryService;
import com.kbi.factory.application.service.ReminderService;
import com.kbi.factory.application.service.RunRecoveryService;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.BuildPorts;
import com.kbi.factory.application.service.ports.DecisionPorts;
import com.kbi.factory.application.service.ports.PasskeyPorts;
import com.kbi.factory.application.service.ports.ReminderPorts;
import com.kbi.factory.application.service.ports.ReminderSettings;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.bootstrap.console.ConsoleProperties;
import com.kbi.factory.bootstrap.properties.FeatureProperties;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Code approval, the actions on paused runs and reminders (PRD-011). Nothing of it exists without
 * the flag, which needs the review of PRD-010 and the console.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("factory.features.code-approval")
@EnableConfigurationProperties(ReminderProperties.class)
class ApprovalConfig {

  ApprovalConfig(FeatureProperties features) {
    if (!(features.review() && features.console())) {
      throw new IllegalStateException(
          "factory.features.code-approval needs factory.features.review and console");
    }
  }

  @Bean
  CodeDecisions codeDecisions(
      CodeDecisionStore store,
      BuildPorts builds,
      PasskeyPorts passkeys,
      RunPorts runs,
      DecisionPorts decisions,
      AuditPorts audit) {
    return new CodeDecisions(store, builds, passkeys, runs, decisions, audit);
  }

  @Bean
  RunRecoveryService runRecovery(
      RunPorts runs,
      BuildPorts builds,
      RecoveryStore recovery,
      AccessPorts access,
      AuditPorts audit) {
    return new RunRecoveryService(runs, builds, recovery, access, audit);
  }

  @Bean
  ClearAlarmService clearAlarm(
      RunPorts runs,
      BuildPorts builds,
      AlarmStore alarms,
      DecisionPorts decisions,
      AccessPorts access,
      AuditPorts audit) {
    return new ClearAlarmService(runs, builds, alarms, decisions, access, audit);
  }

  @Bean
  ReminderService reminderService(
      ReminderStore reminders,
      AccessPorts access,
      ContactStore contacts,
      ReminderProperties properties,
      ConsoleProperties console,
      Clock clock) {
    return new ReminderService(
        new ReminderPorts(reminders, access.projects(), contacts),
        new ReminderSettings(properties.after(), properties.every(), console.publicUrl()),
        clock);
  }

  @Bean
  MailSender outboxMailSender(JavaMailSender mail, ReminderProperties properties) {
    return new SmtpMailSender(mail, properties.from());
  }

  @Bean
  MailDeliveryService mailDelivery(MailOutbox outbox, MailSender sender, Clock clock) {
    return new MailDeliveryService(outbox, sender, clock);
  }

  @Bean
  ReminderScheduler reminderScheduler(SendRemindersUseCase reminders, DeliverMailUseCase mails) {
    return new ReminderScheduler(reminders, mails);
  }

  @Bean
  CodeApprovalController codeApprovalController(
      RunRecoveryService recovery, ClearAlarmService alarms, ConsoleCallers console) {
    return new CodeApprovalController(recovery, recovery, alarms, console);
  }

  @Bean
  ReminderController reminderController(ReminderService reminders) {
    return new ReminderController(reminders);
  }

  @Bean
  WebMvcConfigurer rememberContacts(RememberContactUseCase contacts) {
    ContactInterceptor interceptor = new ContactInterceptor(contacts);
    return new WebMvcConfigurer() {
      @Override
      public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(interceptor).addPathPatterns("/v1/**");
      }
    };
  }
}
