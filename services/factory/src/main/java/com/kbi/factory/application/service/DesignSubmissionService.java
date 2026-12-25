package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.NewSubmissionCommand;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.model.command.SubmitDesignCommand;
import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.model.result.SubmissionOutcome;
import com.kbi.factory.application.model.result.SubmissionRecord;
import com.kbi.factory.application.port.in.SubmitDesignUseCase;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.application.service.ports.SubmissionPorts;
import com.kbi.factory.domain.exception.ContentTooLargeException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.Content;
import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.DesignDocument;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.MainSnapshot;
import com.kbi.factory.domain.model.MigrationFile;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunTransition;
import com.kbi.factory.domain.model.SubmissionError;
import com.kbi.factory.domain.model.SubmissionKind;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Takes the designs of claim holders (PRD-005). A design is checked before anything changes; an
 * accepted one hands the run to the factory.
 */
public final class DesignSubmissionService implements SubmitDesignUseCase {

  private final RunPorts runs;
  private final SubmissionPorts ports;
  private final ProjectAccess access;
  private final AuditTrail audit;
  private final SubmissionRequests requests;
  private final long maxBytes;

  /** Wires the use case; {@code maxBytes} is the largest design accepted. */
  public DesignSubmissionService(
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
  public SubmissionOutcome submitDesign(AgentCaller agent, SubmitDesignCommand command) {
    access.requireDeveloper(agent.caller(), agent.projectId());
    SubmissionRecord request =
        new SubmissionRecord(
            command.requestId(),
            SubmissionKind.DESIGN,
            command.runId(),
            command.claimId(),
            agent.caller().subject(),
            digest(command),
            0);
    return requests.once(
        agent.projectId(),
        request,
        stored -> new SubmissionOutcome.DesignStored(stored.version(), command.specVersion()),
        () -> check(agent, command, request));
  }

  private SubmissionOutcome check(
      AgentCaller agent, SubmitDesignCommand command, SubmissionRecord request) {
    Instant now = audit.now();
    Run run = HeldClaim.require(runs, agent, command.runId(), command.claimId(), now);
    if (size(command.design()) > maxBytes) {
      throw new ContentTooLargeException();
    }
    if (ports.scaffolds().exists(run.id())) {
      return requests.rejected(SubmissionKind.DESIGN, List.of(SubmissionRequests.APPROVED));
    }
    List<SubmissionError> errors = errors(command, run);
    return errors.isEmpty()
        ? append(new NewSubmissionCommand(agent.projectId(), request, now), command, run)
        : requests.rejected(SubmissionKind.DESIGN, errors);
  }

  private List<SubmissionError> errors(SubmitDesignCommand command, Run run) {
    List<SubmissionError> errors = new ArrayList<>();
    OptionalInt spec = ports.versions().latestSpec(command.runId());
    if (spec.isEmpty()) {
      errors.add(new SubmissionError("specVersion", "The run has no spec yet: submit it first"));
    } else if (spec.getAsInt() != command.specVersion()) {
      errors.add(
          new SubmissionError(
              "specVersion", "The latest spec version of this run is " + spec.getAsInt()));
    }
    errors.addAll(MigrationFile.nameProblems(command.design().migrations()));
    errors.addAll(ports.checker().checkDesign(command.design()));
    errors.addAll(changeErrors(run, command.design()));
    return errors;
  }

  /** A product's migrations only grow (PRD-014 FR-004). */
  private List<SubmissionError> changeErrors(Run run, DesignDocument design) {
    Optional<MainSnapshot> product =
        ports.main().latest(run.projectId(), run.id()).filter(MainSnapshot::isProduct);
    if (product.isEmpty()) {
      return List.of();
    }
    List<MigrationFile> existing = product.get().migrations();
    List<SubmissionError> errors =
        new ArrayList<>(MigrationFile.changeProblems(existing, design.migrations()));
    errors.addAll(
        ports.checker().checkAdditive(MigrationFile.added(existing, design.migrations())));
    return errors;
  }

  private SubmissionOutcome append(
      NewSubmissionCommand submission, SubmitDesignCommand command, Run run) {
    SubmissionRecord request = submission.request();
    ProjectId projectId = submission.projectId();
    Instant now = submission.at();
    Run after = run.on(RunEvent.SUBMIT, now);
    AtomicReference<AuditEvent> recorded = new AtomicReference<>();
    SubmissionRecord stored =
        ports
            .store()
            .appendDesign(
                submission,
                command.design(),
                command.specVersion(),
                version -> {
                  AuditEvent event =
                      audit.event(
                          request.holder(),
                          projectId,
                          AuditAction.DESIGN_SUBMITTED,
                          "project/" + projectId.value() + "/design/" + version,
                          now);
                  recorded.set(event);
                  return new RunChangeCommand(
                      after,
                      RunTransition.of(run, RunEvent.SUBMIT, after, request.holder()),
                      event,
                      FactoryStep.CHECK_SUBMISSION,
                      null,
                      null,
                      false);
                });
    SubmissionRequests.requireSame(stored, request);
    requests.published(SubmissionKind.DESIGN, recorded.get());
    return new SubmissionOutcome.DesignStored(stored.version(), command.specVersion());
  }

  private static long size(DesignDocument design) {
    long size = design.openApi().getBytes(StandardCharsets.UTF_8).length;
    for (MigrationFile file : design.migrations()) {
      size += file.sql().getBytes(StandardCharsets.UTF_8).length;
    }
    return size;
  }

  /** Over every field with its length, so no two different designs share a digest. */
  private ContentDigest digest(SubmitDesignCommand command) {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      out.writeInt(command.specVersion());
      write(out, command.design().openApi());
      out.writeInt(command.design().migrations().size());
      for (MigrationFile file : command.design().migrations()) {
        write(out, file.name());
        write(out, file.sql());
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return ports.digester().digest(Content.wrap(bytes.toByteArray()));
  }

  private static void write(DataOutputStream out, String text) throws IOException {
    byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
    out.writeInt(bytes.length);
    out.write(bytes);
  }
}
