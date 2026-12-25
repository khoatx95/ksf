package com.kbi.factory.domain.exception;

/** Nothing was published for the run, as far as the caller may know. */
public final class PublicationNotFoundException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Creates the failure. */
  public PublicationNotFoundException() {
    super("Publication not found");
  }
}
