package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;

/** An agent takes the run that waits for one. */
public interface ClaimRunUseCase {

  /** The claimed run; the caller must be a developer of the project. */
  Run claim(Caller caller, ProjectId projectId, RunId runId);
}
