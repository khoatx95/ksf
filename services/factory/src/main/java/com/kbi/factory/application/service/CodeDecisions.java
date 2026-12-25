package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.ApproveCommand;
import com.kbi.factory.application.model.command.CodeDecisionRecord;
import com.kbi.factory.application.model.command.PasskeyAssertion;
import com.kbi.factory.application.model.command.RecordCodeApprovalCommand;
import com.kbi.factory.application.model.command.RejectCommand;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.ApprovalTally;
import com.kbi.factory.application.model.result.DecisionResult;
import com.kbi.factory.application.port.out.CodeDecisionStore;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.BuildPorts;
import com.kbi.factory.application.service.ports.DecisionPorts;
import com.kbi.factory.application.service.ports.PasskeyPorts;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.domain.exception.ContentChangedException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.CodeReview;
import com.kbi.factory.domain.model.CodeVersion;
import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.Decision;
import com.kbi.factory.domain.model.DecisionBinding;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.Passkey;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunTransition;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The decisions on code that waits (PRD-011 FR-002, FR-003): about exactly the version that was
 * reviewed, and confirmed with a passkey as a decision on a design is.
 */
public final class CodeDecisions {

  private final CodeDecisionStore store;
  private final BuildPorts builds;
  private final PasskeyPorts passkeys;
  private final RunPorts runs;
  private final DecisionPorts decisions;
  private final AuditTrail audit;

  /** Wires the decisions to their ports. */
  public CodeDecisions(
      CodeDecisionStore store,
      BuildPorts builds,
      PasskeyPorts passkeys,
      RunPorts runs,
      DecisionPorts decisions,
      AuditPorts auditPorts) {
    this.store = store;
    this.builds = builds;
    this.passkeys = passkeys;
    this.runs = runs;
    this.decisions = decisions;
    this.audit = new AuditTrail(auditPorts);
  }

  /**
   * The code version that waits, if the digest is its own and its review holds nothing back; any
   * other content cannot be decided on.
   */
  CodeVersion requireCurrent(Run run, ContentDigest digest) {
    int number = builds.code().currentVersion(run.id());
    CodeVersion version =
        builds
            .code()
            .find(run.projectId(), number)
            .filter(found -> found.treeDigest().equals(digest))
            .orElseThrow(ContentChangedException::new);
    CodeReview review =
        builds
            .builds()
            .latest(run.id())
            .filter(build -> build.codeVersion() == number)
            .flatMap(build -> builds.builds().review(build.id()))
            .orElseThrow(ContentChangedException::new);
    if (!review.treeDigest().equals(digest)
        || review.blocks(builds.builds().clearedAlarms(run.id()))) {
      throw new ContentChangedException();
    }
    return version;
  }

  DecisionResult approve(Caller caller, Project project, Run run, ApproveCommand command) {
    CodeVersion version = requireCurrent(run, command.digest());
    CodeDecisionRecord decision =
        confirmed(
            caller,
            run,
            version,
            Decision.APPROVE,
            false,
            command.challengeId(),
            command.assertion());
    Instant now = decision.decidedAt();
    Run approved = run.on(RunEvent.APPROVE, now);
    AuditEvent completed = event(caller, approved, AuditAction.RUN_APPROVED, now);
    AuditEvent partial = event(caller, run, AuditAction.RUN_APPROVAL_RECORDED, now);
    int required = project.requiredApprovals();
    ApprovalTally tally =
        store.approve(
            new RecordCodeApprovalCommand(
                decision,
                project.approvers(),
                required,
                change(run, RunEvent.APPROVE, approved, completed, FactoryStep.DELIVER, null),
                partial));
    if (tally.approvals() < required) {
      if (tally.recorded()) {
        audit.published(partial);
      }
      return new DecisionResult(run, tally.approvals(), required);
    }
    audit.published(completed);
    decisions.metrics().approvalGranted();
    return new DecisionResult(approved, tally.approvals(), required);
  }

  DecisionResult reject(
      Caller caller, Project project, Run run, RejectCommand command, String reason) {
    CodeVersion version = requireCurrent(run, command.digest());
    CodeDecisionRecord decision =
        confirmed(
            caller,
            run,
            version,
            Decision.REJECT,
            command.designWrong(),
            command.challengeId(),
            command.assertion());
    Instant now = decision.decidedAt();
    RunEvent verdict = command.designWrong() ? RunEvent.DESIGN_WRONG : RunEvent.REJECT;
    Run rejected = run.on(verdict, now);
    AuditEvent recorded = event(caller, rejected, AuditAction.RUN_REJECTED, now);
    store.reject(decision, change(run, verdict, rejected, recorded, null, reason));
    audit.published(recorded);
    decisions.metrics().rejected();
    if (command.designWrong()) {
      runs.metrics().runPaused();
    }
    return new DecisionResult(rejected, 0, project.requiredApprovals());
  }

  private CodeDecisionRecord confirmed(
      Caller caller,
      Run run,
      CodeVersion version,
      Decision decision,
      boolean designWrong,
      UUID challengeId,
      PasskeyAssertion assertion) {
    Instant now = audit.now();
    DecisionBinding binding = new DecisionBinding(run.id(), decision, version.treeDigest());
    Passkey passkey =
        PasskeyConfirmation.verify(passkeys, caller, binding, challengeId, assertion, now);
    return new CodeDecisionRecord(
        binding,
        run.projectId(),
        version.number(),
        designWrong,
        caller.subject(),
        now,
        assertion,
        passkey.publicKey());
  }

  private AuditEvent event(Caller caller, Run run, AuditAction action, Instant at) {
    return audit.event(caller.subject(), run.projectId(), action, RunChanges.target(run), at);
  }

  private static RunChangeCommand change(
      Run before,
      RunEvent event,
      Run after,
      AuditEvent recorded,
      @Nullable FactoryStep nextStep,
      @Nullable String note) {
    return new RunChangeCommand(
        after,
        RunTransition.of(before, event, after, recorded.actor()).withNote(note),
        recorded,
        nextStep,
        null,
        null,
        false);
  }
}
