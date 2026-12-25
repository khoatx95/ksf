package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.ApproveCommand;
import com.kbi.factory.application.model.command.DecisionChallengeCommand;
import com.kbi.factory.application.model.command.DecisionRecord;
import com.kbi.factory.application.model.command.PasskeyAssertion;
import com.kbi.factory.application.model.command.RecordApprovalCommand;
import com.kbi.factory.application.model.command.RejectCommand;
import com.kbi.factory.application.model.command.RunChangeCommand;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.model.result.ApprovalTally;
import com.kbi.factory.application.model.result.DecisionOptions;
import com.kbi.factory.application.model.result.DecisionResult;
import com.kbi.factory.application.port.in.ApproveRunUseCase;
import com.kbi.factory.application.port.in.RejectRunUseCase;
import com.kbi.factory.application.port.in.StartDecisionUseCase;
import com.kbi.factory.application.port.out.ScaffoldStore;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.DecisionPorts;
import com.kbi.factory.application.service.ports.PasskeyPorts;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.domain.exception.ContentChangedException;
import com.kbi.factory.domain.exception.InvalidDecisionException;
import com.kbi.factory.domain.exception.InvalidRunTransitionException;
import com.kbi.factory.domain.exception.RunNotFoundException;
import com.kbi.factory.domain.exception.UnansweredQuestionsException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.AuditEvent;
import com.kbi.factory.domain.model.ContentDigest;
import com.kbi.factory.domain.model.Decision;
import com.kbi.factory.domain.model.DecisionBinding;
import com.kbi.factory.domain.model.DesignRevision;
import com.kbi.factory.domain.model.FactoryStep;
import com.kbi.factory.domain.model.Passkey;
import com.kbi.factory.domain.model.PasskeyChallenge;
import com.kbi.factory.domain.model.Project;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.RunState;
import com.kbi.factory.domain.model.RunTransition;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The human gate (PRD-006 FR-004 to FR-008). A decision is taken only from an approver, about the
 * version that waits now, and with a passkey signature over a challenge bound to exactly that.
 */
