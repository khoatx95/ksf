package com.kbi.etl.application.service;

import com.kbi.etl.application.model.identity.Caller;
import com.kbi.etl.application.model.query.PageQuery;
import com.kbi.etl.application.model.result.Page;
import com.kbi.etl.application.port.in.ReadJobsUseCase;
import com.kbi.etl.application.port.in.ResetCursorUseCase;
import com.kbi.etl.application.port.in.SaveJobUseCase;
import com.kbi.etl.application.service.ports.AuditPorts;
import com.kbi.etl.application.service.ports.RunPorts;
import com.kbi.etl.domain.exception.ResourceNotFoundException;
import com.kbi.etl.domain.model.AuditAction;
import com.kbi.etl.domain.model.AuditEvent;
import com.kbi.etl.domain.model.Cursor;
import com.kbi.etl.domain.model.JobDefinition;
import com.kbi.etl.domain.model.JobKind;
import com.kbi.etl.domain.model.JobName;
import com.kbi.etl.domain.model.Role;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** The jobs and their cursors (PRD-016). */
public final class JobService implements SaveJobUseCase, ReadJobsUseCase, ResetCursorUseCase {

  private final RunPorts ports;
  private final AuditTrail audit;

  /** Keeps jobs in the stores. */
  public JobService(RunPorts ports, AuditPorts audit) {
    this.ports = ports;
    this.audit = new AuditTrail(audit);
  }

  @Override
  public JobDefinition save(Caller caller, JobDefinition definition) {
    caller.require(Role.ADMINISTRATOR);
    if (!definition.kind().isDefinedByHand() || definition.name().source().isPresent()) {
      throw JobDefinition.invalid("The job of a source comes from the source registry");
    }
    String schedule = definition.schedule();
    if (schedule != null && !ports.calendar().isValid(schedule)) {
      throw JobDefinition.invalid("The schedule is a cron expression of five fields");
    }
    refuseIncomplete(definition);
    refuseCycle(definition);
    AuditEvent event =
        audit.event(
            caller.subject(),
            AuditAction.JOB_SAVED,
            "job/" + definition.name().value() + "/" + definition.version(),
            audit.now());
    ports.jobs().save(definition, event);
    audit.published(event);
    return definition;
  }

  private static void refuseIncomplete(JobDefinition definition) {
    if (definition.kind() == JobKind.TRANSFORM && !definition.options().containsKey("dataset")) {
      throw JobDefinition.invalid("A job that transforms names its dataset in its options");
    }
  }

  private void refuseCycle(JobDefinition definition) {
    Deque<JobName> open = new ArrayDeque<>(definition.dependsOn());
    Set<JobName> seen = new HashSet<>();
    while (!open.isEmpty()) {
      JobName next = open.pop();
      if (next.equals(definition.name())) {
        throw JobDefinition.invalid("The dependencies lead back to the job");
      }
      if (seen.add(next)) {
        open.addAll(
            ports
                .jobs()
                .find(next)
                .orElseThrow(() -> JobDefinition.invalid("There is no job " + next.value()))
                .dependsOn());
      }
    }
  }

  @Override
  public JobDefinition read(Caller caller, JobName name) {
    caller.require(Role.READER);
    return find(name);
  }

  private JobDefinition find(JobName name) {
    return ports.jobs().find(name).orElseThrow(() -> new ResourceNotFoundException("Job"));
  }

  @Override
  public Page<JobDefinition> list(Caller caller, PageQuery query) {
    caller.require(Role.READER);
    return Page.of(
        ports.jobs().list(query.limit() + 1, query.after()),
        query.limit(),
        job -> job.name().value());
  }

  @Override
  public Cursor cursor(Caller caller, JobName name) {
    caller.require(Role.READER);
    find(name);
    return ports.cursors().find(name).orElseThrow(() -> new ResourceNotFoundException("Cursor"));
  }

  @Override
  public Cursor reset(Caller caller, JobName name, @Nullable String position) {
    caller.require(Role.OPERATOR);
    find(name);
    Cursor cursor = new Cursor(name, position, audit.now(), caller.subject());
    AuditEvent event =
        audit.event(
            caller.subject(),
            AuditAction.CURSOR_RESET,
            "job/" + name.value() + "/cursor",
            cursor.changedAt());
    ports.cursors().reset(cursor, event);
    audit.published(event);
    return cursor;
  }
}
