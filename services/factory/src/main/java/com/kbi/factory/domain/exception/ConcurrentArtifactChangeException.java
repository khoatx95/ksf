package com.kbi.factory.domain.exception;

/** The artifact changed since it was read. */
public class ConcurrentArtifactChangeException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** The version read is no longer current. */
  public ConcurrentArtifactChangeException() {
    super("Artifact changed concurrently");
  }
}
