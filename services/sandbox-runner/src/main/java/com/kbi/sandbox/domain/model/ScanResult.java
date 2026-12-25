package com.kbi.sandbox.domain.model;

import java.util.List;

/** How the scans ended and what they found; a scan that did not end well found nothing. */
public record ScanResult(PhaseResult phase, List<Finding> findings) {

  /** Keeps its own copy. */
  public ScanResult {
    findings = List.copyOf(findings);
  }
}
