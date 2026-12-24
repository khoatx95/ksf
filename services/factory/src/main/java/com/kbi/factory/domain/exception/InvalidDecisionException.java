package com.kbi.factory.domain.exception;

/** A rejection without a usable reason, or a passkey without a usable name. */
public class InvalidDecisionException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** The message tells the caller what is missing. */
  public InvalidDecisionException(String message) {
    super(message);
  }
}
