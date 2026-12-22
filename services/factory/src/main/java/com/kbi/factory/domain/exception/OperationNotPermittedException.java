package com.kbi.factory.domain.exception;

/** The caller's roles do not allow the operation. */
public class OperationNotPermittedException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** The caller lacks the required role. */
  public OperationNotPermittedException() {
    super("Operation not permitted");
  }
}
