package com.kbi.factory.adapter.in.web.dto.response;

/** Where an agent calls for a project and what it asks a token for. */
public record AgentAccessResponse(String mcpUrl, String clientId, String scope, String issuer) {}
