package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.CodePartCommand;
import com.kbi.factory.application.model.command.CodeRequestCommand;
import com.kbi.factory.application.model.command.CodeUploadCommand;
import com.kbi.factory.application.model.command.NewSubmissionCommand;
import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.model.result.CodeOutcome;
import com.kbi.factory.application.model.result.SubmissionRecord;
import com.kbi.factory.application.model.result.UploadProgress;
import com.kbi.factory.application.service.ports.CodePorts;
import com.kbi.factory.domain.exception.RequestIdReusedException;
import com.kbi.factory.domain.model.CodeChange;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.SubmissionError;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/**
 * The changes that arrive in parts (PRD-008 FR-003): each part is kept until the last one, which
 * makes the change take effect.
 */
final class CodeUploads {

  /** The most one request carries (PRD-008 NFR-001). */
  static final int MAX_PART_BYTES = 1024 * 1024;

  /** The most one submission carries (PRD-008 NFR-001). */
  private static final long MAX_SUBMISSION_BYTES = 32L * MAX_PART_BYTES;

  private static final int MAX_PARTS = 100;

  /** How long an incomplete upload is kept (PRD-008 NFR-002). */
  private static final Duration LIFETIME = Duration.ofMinutes(60);

  private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");

  private final CodePorts ports;
  private final CodeClaim claims;
  private final CodeAcceptance acceptance;
  private final CodeDigests digests;
  private final AuditTrail audit;

  CodeUploads(
      CodePorts ports,
      CodeClaim claims,
      CodeAcceptance acceptance,
      CodeDigests digests,
      AuditTrail audit) {
    this.ports = ports;
    this.claims = claims;
    this.acceptance = acceptance;
    this.digests = digests;
    this.audit = audit;
  }

  /** What is wrong with the part on its own. */
  static Optional<String> problem(CodePartCommand part) {
    if (part.total() < 1 || part.total() > MAX_PARTS) {
      return Optional.of("A change has 1 to " + MAX_PARTS + " parts");
    }
    if (part.number() < 1 || part.number() > part.total()) {
      return Optional.of("The number of a part is from 1 to the total");
    }
    if (!DIGEST.matcher(part.digest()).matches()) {
      return Optional.of("The digest is SHA-256 as 64 lowercase hexadecimal digits");
    }
    return part.data().getBytes(StandardCharsets.UTF_8).length > MAX_PART_BYTES
        ? Optional.of("A part has at most 1 MiB")
        : Optional.empty();
  }

  int discardStale() {
    return ports.uploads().discardStartedBefore(audit.now().minus(LIFETIME));
  }

  CodeOutcome receive(
      AgentCaller agent,
      CodeRequestCommand command,
      SubmissionRecord request,
      CodePartCommand part) {
    Instant now = audit.now();
    claims.require(agent, command.runId(), command.claimId(), now);
    Optional<SubmissionError> stale = acceptance.stale(command);
    if (stale.isPresent()) {
      return abandon(command.runId(), stale.get());
    }
    discardStale();
    UploadProgress progress =
        ports
            .uploads()
            .add(
                new CodeUploadCommand(
                    new NewSubmissionCommand(agent.projectId(), request, now), part.total()),
                part.number(),
                part.data());
    SubmissionRequests.requireSame(progress.started(), request);
    if (progress.total() != part.total() || !progress.part().equals(part.data())) {
      throw new RequestIdReusedException();
    }
    if (progress.bytes() > MAX_SUBMISSION_BYTES) {
      return abandon(
          command.runId(), new SubmissionError("part", "A submission has at most 32 MiB"));
    }
    if (progress.received().size() < part.total()) {
      return new CodeOutcome.Incomplete(
          IntStream.rangeClosed(1, part.total())
              .filter(number -> !progress.received().contains(number))
              .boxed()
              .toList());
    }
    return complete(agent, command, request, part.digest());
  }

  private CodeOutcome complete(
      AgentCaller agent, CodeRequestCommand command, SubmissionRecord request, String digest) {
    String document = String.join("", ports.uploads().parts(command.runId()));
    if (!digests.document(document).value().equals(digest)) {
      return abandon(
          command.runId(),
          new SubmissionError(
              "part/digest", "The parts do not add up to the digest: send all of them again"));
    }
    Optional<CodeChange> change = ports.documents().read(document);
    if (change.isEmpty()) {
      return abandon(
          command.runId(),
          new SubmissionError(
              "part/data", "The parts are not JSON with files, deletions and libraries"));
    }
    CodeOutcome outcome = acceptance.accept(agent, command, request, change.get());
    ports.uploads().discard(command.runId());
    return outcome;
  }

  private CodeOutcome abandon(RunId runId, SubmissionError error) {
    ports.uploads().discard(runId);
    return acceptance.refused(error.location(), error.message());
  }
}
