package com.kbi.etl.application.service;

import com.kbi.etl.application.model.command.NewRunCommand;
import com.kbi.etl.application.model.command.RunChangeCommand;
import com.kbi.etl.application.model.result.JobSchedule;
import com.kbi.etl.application.port.in.PlanRunsUseCase;
import com.kbi.etl.application.service.ports.RunPorts;
import com.kbi.etl.domain.exception.ConflictException;
import com.kbi.etl.domain.model.DateRange;
import com.kbi.etl.domain.model.JobDefinition;
import com.kbi.etl.domain.model.JobName;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunEvent;
import com.kbi.etl.domain.model.RunProgress;
import com.kbi.etl.domain.model.RunState;
import com.kbi.etl.domain.model.RunTransition;
import com.kbi.etl.domain.model.RunTrigger;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Queues due runs and frees the runs of lost workers (PRD-016 FR-001, FR-002, FR-004, FR-007). */
public final class RunPlanner implements PlanRunsUseCase {

  /** The actor of a change that no person asked for. */
  static final String ACTOR = "system:orchestrator";

  private static final Logger LOG = LoggerFactory.getLogger(RunPlanner.class);
  private static final int PAGE = 100;

  private final RunPorts ports;
  private final Clock clock;
  private final int maxAttempts;

  /** Plans with the stores. */
  public RunPlanner(RunPorts ports, Clock clock, int maxAttempts) {
    this.ports = ports;
    this.clock = clock;
    this.maxAttempts = maxAttempts;
  }

  /** A new run that waits for a worker. */
  static Run queued(
      JobDefinition job,
      RunTrigger trigger,
      @Nullable DateRange range,
      @Nullable Instant scheduledFor,
      Instant now) {
    return new Run(
        UUID.randomUUID(),
        job.name(),
        job.version(),
        trigger,
        range,
        RunState.QUEUED,
        RunProgress.NONE,
        scheduledFor,
        now,
        null,
        null);
  }

  @Override
  public void plan() {
    freeAbandoned();
    String after = null;
    List<JobDefinition> page;
    do {
      page = ports.jobs().list(PAGE, after);
      for (JobDefinition job : page) {
        planSafely(job);
        after = job.name().value();
      }
    } while (page.size() == PAGE);
  }

  /** One job that cannot be planned does not keep the others from running. */
  private void planSafely(JobDefinition job) {
    try {
      planJob(job);
    } catch (RuntimeException e) {
      LOG.atError()
          .addKeyValue("job.name", job.name().value())
          .setCause(e)
          .log("a job cannot be planned");
    }
  }

  private void planJob(JobDefinition job) {
    Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    String cron = job.schedule();
    if (cron != null) {
      planSchedule(job, cron, now);
    } else if (job.enabled() && !job.dependsOn().isEmpty()) {
      planAfterDependencies(job, now);
    }
  }

  private void planSchedule(JobDefinition job, String cron, Instant now) {
    Optional<Instant> next = ports.calendar().next(cron, now);
    if (next.isEmpty()) {
      return;
    }
    Optional<JobSchedule> known =
        ports.schedules().find(job.name()).filter(schedule -> schedule.cron().equals(cron));
    boolean due = known.isPresent() && !known.get().nextFireAt().isAfter(now);
    if (known.isEmpty() || (due && !job.enabled())) {
      // A new or changed schedule starts from now; a disabled job misses its times.
      ports.schedules().put(new JobSchedule(job.name(), cron, next.get()), now);
    } else if (due) {
      // Times missed during an outage or a long run collapse into this one run (FR-002).
      Instant scheduledFor = known.get().nextFireAt();
      create(
          job,
          queued(job, RunTrigger.SCHEDULE, null, scheduledFor, now),
          List.of(),
          new NewRunCommand.ScheduleAdvance(scheduledFor, next.get()));
    }
  }

  private void planAfterDependencies(JobDefinition job, Instant now) {
    List<UUID> inputs = new ArrayList<>();
    for (JobName dependency : job.dependsOn()) {
      Optional<Run> latest =
          ports
              .runs()
              .latest(dependency)
              .filter(run -> run.state() == RunState.COMPLETED)
              .filter(run -> !ports.runs().isRead(job.name(), run.id()));
      if (latest.isEmpty()) {
        return;
      }
      inputs.add(latest.get().id());
    }
    create(job, queued(job, RunTrigger.DEPENDENCY, null, null, now), inputs, null);
  }

  private void create(
      JobDefinition job,
      Run run,
      List<UUID> inputs,
      NewRunCommand.@Nullable ScheduleAdvance advance) {
    if (ports.runs().create(new NewRunCommand(run, job.kind(), ACTOR, inputs, advance, null))) {
      LOG.atInfo()
          .addKeyValue("job.name", run.job().value())
          .addKeyValue("run.id", run.id())
          .addKeyValue("run.trigger", run.trigger())
          .log("run queued");
    }
  }

  private void freeAbandoned() {
    Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    for (Run run : ports.queue().abandoned(now, PAGE)) {
      // The silent worker used up an attempt, so a step that kills workers ends as well.
      Run failed = run.with(run.progress().failed("The worker stopped responding"));
      RunEvent event =
          failed.progress().attempts() >= maxAttempts
              ? RunEvent.ATTEMPTS_EXHAUSTED
              : RunEvent.WORKER_LOST;
      Run after = failed.on(event, now);
      try {
        ports.runs().apply(change(run, event, after, null, null, now));
      } catch (ConflictException e) {
        LOG.atInfo().addKeyValue("run.id", run.id()).setCause(e).log("the run moved on by itself");
        continue;
      }
      if (after.state() == RunState.FAILED) {
        countFailure(ports, run);
      }
      LOG.atWarn()
          .addKeyValue("run.id", run.id())
          .addKeyValue("run.state", after.state())
          .log("a worker stopped responding");
    }
  }

  /** A transition that the service itself makes. */
  static RunChangeCommand change(
      Run before,
      RunEvent event,
      Run after,
      @Nullable UUID lease,
      @Nullable String cursor,
      Instant now) {
    return new RunChangeCommand(
        before.state(),
        after,
        new RunTransition(
            before.state(), event, after.state(), ACTOR, after.progress().failure(), now),
        lease,
        cursor,
        null);
  }

  /** Counts a failed run under the kind of its job. */
  static void countFailure(RunPorts ports, Run run) {
    ports
        .jobs()
        .findVersion(run.job(), run.definitionVersion())
        .ifPresent(job -> ports.metrics().failed(job.kind()));
  }
}
