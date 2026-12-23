package com.kbi.factory.application.model.identity;

import com.kbi.factory.domain.model.ProjectId;

/**
 * The agent behind an MCP request: the person it acts for, the one project its token is bound to,
 * and the sign-in session the token belongs to.
 */
public record AgentCaller(Caller caller, ProjectId projectId, String session) {}
