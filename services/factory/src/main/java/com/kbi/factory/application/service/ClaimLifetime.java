package com.kbi.factory.application.service;

import com.kbi.factory.application.model.command.ClaimRenewalCommand;
import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunEvent;
import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** How long a claim lasts: what a call of the holder extends and what silence ends. */
final class ClaimLifetime {

  private final RunPorts ports;
  private final RunChanges changes;
  private final Duration ttl;

  ClaimLifetime(RunPorts ports, RunChanges changes, Duration ttl) {
    this.ports = ports;
    this.changes = changes;
    this.ttl = ttl;
  }

  /** When a claim made or renewed at {@code now} ends. */
  Instant until(Instant now) {
    return now.plus(ttl);
  }

  /** Extends the agent's claims from this session and the one it presents. */
  void renew(AgentCaller agent, @Nullable ClaimId claimId, Instant now) {
    ports
        .claims()
        .renew(
            new ClaimRenewalCommand(
                agent.projectId(),
                agent.caller().subject(),
                agent.session(),
                claimId,
                now,
                until(now)));
  }

  /** Ends the claim on the run, which waits for an agent again. */
  Run expire(Run run, String actor) {
    Run waiting =
        changes.apply(
            RunChanges.Change.of(
                run, RunEvent.CLAIM_EXPIRED, actor, AuditAction.RUN_CLAIM_EXPIRED));
    ports.metrics().claimExpired();
    return waiting;
  }
}
