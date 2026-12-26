package com.kbi.etl.domain.exception;

import org.jspecify.annotations.Nullable;

/** A step of a job failed in a way its runner explains; the message is shown to operators. */
public class StepFailedException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Explains the failure without any credential or record. */
  public StepFailedException(String message, @Nullable Throwable cause) {
    super(message, cause);
  }
}
