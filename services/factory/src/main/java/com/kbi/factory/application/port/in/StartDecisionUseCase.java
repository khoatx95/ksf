package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.command.DecisionChallengeCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.DecisionOptions;

/** Issues the challenge that confirms a decision (PRD-006 FR-004). */
public interface StartDecisionUseCase {

  /** A new challenge bound to the decision, for an approver. */
  DecisionOptions startDecision(Caller caller, DecisionChallengeCommand command);
}
