package com.kbi.factory.domain.exception;

/** The run changed since it was read. */
public class ConcurrentRunChangeException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** The run changed since it was read. */
  public ConcurrentRunChangeException() {
    super("Run changed concurrently");
  }
}
