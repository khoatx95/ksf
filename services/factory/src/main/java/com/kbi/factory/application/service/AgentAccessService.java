package com.kbi.factory.application.service;

import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.AgentAccess;
import com.kbi.factory.application.port.in.GrantAgentAccessUseCase;
import com.kbi.factory.application.port.out.AgentScopes;
import com.kbi.factory.application.port.out.AuditStore;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AgentSettings;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectId;

/**
 * Lets the agent of a developer or administrator ask the identity provider for a token of the
 * project (DEC-020).
 */
public final class AgentAccessService implements GrantAgentAccessUseCase {

  private final AgentScopes scopes;
  private final AuditStore events;
  private final ProjectAccess access;
  private final AuditTrail audit;
  private final AgentSettings settings;

  /** Prepares scopes through the identity provider and tells agents where to go. */
  public AgentAccessService(
      AgentScopes scopes,
      AuditStore events,
      AccessPorts accessPorts,
      AuditPorts auditPorts,
      AgentSettings settings) {
    this.scopes = scopes;
    this.events = events;
    this.access = new ProjectAccess(accessPorts.projects(), accessPorts.metrics());
    this.audit = new AuditTrail(auditPorts);
    this.settings = settings;
  }

  @Override
  public AgentAccess grant(Caller caller, ProjectId projectId) {
    Project project = access.requireDeveloperOrAdministrator(caller, projectId);
    String scope = scopes.ensure(projectId, project.name().value());
    AuditEvent event =
        audit.event(
            caller.subject(),
            projectId,
            AuditAction.AGENT_ACCESS_GRANTED,
            "project/" + projectId.value() + "/agent-access",
            audit.now());
    events.save(event);
    audit.published(event);
    return new AgentAccess(
        settings.mcpUrl(projectId), settings.clientId(), scope, settings.issuer());
  }
}
