package com.kbi.factory.domain.exception;

/** A passkey confirmation that is not accepted; the reason is not told apart for the caller. */
public class PasskeyRefusedException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** The confirmation is refused. */
  public PasskeyRefusedException() {
    super("Passkey confirmation refused");
  }

  /** The confirmation is refused because verifying it failed. */
  public PasskeyRefusedException(Throwable cause) {
    super("Passkey confirmation refused", cause);
  }
}
