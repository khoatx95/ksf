package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.result.OutboxMail;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Mails that wait to be sent (the transactional outbox of PRD-011 FR-007). */
public interface MailOutbox {

  /**
   * Takes at most {@code limit} due mails until {@code until}, so that no other worker sends them
   * meanwhile.
   */
  List<OutboxMail> claim(Instant now, Instant until, int limit);

  /** The mail was accepted by the mail server. */
  void sent(UUID id, Instant at);

  /** Sending failed; the mail is due again at {@code again}. */
  void failed(UUID id, Instant at, Instant again);
}
