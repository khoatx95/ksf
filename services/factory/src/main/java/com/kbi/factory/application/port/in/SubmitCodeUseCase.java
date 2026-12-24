package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.command.CodePartCommand;
import com.kbi.factory.application.model.command.CodeRequestCommand;
import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.model.result.CodeOutcome;
import com.kbi.factory.domain.model.CodeChange;

/** Takes the code of the agent that holds a run, or held it until just now (PRD-008). */
public interface SubmitCodeUseCase {

  /** Stores a change that fits in one request as a new code version. */
  CodeOutcome submitCode(AgentCaller agent, CodeRequestCommand request, CodeChange change);

  /** Keeps a part of a larger change; the last part to arrive stores the version. */
  CodeOutcome submitCodePart(AgentCaller agent, CodeRequestCommand request, CodePartCommand part);
}
