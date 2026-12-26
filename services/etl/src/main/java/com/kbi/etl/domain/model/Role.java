package com.kbi.etl.domain.model;

/** What a caller may do; each role includes the ones below it (PRD-015 FR-002). */
public enum Role {
  READER,
  OPERATOR,
  ADMINISTRATOR;

  /** Whether this role includes the other. */
  public boolean includes(Role other) {
    return compareTo(other) >= 0;
  }
}
