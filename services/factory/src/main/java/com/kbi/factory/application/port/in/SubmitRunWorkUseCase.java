package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;

/** An agent hands its work to the factory, which checks it as a job. */
public interface SubmitRunWorkUseCase {

  /** The run, now running in the factory. */
  Run submitWork(Caller caller, ProjectId projectId, RunId runId);
}
