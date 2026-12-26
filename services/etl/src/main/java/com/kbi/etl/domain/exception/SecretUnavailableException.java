package com.kbi.etl.domain.exception;

import org.jspecify.annotations.Nullable;

/** A credential cannot be read; neither its value nor its path is in the message. */
public class SecretUnavailableException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Says why, without the credential. */
  public SecretUnavailableException(String reason, @Nullable Throwable cause) {
    super(reason, cause);
  }
}
