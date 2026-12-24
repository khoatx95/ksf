package com.kbi.factory.domain.exception;

/** The person has as many passkeys as they may, or this credential is registered already. */
public class PasskeyLimitException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** No further passkey is stored. */
  public PasskeyLimitException() {
    super("Passkey cannot be added");
  }

  /** The store refused the passkey. */
  public PasskeyLimitException(Throwable cause) {
    super("Passkey cannot be added", cause);
  }
}
