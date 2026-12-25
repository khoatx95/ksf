package com.kbi.factory.adapter.in.web.dto.response;

import java.time.Instant;
import java.util.List;

/**
 * The automated review of one code version of a run (PRD-010), with what was decided on it
 * (PRD-011).
 *
 * @param blocking whether something still holds the version back
 */
public record CodeReviewResponse(
    int codeVersion,
    String treeDigest,
    boolean blocking,
    List<Finding> findings,
    List<Rule> rules,
    List<String> deletedTests,
    Instant reviewedAt,
    List<Cleared> clearedAlarms,
    List<String> libraries,
    List<Approval> approvals,
    int requiredApprovals) {

  /** Keeps its own copies. */
  public CodeReviewResponse {
    findings = List.copyOf(findings);
    rules = List.copyOf(rules);
    deletedTests = List.copyOf(deletedTests);
    clearedAlarms = List.copyOf(clearedAlarms);
    libraries = List.copyOf(libraries);
    approvals = List.copyOf(approvals);
  }

  /** One finding of a scanner; {@code id} is what clearing it names. */
  public record Finding(
      String id,
      String kind,
      String rule,
      String severity,
      String path,
      int line,
      String message,
      boolean blocking,
      boolean cleared) {}

  /** The mutation score of one numbered rule. */
  public record Rule(
      String alarmId,
      String rule,
      String status,
      int score,
      int covered,
      int detected,
      boolean cleared) {}

  /** A false alarm and the person who called it one. */
  public record Cleared(
      String alarmId,
      int codeVersion,
      String summary,
      String reason,
      String clearedBy,
      Instant clearedAt) {}

  /** One person's approval of the version. */
  public record Approval(String approver, Instant approvedAt) {}
}
