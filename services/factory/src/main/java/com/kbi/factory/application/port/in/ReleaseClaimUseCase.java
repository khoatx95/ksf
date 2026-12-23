package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;

/** A person ends a claim that is stuck (PRD-004 FR-005). */
public interface ReleaseClaimUseCase {

  /** The run, waiting for an agent again. */
  Run release(Caller caller, ProjectId projectId, RunId runId);
}
