package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.mapping.ProjectMapper;
import com.kbi.factory.adapter.out.persistence.repository.AuditEventRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunPublicationRepository;
import com.kbi.factory.application.port.out.PublicationWatch;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Publication;
import com.kbi.factory.domain.model.RepositoryName;
import com.kbi.factory.domain.model.RunId;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/** When pull requests are looked at, kept beside their publications. */
public final class PublicationWatchAdapter implements PublicationWatch {

  private final RunPublicationRepository publications;
  private final AuditEventRepository events;
  private final TransactionOperations transactions;

  /** Reads and writes through the repositories. */
  public PublicationWatchAdapter(
      RunPublicationRepository publications,
      AuditEventRepository events,
      TransactionOperations transactions) {
    this.publications = publications;
    this.events = events;
    this.transactions = transactions;
  }

  @Override
  public List<Publication> due(Instant staleBefore, int limit) {
    return publications.due(staleBefore, Limit.of(limit)).stream()
        .map(PublicationStoreAdapter::toDomain)
        .toList();
  }

  @Override
  public void markDue(RepositoryName repository, Instant now) {
    transactions.executeWithoutResult(status -> publications.markDue(repository.full(), now));
  }

  @Override
  public void looked(RunId runId, Instant now) {
    transactions.executeWithoutResult(status -> publications.looked(runId.value(), now));
  }

  @Override
  public void unreviewed(RunId runId, @Nullable String commit, @Nullable AuditEvent event) {
    transactions.executeWithoutResult(status -> {
      publications.unreviewed(runId.value(), commit);
      if (event != null) {
        events.save(ProjectMapper.toEntity(event));
      }
    });
  }
}
