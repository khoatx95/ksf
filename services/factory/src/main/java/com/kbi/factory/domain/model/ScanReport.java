package com.kbi.factory.domain.model;

import java.util.List;

/** What the sandbox found in a code version that built (PRD-010 FR-001). */
public record ScanReport(List<Finding> findings, List<RuleMutants> mutants) {

  /** Keeps its own copies. */
  public ScanReport {
    findings = List.copyOf(findings);
    mutants = List.copyOf(mutants);
  }
}
