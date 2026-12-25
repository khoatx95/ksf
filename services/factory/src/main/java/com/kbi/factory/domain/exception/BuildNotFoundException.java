package com.kbi.factory.domain.exception;

/** The factory does not wait for a result of this build: it has none, or another one. */
public final class BuildNotFoundException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** A build that takes no result. */
  public BuildNotFoundException() {
    super("No build waits for this result");
  }
}
