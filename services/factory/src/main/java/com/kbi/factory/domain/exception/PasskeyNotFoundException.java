package com.kbi.factory.domain.exception;

/** The caller has no such passkey. */
public class PasskeyNotFoundException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** No such passkey of this person. */
  public PasskeyNotFoundException() {
    super("Passkey not found");
  }
}
