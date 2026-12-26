package com.kbi.etl.domain.exception;

/** The cursor of a page is not one that this service gave. */
public class InvalidCursorException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Keeps why the cursor could not be read. */
  public InvalidCursorException(Throwable cause) {
    super("Invalid cursor", cause);
  }
}
