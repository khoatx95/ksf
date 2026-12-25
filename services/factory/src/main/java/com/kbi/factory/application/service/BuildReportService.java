package com.kbi.factory.application.service;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.port.in.ReadBuildUseCase;
import com.kbi.factory.application.port.out.BuildStore;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import java.util.Optional;

/** Shows members the build of a run of their project. */
public final class BuildReportService implements ReadBuildUseCase {

  private final ProjectAccess access;
  private final BuildStore builds;

  /** Reads builds, after checking the membership. */
  public BuildReportService(AccessPorts access, BuildStore builds) {
    this.access = new ProjectAccess(access.projects(), access.metrics());
    this.builds = builds;
  }

  @Override
  public Optional<CodeBuild> latest(Caller caller, ProjectId projectId, RunId runId) {
    access.requireMember(caller, projectId);
    // A run of another project has no build here.
    return builds.latest(runId).filter(build -> build.projectId().equals(projectId));
  }
}
