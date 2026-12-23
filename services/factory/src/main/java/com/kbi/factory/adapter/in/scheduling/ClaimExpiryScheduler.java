package com.kbi.factory.adapter.in.scheduling;

import com.kbi.factory.application.port.in.ExpireClaimsUseCase;
import org.springframework.scheduling.annotation.Scheduled;

/** Returns the runs of silent agents to the queue of work (PRD-004 NFR-002). */
public final class ClaimExpiryScheduler {

  private final ExpireClaimsUseCase expireClaims;

  /** Expires claims through the use case. */
  public ClaimExpiryScheduler(ExpireClaimsUseCase expireClaims) {
    this.expireClaims = expireClaims;
  }

  /** One pass over the expired claims. */
  @Scheduled(fixedDelayString = "${factory.runs.claim-expiry-interval}")
  public void expire() {
    expireClaims.expireClaims();
  }
}
