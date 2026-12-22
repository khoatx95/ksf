package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.AppendInputCommand;
import com.kbi.factory.application.model.command.SubmitInputCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.query.ListInputsQuery;
import com.kbi.factory.application.model.result.AppendedInput;
import com.kbi.factory.application.model.result.InputContent;
import com.kbi.factory.application.model.result.InputPage;
import com.kbi.factory.application.port.in.ListInputsUseCase;
import com.kbi.factory.application.port.in.ReadInputUseCase;
import com.kbi.factory.application.port.in.SubmitInputUseCase;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.InputPorts;
import com.kbi.factory.domain.exception.ContentTooLargeException;
import com.kbi.factory.domain.exception.InputVersionNotFoundException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.InputVersion;
import com.kbi.factory.domain.model.ProjectId;
import java.time.Instant;
import java.util.List;

/** The input use cases of a project (PRD-002 FR-001, FR-002, FR-004). */
public final class InputService implements SubmitInputUseCase, ListInputsUseCase, ReadInputUseCase {

  private final InputPorts ports;
  private final ProjectAccess access;
  private final AuditTrail audit;
  private final long maxBytes;

  /** Wires the use cases to their ports; {@code maxBytes} is the largest input accepted. */
  public InputService(
      InputPorts ports, AccessPorts accessPorts, AuditPorts auditPorts, long maxBytes) {
    this.ports = ports;
    this.access = new ProjectAccess(accessPorts.projects(), accessPorts.metrics());
    this.audit = new AuditTrail(auditPorts);
    this.maxBytes = maxBytes;
  }

  @Override
  public InputVersion submit(Caller caller, SubmitInputCommand command) {
    ProjectId projectId = command.projectId();
    access.requireDeveloper(caller, projectId);
    Content content = command.content();
    if (content.size() > maxBytes) {
      throw new ContentTooLargeException();
    }
    Instant now = audit.now();
    AppendedInput appended =
        ports
            .inputs()
            .append(
                new AppendInputCommand(
                    projectId, caller.subject(), now, ports.digester().digest(content), content),
                number ->
                    audit.event(
                        caller.subject(),
                        projectId,
                        AuditAction.INPUT_SUBMITTED,
                        "project/" + projectId.value() + "/input/" + number,
                        now));
    audit.published(appended.event());
    ports.metrics().inputVersionStored();
    return appended.version();
  }

  @Override
  public InputPage list(Caller caller, ListInputsQuery query) {
    access.requireMember(caller, query.projectId());
    // One more than the page tells whether another page follows.
    List<InputVersion> found =
        ports.inputs().list(query.projectId(), query.afterNumber(), query.limit() + 1);
    if (found.size() <= query.limit()) {
      return new InputPage(found, null);
    }
    List<InputVersion> page = found.subList(0, query.limit());
    return new InputPage(page, page.get(page.size() - 1).number());
  }

  @Override
  public InputContent read(Caller caller, ProjectId projectId, int number) {
    access.requireMember(caller, projectId);
    return ports.inputs().find(projectId, number).orElseThrow(InputVersionNotFoundException::new);
  }
}
