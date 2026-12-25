package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.MailOutboxEntity;
import com.kbi.factory.adapter.out.persistence.repository.MailOutboxRepository;
import com.kbi.factory.application.model.result.MailMessage;
import com.kbi.factory.application.model.result.OutboxMail;
import com.kbi.factory.application.port.out.MailOutbox;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/** The outbox in PostgreSQL. */
public final class MailOutboxAdapter implements MailOutbox {

  private final MailOutboxRepository mails;
  private final TransactionOperations transactions;

  /** Reads and writes through the repository. */
  public MailOutboxAdapter(MailOutboxRepository mails, TransactionOperations transactions) {
    this.mails = mails;
    this.transactions = transactions;
  }

  @Override
  public List<OutboxMail> claim(Instant now, Instant until, int limit) {
    return Objects.requireNonNull(
        transactions.execute(status -> {
          List<OutboxMail> claimed = new ArrayList<>();
          for (MailOutboxEntity row : mails.findDue(now, Limit.of(limit))) {
            if (mails.claim(row.getId(), now, until) == 1) {
              claimed.add(
                  new OutboxMail(
                      row.getId(),
                      new MailMessage(row.getRecipient(), row.getSubject(), row.getBodyText()),
                      row.getFailedAttempts()));
            }
          }
          return claimed;
        }));
  }

  @Override
  public void sent(UUID id, Instant at) {
    transactions.executeWithoutResult(status -> mails.sent(id, at));
  }

  @Override
  public void failed(UUID id, Instant at, Instant again) {
    transactions.executeWithoutResult(status -> mails.failed(id, at, again));
  }
}
