package com.kbi.factory.application.service;

import com.kbi.factory.application.model.result.OutboxMail;
import com.kbi.factory.application.port.in.DeliverMailUseCase;
import com.kbi.factory.application.port.out.MailOutbox;
import com.kbi.factory.application.port.out.MailSender;
import com.kbi.factory.domain.exception.MailDeliveryException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends the mails of the outbox (PRD-011 FR-007). A mail that fails is tried again, later each time
 * up to an hour, until the server takes it. A mail is sent at least once: a crash between the
 * server taking it and the outbox saying so sends it again.
 */
public final class MailDeliveryService implements DeliverMailUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(MailDeliveryService.class);

  private static final int BATCH = 50;

  /** Longer than sending a batch takes, with the SMTP timeouts. */
  private static final Duration LEASE = Duration.ofMinutes(20);

  private static final Duration FIRST_RETRY = Duration.ofMinutes(1);
  private static final Duration LONGEST_RETRY = Duration.ofHours(1);

  private final MailOutbox outbox;
  private final MailSender sender;
  private final Clock clock;

  /** Wires the use case to its ports. */
  public MailDeliveryService(MailOutbox outbox, MailSender sender, Clock clock) {
    this.outbox = outbox;
    this.sender = sender;
    this.clock = clock;
  }

  @Override
  public int deliver() {
    Instant now = now();
    int sent = 0;
    for (OutboxMail mail : outbox.claim(now, now.plus(LEASE), BATCH)) {
      try {
        sender.send(mail.message());
        outbox.sent(mail.id(), now());
        sent++;
      } catch (MailDeliveryException e) {
        Instant failed = now();
        outbox.failed(mail.id(), failed, failed.plus(backoff(mail.attempts())));
        LOG.atWarn()
            .addKeyValue("mail.id", mail.id())
            .addKeyValue("mail.attempts", mail.attempts() + 1)
            .setCause(e)
            .log("mail not sent");
      }
    }
    return sent;
  }

  private static Duration backoff(int attempts) {
    Duration wait = FIRST_RETRY.multipliedBy(1L << Math.min(attempts, 10));
    return wait.compareTo(LONGEST_RETRY) > 0 ? LONGEST_RETRY : wait;
  }

  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MICROS);
  }
}
