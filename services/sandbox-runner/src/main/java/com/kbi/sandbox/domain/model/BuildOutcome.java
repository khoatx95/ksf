package com.kbi.sandbox.domain.model;

/** What came of a build. */
public enum BuildOutcome {
  /** It compiled, and its own tests and the API tests passed. */
  PASSED,
  /** The code is at fault. */
  FAILED,
  /** The mirror does not have a library it needs, so a person has to look. */
  LIBRARY_MISSING,
  /** The sandbox could not do its part; the code was not judged. */
  OUTAGE
}
