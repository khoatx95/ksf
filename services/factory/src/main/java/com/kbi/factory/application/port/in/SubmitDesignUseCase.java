package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.command.SubmitDesignCommand;
import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.model.result.SubmissionOutcome;

/** Stores the design of a run and hands the run to the factory (PRD-005 FR-002). */
public interface SubmitDesignUseCase {

  /** The stored version, or every error of the design. */
  SubmissionOutcome submitDesign(AgentCaller agent, SubmitDesignCommand command);
}
