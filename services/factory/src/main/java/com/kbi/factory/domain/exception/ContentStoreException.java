package com.kbi.factory.domain.exception;

/** Object storage did not do what was asked. */
public class ContentStoreException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Object storage failed. */
  public ContentStoreException() {
    super("Object storage failed");
  }

  /** Keeps the failure that caused this one. */
  public ContentStoreException(Throwable cause) {
    super("Object storage failed", cause);
  }
}
