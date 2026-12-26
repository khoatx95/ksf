package com.kbi.etl.application.service;

import com.kbi.etl.application.model.result.ClaimedRun;
import com.kbi.etl.application.model.result.StepContext;
import com.kbi.etl.application.model.result.StepResult;
import com.kbi.etl.application.port.in.WorkRunsUseCase;
import com.kbi.etl.application.port.out.JobRunner;
import com.kbi.etl.application.service.ports.RunPorts;
import com.kbi.etl.application.service.ports.WorkerSettings;
import com.kbi.etl.domain.exception.ConflictException;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.Cursor;
import com.kbi.etl.domain.model.JobDefinition;
import com.kbi.etl.domain.model.JobKind;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunEvent;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Works on runs, step by step (PRD-016 FR-004, FR-005). A step's result is stored only while this
 * worker holds the lease of the run, so a step that two workers ran is committed once.
 */
public final class RunWorker implements WorkRunsUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(RunWorker.class);

  private final RunPorts ports;
  private final Map<JobKind, JobRunner> runners;
  private final Clock clock;
  private final WorkerSettings settings;
  private final Set<UUID> held = ConcurrentHashMap.newKeySet();

  /** Works on the kinds of job that have a runner. */
  public RunWorker(
      RunPorts ports, Collection<JobRunner> runners, Clock clock, WorkerSettings settings) {
    this.ports = ports;
    this.runners =
        runners.stream().collect(Collectors.toUnmodifiableMap(JobRunner::kind, runner -> runner));
    this.clock = clock;
    this.settings = settings;
  }

  @Override
  public boolean workOnNext() {
    if (runners.isEmpty()) {
      return false;
    }
    Instant now = now();
    Optional<ClaimedRun> claimed =
        ports.queue().claim(runners.keySet(), settings.name(), now, now.plus(settings.lease()));
    if (claimed.isPresent()) {
      UUID lease = claimed.get().lease();
      held.add(lease);
      try {
        work(claimed.get(), now);
      } finally {
        // A run left behind by an error is then taken over like that of a lost worker.
        held.remove(lease);
      }
    }
    return claimed.isPresent();
  }

  @Override
  public void renewLeases() {
    Set<UUID> leases = Set.copyOf(held);
    if (leases.isEmpty()) {
      return;
    }
    Instant now = now();
    ports.queue().renew(leases, now.minus(settings.maxStepDuration()), now.plus(settings.lease()));
  }

  private void work(ClaimedRun claimed, Instant claimedAt) {
    Run run = claimed.run();
    JobDefinition job = ports.jobs().findVersion(run.job(), run.definitionVersion()).orElseThrow();
    JobRunner runner = Objects.requireNonNull(runners.get(job.kind()));
    if (claimedAt.equals(run.startedAt())) {
      ports.metrics().started(job.kind(), run, claimedAt);
    }
    Optional<ClaimedRun> current = Optional.of(claimed);
    while (current.isPresent()) {
      current = step(current.get(), job, runner);
    }
  }

  /** Runs one step; empty when the run ended or this worker lost it. */
  private Optional<ClaimedRun> step(ClaimedRun claimed, JobDefinition job, JobRunner runner) {
    Run run = claimed.run();
    String cursor = ports.cursors().find(run.job()).map(Cursor::position).orElse(null);
    StepResult result;
    try {
      result = runner.run(new StepContext(job, run, run.progress().committedSteps() + 1, cursor));
    } catch (RuntimeException e) {
      return Thread.interrupted() ? handBack(run, claimed.lease()) : failed(claimed, job, e);
    }
    boolean stopping = Thread.interrupted();
    Run next = run.with(run.progress().committed(result.checkpoint()));
    if (!ports.queue().commit(claimed, next.progress(), now())) {
      return lost(run);
    }
    if (!result.last()) {
      return stopping
          ? handBack(next, claimed.lease())
          : Optional.of(new ClaimedRun(next, claimed.lease()));
    }
    finish(next, RunEvent.COMPLETE, claimed.lease(), next.movesCursor() ? result.cursor() : null);
    return Optional.empty();
  }

  private Optional<ClaimedRun> failed(ClaimedRun claimed, JobDefinition job, RuntimeException e) {
    Run run = claimed.run();
    LOG.atWarn()
        .addKeyValue("job.name", run.job().value())
        .addKeyValue("run.id", run.id())
        .addKeyValue("run.step", run.progress().committedSteps() + 1)
        .setCause(e)
        .log("a step failed");
    // Only the message of a runner's own refusal is known to hold no credential.
    String reason =
        e instanceof StepFailedException
            ? Objects.requireNonNullElse(e.getMessage(), "The step failed")
            : "Unexpected failure: " + e.getClass().getSimpleName();
    Run next = run.with(run.progress().failed(reason));
    if (next.progress().attempts() >= settings.maxAttempts()) {
      if (finish(next, RunEvent.ATTEMPTS_EXHAUSTED, claimed.lease(), null)) {
        ports.metrics().failed(job.kind());
      }
      return Optional.empty();
    }
    if (!ports.queue().retry(claimed, next.progress(), now())) {
      return lost(run);
    }
    if (!pause(next)) {
      return handBack(next, claimed.lease());
    }
    return Optional.of(new ClaimedRun(next, claimed.lease()));
  }

  /** Waits before the next attempt; false when the service is stopping. */
  private boolean pause(Run run) {
    try {
      Thread.sleep(settings.retryDelay().multipliedBy(1L << (run.progress().attempts() - 1)));
      return true;
    } catch (InterruptedException e) {
      LOG.debug("The wait was cut short", e);
      return false;
    }
  }

  /** Gives the run to another worker at once because this service is stopping. */
  private Optional<ClaimedRun> handBack(Run run, UUID lease) {
    finish(run, RunEvent.WORKER_LOST, lease, null);
    Thread.currentThread().interrupt();
    return Optional.empty();
  }

  private boolean finish(Run run, RunEvent event, UUID lease, @Nullable String cursor) {
    Instant now = now();
    Run after = run.on(event, now);
    try {
      ports.runs().apply(RunPlanner.change(run, event, after, lease, cursor, now));
    } catch (ConflictException e) {
      LOG.atInfo().addKeyValue("run.id", run.id()).setCause(e).log("the run was taken away");
      return false;
    }
    LOG.atInfo()
        .addKeyValue("job.name", run.job().value())
        .addKeyValue("run.id", run.id())
        .addKeyValue("run.state", after.state())
        .log("the worker let go of the run");
    return true;
  }

  private static Optional<ClaimedRun> lost(Run run) {
    LOG.atInfo().addKeyValue("run.id", run.id()).log("the run was stopped or taken away");
    return Optional.empty();
  }

  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MICROS);
  }
}
