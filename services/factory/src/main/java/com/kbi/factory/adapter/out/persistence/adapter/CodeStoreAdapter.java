package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.CodeFileEntity;
import com.kbi.factory.adapter.out.persistence.entity.CodeFileKey;
import com.kbi.factory.adapter.out.persistence.entity.CodeVersionEntity;
import com.kbi.factory.adapter.out.persistence.entity.VersionKey;
import com.kbi.factory.adapter.out.persistence.mapping.CodeFileMapper;
import com.kbi.factory.adapter.out.persistence.mapping.ProjectMapper;
import com.kbi.factory.adapter.out.persistence.repository.AuditEventRepository;
import com.kbi.factory.adapter.out.persistence.repository.CodeFileRepository;
import com.kbi.factory.adapter.out.persistence.repository.CodeVersionRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunRedoRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunRepository;
import com.kbi.factory.adapter.out.persistence.repository.SubmissionRequestRepository;
import com.kbi.factory.application.model.command.CodeRecordCommand;
import com.kbi.factory.application.model.command.NewCodeVersionCommand;
import com.kbi.factory.application.model.command.NewSubmissionCommand;
import com.kbi.factory.application.model.result.SubmissionRecord;
import com.kbi.factory.application.port.out.CodeStore;
import com.kbi.factory.application.port.out.RunStore;
import com.kbi.factory.application.port.out.SubmissionStore;
import com.kbi.factory.domain.exception.ConcurrentRunChangeException;
import com.kbi.factory.domain.model.CodeVersion;
import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.FileChange;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.IntFunction;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Stores code versions in PostgreSQL. A version, its files, the record of its request and its audit
 * event share one transaction.
 */
public final class CodeStoreAdapter implements CodeStore {

  /** Far more files than a project has: the query stays bounded, and reaching it fails. */
  private static final Limit MOST = Limit.of(100_000);

  private final SubmissionRequestRepository requests;
  private final SubmissionStore submissions;
  private final CodeVersionRepository versions;
  private final CodeFileRepository files;
  private final RunRepository runs;
  private final RunStore runStore;
  private final AuditEventRepository events;
  private final RunRedoRepository redos;
  private final TransactionOperations transactions;

  /** Stores code, recording its requests as {@code submissions} reads them. */
  public CodeStoreAdapter(
      SubmissionRequestRepository requests,
      SubmissionStore submissions,
      CodeVersionRepository versions,
      CodeFileRepository files,
      RunRepository runs,
      RunStore runStore,
      AuditEventRepository events,
      RunRedoRepository redos,
      TransactionOperations transactions) {
    this.redos = redos;
    this.requests = requests;
    this.submissions = submissions;
    this.versions = versions;
    this.files = files;
    this.runs = runs;
    this.runStore = runStore;
    this.events = events;
    this.transactions = transactions;
  }

  @Override
  public int latestVersion(RunId runId) {
    return versions.latestNumber(runId.value());
  }

  @Override
  public int currentVersion(RunId runId) {
    int latest = latestVersion(runId);
    return latest > redos.codeFloor(runId.value()) ? latest : 0;
  }

  @Override
  public Optional<CodeVersion> find(ProjectId projectId, int number) {
    return versions
        .findById(new VersionKey(projectId.value(), number))
        .map(row ->
            new CodeVersion(
                number,
                new RunId(row.getRunId()),
                row.getBaseVersion(),
                new ContentDigest(row.getTreeSha256()),
                row.getLibraries().lines().toList(),
                row.getRules().lines().toList()));
  }

  @Override
  public List<FileChange> changes(RunId runId) {
    List<CodeFileEntity> found = files.of(runId.value(), MOST);
    if (found.size() >= MOST.max()) {
      // A cut list would give a wrong project.
      throw new IllegalStateException("The run's code touches too many files");
    }
    return CodeFileMapper.toChangesAfter(redos.codeFloor(runId.value()), found);
  }

  @Override
  public List<FileChange> testChanges(RunId runId, int upToVersion) {
    List<CodeFileEntity> found = files.tests(runId.value(), upToVersion, MOST);
    if (found.size() >= MOST.max()) {
      // A cut list would hide deleted tests.
      throw new IllegalStateException("The run's versions changed too many test files");
    }
    return CodeFileMapper.toChangesAfter(redos.codeFloor(runId.value()), found);
  }

  @Override
  public Optional<FileChange> latestChange(RunId runId, int upToVersion, String path) {
    int floor = redos.codeFloor(runId.value());
    return files
        .findFirstByRunIdAndIdFilePathAndIdVersionNumberLessThanEqualOrderByIdVersionNumberDesc(
            runId.value(), path, upToVersion)
        // A version of the current design does not see what a withdrawn one changed.
        .filter(file -> upToVersion <= floor || file.getId().versionNumber() > floor)
        .map(CodeFileMapper::toChange);
  }

  @Override
  public SubmissionRecord append(
      NewSubmissionCommand submission,
      Run run,
      NewCodeVersionCommand version,
      IntFunction<CodeRecordCommand> written) {
    SubmissionRecord request = submission.request();
    return Objects.requireNonNull(
        transactions.execute(status -> {
          int number =
              requests.nextNumber(
                  submission.projectId().value(),
                  request.kind().name(),
                  submission.at(),
                  request.holder());
          if (!record(submission, number)) {
            status.setRollbackOnly();
            return submissions
                .findRequest(submission.projectId(), request.requestId())
                .orElseThrow();
          }
          // The number locks the project's code submissions, so the latest version stands now.
          if (latestVersion(run.id()) != version.baseVersion()) {
            throw new ConcurrentRunChangeException();
          }
          record(run, written.apply(number));
          save(submission, number, version);
          return request.stored(number);
        }));
  }

  /** Changes the run, or keeps it as it is; fails when it changed in the meantime. */
  private void record(Run run, CodeRecordCommand written) {
    if (written.handover() != null) {
      runStore.apply(written.handover());
      return;
    }
    if (runs.lockIfUnchanged(run.id().value(), run.version()) == 0) {
      throw new ConcurrentRunChangeException();
    }
    events.save(ProjectMapper.toEntity(written.event()));
  }

  /** False when the request ID has a record already. */
  private boolean record(NewSubmissionCommand submission, int number) {
    SubmissionRecord request = submission.request();
    return requests.insertIfNew(
            submission.projectId().value(),
            request.requestId(),
            request.kind().name(),
            request.runId().value(),
            request.claimId().value(),
            request.digest().value(),
            number,
            submission.at(),
            request.holder())
        == 1;
  }

  private void save(NewSubmissionCommand submission, int number, NewCodeVersionCommand version) {
    SubmissionRecord request = submission.request();
    String actor = request.holder();
    versions.save(
        new CodeVersionEntity(
            new VersionKey(submission.projectId().value(), number),
            request.runId().value(),
            version.baseVersion(),
            version.treeDigest().value(),
            String.join("\n", version.libraries()),
            String.join("\n", version.rules()),
            submission.at(),
            actor));
    files.saveAll(
        version.changes().stream()
            .map(change ->
                new CodeFileEntity(
                    new CodeFileKey(submission.projectId().value(), number, change.path()),
                    request.runId().value(),
                    change.text(),
                    submission.at(),
                    actor))
            .toList());
  }
}
