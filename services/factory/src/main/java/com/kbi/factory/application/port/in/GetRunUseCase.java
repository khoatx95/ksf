package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;

/** Reads one run (PRD-003 FR-001). */
public interface GetRunUseCase {

  /** The run, for a member of its project. */
  Run get(Caller caller, ProjectId projectId, RunId runId);
}
