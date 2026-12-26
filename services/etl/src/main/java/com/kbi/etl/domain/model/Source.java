package com.kbi.etl.domain.model;

import java.time.Instant;

/** One version of a source. A change makes a new version; the old ones stay readable (FR-006). */
public record Source(
    SourceName name,
    int version,
    SourceDefinition definition,
    Instant changedAt,
    String changedBy) {

  /** The version that follows this one with a new definition. */
  public Source changedTo(SourceDefinition next, Instant at, String by) {
    return new Source(name, version + 1, next, at, by);
  }
}
