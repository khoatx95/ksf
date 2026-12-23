package com.kbi.factory.application.service;

import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.application.service.ports.RunPorts;
import com.kbi.factory.domain.exception.ClaimNotHeldException;
import com.kbi.factory.domain.exception.RunNotFoundException;
import com.kbi.factory.domain.model.ClaimId;
import com.kbi.factory.domain.model.Run;
import com.kbi.factory.domain.model.RunId;
import java.time.Instant;

/** The run an agent holds: what only the claim holder may do starts here (PRD-004 FR-004). */
final class HeldClaim {

  private HeldClaim() {}

  static Run require(RunPorts ports, AgentCaller agent, RunId runId, ClaimId claimId, Instant now) {
    Run run = ports.runs().find(agent.projectId(), runId).orElseThrow(RunNotFoundException::new);
    if (ports
        .claims()
        .find(runId)
        .filter(claim -> claim.isHeldBy(agent.caller().subject(), claimId, now))
        .isEmpty()) {
      throw new ClaimNotHeldException();
    }
    return run;
  }
}
