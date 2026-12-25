package com.kbi.factory.bootstrap.approval;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * When people are reminded of waiting runs (PRD-011).
 *
 * @param after how long a run waits before its first reminder, at most 24 hours (NFR-001)
 * @param every the time between reminders, at most 24 hours
 * @param checkInterval how often due reminders are looked for
 * @param mailInterval how often the outbox is emptied
 * @param from the sender of the mails
 */
@ConfigurationProperties("factory.reminders")
record ReminderProperties(
    @DefaultValue("23h") Duration after,
    @DefaultValue("24h") Duration every,
    @DefaultValue("5m") Duration checkInterval,
    @DefaultValue("30s") Duration mailInterval,
    @DefaultValue("factory@localhost") String from) {

  /** NFR-001: a waiting run is reminded of within a day, and again every day. */
  private static final Duration DAY = Duration.ofHours(24);

  ReminderProperties {
    if (after.plus(checkInterval).compareTo(DAY) > 0 || every.compareTo(DAY) > 0) {
      throw new IllegalArgumentException(
          "factory.reminders: a reminder must come within 24 hours and repeat every 24 hours");
    }
  }
}
