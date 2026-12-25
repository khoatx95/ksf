package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.result.DueReminder;
import com.kbi.factory.application.model.result.MailMessage;
import com.kbi.factory.domain.model.Reminder;
import java.time.Instant;
import java.util.List;

/** The reminders about waiting runs, with the mails they send. */
public interface ReminderStore {

  /**
   * At most {@code limit} runs that have waited for a person since {@code waitingBefore} or earlier
   * and had no reminder in this wait after {@code remindedBefore}, the longest waiting first.
   */
  List<DueReminder> due(Instant waitingBefore, Instant remindedBefore, int limit);

  /**
   * Stores the reminder and puts its mails in the outbox, as one transaction. False, and nothing is
   * written, when this wait already has a reminder with the number.
   */
  boolean add(Reminder reminder, List<MailMessage> mails);

  /**
   * The latest reminder of each run that still waits and that this person can act on, newest first:
   * an approver on a run that waits for approval, any member on a paused one.
   */
  List<Reminder> open(String subject, int limit);
}
