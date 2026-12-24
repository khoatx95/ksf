package com.kbi.factory.application.service;

import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.domain.exception.ClaimNotHeldException;
import com.kbi.factory.domain.exception.RunNotFoundException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunClaim;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.RunState;
import java.time.Instant;
import java.util.Optional;

/**
 * Who may deliver code for a run: the holder of its claim, and late, after the claim expired, the
 * same holder while nobody else has claimed the run since (PRD-008 FR-005).
 */
final class CodeClaim {

  private final RunPorts ports;
  private final RunChanges changes;
  private final ClaimLifetime lifetime;

  CodeClaim(RunPorts ports, RunChanges changes, ClaimLifetime lifetime) {
    this.ports = ports;
    this.changes = changes;
    this.lifetime = lifetime;
  }

  /** The run, if the caller may deliver for it; changes nothing. */
  Run require(AgentCaller agent, RunId runId, ClaimId claimId, Instant now) {
    Run run = ports.runs().find(agent.projectId(), runId).orElseThrow(RunNotFoundException::new);
    Optional<RunClaim> claim = ports.claims().find(runId);
    if (isHeld(claim, agent, claimId, now)) {
      return run;
    }
    boolean ended =
        claim
            .map(found -> found.isExpired(now))
            .orElseGet(() -> run.state() == RunState.WAITING_FOR_AGENT);
    if (!ended || !ports.claims().maySendLate(runId, claimId, agent.caller().subject())) {
      throw new ClaimNotHeldException();
    }
    return run;
  }

  /** The run with the caller holding it again, for late work that is about to be accepted. */
  Run resume(AgentCaller agent, Run run, ClaimId claimId, Instant now) {
    Optional<RunClaim> claim = ports.claims().find(run.id());
    if (isHeld(claim, agent, claimId, now)) {
      return run;
    }
    Run waiting = claim.isPresent() ? lifetime.expire(run, JobService.ACTOR) : run;
    String subject = agent.caller().subject();
    RunClaim grant =
        new RunClaim(
            run.id(), run.projectId(), claimId, subject, agent.session(), now, lifetime.until(now));
    return changes.apply(
        RunChanges.Change.of(waiting, RunEvent.CLAIM, subject, AuditAction.RUN_CLAIMED)
            .granting(grant));
  }

  private static boolean isHeld(
      Optional<RunClaim> claim, AgentCaller agent, ClaimId claimId, Instant now) {
    return claim
        .filter(found -> found.isHeldBy(agent.caller().subject(), claimId, now))
        .isPresent();
  }
}
