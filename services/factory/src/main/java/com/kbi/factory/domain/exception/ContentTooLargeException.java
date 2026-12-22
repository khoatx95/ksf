package com.kbi.factory.domain.exception;

/** An input or artifact is above the configured size limit. */
public class ContentTooLargeException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** The content is above the limit. */
  public ContentTooLargeException() {
    super("Content too large");
  }
}
