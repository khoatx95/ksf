package com.kbi.factory.domain.exception;

/** The latest review of the run has no such alarm that a person may clear. */
public final class AlarmNotFoundException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** An alarm that cannot be cleared. */
  public AlarmNotFoundException() {
    super("The latest review has no open alarm with this id that can be cleared");
  }
}
