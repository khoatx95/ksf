package com.kbi.factory.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The automated review of one code version that built (PRD-010), kept with the digest of exactly
 * that version (FR-005).
 *
 * @param buildId the build that the review belongs to
 * @param findings of the secret and security scanners
 * @param rules the score of each numbered rule of the spec
 * @param deletedTests tests of the project as it was, or of an earlier version, that this version
 *     does not have
 */
public record CodeReview(
    UUID buildId,
    ProjectId projectId,
    RunId runId,
    int codeVersion,
    ContentDigest treeDigest,
    List<Finding> findings,
    List<RuleScore> rules,
    List<String> deletedTests,
    Instant at) {

  /** Keeps its own copies. */
  public CodeReview {
    findings = List.copyOf(findings);
    rules = List.copyOf(rules);
    deletedTests = List.copyOf(deletedTests);
  }

  /** Whether the run goes back to the agent (FR-002). */
  public boolean blocks() {
    return findings.stream().anyMatch(Finding::blocks)
        || rules.stream().anyMatch(rule -> rule.status() != RuleStatus.TESTED);
  }
}
