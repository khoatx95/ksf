package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;

/** The claim holder hands its work to the factory, which checks it as a job. */
public interface SubmitRunWorkUseCase {

  /** The run, now running in the factory. */
  Run submitWork(AgentCaller agent, RunId runId, ClaimId claimId);
}
