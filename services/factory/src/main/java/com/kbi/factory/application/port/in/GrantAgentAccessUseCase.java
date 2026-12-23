package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.AgentAccess;
import com.kbi.factory.domain.model.ProjectId;

/**
 * Prepares the identity provider so the agent of a developer or administrator can get a token for
 * the project.
 */
public interface GrantAgentAccessUseCase {

  /** Where the agent calls and what it asks a token for. */
  AgentAccess grant(Caller caller, ProjectId projectId);
}
