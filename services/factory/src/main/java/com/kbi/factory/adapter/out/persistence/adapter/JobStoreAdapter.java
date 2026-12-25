package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.RunJobEntity;
import com.kbi.factory.adapter.out.persistence.entity.RunStepEntity;
import com.kbi.factory.adapter.out.persistence.entity.RunStepKey;
import com.kbi.factory.adapter.out.persistence.repository.RunJobRepository;
import com.kbi.factory.adapter.out.persistence.repository.RunStepRepository;
import com.kbi.factory.application.model.result.ClaimedJob;
import com.kbi.factory.application.port.out.JobStore;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/** The job queue in PostgreSQL, for one worker: this instance of the service. */
public final class JobStoreAdapter implements JobStore {

  private static final String ACTOR = "system:orchestrator";

  /** How many candidates one claim looks at before it leaves the rest to the next one. */
  private static final Limit CANDIDATES = Limit.of(10);

  private final UUID workerId = UUID.randomUUID();
  private final RunJobRepository jobs;
  private final RunStepRepository steps;
  private final TransactionOperations transactions;

  /** Takes jobs from the queue of the repositories. */
  public JobStoreAdapter(
      RunJobRepository jobs, RunStepRepository steps, TransactionOperations transactions) {
    this.jobs = jobs;
    this.steps = steps;
    this.transactions = transactions;
  }

  @Override
  public Optional<ClaimedJob> claim(Instant now, Instant leasedUntil) {
    for (RunJobEntity candidate : jobs.findClaimable(now, CANDIDATES)) {
      Optional<ClaimedJob> claimed =
          Objects.requireNonNull(transactions.execute(status -> take(candidate, now, leasedUntil)));
      if (claimed.isPresent()) {
        return claimed;
      }
    }
    return Optional.empty();
  }

  @Override
  public void retry(ClaimedJob job, Instant now, Instant availableAt) {
    transactions.executeWithoutResult(status -> {
      if (jobs.release(job.id(), job.leaseToken(), "QUEUED", availableAt, now, ACTOR) == 1) {
        steps.recordFailure(job.runId().value(), job.step().name(), now, ACTOR);
      }
    });
  }

  @Override
  public void defer(ClaimedJob job, Instant now, Instant availableAt) {
    transactions.executeWithoutResult(
        status -> jobs.release(job.id(), job.leaseToken(), "QUEUED", availableAt, now, ACTOR));
  }

  @Override
  public int failedAttempts(RunId runId, FactoryStep step) {
    return steps
        .findById(new RunStepKey(runId.value(), step.name()))
        .map(RunStepEntity::getFailedAttempts)
        .orElse(0);
  }

  @Override
  public void renewLeases(Instant claimedAfter, Instant leasedUntil) {
    transactions.executeWithoutResult(status -> jobs.renew(workerId, claimedAfter, leasedUntil));
  }

  private Optional<ClaimedJob> take(RunJobEntity candidate, Instant now, Instant leasedUntil) {
    UUID token = UUID.randomUUID();
    String found = candidate.getJobStatus();
    if (jobs.claim(candidate.getId(), found, token, workerId, now, leasedUntil, ACTOR) == 0) {
      return Optional.empty();
    }
    boolean abandoned = "RUNNING".equals(found);
    if (abandoned) {
      steps.recordFailure(candidate.getRunId(), candidate.getStepName(), now, ACTOR);
    }
    return Optional.of(
        new ClaimedJob(
            candidate.getId(),
            new ProjectId(candidate.getProjectId()),
            new RunId(candidate.getRunId()),
            FactoryStep.valueOf(candidate.getStepName()),
            token,
            abandoned));
  }
}
