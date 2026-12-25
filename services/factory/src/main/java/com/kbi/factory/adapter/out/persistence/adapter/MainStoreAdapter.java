package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.RunMainEntity;
import com.kbi.factory.adapter.out.persistence.entity.RunMainFileEntity;
import com.kbi.factory.adapter.out.persistence.entity.RunMainFileKey;
import com.kbi.factory.adapter.out.persistence.entity.RunMainKey;
import com.kbi.factory.adapter.out.persistence.mapping.ProjectMapper;
import com.kbi.factory.adapter.out.persistence.repository.AuditEventRepository;
import com.kbi.factory.adapter.out.persistence.repository.CodeFileRepository;
import com.kbi.factory.adapter.out.persistence.repository.CodeVersionRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunMainFileRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunMainRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunRedoRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunRepository;
import com.kbi.factory.adapter.out.persistence.repository.SubmissionRequestRepository;
import com.kbi.factory.application.model.command.NewCodeVersionCommand;
import com.kbi.factory.application.port.out.MainStore;
import com.kbi.factory.domain.exception.ConcurrentRunChangeException;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.MainSnapshot;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.IntFunction;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/** Keeps what {@code main} held for runs in PostgreSQL, and writes their reapplied code. */
public final class MainStoreAdapter implements MainStore {

  /** More files than a project has: the query stays bounded, and reaching it fails. */
  private static final Limit MOST = Limit.of(10_000);

  private final RunMainRepository mains;
  private final RunMainFileRepository files;
  private final Rows rows;
  private final TransactionOperations transactions;

  /** Stores through the repositories. */
  public MainStoreAdapter(
      RunMainRepository mains,
      RunMainFileRepository files,
      Rows rows,
      TransactionOperations transactions) {
    this.mains = mains;
    this.files = files;
    this.rows = rows;
    this.transactions = transactions;
  }

  @Override
  public Optional<MainSnapshot> latest(ProjectId projectId, RunId runId) {
    return mains
        .findFirstByIdRunIdAndProjectIdAndRedoNumberOrderByIdMainNumberDesc(
            runId.value(), projectId.value(), rows.redos().count(runId.value()))
        .map(this::snapshot);
  }

  @Override
  public Optional<MainSnapshot> atScaffold(ProjectId projectId, RunId runId) {
    return mains
        .findFirstByIdRunIdAndProjectIdAndRedoNumberAndAtScaffoldTrueOrderByIdMainNumberDesc(
            runId.value(), projectId.value(), rows.redos().count(runId.value()))
        .map(this::snapshot);
  }

  @Override
  public int reappliedVersion(RunId runId) {
    return mains.reappliedVersion(runId.value());
  }

  @Override
  public void keep(Run run, MainSnapshot main, boolean scaffolding, Instant at) {
    transactions.executeWithoutResult(status -> insert(run, main, scaffolding, null, at));
  }

  @Override
  public int reapply(
      Run run,
      MainSnapshot main,
      NewCodeVersionCommand version,
      Instant at,
      IntFunction<AuditEvent> event) {
    return Objects.requireNonNull(
        transactions.execute(status -> {
          UUID projectId = run.projectId().value();
          UUID runId = run.id().value();
          int number = rows.requests().nextNumber(projectId, "CODE", at, "system:orchestrator");
          // The number locks the project's code submissions, so the latest version stands now.
          if (rows.versions().latestNumber(runId) != version.baseVersion()
              || rows.runs().lockIfUnchanged(runId, run.version()) == 0) {
            throw new ConcurrentRunChangeException();
          }
          AuditEvent recorded = event.apply(number);
          rows.events().save(ProjectMapper.toEntity(recorded));
          new CodeRows(rows.versions(), rows.files())
              .save(
                  projectId,
                  runId,
                  number,
                  version,
                  new CodeRows.Written(recorded.occurredAt(), recorded.actor()));
          insert(run, main, false, number, recorded.occurredAt());
          return number;
        }));
  }

  private void insert(
      Run run, MainSnapshot main, boolean scaffolding, @Nullable Integer reapplied, Instant at) {
    UUID runId = run.id().value();
    int number = mains.countByIdRunId(runId) + 1;
    mains.save(
        new RunMainEntity(
            new RunMainKey(runId, number),
            run.projectId().value(),
            rows.redos().count(runId),
            main.commit(),
            scaffolding,
            reapplied,
            at));
    List<RunMainFileEntity> kept =
        main.files().stream()
            .map(file ->
                new RunMainFileEntity(
                    new RunMainFileKey(runId, number, file.path()),
                    file.contentId(),
                    file.text(),
                    at))
            .toList();
    files.saveAll(kept);
  }

  private MainSnapshot snapshot(RunMainEntity row) {
    List<RunMainFileEntity> found =
        files.findByIdRunIdAndIdMainNumberOrderByIdFilePath(
            row.getId().runId(), row.getId().mainNumber(), MOST);
    if (found.size() >= MOST.max()) {
      // A cut list would give a wrong comparison.
      throw new IllegalStateException("main has too many files");
    }
    return new MainSnapshot(
        row.getCommitSha(),
        found.stream()
            .map(file ->
                new MainSnapshot.MainFile(
                    file.getId().filePath(), file.getContentId(), file.getFileText()))
            .toList());
  }

  /** The other tables that a reapplication writes and reads. */
  public record Rows(
      SubmissionRequestRepository requests,
      CodeVersionRepository versions,
      CodeFileRepository files,
      RunRepository runs,
      RunRedoRepository redos,
      AuditEventRepository events) {}
}