public final class DecisionService
    implements StartDecisionUseCase, ApproveRunUseCase, RejectRunUseCase {

  /** The longest reason of a rejection, as long as a history note. */
  private static final int MAX_REASON = 4000;

  private final RunPorts runs;
  private final DecisionPorts ports;
  private final PasskeyPorts passkeys;
  private final ProjectAccess access;
  private final AuditTrail audit;
  private final DesignReviews designs;
  private final FactoryStep afterApproval;
  private final ScaffoldStore scaffolds;
  private final @Nullable CodeDecisions code;

  /**
   * Wires the use cases to their ports; a run with an approved design goes on with the step {@code
   * afterApproval}. Once it has its project, what waits is code: {@code code} decides on it, and
   * without it nothing does.
   */
  public DecisionService(
      RunPorts runs,
      DecisionPorts ports,
      PasskeyPorts passkeys,
      AccessPorts accessPorts,
      AuditPorts auditPorts,
      FactoryStep afterApproval,
      ScaffoldStore scaffolds,
      @Nullable CodeDecisions code) {
    this.afterApproval = afterApproval;
    this.scaffolds = scaffolds;
    this.code = code;
    this.runs = runs;
    this.ports = ports;
    this.passkeys = passkeys;
    this.access = new ProjectAccess(accessPorts.projects(), accessPorts.metrics());
    this.audit = new AuditTrail(auditPorts);
    this.designs = new DesignReviews(ports.versions(), ports.checker());
  }

  @Override
  public DecisionOptions startDecision(Caller caller, DecisionChallengeCommand command) {
    access.requireApprover(caller, command.projectId());
    Run run = waiting(command.projectId(), command.runId());
    if (scaffolds.exists(run.id())) {
      code().requireCurrent(run, command.digest());
    } else {
      currentDesign(run, command.digest(), command.decision());
    }
    DecisionBinding binding = new DecisionBinding(run.id(), command.decision(), command.digest());
    PasskeyChallenge challenge =
        PasskeyChallenge.issued(
            caller.subject(), binding, passkeys.verifier().newChallenge(binding), audit.now());
    passkeys.store().save(challenge);
    return new DecisionOptions(
        challenge.id(),
        challenge.value(),
        passkeys.verifier().relyingPartyId(),
        passkeys.store().list(caller.subject()).stream().map(Passkey::credentialId).toList());
  }

  @Override
  public DecisionResult approve(Caller caller, ApproveCommand command) {
    Project project = access.requireApprover(caller, command.projectId());
    Run run = waiting(command.projectId(), command.runId());
    if (scaffolds.exists(run.id())) {
      return code().approve(caller, project, run, command);
    }
    DesignRevision design = currentDesign(run, command.digest(), Decision.APPROVE);
    DecisionRecord decision =
        confirmed(
            caller,
            new DecisionBinding(run.id(), Decision.APPROVE, command.digest()),
            design,
            command.challengeId(),
            command.assertion());
    Instant now = decision.decidedAt();
    Run approved = run.on(RunEvent.APPROVE, now);
    AuditEvent completed = event(caller, approved, AuditAction.RUN_APPROVED, now);
    AuditEvent partial = event(caller, run, AuditAction.RUN_APPROVAL_RECORDED, now);
    int required = project.requiredApprovals();
    ApprovalTally tally =
        ports
            .store()
            .approve(
                new RecordApprovalCommand(
                    decision,
                    project.approvers(),
                    required,
                    change(run, RunEvent.APPROVE, approved, completed, afterApproval, null),
                    partial));
    if (tally.approvals() < required) {
      if (tally.recorded()) {
        audit.published(partial);
      }
      return new DecisionResult(run, tally.approvals(), required);
    }
    audit.published(completed);
    ports.metrics().approvalGranted();
    return new DecisionResult(approved, tally.approvals(), required);
  }

  @Override
  public DecisionResult reject(Caller caller, RejectCommand command) {
    final Project project = access.requireApprover(caller, command.projectId());
    String reason = command.reason().strip();
    if (reason.isEmpty() || reason.length() > MAX_REASON) {
      throw new InvalidDecisionException("A rejection needs a reason of 1 to 4000 characters");
    }
    Run run = waiting(command.projectId(), command.runId());
    if (scaffolds.exists(run.id())) {
      return code().reject(caller, project, run, command, reason);
    }
    if (command.designWrong()) {
      throw new InvalidDecisionException("A design that waits is rejected as it is");
    }
    DesignRevision design = currentDesign(run, command.digest(), Decision.REJECT);
    DecisionRecord decision =
        confirmed(
            caller,
            new DecisionBinding(run.id(), Decision.REJECT, command.digest()),
            design,
            command.challengeId(),
            command.assertion());
    Instant now = decision.decidedAt();
    Run rejected = run.on(RunEvent.REJECT, now);
    AuditEvent recorded = event(caller, rejected, AuditAction.RUN_REJECTED, now);
    ports.store().reject(decision, change(run, RunEvent.REJECT, rejected, recorded, null, reason));
    audit.published(recorded);
    ports.metrics().rejected();
    return new DecisionResult(rejected, 0, project.requiredApprovals());
  }

  private Run waiting(ProjectId projectId, RunId runId) {
    Run run = runs.runs().find(projectId, runId).orElseThrow(RunNotFoundException::new);
    if (run.state() != RunState.WAITING_FOR_APPROVAL) {
      throw new InvalidRunTransitionException();
    }
    return run;
  }

  /** The design that waits, if the digest is its own and it may get this decision. */
  private DesignRevision currentDesign(Run run, ContentDigest digest, Decision decision) {
    DesignRevision design = designs.latest(run.projectId(), run.id());
    if (!design.digest().equals(digest)) {
      throw new ContentChangedException();
    }
    if (decision == Decision.APPROVE) {
      List<String> open =
          designs.unanswered(designs.snapshot(run.projectId(), design.version()).spec());
      if (!open.isEmpty()) {
        throw new UnansweredQuestionsException(open.size());
      }
    }
    return design;
  }

  /** The decision, once the caller's passkey signed exactly it. The challenge is used up. */
  private DecisionRecord confirmed(
      Caller caller,
      DecisionBinding binding,
      DesignRevision design,
      UUID challengeId,
      PasskeyAssertion assertion) {
    Instant now = audit.now();
    Passkey passkey =
        PasskeyConfirmation.verify(passkeys, caller, binding, challengeId, assertion, now);
    return new DecisionRecord(
        binding, design, caller.subject(), now, assertion, passkey.publicKey());
  }

  private CodeDecisions code() {
    if (code == null) {
      throw new InvalidRunTransitionException();
    }
    return code;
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
