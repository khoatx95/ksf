package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;

/** Resumes a paused run with new retries (PRD-011 FR-004). */
public interface ResumeRunUseCase {

  /** The run, with the factory again or with the agent. */
  Run resume(Caller caller, ProjectId projectId, RunId runId);
}
