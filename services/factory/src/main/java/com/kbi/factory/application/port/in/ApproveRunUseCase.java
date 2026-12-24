package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.command.ApproveCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.DecisionResult;

/** Approves the version that waits, confirmed with a passkey (PRD-006 FR-004 to FR-006). */
public interface ApproveRunUseCase {

  /** The run goes on once it has all approvals. */
  DecisionResult approve(Caller caller, ApproveCommand command);
}
