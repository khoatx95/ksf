package com.kbi.etl.domain.exception;

import org.jspecify.annotations.Nullable;

/**
 * Events could not be stored durably, so they are not acknowledged; the sender sends them again.
 */
public class EventsNotStoredException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Names what is not available. */
  public EventsNotStoredException(String message, @Nullable Throwable cause) {
    super(message, cause);
  }
}
