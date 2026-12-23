package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.DesignFileEntity;
import com.kbi.factory.adapter.out.persistence.entity.DesignFileKey;
import com.kbi.factory.adapter.out.persistence.entity.DesignVersionEntity;
import com.kbi.factory.adapter.out.persistence.entity.SpecVersionEntity;
import com.kbi.factory.adapter.out.persistence.entity.SubmissionRequestKey;
import com.kbi.factory.adapter.out.persistence.entity.VersionKey;
import com.kbi.factory.adapter.out.persistence.mapping.ProjectMapper;
import com.kbi.factory.adapter.out.persistence.mapping.SubmissionMapper;
import com.kbi.factory.adapter.out.persistence.repository.AuditEventRepository;
import com.kbi.factory.adapter.out.persistence.repository.DesignFileRepository;
import com.kbi.factory.adapter.out.persistence.repository.DesignVersionRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunRepository;
import com.kbi.factory.adapter.out.persistence.repository.SpecVersionRepository;
import com.kbi.factory.adapter.out.persistence.repository.SubmissionRequestRepository;
import com.kbi.factory.application.model.command.NewSubmissionCommand;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.model.result.SubmissionRecord;
import com.kbi.factory.application.port.out.RunStore;
import com.kbi.factory.application.port.out.SubmissionStore;
import com.kbi.factory.domain.exception.ConcurrentRunChangeException;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.DesignDocument;
import com.kbi.factory.domain.model.MigrationFile;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.IntFunction;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Stores specs and designs in PostgreSQL. A version, the record of its request and its audit event
 * share one transaction; a design also shares it with the change of its run.
 */
public final class SubmissionStoreAdapter implements SubmissionStore {

  private final SubmissionRequestRepository requests;
  private final SpecVersionRepository specs;
  private final DesignVersionRepository designs;
  private final DesignFileRepository files;
  private final RunRepository runs;
  private final RunStore runStore;
  private final AuditEventRepository events;
  private final TransactionOperations transactions;

  /** Stores submissions, changing their runs through {@code runStore}. */
  public SubmissionStoreAdapter(
      SubmissionRequestRepository requests,
      SpecVersionRepository specs,
      DesignVersionRepository designs,
      DesignFileRepository files,
      RunRepository runs,
      RunStore runStore,
      AuditEventRepository events,
      TransactionOperations transactions) {
    this.requests = requests;
    this.specs = specs;
    this.designs = designs;
    this.files = files;
    this.runs = runs;
    this.runStore = runStore;
    this.events = events;
    this.transactions = transactions;
  }

  @Override
  public Optional<SubmissionRecord> findRequest(ProjectId projectId, UUID requestId) {
    return requests
        .findById(new SubmissionRequestKey(projectId.value(), requestId))
        .map(SubmissionMapper::toRecord);
  }

  @Override
  public SubmissionRecord appendSpec(
      NewSubmissionCommand submission, Run run, Content spec, IntFunction<AuditEvent> audit) {
    return Objects.requireNonNull(
        transactions.execute(status -> {
          int version = nextNumber(submission);
          if (!record(submission, version)) {
            status.setRollbackOnly();
            return first(submission);
          }
          // After the number, always, so two submissions cannot deadlock on their rows.
          if (runs.lockIfUnchanged(run.id().value(), run.version()) == 0) {
            throw new ConcurrentRunChangeException();
          }
          SubmissionRecord request = submission.request();
          specs.save(
              new SpecVersionEntity(
                  new VersionKey(submission.projectId().value(), version),
                  run.id().value(),
                  spec.toByteArray(),
                  request.digest().value(),
                  submission.at(),
                  request.holder()));
          events.save(ProjectMapper.toEntity(audit.apply(version)));
          return request.stored(version);
        }));
  }

  @Override
  public SubmissionRecord appendDesign(
      NewSubmissionCommand submission,
      DesignDocument design,
      int specVersion,
      IntFunction<RunChangeCommand> change) {
    return Objects.requireNonNull(
        transactions.execute(status -> {
          int version = nextNumber(submission);
          if (!record(submission, version)) {
            status.setRollbackOnly();
            return first(submission);
          }
          // Changes the run first: it fails when the run changed, and writes the audit event.
          runStore.apply(change.apply(version));
          SubmissionRecord request = submission.request();
          UUID projectId = submission.projectId().value();
          designs.save(
              new DesignVersionEntity(
                  new VersionKey(projectId, version),
                  request.runId().value(),
                  specVersion,
                  request.digest().value(),
                  submission.at(),
                  request.holder()));
          save(submission, version, DesignDocument.CONTRACT_PATH, design.openApi());
          for (MigrationFile migration : design.migrations()) {
            save(submission, version, migration.path(), migration.sql());
          }
          return request.stored(version);
        }));
  }

  private int nextNumber(NewSubmissionCommand submission) {
    return requests.nextNumber(
        submission.projectId().value(),
        submission.request().kind().name(),
        submission.at(),
        submission.request().holder());
  }

  /** False when the request ID has a record already. */
  private boolean record(NewSubmissionCommand submission, int version) {
    SubmissionRecord request = submission.request();
    return requests.insertIfNew(
            submission.projectId().value(),
            request.requestId(),
            request.kind().name(),
            request.runId().value(),
            request.claimId().value(),
            request.digest().value(),
            version,
            submission.at(),
            request.holder())
        == 1;
  }

  private SubmissionRecord first(NewSubmissionCommand submission) {
    return findRequest(submission.projectId(), submission.request().requestId()).orElseThrow();
  }

  private void save(NewSubmissionCommand submission, int version, String path, String text) {
    files.save(
        new DesignFileEntity(
            new DesignFileKey(submission.projectId().value(), version, path),
            text.getBytes(StandardCharsets.UTF_8),
            submission.at(),
            submission.request().holder()));
  }
}
