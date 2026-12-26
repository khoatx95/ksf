package com.kbi.etl.domain.exception;

import org.jspecify.annotations.Nullable;

/** An event breaks a rule of its dataset, so it belongs into the dead letters (PRD-019 FR-002). */
public class InvalidEventException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  private final String code;

  /** Names the broken rule; the message never repeats values of the event. */
  public InvalidEventException(String code, String message, @Nullable Throwable cause) {
    super(message, cause);
    this.code = code;
  }

  /** The stable code of the rule. */
  public String code() {
    return code;
  }
}
