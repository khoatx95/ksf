package com.kbi.factory.adapter.in.web.controller;

import com.kbi.factory.adapter.in.web.dto.response.AgentAccessResponse;
import com.kbi.factory.adapter.in.web.dto.response.RunResponse;
import com.kbi.factory.adapter.in.web.mapping.RunWebMapper;
import com.kbi.factory.adapter.in.web.security.CallerResolver;
import com.kbi.factory.application.model.result.AgentAccess;
import com.kbi.factory.application.port.in.GrantAgentAccessUseCase;
import com.kbi.factory.application.port.in.ReleaseClaimUseCase;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.RunId;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** What people do about agents (PRD-004), present only when {@code factory.features.mcp} is on. */
@RestController
@RequestMapping(path = "/v1/projects/{projectId}", produces = MediaType.APPLICATION_JSON_VALUE)
public class AgentController {

  private final GrantAgentAccessUseCase grantAccess;
  private final ReleaseClaimUseCase releaseClaim;

  /** Serves the agent operations with the use cases. */
  public AgentController(GrantAgentAccessUseCase grantAccess, ReleaseClaimUseCase releaseClaim) {
    this.grantAccess = grantAccess;
    this.releaseClaim = releaseClaim;
  }

  /** PUT /v1/projects/{projectId}/agent-access. */
  @PutMapping("/agent-access")
  public AgentAccessResponse grant(Authentication authentication, @PathVariable UUID projectId) {
    AgentAccess access =
        grantAccess.grant(CallerResolver.resolve(authentication), new ProjectId(projectId));
    return new AgentAccessResponse(
        access.mcpUrl(), access.clientId(), access.scope(), access.issuer());
  }

  /** DELETE /v1/projects/{projectId}/runs/{runId}/claim. */
  @DeleteMapping("/runs/{runId}/claim")
  public RunResponse release(
      Authentication authentication, @PathVariable UUID projectId, @PathVariable UUID runId) {
    return RunWebMapper.toResponse(
        releaseClaim.release(
            CallerResolver.resolve(authentication), new ProjectId(projectId), new RunId(runId)));
  }
}
