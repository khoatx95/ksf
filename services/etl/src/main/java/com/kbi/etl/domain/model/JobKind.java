package com.kbi.etl.domain.model;

/** What a job does, which decides the runner that can take it. */
public enum JobKind {
  /** Reads a source; its jobs come from the source registry. */
  EXTRACT,
  /** Brings the raw records of a dataset into its tables (PRD-021). */
  TRANSFORM,
  /** Loads the warehouse with gold tables and builds its marts (PRD-022). */
  MARTS,
  /** Does nothing but take steps, to check the orchestrator itself. */
  PROBE;

  /** Whether an administrator defines jobs of this kind, rather than the registry of sources. */
  public boolean isDefinedByHand() {
    return this != EXTRACT;
  }
}
