package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;

/** Stops an unfinished run (PRD-003 FR-006). */
public interface StopRunUseCase {

  /** The stopped run; no further job of it starts. */
  Run stop(Caller caller, ProjectId projectId, RunId runId);
}
