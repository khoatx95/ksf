package com.kbi.etl.domain.exception;

/** What was asked for breaks a rule; {@code code} is stable for clients. */
public class InvalidRequestException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  private final String code;

  /** Names the broken rule for clients and for people. */
  public InvalidRequestException(String code, String message) {
    super(message);
    this.code = code;
  }

  /** Names the broken rule and keeps the failure that showed it. */
  public InvalidRequestException(String code, String message, Throwable cause) {
    super(message, cause);
    this.code = code;
  }

  /** The stable code of the rule. */
  public String code() {
    return code;
  }
}
