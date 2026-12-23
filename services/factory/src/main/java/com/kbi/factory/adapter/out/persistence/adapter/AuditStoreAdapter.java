package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.mapping.ProjectMapper;
import com.kbi.factory.adapter.out.persistence.repository.AuditEventRepository;
import com.kbi.factory.application.port.out.AuditStore;
import com.kbi.factory.domain.model.AuditEvent;
import org.springframework.transaction.support.TransactionOperations;

/** Stores the audit event of a change that happened outside the database. */
public final class AuditStoreAdapter implements AuditStore {

  private final AuditEventRepository events;
  private final TransactionOperations transactions;

  /** Stores events in the repository. */
  public AuditStoreAdapter(AuditEventRepository events, TransactionOperations transactions) {
    this.events = events;
    this.transactions = transactions;
  }

  @Override
  public void save(AuditEvent event) {
    transactions.executeWithoutResult(status -> events.save(ProjectMapper.toEntity(event)));
  }
}
