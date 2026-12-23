package com.kbi.factory.application.port.in;

import com.kbi.factory.application.model.identity.AgentCaller;
import com.kbi.factory.domain.model.ClaimId;
import org.jspecify.annotations.Nullable;

/** Records that an agent is still active, which keeps its claims (PRD-004 FR-004). */
public interface RenewClaimsUseCase {

  /** Extends the unexpired claims of this agent. */
  void renew(AgentCaller agent, @Nullable ClaimId claimId);
}
