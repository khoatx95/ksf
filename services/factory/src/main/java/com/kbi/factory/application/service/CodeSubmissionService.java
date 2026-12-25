package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.CodePartCommand;
import com.kbi.factory.application.model.command.CodeRequestCommand;
import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.model.result.CodeOutcome;
import com.kbi.factory.application.model.result.SubmissionRecord;
import com.kbi.factory.application.port.in.DiscardCodeUploadsUseCase;
import com.kbi.factory.application.port.in.SubmitCodeUseCase;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.CodePorts;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.domain.model.CodeChange;
import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.SubmissionKind;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Takes the code of claim holders (PRD-008). A change is checked as a whole before anything
 * changes: either it becomes one code version, or nothing of it is stored.
 */
public final class CodeSubmissionService implements SubmitCodeUseCase, DiscardCodeUploadsUseCase {

  private final ProjectAccess access;
  private final SubmissionRequests requests;
  private final CodeDigests digests;
  private final CodeAcceptance acceptance;
  private final CodeUploads uploads;

  /**
   * Wires the use case; a claim that late work renews lasts {@code claimTtl}, and {@code builds}
   * says whether the factory builds each version.
   */
  public CodeSubmissionService(
      RunPorts runs,
      CodePorts ports,
      AccessPorts accessPorts,
      AuditPorts auditPorts,
      Duration claimTtl,
      boolean builds) {
    AuditTrail audit = new AuditTrail(auditPorts);
    this.access = new ProjectAccess(accessPorts.projects(), accessPorts.metrics());
    this.requests = new SubmissionRequests(ports.submissions(), ports.metrics(), audit);
    this.digests = new CodeDigests(ports.digester());
    RunChanges changes = new RunChanges(runs.runs(), audit);
    CodeClaim claims = new CodeClaim(runs, changes, new ClaimLifetime(runs, changes, claimTtl));
    this.acceptance = new CodeAcceptance(ports, claims, requests, digests, audit, builds);
    this.uploads = new CodeUploads(ports, claims, acceptance, digests, audit);
  }

  @Override
  public CodeOutcome submitCode(AgentCaller agent, CodeRequestCommand command, CodeChange change) {
    access.requireDeveloper(agent.caller(), agent.projectId());
    SubmissionRecord request =
        record(agent, command, digests.request(command.baseVersion(), change));
    return requests.once(
        agent.projectId(),
        request,
        stored -> acceptance.replay(agent.projectId(), stored),
        () ->
            size(change) > CodeUploads.MAX_PART_BYTES
                ? acceptance.refused("files", "More than 1 MiB: send the change in parts")
                : acceptance.accept(agent, command, request, change));
  }

  @Override
  public CodeOutcome submitCodePart(
      AgentCaller agent, CodeRequestCommand command, CodePartCommand part) {
    access.requireDeveloper(agent.caller(), agent.projectId());
    Optional<String> problem = CodeUploads.problem(part);
    if (problem.isPresent()) {
      return acceptance.refused("part", problem.get());
    }
    SubmissionRecord request =
        record(agent, command, digests.parted(command.baseVersion(), part.digest()));
    return requests.once(
        agent.projectId(),
        request,
        stored -> acceptance.replay(agent.projectId(), stored),
        () -> uploads.receive(agent, command, request, part));
  }

  @Override
  public int discardStaleUploads() {
    return uploads.discardStale();
  }

  private static SubmissionRecord record(
      AgentCaller agent, CodeRequestCommand command, ContentDigest digest) {
    return new SubmissionRecord(
        command.requestId(),
        SubmissionKind.CODE,
        command.runId(),
        command.claimId(),
        agent.caller().subject(),
        digest,
        0);
  }

  private static long size(CodeChange change) {
    long size = bytes(change.deletions());
    size += bytes(change.files().stream().map(file -> file.path() + file.text()).toList());
    List<String> libraries = change.libraries();
    return libraries == null ? size : size + bytes(libraries);
  }

  private static long bytes(List<String> texts) {
    return texts.stream().mapToLong(text -> text.getBytes(StandardCharsets.UTF_8).length).sum();
  }
}
