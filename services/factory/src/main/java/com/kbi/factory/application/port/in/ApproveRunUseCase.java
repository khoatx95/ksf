package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;

/** Records that a person approved what a run waits on. */
public interface ApproveRunUseCase {

  /** The approved run; the caller must be an approver of the project. */
  Run approve(Caller caller, ProjectId projectId, RunId runId);
}
