package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.CreateProjectCommand;
import com.kbi.factory.application.model.command.SetProjectMembersCommand;
import com.kbi.factory.application.model.command.UpdateProjectSettingsCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.query.ListProjectsQuery;
import com.kbi.factory.application.model.result.ProjectPage;
import com.kbi.factory.application.model.result.ProjectSummary;
import com.kbi.factory.application.port.in.CreateProjectUseCase;
import com.kbi.factory.application.port.in.GetProjectUseCase;
import com.kbi.factory.application.port.in.ListProjectsUseCase;
import com.kbi.factory.application.port.in.SetProjectMembersUseCase;
import com.kbi.factory.application.port.in.UpdateProjectSettingsUseCase;
import com.kbi.factory.application.port.out.AuditJournal;
import com.kbi.factory.application.port.out.ProjectMetrics;
import com.kbi.factory.application.port.out.ProjectStore;
import com.kbi.factory.application.port.out.TraceContext;
import com.kbi.factory.domain.exception.ConcurrentProjectChangeException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectId;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/** The project use cases: each checks access, applies the rules and records an audit event. */
public final class ProjectService
    implements CreateProjectUseCase,
        GetProjectUseCase,
        ListProjectsUseCase,
        UpdateProjectSettingsUseCase,
        SetProjectMembersUseCase {

  private final ProjectStore store;
  private final AuditJournal journal;
  private final TraceContext traces;
  private final ProjectMetrics metrics;
  private final Clock clock;
  private final ProjectAccess access;

  /** Wires the use cases to their ports. */
  public ProjectService(
      ProjectStore store,
      AuditJournal journal,
      TraceContext traces,
      ProjectMetrics metrics,
      Clock clock) {
    this.store = store;
    this.journal = journal;
    this.traces = traces;
    this.metrics = metrics;
    this.clock = clock;
    this.access = new ProjectAccess(store, metrics);
  }

  @Override
  public Project create(Caller caller, CreateProjectCommand command) {
    Project project =
        Project.create(
            ProjectId.random(), command.name(), command.requiresSecondApprover(), caller.subject());
    AuditEvent event = event(caller, project.id(), AuditAction.PROJECT_CREATED);
    store.create(project, event);
    journal.published(event);
    metrics.projectCreated();
    return project;
  }

  @Override
  public Project get(Caller caller, ProjectId projectId) {
    return access.requireMember(caller, projectId);
  }

  @Override
  public ProjectPage list(Caller caller, ListProjectsQuery query) {
    // One more than the page tells whether another page follows.
    List<ProjectSummary> found =
        store.listForMember(caller.subject(), query.afterName(), query.limit() + 1);
    if (found.size() <= query.limit()) {
      return new ProjectPage(found, null);
    }
    List<ProjectSummary> page = found.subList(0, query.limit());
    return new ProjectPage(page, page.get(page.size() - 1).name().value());
  }

  @Override
  public Project updateSettings(Caller caller, UpdateProjectSettingsCommand command) {
    Project current = requireUnchanged(caller, command.projectId(), command.expectedVersion());
    Project changed = current.withRequiresSecondApprover(command.requiresSecondApprover());
    return save(caller, current, changed, AuditAction.PROJECT_SETTINGS_CHANGED);
  }

  @Override
  public Project setMembers(Caller caller, SetProjectMembersCommand command) {
    Project current = requireUnchanged(caller, command.projectId(), command.expectedVersion());
    Project changed = current.withMembers(command.members());
    return save(caller, current, changed, AuditAction.PROJECT_MEMBERS_CHANGED);
  }

  /** The project for an administrator whose change is based on its current version. */
  private Project requireUnchanged(Caller caller, ProjectId id, long expectedVersion) {
    Project current = access.requireAdministrator(caller, id);
    if (current.version() != expectedVersion) {
      throw new ConcurrentProjectChangeException();
    }
    return current;
  }

  /** A request that changes nothing records nothing. */
  private Project save(Caller caller, Project current, Project changed, AuditAction action) {
    if (changed.equals(current)) {
      return current;
    }
    AuditEvent event = event(caller, current.id(), action);
    store.update(changed, event);
    journal.published(event);
    return changed.withVersion(current.version() + 1);
  }

  private AuditEvent event(Caller caller, ProjectId projectId, AuditAction action) {
    return new AuditEvent(
        UUID.randomUUID(),
        caller.subject(),
        projectId,
        action,
        "project/" + projectId.value(),
        clock.instant().truncatedTo(ChronoUnit.MICROS),
        traces.currentTraceId());
  }
}
