package com.kbi.factory.adapter.in.web.dto.response;

import java.time.Instant;
import java.util.List;

/** The automated review of one code version of a run (PRD-010). */
public record CodeReviewResponse(
    int codeVersion,
    String treeDigest,
    boolean blocking,
    List<Finding> findings,
    List<Rule> rules,
    List<String> deletedTests,
    Instant reviewedAt) {

  /** Keeps its own copies. */
  public CodeReviewResponse {
    findings = List.copyOf(findings);
    rules = List.copyOf(rules);
    deletedTests = List.copyOf(deletedTests);
  }

  /** One finding of a scanner. */
  public record Finding(
      String kind,
      String rule,
      String severity,
      String path,
      int line,
      String message,
      boolean blocking) {}

  /** The mutation score of one numbered rule. */
  public record Rule(String rule, String status, int score, int covered, int detected) {}
}
