package com.kbi.factory.domain.exception;

/** Another project already has this name. */
public class DuplicateProjectNameException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** The name is taken. */
  public DuplicateProjectNameException() {
    super("Project name already in use");
  }

  /** Keeps the failure that revealed the duplicate. */
  public DuplicateProjectNameException(Throwable cause) {
    super("Project name already in use", cause);
  }
}
