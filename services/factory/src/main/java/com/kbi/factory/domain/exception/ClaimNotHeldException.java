package com.kbi.factory.domain.exception;

/** The caller holds no current claim on the run. */
public class ClaimNotHeldException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** The caller holds no current claim on the run. */
  public ClaimNotHeldException() {
    super("Claim not held");
  }
}
