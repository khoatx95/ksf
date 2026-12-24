package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.NewSubmissionCommand;
import com.kbi.factory.application.model.command.SubmitSpecCommand;
import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.model.result.SpecCheck;
import com.kbi.factory.application.model.result.SubmissionOutcome;
import com.kbi.factory.application.model.result.SubmissionRecord;
import com.kbi.factory.application.port.in.SubmitSpecUseCase;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.application.service.ports.SubmissionPorts;
import com.kbi.factory.domain.exception.ContentTooLargeException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.SubmissionError;
import com.kbi.factory.domain.model.SubmissionKind;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Takes the specs of claim holders (PRD-005). A spec is checked before anything changes; a request
 * ID stores at most one version and answers the same again.
 */
public final class SpecSubmissionService implements SubmitSpecUseCase {

  private final RunPorts runs;
  private final SubmissionPorts ports;
  private final ProjectAccess access;
  private final AuditTrail audit;
  private final SubmissionRequests requests;
  private final long maxBytes;

  /** Wires the use case; {@code maxBytes} is the largest spec accepted. */
  public SpecSubmissionService(
      RunPorts runs,
      SubmissionPorts ports,
      AccessPorts accessPorts,
      AuditPorts auditPorts,
      long maxBytes) {
    this.runs = runs;
    this.ports = ports;
    this.access = new ProjectAccess(accessPorts.projects(), accessPorts.metrics());
    this.audit = new AuditTrail(auditPorts);
    this.requests = new SubmissionRequests(ports.store(), ports.metrics(), audit);
    this.maxBytes = maxBytes;
  }

  @Override
  public SubmissionOutcome submitSpec(AgentCaller agent, SubmitSpecCommand command) {
    access.requireDeveloper(agent.caller(), agent.projectId());
    Content content = Content.wrap(command.spec().getBytes(StandardCharsets.UTF_8));
    SubmissionRecord request =
        new SubmissionRecord(
            command.requestId(),
            SubmissionKind.SPEC,
            command.runId(),
            command.claimId(),
            agent.caller().subject(),
            ports.digester().digest(content),
            0);
    return requests.once(
        agent.projectId(),
        request,
        stored ->
            new SubmissionOutcome.SpecStored(
                stored.version(), checked(command.spec()).unanswered()),
        () -> append(agent, command, request, content));
  }

  private SubmissionOutcome append(
      AgentCaller agent, SubmitSpecCommand command, SubmissionRecord request, Content content) {
    Instant now = audit.now();
    Run run = HeldClaim.require(runs, agent, command.runId(), command.claimId(), now);
    if (content.size() > maxBytes) {
      throw new ContentTooLargeException();
    }
    if (ports.scaffolds().exists(run.id())) {
      return requests.rejected(SubmissionKind.SPEC, List.of(SubmissionRequests.APPROVED));
    }
    Checked spec = checked(command.spec());
    if (!spec.errors().isEmpty()) {
      return requests.rejected(SubmissionKind.SPEC, spec.errors());
    }
    ProjectId projectId = agent.projectId();
    AtomicReference<AuditEvent> recorded = new AtomicReference<>();
    SubmissionRecord stored =
        ports
            .store()
            .appendSpec(
                new NewSubmissionCommand(projectId, request, now),
                run,
                content,
                version -> {
                  AuditEvent event =
                      audit.event(
                          request.holder(),
                          projectId,
                          AuditAction.SPEC_SUBMITTED,
                          "project/" + projectId.value() + "/spec/" + version,
                          now);
                  recorded.set(event);
                  return event;
                });
    SubmissionRequests.requireSame(stored, request);
    requests.published(SubmissionKind.SPEC, recorded.get());
    return new SubmissionOutcome.SpecStored(stored.version(), spec.unanswered());
  }

  private Checked checked(String spec) {
    SpecCheck check = ports.checker().checkSpec(spec);
    var outline = check.outline();
    if (outline == null) {
      return new Checked(check.errors(), List.of());
    }
    return new Checked(outline.problems(), outline.unansweredQuestions());
  }

  private record Checked(List<SubmissionError> errors, List<String> unanswered) {}
}
