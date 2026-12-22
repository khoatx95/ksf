package com.kbi.factory.domain.exception;

/** Stored content is missing or does not match its digest. */
public class ContentIntegrityException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** The content cannot be trusted and is not returned. */
  public ContentIntegrityException() {
    super("Stored content does not match its digest");
  }
}
