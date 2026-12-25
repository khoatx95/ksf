package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.CodeRecordCommand;
import com.kbi.factory.application.model.command.CodeRequestCommand;
import com.kbi.factory.application.model.command.NewCodeVersionCommand;
import com.kbi.factory.application.model.command.NewSubmissionCommand;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.model.result.CodeOutcome;
import com.kbi.factory.application.model.result.SubmissionRecord;
import com.kbi.factory.application.service.ports.CodePorts;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.CodeChange;
import com.kbi.factory.domain.model.CodeRules;
import com.kbi.factory.domain.model.CodeVersion;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.FileChange;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.ProjectTree;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.RunTransition;
import com.kbi.factory.domain.model.Scaffold;
import com.kbi.factory.domain.model.SubmissionError;
import com.kbi.factory.domain.model.SubmissionKind;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;

/** Turns a complete change into a code version, or refuses it as a whole (PRD-008 FR-002). */
final class CodeAcceptance {

  private final CodePorts ports;
  private final CodeClaim claims;
  private final SubmissionRequests requests;
  private final CodeDigests digests;
  private final AuditTrail audit;
  private final boolean builds;

  CodeAcceptance(
      CodePorts ports,
      CodeClaim claims,
      SubmissionRequests requests,
      CodeDigests digests,
      AuditTrail audit,
      boolean builds) {
    this.builds = builds;
    this.ports = ports;
    this.claims = claims;
    this.requests = requests;
    this.digests = digests;
    this.audit = audit;
  }

  CodeOutcome accept(
      AgentCaller agent, CodeRequestCommand command, SubmissionRecord request, CodeChange change) {
    Instant now = audit.now();
    ProjectId projectId = agent.projectId();
    Run run = claims.require(agent, command.runId(), command.claimId(), now);
    Optional<SubmissionError> stale = stale(command);
    if (stale.isPresent()) {
      return refused(stale.get().location(), stale.get().message());
    }
    Scaffold scaffold = ports.scaffolds().find(projectId, run.id()).orElseThrow();
    ProjectTree base = ProjectTree.of(scaffold, ports.code().changes(run.id()));
    List<SubmissionError> errors = CodeRules.problems(change, scaffold, base);
    if (!errors.isEmpty()) {
      return refused(errors);
    }
    // After the design was redone, the project is new: nothing is wanted yet.
    List<String> libraries =
        ports.code().currentVersion(run.id()) == 0
            ? List.of()
            : libraries(projectId, command.baseVersion());
    List<String> wanted = change.libraries() == null ? libraries : change.libraries();
    if (change.files().isEmpty()
        && change.deletions().isEmpty()
        && wanted.equals(libraries)
        // An empty change accepts what the factory reapplied onto main (PRD-014 FR-002).
        && !reapplied(run.id(), command.baseVersion())) {
      return refused("files", "The submission changes nothing");
    }
    return append(
        new NewSubmissionCommand(projectId, request, now),
        claims.resume(agent, run, command.claimId(), now),
        version(command.baseVersion(), base.with(change), change, wanted));
  }

  private boolean reapplied(RunId runId, int baseVersion) {
    return baseVersion > 0 && ports.main().reappliedVersion(runId) == baseVersion;
  }

  /** Why the run takes no change against this base; empty when it takes one. */
  Optional<SubmissionError> stale(CodeRequestCommand command) {
    if (!ports.scaffolds().exists(command.runId())) {
      return Optional.of(
          new SubmissionError(
              "runId", "This run has no project yet: its design must be approved first"));
    }
    int latest = ports.code().latestVersion(command.runId());
    return command.baseVersion() == latest
        ? Optional.empty()
        : Optional.of(
            new SubmissionError("baseVersion", "The latest code version of this run is " + latest));
  }

  /** The answer to a resend: the version that the request ID made. */
  CodeOutcome replay(ProjectId projectId, SubmissionRecord stored) {
    CodeVersion version = ports.code().find(projectId, stored.version()).orElseThrow();
    return new CodeOutcome.Stored(version.number(), version.rules());
  }

  CodeOutcome refused(String location, String message) {
    return refused(List.of(new SubmissionError(location, message)));
  }

  private CodeOutcome refused(List<SubmissionError> errors) {
    ports.metrics().rejected(SubmissionKind.CODE);
    return new CodeOutcome.Refused(errors);
  }

  private NewCodeVersionCommand version(
      int baseVersion, ProjectTree tree, CodeChange change, List<String> libraries) {
    List<FileChange> changes = new ArrayList<>();
    change.files().forEach(file -> changes.add(new FileChange(file.path(), file.text())));
    change.deletions().forEach(path -> changes.add(new FileChange(path, null)));
    return new NewCodeVersionCommand(
        baseVersion, digests.tree(tree, libraries), libraries, tree.rules(), changes);
  }

  private List<String> libraries(ProjectId projectId, int version) {
    return ports.code().find(projectId, version).map(CodeVersion::libraries).orElse(List.of());
  }

  /** With the sandbox, the factory takes the run to build the version (PRD-009 FR-004). */
  private @Nullable RunChangeCommand handover(Run run, AuditEvent event) {
    if (!builds) {
      return null;
    }
    Run after = run.on(RunEvent.SUBMIT, event.occurredAt());
    return new RunChangeCommand(
        after,
        RunTransition.of(run, RunEvent.SUBMIT, after, event.actor()),
        event,
        FactoryStep.BUILD,
        null,
        null,
        false);
  }

  private CodeOutcome append(
      NewSubmissionCommand submission, Run run, NewCodeVersionCommand version) {
    SubmissionRecord request = submission.request();
    ProjectId projectId = submission.projectId();
    AtomicReference<AuditEvent> recorded = new AtomicReference<>();
    SubmissionRecord stored =
        ports
            .code()
            .append(
                submission,
                run,
                version,
                number -> {
                  AuditEvent event =
                      audit.event(
                          request.holder(),
                          projectId,
                          AuditAction.CODE_SUBMITTED,
                          "project/" + projectId.value() + "/code/" + number,
                          submission.at());
                  recorded.set(event);
                  return new CodeRecordCommand(event, handover(run, event));
                });
    SubmissionRequests.requireSame(stored, request);
    requests.published(SubmissionKind.CODE, recorded.get());
    return new CodeOutcome.Stored(stored.version(), version.rules());
  }
}
