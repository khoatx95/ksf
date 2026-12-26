package com.kbi.etl.domain.exception;

import java.time.Duration;

/** A client sent more requests than it may. */
public class RateLimitedException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  private final Duration retryAfter;

  /** Refuses the client until the time has passed. */
  public RateLimitedException(Duration retryAfter) {
    super("Too many requests");
    this.retryAfter = retryAfter;
  }

  /** When the client may send again. */
  public Duration retryAfter() {
    return retryAfter;
  }
}
