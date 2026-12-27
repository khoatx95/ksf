package com.kbi.etl.domain.exception;

/** The sign-on provider did not take the rights of a recipient; the service tries again. */
public final class RecipientsUnavailableException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Keeps the failure for the log. */
  public RecipientsUnavailableException(Throwable cause) {
    super("The sign-on provider does not answer", cause);
  }
}
