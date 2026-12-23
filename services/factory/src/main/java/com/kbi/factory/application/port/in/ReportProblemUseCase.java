package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.command.ProblemReportCommand;
import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.domain.model.Run;

/** The claim holder gives up a task and asks for a person (PRD-004 FR-006). */
public interface ReportProblemUseCase {

  /** The paused run, with the description in its history. */
  Run report(AgentCaller agent, ProblemReportCommand command);
}
