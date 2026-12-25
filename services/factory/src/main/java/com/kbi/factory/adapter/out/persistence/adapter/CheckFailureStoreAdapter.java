package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.RunCheckFailureEntity;
import com.kbi.factory.adapter.out.persistence.entity.RunCheckFailureKey;
import com.kbi.factory.adapter.out.persistence.mapping.ProjectMapper;
import com.kbi.factory.adapter.out.persistence.repository.AuditEventRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunCheckFailureRepository;
import com.kbi.factory.application.port.out.CheckFailureStore;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.CheckFailure;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/** Failures of CI checks in PostgreSQL. */
public final class CheckFailureStoreAdapter implements CheckFailureStore {

  private static final String ACTOR = "system:orchestrator";

  /** Far more checks, each failing twice, than a commit of the starter has. */
  private static final Limit MOST = Limit.of(1000);

  private final RunCheckFailureRepository failures;
  private final AuditEventRepository events;
  private final TransactionOperations transactions;

  /** Reads and writes through the repositories. */
  public CheckFailureStoreAdapter(
      RunCheckFailureRepository failures,
      AuditEventRepository events,
      TransactionOperations transactions) {
    this.failures = failures;
    this.events = events;
    this.transactions = transactions;
  }

  @Override
  public List<CheckFailure> on(RunId runId, String commit) {
    return failures.findByIdRunIdAndIdCommitSha(runId.value(), commit, MOST).stream()
        .map(CheckFailureStoreAdapter::toDomain)
        .toList();
  }

  @Override
  public void add(CheckFailure failure, Instant now) {
    RunCheckFailureEntity row =
        new RunCheckFailureEntity(
            new RunCheckFailureKey(
                failure.runId().value(), failure.commit(), failure.check(), failure.reference()),
            failure.projectId().value(),
            failure.rerunAsked(),
            now,
            ACTOR);
    transactions.executeWithoutResult(status -> failures.save(row));
  }

  @Override
  public void rerunAsked(RunId runId, String commit, String check, AuditEvent event) {
    transactions.executeWithoutResult(status -> {
      failures.rerunAsked(runId.value(), commit, check, event.occurredAt(), ACTOR);
      events.save(ProjectMapper.toEntity(event));
    });
  }

  private static CheckFailure toDomain(RunCheckFailureEntity row) {
    RunCheckFailureKey key = row.getId();
    return new CheckFailure(
        new RunId(key.runId()),
        new ProjectId(row.getProjectId()),
        key.commitSha(),
        key.ciCheckName(),
        key.ciReference(),
        row.isRerunAsked());
  }
}
