package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.NewRunCommand;
import com.kbi.factory.application.model.command.StartRunCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.query.ListRunsQuery;
import com.kbi.factory.application.model.query.RunHistoryQuery;
import com.kbi.factory.application.model.result.RunHistoryPage;
import com.kbi.factory.application.model.result.RunPage;
import com.kbi.factory.application.port.in.ApproveRunUseCase;
import com.kbi.factory.application.port.in.ClaimRunUseCase;
import com.kbi.factory.application.port.in.GetRunUseCase;
import com.kbi.factory.application.port.in.ListRunsUseCase;
import com.kbi.factory.application.port.in.ReadRunHistoryUseCase;
import com.kbi.factory.application.port.in.StartRunUseCase;
import com.kbi.factory.application.port.in.StopRunUseCase;
import com.kbi.factory.application.port.in.SubmitRunWorkUseCase;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.domain.exception.ConcurrentRunChangeException;
import com.kbi.factory.domain.exception.InputVersionNotFoundException;
import com.kbi.factory.domain.exception.RunNotFoundException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.RunTransition;
import java.time.Instant;
import java.util.List;

/** The run use cases of a project (PRD-003). */
public final class RunService
    implements StartRunUseCase,
        GetRunUseCase,
        ListRunsUseCase,
        ReadRunHistoryUseCase,
        StopRunUseCase,
        ApproveRunUseCase,
        ClaimRunUseCase,
        SubmitRunWorkUseCase {

  /** A stop that meets a concurrent change reads the run again this often. */
  private static final int STOP_ATTEMPTS = 5;

  private final RunPorts ports;
  private final ProjectAccess access;
  private final AuditTrail audit;
  private final RunChanges changes;
  private final int maxActiveRuns;

  /** Wires the use cases to their ports; {@code maxActiveRuns} is the most per project. */
  public RunService(
      RunPorts ports, AccessPorts accessPorts, AuditPorts auditPorts, int maxActiveRuns) {
    this.ports = ports;
    this.access = new ProjectAccess(accessPorts.projects(), accessPorts.metrics());
    this.audit = new AuditTrail(auditPorts);
    this.changes = new RunChanges(ports.runs(), this.audit);
    this.maxActiveRuns = maxActiveRuns;
  }

  @Override
  public Run start(Caller caller, StartRunCommand command) {
    ProjectId projectId = command.projectId();
    access.requireDeveloper(caller, projectId);
    // The page of one version after the one before it: the metadata, without the content.
    if (ports.inputs().list(projectId, command.inputVersion() - 1, 1).stream()
        .noneMatch(input -> input.number() == command.inputVersion())) {
      throw new InputVersionNotFoundException();
    }
    Instant now = audit.now();
    Run created =
        Run.created(RunId.random(), projectId, command.inputVersion(), caller.subject(), now);
    Run started = created.on(RunEvent.START, now);
    AuditEvent event = changes.event(caller.subject(), started, AuditAction.RUN_STARTED, now);
    Run stored =
        ports
            .runs()
            .create(
                new NewRunCommand(
                    started,
                    RunTransition.of(created, RunEvent.START, started, caller.subject()),
                    maxActiveRuns),
                event);
    audit.published(event);
    ports.metrics().runStarted();
    return stored;
  }

  @Override
  public Run get(Caller caller, ProjectId projectId, RunId runId) {
    access.requireMember(caller, projectId);
    return require(projectId, runId);
  }

  @Override
  public RunPage list(Caller caller, ListRunsQuery query) {
    access.requireMember(caller, query.projectId());
    // One more than the page tells whether another page follows.
    List<Run> found = ports.runs().list(query.projectId(), query.beforeNumber(), query.limit() + 1);
    if (found.size() <= query.limit()) {
      return new RunPage(found, null);
    }
    List<Run> page = found.subList(0, query.limit());
    return new RunPage(page, page.get(page.size() - 1).number());
  }

  @Override
  public RunHistoryPage history(Caller caller, RunHistoryQuery query) {
    access.requireMember(caller, query.projectId());
    require(query.projectId(), query.runId());
    List<RunTransition> found =
        ports.runs().history(query.runId(), query.afterNumber(), query.limit() + 1);
    if (found.size() <= query.limit()) {
      return new RunHistoryPage(found, null);
    }
    List<RunTransition> page = found.subList(0, query.limit());
    return new RunHistoryPage(page, page.get(page.size() - 1).number());
  }

  @Override
  public Run stop(Caller caller, ProjectId projectId, RunId runId) {
    access.requireDeveloperOrAdministrator(caller, projectId);
    ConcurrentRunChangeException last = new ConcurrentRunChangeException();
    for (int attempt = 0; attempt < STOP_ATTEMPTS; attempt++) {
      try {
        return changes.apply(caller, require(projectId, runId), RunEvent.STOP, null);
      } catch (ConcurrentRunChangeException e) {
        // The run moved on while it was read; the stop applies to where it is now.
        last = e;
      }
    }
    throw last;
  }

  @Override
  public Run approve(Caller caller, ProjectId projectId, RunId runId) {
    access.requireApprover(caller, projectId);
    return changes.apply(caller, require(projectId, runId), RunEvent.APPROVE, FactoryStep.DELIVER);
  }

  @Override
  public Run claim(Caller caller, ProjectId projectId, RunId runId) {
    access.requireDeveloper(caller, projectId);
    return changes.apply(caller, require(projectId, runId), RunEvent.CLAIM, null);
  }

  @Override
  public Run submitWork(Caller caller, ProjectId projectId, RunId runId) {
    access.requireDeveloper(caller, projectId);
    return changes.apply(
        caller, require(projectId, runId), RunEvent.SUBMIT, FactoryStep.CHECK_SUBMISSION);
  }

  private Run require(ProjectId projectId, RunId runId) {
    return ports.runs().find(projectId, runId).orElseThrow(RunNotFoundException::new);
  }
}
