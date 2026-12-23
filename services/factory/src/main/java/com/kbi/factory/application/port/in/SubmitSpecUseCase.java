package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.command.SubmitSpecCommand;
import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.model.result.SubmissionOutcome;

/** Stores the spec of a run that its claim holder submits (PRD-005 FR-001). */
public interface SubmitSpecUseCase {

  /** The stored version, or every error of the spec. */
  SubmissionOutcome submitSpec(AgentCaller agent, SubmitSpecCommand command);
}
