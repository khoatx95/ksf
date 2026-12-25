package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.repository.PersonContactRepository;
import com.kbi.factory.application.port.out.ContactStore;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/** The addresses of signed-in people in PostgreSQL. */
public final class ContactStoreAdapter implements ContactStore {

  private final PersonContactRepository contacts;
  private final TransactionOperations transactions;

  /** Reads and writes through the repository. */
  public ContactStoreAdapter(PersonContactRepository contacts, TransactionOperations transactions) {
    this.contacts = contacts;
    this.transactions = transactions;
  }

  @Override
  public void remember(String subject, String email, Instant at) {
    transactions.executeWithoutResult(status -> contacts.remember(subject, email, at));
  }

  @Override
  public List<String> emails(Collection<String> subjects) {
    return subjects.isEmpty() ? List.of() : contacts.emails(subjects, Limit.of(subjects.size()));
  }
}
