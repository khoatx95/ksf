package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;

/** Returns a paused run to the design stage (PRD-011 FR-004). */
public interface RedoDesignUseCase {

  /** The run, which waits for an agent to submit a spec and a design. */
  Run redoDesign(Caller caller, ProjectId projectId, RunId runId);
}
