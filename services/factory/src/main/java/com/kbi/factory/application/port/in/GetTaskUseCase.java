package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.model.query.TaskQuery;
import com.kbi.factory.application.model.result.AgentTask;
import java.util.Optional;

/** Gives an agent its task and the claim on it (PRD-004 FR-004). */
public interface GetTaskUseCase {

  /** The task the agent now holds; empty when no run waits for an agent. */
  Optional<AgentTask> getTask(AgentCaller agent, TaskQuery query);
}
