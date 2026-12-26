package com.kbi.etl.domain.exception;

/** What the caller named does not exist, or the caller may not know that it does. */
public class ResourceNotFoundException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Names the kind of the missing resource. */
  public ResourceNotFoundException(String kind) {
    super(kind + " not found");
  }
}
