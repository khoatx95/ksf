package com.kbi.factory.domain.exception;

/** The run has no design yet. */
public class DesignNotFoundException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Nothing to review. */
  public DesignNotFoundException() {
    super("The run has no design");
  }
}
