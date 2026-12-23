package com.kbi.factory.application.model.result;

/** What an agent needs to reach a project: where to call and which token to ask for. */
public record AgentAccess(String mcpUrl, String clientId, String scope, String issuer) {}
