package com.kbi.etl.domain.exception;

import org.jspecify.annotations.Nullable;

/** A source system does not answer, or refuses the service. */
public class SourceUnavailableException extends RuntimeException {

  /** Keeps the cause; the message names no address and no credential. */
  public SourceUnavailableException(String message, @Nullable Throwable cause) {
    super(message, cause);
  }
}
