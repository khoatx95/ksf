package com.kbi.etl.application.service;

import com.kbi.etl.application.model.command.NewRunCommand;
import com.kbi.etl.application.model.command.RunChangeCommand;
import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.application.model.result.RunDetails;
import com.kbi.etl.application.port.in.ChangeRunUseCase;
import com.kbi.etl.application.port.in.ReadRunsUseCase;
import com.kbi.etl.application.port.in.StartRunUseCase;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.application.service.ports.RunPorts;
import com.kbi.etl.domain.exception.ConflictException;
import com.kbi.etl.domain.exception.ResourceNotFoundException;
import com.kbi.etl.domain.model.AuditAction;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.DateRange;
import com.kbi.etl.domain.model.JobDefinition;
import com.kbi.etl.domain.model.JobName;
import com.kbi.etl.domain.model.Role;
import com.kbi.etl.domain.model.Run;
import com.kbi.etl.domain.model.RunEvent;
import com.kbi.etl.domain.model.RunState;
import com.kbi.etl.domain.model.RunTransition;
import com.kbi.etl.domain.model.RunTrigger;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What people do with runs (PRD-016 FR-001, FR-003, FR-006). */
public final class RunService implements StartRunUseCase, ReadRunsUseCase, ChangeRunUseCase {

  private static final Map<RunEvent, AuditAction> ACTIONS =
      Map.of(
          RunEvent.STOP, AuditAction.RUN_STOPPED,
          RunEvent.RESTART, AuditAction.RUN_RESTARTED,
          RunEvent.ABANDON, AuditAction.RUN_ABANDONED);

  private final RunPorts ports;
  private final AuditTrail audit;

  /** Keeps runs in the stores. */
  public RunService(RunPorts ports, AuditPorts audit) {
    this.ports = ports;
    this.audit = new AuditTrail(audit);
  }

  @Override
  public Run start(Caller caller, JobName name, @Nullable DateRange range) {
    caller.require(Role.OPERATOR);
    JobDefinition job =
        ports.jobs().find(name).orElseThrow(() -> new ResourceNotFoundException("Job"));
    if (!job.enabled()) {
      throw new ConflictException("JOB_DISABLED", "The job is disabled");
    }
    List<UUID> inputs =
        job.dependsOn().stream()
            .map(dependency ->
                ports
                    .runs()
                    .latest(dependency)
                    .filter(run -> run.state() == RunState.COMPLETED)
                    .orElseThrow(() ->
                        new ConflictException(
                            "DEPENDENCY_NOT_READY",
                            "The latest run of " + dependency.value() + " has not completed"))
                    .id())
            .toList();
    RunTrigger trigger = range == null ? RunTrigger.OPERATOR : RunTrigger.BACKFILL;
    Run run = RunPlanner.queued(job, trigger, range, null, audit.now());
    AuditEvent event =
        audit.event(
            caller.subject(),
            range == null ? AuditAction.RUN_REQUESTED : AuditAction.BACKFILL_REQUESTED,
            target(run),
            run.createdAt());
    if (!ports
        .runs()
        .create(new NewRunCommand(run, job.kind(), caller.subject(), inputs, null, event))) {
      throw new ConflictException("RUN_LIVE", "The job has a live run");
    }
    audit.published(event);
    return run;
  }

  @Override
  public RunDetails read(Caller caller, UUID id) {
    caller.require(Role.READER);
    return new RunDetails(find(id), ports.runs().history(id));
  }

  private Run find(UUID id) {
    return ports.runs().find(id).orElseThrow(() -> new ResourceNotFoundException("Run"));
  }

  @Override
  public Page<Run> list(Caller caller, JobName job, PageQuery query) {
    caller.require(Role.READER);
    if (ports.jobs().find(job).isEmpty()) {
      throw new ResourceNotFoundException("Job");
    }
    return Page.of(
        ports.runs().list(job, query.limit() + 1, query.after()),
        query.limit(),
        ports.runs()::position);
  }

  @Override
  public Run change(Caller caller, UUID id, RunEvent event) {
    caller.require(Role.OPERATOR);
    AuditAction action = ACTIONS.get(event);
    if (action == null) {
      throw new IllegalArgumentException("Not an event of a person: " + event);
    }
    Run before = find(id);
    Instant now = audit.now();
    Run after = before.on(event, now);
    if (event == RunEvent.RESTART && before.movesCursor() && !isLatest(before)) {
      throw new ConflictException(
          "NEWER_RUN", "The job ran again since; start a new run so the cursor cannot move back");
    }
    AuditEvent recorded = audit.event(caller.subject(), action, target(before), now);
    ports
        .runs()
        .apply(
            new RunChangeCommand(
                before.state(),
                after,
                new RunTransition(
                    before.state(), event, after.state(), caller.subject(), null, now),
                null,
                null,
                recorded));
    audit.published(recorded);
    return after;
  }

  private boolean isLatest(Run run) {
    return ports
        .runs()
        .latest(run.job())
        .filter(latest -> latest.id().equals(run.id()))
        .isPresent();
  }

  private static String target(Run run) {
    return "job/" + run.job().value() + "/run/" + run.id();
  }
}
