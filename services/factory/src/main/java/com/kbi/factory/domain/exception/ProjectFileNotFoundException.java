package com.kbi.factory.domain.exception;

/** The project has no such file. */
public class ProjectFileNotFoundException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** The project has no such file. */
  public ProjectFileNotFoundException() {
    super("Project file not found");
  }
}
