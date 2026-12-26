package com.kbi.etl.domain.exception;

import org.jspecify.annotations.Nullable;

/** Stored events cannot be read at the moment. */
public class EventsUnavailableException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Names what is not available. */
  public EventsUnavailableException(String message, @Nullable Throwable cause) {
    super(message, cause);
  }
}
