package com.kbi.factory.application.port.out;

import com.kbi.factory.domain.model.ProjectId;

/** The identity provider's part of agent access: one token scope per project (DEC-020). */
public interface AgentScopes {

  /**
   * Makes the project's scope available to the agent client, and returns its name; fails with an
   * agent access unavailable error. Safe to repeat.
   */
  String ensure(ProjectId projectId, String projectName);
}
