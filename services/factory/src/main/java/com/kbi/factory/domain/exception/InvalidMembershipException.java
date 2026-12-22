package com.kbi.factory.domain.exception;

/** The requested members would break a rule of the project. */
public class InvalidMembershipException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** The message names the broken rule and no personal data. */
  public InvalidMembershipException(String message) {
    super(message);
  }
}
