package com.kbi.factory.application.port.in;

/** Returns the runs of silent agents to the queue of work (PRD-004 NFR-002). */
public interface ExpireClaimsUseCase {

  /** How many claims expired in this pass. */
  int expireClaims();
}
