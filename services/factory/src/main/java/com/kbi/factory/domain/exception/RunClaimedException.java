package com.kbi.factory.domain.exception;

import java.time.Instant;

/** Another agent holds the run; the claim ends at the given time unless it is renewed. */
public class RunClaimedException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  private final Instant expiresAt;

  /** The run is held until this time, or longer if its holder stays active. */
  public RunClaimedException(Instant expiresAt) {
    super("Run claimed by another agent");
    this.expiresAt = expiresAt;
  }

  /** When the claim ends unless its holder renews it. */
  public Instant expiresAt() {
    return expiresAt;
  }
}
