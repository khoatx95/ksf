package com.kbi.factory.application.port.out;

import com.kbi.factory.application.model.result.ProjectSummary;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectId;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** Stores projects. Every change is written together with its audit event, or not at all. */
public interface ProjectStore {

  /** Saves a new project; fails with a duplicate name error when the name is taken. */
  void create(Project project, AuditEvent event);

  /**
   * Saves a change to a project read at {@code project.version()}; fails with a concurrent change
   * error when the stored project has another version.
   */
  void update(Project project, AuditEvent event);

  /** The project, for the factory's own work, which no person asked for. */
  Optional<Project> find(ProjectId id);

  /** The project, only when the subject belongs to it. */
  Optional<Project> findForMember(ProjectId id, String subject);

  /** At most {@code limit} projects of the subject in name order, after the given name. */
  List<ProjectSummary> listForMember(String subject, @Nullable String afterName, int limit);
}
