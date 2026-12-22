package com.kbi.factory.domain.exception;

/** The content of an artifact passed its retention period. */
public class ContentExpiredException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** The retention period is over. */
  public ContentExpiredException() {
    super("Content expired");
  }
}
