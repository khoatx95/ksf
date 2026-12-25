package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.MailOutboxEntity;
import com.kbi.factory.adapter.out.persistence.entity.RemindedRun;
import com.kbi.factory.adapter.out.persistence.entity.RunReminderEntity;
import com.kbi.factory.adapter.out.persistence.mapping.RunMapper;
import com.kbi.factory.adapter.out.persistence.repository.MailOutboxRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunReminderRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunRepository;
import com.kbi.factory.application.model.result.DueReminder;
import com.kbi.factory.application.model.result.MailMessage;
import com.kbi.factory.application.port.out.ReminderStore;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Reminder;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.RunState;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Stores reminders in PostgreSQL, each with its mails in one transaction: the outbox holds a mail
 * exactly when the reminder that sends it exists.
 */
public final class ReminderStoreAdapter implements ReminderStore {

  private static final String ACTOR = "system:orchestrator";

  private final RunRepository runs;
  private final RunReminderRepository reminders;
  private final MailOutboxRepository mails;
  private final TransactionOperations transactions;

  /** Stores through the repositories. */
  public ReminderStoreAdapter(
      RunRepository runs,
      RunReminderRepository reminders,
      MailOutboxRepository mails,
      TransactionOperations transactions) {
    this.runs = runs;
    this.reminders = reminders;
    this.mails = mails;
    this.transactions = transactions;
  }

  @Override
  public List<DueReminder> due(Instant waitingBefore, Instant remindedBefore, int limit) {
    return runs.dueForReminder(waitingBefore, remindedBefore, Limit.of(limit)).stream()
        .map(row ->
            new DueReminder(
                RunMapper.toRun(row), reminders.countOfWait(row.getId(), row.getRowVersion())))
        .toList();
  }

  @Override
  public boolean add(Reminder reminder, List<MailMessage> messages) {
    return Objects.requireNonNull(
        transactions.execute(status -> {
          if (reminders.has(reminder.runId().value(), reminder.runVersion(), reminder.number())) {
            return false;
          }
          reminders.save(
              new RunReminderEntity(
                  reminder.id(),
                  new RemindedRun(
                      reminder.runId().value(),
                      reminder.projectId().value(),
                      reminder.runNumber(),
                      reminder.runVersion(),
                      reminder.state().name()),
                  reminder.number(),
                  reminder.waitingSince(),
                  reminder.at(),
                  ACTOR));
          messages.forEach(message ->
              mails.save(
                  new MailOutboxEntity(
                      UUID.randomUUID(),
                      message.recipient(),
                      message.subject(),
                      message.text(),
                      0,
                      reminder.at(),
                      null,
                      reminder.at(),
                      ACTOR)));
          return true;
        }));
  }

  @Override
  public List<Reminder> open(String subject, int limit) {
    return reminders.open(subject, Limit.of(limit)).stream()
        .map(row ->
            new Reminder(
                row.getId(),
                new ProjectId(row.getReminded().getProjectId()),
                new RunId(row.getReminded().getRunId()),
                row.getReminded().getRunNumber(),
                row.getReminded().getRunVersion(),
                RunState.valueOf(row.getReminded().getRunState()),
                row.getReminderNumber(),
                row.getWaitingSince(),
                row.getCreatedAt()))
        .toList();
  }
}
