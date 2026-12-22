package com.kbi.factory.adapter.out.persistence.mapping;

import com.kbi.factory.adapter.out.persistence.entity.AuditEventEntity;
import com.kbi.factory.adapter.out.persistence.entity.ProjectEntity;
import com.kbi.factory.adapter.out.persistence.entity.ProjectMemberEntity;
import com.kbi.factory.adapter.out.persistence.entity.ProjectMemberKey;
import com.kbi.factory.application.model.result.ProjectSummary;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Member;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.ProjectName;
import com.kbi.factory.domain.model.ProjectRole;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Maps between projects and their rows. */
public final class ProjectMapper {

  private ProjectMapper() {}

  /** The project of its rows. */
  public static Project toProject(ProjectEntity project, List<ProjectMemberEntity> rows) {
    Map<String, Set<ProjectRole>> roles = new TreeMap<>();
    for (ProjectMemberEntity row : rows) {
      roles
          .computeIfAbsent(
              row.getId().memberSubject(), subject -> EnumSet.noneOf(ProjectRole.class))
          .add(ProjectRole.valueOf(row.getId().memberRole()));
    }
    List<Member> members =
        roles.entrySet().stream()
            .map(entry -> new Member(entry.getKey(), entry.getValue()))
            .toList();
    return new Project(
        new ProjectId(project.getId()),
        new ProjectName(project.getProjectName()),
        project.isRequiresSecondApprover(),
        members,
        project.getRowVersion());
  }

  /** The list view of a row. */
  public static ProjectSummary toSummary(ProjectEntity project) {
    return new ProjectSummary(
        new ProjectId(project.getId()),
        new ProjectName(project.getProjectName()),
        project.isRequiresSecondApprover());
  }

  /** One key for each role of each member. */
  public static Set<ProjectMemberKey> toKeys(Project project) {
    return project.members().stream()
        .flatMap(member ->
            member.roles().stream()
                .map(role ->
                    new ProjectMemberKey(project.id().value(), member.subject(), role.name())))
        .collect(Collectors.toSet());
  }

  /** The row of an audit event. */
  public static AuditEventEntity toEntity(AuditEvent event) {
    return new AuditEventEntity(
        event.id(),
        event.projectId().value(),
        event.actor(),
        event.action().name(),
        event.target(),
        event.occurredAt(),
        event.traceId());
  }
}
