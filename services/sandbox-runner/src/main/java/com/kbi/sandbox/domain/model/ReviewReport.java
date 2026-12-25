package com.kbi.sandbox.domain.model;

import java.util.Comparator;
import java.util.List;

/** What the review of built code found (PRD-010): findings and, per rule, the mutation testing. */
public record ReviewReport(List<Finding> findings, List<RuleMutants> rules) {

  private static final int MOST_FINDINGS = 500;

  /** Keeps its own copies; of very many findings the worst are kept. */
  public ReviewReport {
    findings =
        findings.stream()
            .sorted(Comparator.comparing(Finding::kind).thenComparing(Finding::severity))
            .limit(MOST_FINDINGS)
            .toList();
    rules = List.copyOf(rules);
  }
}
