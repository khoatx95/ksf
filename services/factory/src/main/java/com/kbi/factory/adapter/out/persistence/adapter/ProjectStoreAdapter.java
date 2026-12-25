package com.kbi.factory.adapter.out.persistence.adapter;

import com.kbi.factory.adapter.out.persistence.entity.ProjectEntity;
import com.kbi.factory.adapter.out.persistence.entity.ProjectMemberEntity;
import com.kbi.factory.adapter.out.persistence.entity.ProjectMemberKey;
import com.kbi.factory.adapter.out.persistence.mapping.ProjectMapper;
import com.kbi.factory.adapter.out.persistence.repository.AuditEventRepository;
import com.kbi.factory.adapter.out.persistence.repository.ProjectMemberRepository;
import com.kbi.factory.adapter.out.persistence.repository.ProjectRepository;
import com.kbi.factory.application.model.result.ProjectSummary;
import com.kbi.factory.application.port.out.ProjectStore;
import com.kbi.factory.domain.exception.ConcurrentProjectChangeException;
import com.kbi.factory.domain.exception.DuplicateProjectNameException;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.ProjectRole;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.hibernate.exception.ConstraintViolationException;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionOperations;

/** Stores projects in PostgreSQL; a change and its audit event share one transaction. */
public final class ProjectStoreAdapter implements ProjectStore {

  private static final String NAME_CONSTRAINT = "uk_project_name";

  /** More rows than any project can have: every member with every role. */
  private static final Limit MEMBER_ROWS =
      Limit.of(Project.MAX_MEMBERS * ProjectRole.values().length);

  private final ProjectRepository projects;
  private final ProjectMemberRepository members;
  private final AuditEventRepository events;
  private final TransactionOperations transactions;

  /** Stores projects with their members and audit events in one transaction. */
  public ProjectStoreAdapter(
      ProjectRepository projects,
      ProjectMemberRepository members,
      AuditEventRepository events,
      TransactionOperations transactions) {
    this.projects = projects;
    this.members = members;
    this.events = events;
    this.transactions = transactions;
  }

  @Override
  public void create(Project project, AuditEvent event) {
    try {
      transactions.executeWithoutResult(status -> {
        projects.save(
            new ProjectEntity(
                project.id().value(),
                project.name().value(),
                project.requiresSecondApprover(),
                event.occurredAt(),
                event.actor()));
        ProjectMapper.toKeys(project).forEach(key -> insert(key, event));
        events.save(ProjectMapper.toEntity(event));
      });
    } catch (DataIntegrityViolationException e) {
      if (violatesUniqueName(e)) {
        throw new DuplicateProjectNameException(e);
      }
      throw e;
    }
  }

  @Override
  public void update(Project project, AuditEvent event) {
    transactions.executeWithoutResult(status -> {
      // Comparing and incrementing the version in one statement locks the row, so a
      // concurrent change either waits and then fails here, or fails this one.
      int changed =
          projects.updateIfUnchanged(
              project.id().value(),
              project.version(),
              project.requiresSecondApprover(),
              event.occurredAt(),
              event.actor());
      if (changed == 0) {
        throw new ConcurrentProjectChangeException();
      }
      replaceMembers(project, event);
      events.save(ProjectMapper.toEntity(event));
    });
  }

  @Override
  public Optional<Project> find(ProjectId id) {
    return projects
        .findById(id.value())
        .map(project ->
            ProjectMapper.toProject(project, members.findByIdProjectId(id.value(), MEMBER_ROWS)));
  }

  @Override
  public Optional<Project> findForMember(ProjectId id, String subject) {
    if (!members.existsByIdProjectIdAndIdMemberSubject(id.value(), subject)) {
      return Optional.empty();
    }
    // The project, and so its version, is read before the members: a change in between makes the
    // version stale and a later update fail, never succeed on old members.
    return projects
        .findById(id.value())
        .map(project ->
            ProjectMapper.toProject(project, members.findByIdProjectId(id.value(), MEMBER_ROWS)));
  }

  @Override
  public List<ProjectSummary> listForMember(String subject, @Nullable String afterName, int limit) {
    String after = afterName == null ? "" : afterName;
    return projects.findPageForMember(subject, after, Limit.of(limit)).stream()
        .map(ProjectMapper::toSummary)
        .toList();
  }

  /** Writes only the difference, so unchanged memberships keep their audit columns. */
  private void replaceMembers(Project project, AuditEvent event) {
    Set<ProjectMemberKey> wanted = new HashSet<>(ProjectMapper.toKeys(project));
    for (ProjectMemberEntity row : members.findByIdProjectId(project.id().value(), MEMBER_ROWS)) {
      if (!wanted.remove(row.getId())) {
        members.delete(row);
      }
    }
    wanted.forEach(key -> insert(key, event));
  }

  private void insert(ProjectMemberKey key, AuditEvent event) {
    members.save(new ProjectMemberEntity(key, event.occurredAt(), event.actor()));
  }

  private static boolean violatesUniqueName(Throwable failure) {
    for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
      if (cause instanceof ConstraintViolationException violation) {
        return NAME_CONSTRAINT.equals(violation.getConstraintName());
      }
    }
    return false;
  }
}
