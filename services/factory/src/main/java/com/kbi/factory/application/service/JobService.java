package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.JobSettlementCommand;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.model.result.ClaimedJob;
import com.kbi.factory.application.model.result.StepOutcome;
import com.kbi.factory.application.port.in.RenewJobLeasesUseCase;
import com.kbi.factory.application.port.in.RunDueJobsUseCase;
import com.kbi.factory.application.port.out.StepExecutor;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.JobSettings;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.domain.exception.ConcurrentRunChangeException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunState;
import com.kbi.factory.domain.model.RunTransition;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs the factory steps from the job queue. A step runs at least once; its effect is written with
 * the job's end and only while this worker still holds the job, so it is applied once.
 */
public final class JobService implements RunDueJobsUseCase, RenewJobLeasesUseCase {

  /** The actor of a change that no person asked for. */
  static final String ACTOR = "system:orchestrator";

  private static final Logger LOG = LoggerFactory.getLogger(JobService.class);

  /** At most this many jobs in one pass, so one pass ends. */
  private static final int JOBS_PER_PASS = 100;

  private final RunPorts ports;
  private final StepExecutor executor;
  private final ScaffoldWork scaffolding;
  private final CodeBuilding building;
  private final AuditTrail audit;
  private final JobSettings settings;

  /** Wires the worker to its ports and limits. */
  public JobService(
      RunPorts ports,
      StepExecutor executor,
      ScaffoldWork scaffolding,
      CodeBuilding building,
      AuditPorts auditPorts,
      JobSettings settings) {
    this.scaffolding = scaffolding;
    this.building = building;
    this.ports = ports;
    this.executor = executor;
    this.audit = new AuditTrail(auditPorts);
    this.settings = settings;
  }

  @Override
  public int runDueJobs() {
    int taken = 0;
    while (taken < JOBS_PER_PASS) {
      Instant now = audit.now();
      Optional<ClaimedJob> job = ports.jobs().claim(now, now.plus(settings.lease()));
      if (job.isEmpty()) {
        break;
      }
      taken++;
      if (job.get().abandoned()) {
        ports.metrics().jobRetried();
      }
      run(job.get());
    }
    return taken;
  }

  @Override
  public void renewLeases() {
    Instant now = audit.now();
    // A step that runs longer than any step may is left to expire.
    ports.jobs().renewLeases(now.minus(settings.maxStepDuration()), now.plus(settings.lease()));
  }

  private void run(ClaimedJob job) {
    Optional<Run> found =
        ports
            .runs()
            .find(job.projectId(), job.runId())
            .filter(run -> run.state() == RunState.FACTORY_RUNNING);
    if (found.isEmpty()) {
      // A stop cancels the jobs of its run, so there is nothing left to do for this one.
      return;
    }
    Run run = found.get();
    // A holder that stopped responding used up an attempt, counted by the claim of its job.
    int failed = ports.jobs().failedAttempts(job.runId(), job.step());
    if (failed >= settings.maxAttempts()) {
      pause(run, job, false, null);
      return;
    }
    StepOutcome outcome;
    try {
      outcome =
          switch (job.step()) {
            case SCAFFOLD -> scaffolding.scaffold(run);
            case BUILD -> building.build(run);
            case CHECK_SUBMISSION, DELIVER -> executor.execute(run, job.step());
          };
    } catch (RuntimeException e) {
      LOG.atWarn()
          .addKeyValue("run.id", job.runId().value())
          .addKeyValue("run.step", job.step())
          .setCause(e)
          .log("factory step failed");
      fail(run, job, failed + 1);
      return;
    }
    apply(run, job, outcome, failed);
  }

  private void apply(Run run, ClaimedJob job, StepOutcome outcome, int failed) {
    Duration again = outcome.again();
    if (again != null) {
      Instant now = audit.now();
      ports.jobs().defer(job, now, now.plus(again));
    } else if (outcome.failed() && failed + 1 >= settings.maxAttempts()) {
      pause(run, job, true, outcome.note());
    } else {
      finish(run, job, Objects.requireNonNull(outcome.event()), outcome.failed(), outcome.note());
    }
  }

  private void fail(Run run, ClaimedJob job, int failedNow) {
    if (failedNow >= settings.maxAttempts()) {
      pause(run, job, true, null);
      return;
    }
    Instant now = audit.now();
    ports.jobs().retry(job, now, now.plus(settings.retryDelay()));
    ports.metrics().jobRetried();
  }

  private void pause(Run run, ClaimedJob job, boolean failed, @Nullable String note) {
    finish(run, job, RunEvent.LIMIT_REACHED, failed, note);
  }

  private void finish(
      Run before, ClaimedJob job, RunEvent event, boolean failed, @Nullable String note) {
    Instant now = audit.now();
    Run after = before.on(event, now);
    AuditEvent recorded =
        audit.event(ACTOR, after.projectId(), action(after.state()), RunChanges.target(after), now);
    try {
      ports
          .runs()
          .apply(
              new RunChangeCommand(
                  after,
                  RunTransition.of(before, event, after, ACTOR).withNote(note),
                  recorded,
                  null,
                  new JobSettlementCommand(job, failed),
                  null,
                  false));
    } catch (ConcurrentRunChangeException e) {
      // The run was stopped, or another worker took the job over: this result is not applied.
      LOG.atInfo()
          .addKeyValue("run.id", before.id().value())
          .addKeyValue("run.step", job.step())
          .setCause(e)
          .log("factory step result discarded");
      return;
    }
    audit.published(recorded);
    if (after.state() == RunState.PAUSED) {
      ports.metrics().runPaused();
    }
  }

  private static AuditAction action(RunState state) {
    return switch (state) {
      case PAUSED -> AuditAction.RUN_PAUSED;
      case COMPLETED -> AuditAction.RUN_COMPLETED;
      default -> AuditAction.RUN_ADVANCED;
    };
  }
}
