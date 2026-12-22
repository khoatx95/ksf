package com.kbi.factory.domain.exception;

/** The project has as many unfinished runs as it may have. */
public class ActiveRunLimitException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** The project has as many unfinished runs as it may have. */
  public ActiveRunLimitException() {
    super("Active run limit reached");
  }
}
