package com.kbi.factory.application.service;

import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.model.identity.Caller;
import com.kbi.factory.application.port.in.ExpireClaimsUseCase;
import com.kbi.factory.application.port.in.ReleaseClaimUseCase;
import com.kbi.factory.application.port.in.RenewClaimsUseCase;
import com.kbi.factory.application.service.ports.AccessPorts;
import com.kbi.factory.application.service.ports.AuditPorts;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.domain.exception.ConcurrentRunChangeException;
import com.kbi.factory.domain.exception.RunNotFoundException;
import com.kbi.factory.domain.model.AuditAction;
import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.ProjectId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunClaim;
import com.kbi.factory.domain.model.RunEvent;
import com.kbi.factory.domain.model.RunId;
import com.kbi.factory.domain.model.RunState;
import java.time.Duration;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What keeps a claim alive and what ends it: renewal, release and expiry (PRD-004). */
public final class ClaimUpkeepService
    implements ReleaseClaimUseCase, RenewClaimsUseCase, ExpireClaimsUseCase {

  /** At most this many claims in one pass, so one pass ends. */
  private static final int EXPIRIES_PER_PASS = 100;

  private static final Logger LOG = LoggerFactory.getLogger(ClaimUpkeepService.class);

  private final RunPorts ports;
  private final ProjectAccess access;
  private final AuditTrail audit;
  private final RunChanges changes;
  private final ClaimLifetime lifetime;

  /** Wires the use cases; a claim lasts {@code claimTtl} after the last call of its holder. */
  public ClaimUpkeepService(
      RunPorts ports, AccessPorts accessPorts, AuditPorts auditPorts, Duration claimTtl) {
    this.ports = ports;
    this.access = new ProjectAccess(accessPorts.projects(), accessPorts.metrics());
    this.audit = new AuditTrail(auditPorts);
    this.changes = new RunChanges(ports.runs(), this.audit);
    this.lifetime = new ClaimLifetime(ports, changes, claimTtl);
  }

  @Override
  public Run release(Caller caller, ProjectId projectId, RunId runId) {
    access.requireDeveloperOrAdministrator(caller, projectId);
    // A release is the expiry of the claim, asked for by a person.
    return changes.apply(
        RunChanges.Change.of(
            require(projectId, runId),
            RunEvent.CLAIM_EXPIRED,
            caller.subject(),
            AuditAction.RUN_CLAIM_RELEASED));
  }

  @Override
  public void renew(AgentCaller agent, @Nullable ClaimId claimId) {
    lifetime.renew(agent, claimId, audit.now());
  }

  @Override
  public int expireClaims() {
    int expired = 0;
    for (RunClaim claim : ports.claims().expired(audit.now(), EXPIRIES_PER_PASS)) {
      Optional<Run> working =
          ports
              .runs()
              .find(claim.projectId(), claim.runId())
              .filter(run -> run.state() == RunState.AGENT_WORKING);
      if (working.isPresent()) {
        expired += tryExpire(working.get());
      }
    }
    return expired;
  }

  private int tryExpire(Run working) {
    try {
      lifetime.expire(working, JobService.ACTOR);
      return 1;
    } catch (ConcurrentRunChangeException e) {
      // The holder called again, or the run moved on: nothing expires.
      LOG.atDebug().setCause(e).log("claim expiry skipped");
      return 0;
    }
  }

  private Run require(ProjectId projectId, RunId runId) {
    return ports.runs().find(projectId, runId).orElseThrow(RunNotFoundException::new);
  }
}
