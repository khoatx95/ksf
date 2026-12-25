package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.CodeBuildEntity;
import com.kbi.factory.adapter.out.persistence.entity.SandboxRunnerEntity;
import com.kbi.factory.adapter.out.persistence.mapping.BuildMapper;
import com.kbi.factory.adapter.out.persistence.mapping.ReviewMapper;
import com.kbi.factory.adapter.out.persistence.repository.ClearedAlarmRepository;
import com.kbi.factory.adapter.out.persistence.repository.CodeBuildRepository;
import com.kbi.factory.adapter.out.persistence.repository.CodeReviewRepository;
import com.kbi.factory.adapter.out.persistence.repository.SandboxRunnerRepository;
import com.kbi.factory.application.port.out.BuildStore;
import com.kbi.factory.domain.model.ClearedAlarm;
import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.CodeReview;
import com.kbi.factory.domain.model.RunId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/** The builds of runs in PostgreSQL, as the factory steps see them. */
public final class BuildStoreAdapter implements BuildStore {

  private static final String ACTOR = "system:orchestrator";

  /** Far more alarms than a run clears: the query stays bounded. */
  private static final Limit MOST = Limit.of(10_000);

  private final CodeBuildRepository builds;
  private final CodeReviewRepository reviews;
  private final SandboxRunnerRepository runner;
  private final ClearedAlarmRepository alarms;
  private final TransactionOperations transactions;

  /** Reads and queues builds through the repositories. */
  public BuildStoreAdapter(
      CodeBuildRepository builds,
      CodeReviewRepository reviews,
      SandboxRunnerRepository runner,
      ClearedAlarmRepository alarms,
      TransactionOperations transactions) {
    this.alarms = alarms;
    this.builds = builds;
    this.reviews = reviews;
    this.runner = runner;
    this.transactions = transactions;
  }

  @Override
  public Optional<CodeBuild> latest(RunId runId) {
    return builds
        .findFirstByRunIdOrderByVersionNumberDescCreatedAtDesc(runId.value())
        .map(BuildMapper::toBuild);
  }

  @Override
  public int outages(RunId runId, int codeVersion) {
    return builds.outagesSinceResume(runId.value(), codeVersion);
  }

  @Override
  public Optional<CodeReview> review(UUID buildId) {
    return reviews.findById(buildId).map(ReviewMapper::toReview);
  }

  @Override
  public Optional<CodeReview> latestReview(RunId runId) {
    return reviews
        .findFirstByRunIdOrderByVersionNumberDescCreatedAtDesc(runId.value())
        .map(ReviewMapper::toReview);
  }

  @Override
  public List<ClearedAlarm> clearedAlarms(RunId runId) {
    return alarms.findByRunIdOrderByCreatedAtAscAlarmIdAsc(runId.value(), MOST).stream()
        .map(row ->
            new ClearedAlarm(
                row.getAlarmId(),
                row.getCodeVersionNumber(),
                row.getAlarmSummary(),
                row.getReason(),
                row.getCreatedBy(),
                row.getCreatedAt()))
        .toList();
  }

  @Override
  public void add(CodeBuild build) {
    transactions.executeWithoutResult(status ->
        builds.save(
            new CodeBuildEntity(
                build.id(),
                build.projectId().value(),
                build.runId().value(),
                build.codeVersion(),
                build.times().availableAt(),
                ACTOR)));
  }

  @Override
  public Optional<Instant> runnerSeen() {
    return runner.findById(1).map(SandboxRunnerEntity::getSeenAt);
  }
}
