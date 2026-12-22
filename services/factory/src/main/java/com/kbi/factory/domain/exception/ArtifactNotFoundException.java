package com.kbi.factory.domain.exception;

/** The project has no artifact with this ID. */
public class ArtifactNotFoundException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** No such artifact in the project. */
  public ArtifactNotFoundException() {
    super("Artifact not found");
  }
}
