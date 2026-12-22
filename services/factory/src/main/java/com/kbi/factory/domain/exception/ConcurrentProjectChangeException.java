package com.kbi.factory.domain.exception;

/** The project changed since it was read. */
public class ConcurrentProjectChangeException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** The version the caller read is no longer current. */
  public ConcurrentProjectChangeException() {
    super("Project changed concurrently");
  }

  /** Keeps the failure that revealed the concurrent change. */
  public ConcurrentProjectChangeException(Throwable cause) {
    super("Project changed concurrently", cause);
  }
}
