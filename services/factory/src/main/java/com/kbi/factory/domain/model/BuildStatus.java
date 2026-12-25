package com.kbi.factory.domain.model;

/** Where a build of a code version stands (PRD-009). */
public enum BuildStatus {
  /** Waiting for the sandbox runner to take it. */
  QUEUED,
  /** The runner builds it. */
  CLAIMED,
  /** It compiled, and its own tests and the API tests passed. */
  PASSED,
  /** The code is at fault. */
  FAILED,
  /** The library mirror lacks a library it needs. */
  LIBRARY_MISSING,
  /** The sandbox could not do its part; the code was not judged. */
  OUTAGE;

  /** Whether the build still has to end. */
  public boolean isOpen() {
    return this == QUEUED || this == CLAIMED;
  }
}
