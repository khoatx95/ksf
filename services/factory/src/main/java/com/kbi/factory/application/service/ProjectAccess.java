package com.kbi.factory.application.service;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.port.out.ProjectMetrics;
import com.kbi.factory.application.port.out.ProjectStore;
import com.kbi.factory.domain.exception.OperationNotPermittedException;
import com.kbi.factory.domain.exception.ProjectNotFoundException;
import com.kbi.factory.domain.model.Member;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectId;

/** The one place that decides who may see and change a project (PRD-001 FR-002, FR-003). */
final class ProjectAccess {

  private final ProjectStore store;
  private final ProjectMetrics metrics;

  ProjectAccess(ProjectStore store, ProjectMetrics metrics) {
    this.store = store;
    this.metrics = metrics;
  }

  /** The project, if the caller belongs to it; otherwise it does not exist for them. */
  Project requireMember(Caller caller, ProjectId id) {
    return store
        .findForMember(id, caller.subject())
        .orElseThrow(() -> {
          metrics.accessDenied();
          return new ProjectNotFoundException();
        });
  }

  Project requireAdministrator(Caller caller, ProjectId id) {
    Project project = requireMember(caller, id);
    if (project.member(caller.subject()).filter(Member::isAdministrator).isEmpty()) {
      throw denied();
    }
    return project;
  }

  Project requireDeveloper(Caller caller, ProjectId id) {
    Project project = requireMember(caller, id);
    if (project.member(caller.subject()).filter(Member::isDeveloper).isEmpty()) {
      throw denied();
    }
    return project;
  }

  Project requireApprover(Caller caller, ProjectId id) {
    Project project = requireMember(caller, id);
    if (project.member(caller.subject()).filter(Member::isApprover).isEmpty()) {
      throw denied();
    }
    return project;
  }

  Project requireDeveloperOrAdministrator(Caller caller, ProjectId id) {
    Project project = requireMember(caller, id);
    if (project
        .member(caller.subject())
        .filter(member -> member.isDeveloper() || member.isAdministrator())
        .isEmpty()) {
      throw denied();
    }
    return project;
  }

  private OperationNotPermittedException denied() {
    metrics.accessDenied();
    return new OperationNotPermittedException();
  }
}
