package com.kbi.etl.domain.exception;

/** A source that breaks a rule of the registry; the message names the rule. */
public class InvalidSourceException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Names the broken rule. */
  public InvalidSourceException(String rule) {
    super(rule);
  }

  /** Names the broken rule and keeps what showed it. */
  public InvalidSourceException(String rule, Throwable cause) {
    super(rule, cause);
  }
}
