package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.command.RejectCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.DecisionResult;

/** Rejects the version that waits, which returns the run to the agent (PRD-006 FR-007). */
public interface RejectRunUseCase {

  /** The run after the rejection. */
  DecisionResult reject(Caller caller, RejectCommand command);
}
