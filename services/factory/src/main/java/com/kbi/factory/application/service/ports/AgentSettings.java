package com.kbi.factory.application.service.ports;

import com.kbi.factory.domain.model.ProjectId;

/**
 * Where agents call and who issues their tokens.
 *
 * @param publicUrl the base URL agents reach this service at, without a trailing slash
 * @param clientId the pre-registered public client agents use
 * @param issuer the identity provider
 */
public record AgentSettings(String publicUrl, String clientId, String issuer) {

  /** The MCP server of one project. */
  public String mcpUrl(ProjectId projectId) {
    return publicUrl + "/mcp/projects/" + projectId.value();
  }
}
