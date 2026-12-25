package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.CodeBuild;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import java.util.Optional;

/** The build report of a run (PRD-009 FR-005). */
public interface ReadBuildUseCase {

  /** The latest build of a run of the caller's project; empty while nothing was built. */
  Optional<CodeBuild> latest(Caller caller, ProjectId projectId, RunId runId);
}
