package com.kbi.etl.domain.exception;

/** A source that breaks a rule of the registry; the message names the rule. */
public class InvalidSourceException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Names the broken rule. */
  public InvalidSourceException(String rule) {
    super(rule);
  }
}
