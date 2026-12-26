package com.kbi.etl.domain.exception;

/** Vault answers, but nobody has stored the credential yet. */
public class SecretMissingException extends SecretUnavailableException {

  private static final long serialVersionUID = 1L;

  /** Says so without the path. */
  public SecretMissingException() {
    super("Vault has no such credential", null);
  }
}
