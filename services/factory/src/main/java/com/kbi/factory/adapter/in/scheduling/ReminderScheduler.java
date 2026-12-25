package com.kbi.factory.adapter.in.scheduling;

import com.kbi.factory.application.port.in.DeliverMailUseCase;
import com.kbi.factory.application.port.in.SendRemindersUseCase;
import org.springframework.scheduling.annotation.Scheduled;

/** Makes the due reminders and sends the waiting mails (PRD-011). */
public class ReminderScheduler {

  private final SendRemindersUseCase reminders;
  private final DeliverMailUseCase mails;

  /** Runs the use cases. */
  public ReminderScheduler(SendRemindersUseCase reminders, DeliverMailUseCase mails) {
    this.reminders = reminders;
    this.mails = mails;
  }

  /** One look for runs that are due a reminder. */
  @Scheduled(
      fixedDelayString = "${factory.reminders.check-interval}",
      initialDelayString = "${factory.reminders.check-interval}")
  public void remind() {
    reminders.remind();
  }

  /** One pass over the outbox. */
  @Scheduled(
      fixedDelayString = "${factory.reminders.mail-interval}",
      initialDelayString = "${factory.reminders.mail-interval}")
  public void deliver() {
    mails.deliver();
  }
}
