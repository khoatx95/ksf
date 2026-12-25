package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.command.ResultCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.ResultEffect;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;

/** Records a merge or CI result for a published run (PRD-013 FR-007). */
public interface RecordResultUseCase {

  /** Records it, for a developer or administrator of the project. */
  ResultEffect record(Caller caller, ProjectId projectId, RunId runId, ResultCommand command);
}
