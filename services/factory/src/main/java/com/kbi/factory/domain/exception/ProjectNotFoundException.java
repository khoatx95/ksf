package com.kbi.factory.domain.exception;

/** The project does not exist, or the caller does not belong to it; the two look the same. */
public class ProjectNotFoundException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** No project the caller may see has the ID. */
  public ProjectNotFoundException() {
    super("Project not found");
  }
}
