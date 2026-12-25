package com.kbi.factory.domain.exception;

/** The mail server did not take a mail; the message names no recipient. */
public final class MailDeliveryException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** A mail that was not accepted. */
  public MailDeliveryException(Throwable cause) {
    super("The mail server did not take the mail", cause);
  }
}
