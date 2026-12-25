package com.kbi.factory.application.service;

import com.kbi.factory.application.model.result.ProjectSummary;
import com.kbi.factory.application.port.out.AuditJournal;
import com.kbi.factory.application.port.out.ProjectMetrics;
import com.kbi.factory.application.port.out.ProjectStore;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** Test implementations of the outbound ports. */
final class InMemoryPorts implements ProjectStore, AuditJournal, ProjectMetrics {

  final Map<ProjectId, Project> projects = new HashMap<>();
  final List<AuditEvent> events = new ArrayList<>();
  final List<AuditEvent> published = new ArrayList<>();
  int created;
  int denied;

  @Override
  public void create(Project project, AuditEvent event) {
    projects.put(project.id(), project);
    events.add(event);
  }

  @Override
  public void update(Project project, AuditEvent event) {
    projects.put(project.id(), project.withVersion(project.version() + 1));
    events.add(event);
  }

  @Override
  public Optional<Project> find(ProjectId id) {
    return Optional.ofNullable(projects.get(id));
  }

  @Override
  public Optional<Project> findForMember(ProjectId id, String subject) {
    return Optional.ofNullable(projects.get(id))
        .filter(project -> project.member(subject).isPresent());
  }

  @Override
  public List<ProjectSummary> listForMember(String subject, @Nullable String afterName, int limit) {
    return projects.values().stream()
        .filter(project -> project.member(subject).isPresent())
        .filter(project -> afterName == null || project.name().value().compareTo(afterName) > 0)
        .sorted(Comparator.comparing(project -> project.name().value()))
        .limit(limit)
        .map(project ->
            new ProjectSummary(project.id(), project.name(), project.requiresSecondApprover()))
        .toList();
  }

  @Override
  public void published(AuditEvent event) {
    published.add(event);
  }

  @Override
  public void projectCreated() {
    created++;
  }

  @Override
  public void accessDenied() {
    denied++;
  }
}
