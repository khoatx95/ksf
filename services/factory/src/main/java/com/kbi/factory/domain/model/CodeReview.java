package com.kbi.factory.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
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

  /** Whether the run goes back to the agent (FR-002) while nothing is cleared. */
  public boolean blocks() {
    return blocks(List.of());
  }

  /** Whether something still holds the version back after the cleared alarms (PRD-011). */
  public boolean blocks(List<ClearedAlarm> cleared) {
    return findings.stream().anyMatch(finding -> finding.blocks() && !isCleared(finding, cleared))
        || rules.stream()
            .anyMatch(rule -> rule.status() != RuleStatus.TESTED && !isCleared(rule, cleared));
  }

  /** Whether an approver cleared the finding, in this version or an earlier one. */
  public boolean isCleared(Finding finding, List<ClearedAlarm> cleared) {
    return cleared.stream().anyMatch(alarm -> alarm.alarmId().equals(finding.id()));
  }

  /** Whether an approver cleared the weak score of the rule in this version. */
  public boolean isCleared(RuleScore rule, List<ClearedAlarm> cleared) {
    return cleared.stream()
        .anyMatch(
            alarm -> alarm.codeVersion() == codeVersion && alarm.alarmId().equals(rule.alarmId()));
  }

  /**
   * What the open alarm with this id is, in one line; empty when this review has no such alarm that
   * a person may clear. An untested rule is a gap, not a false alarm.
   */
  public Optional<String> openAlarm(String alarmId, List<ClearedAlarm> cleared) {
    Optional<String> finding =
        findings.stream()
            .filter(found -> found.id().equals(alarmId) && found.blocks())
            .filter(found -> !isCleared(found, cleared))
            .map(found -> found.rule() + " at " + found.path() + ":" + found.line())
            .findFirst();
    return finding.or(() ->
        rules.stream()
            .filter(rule -> rule.alarmId().equals(alarmId) && rule.status() == RuleStatus.WEAK)
            .filter(rule -> !isCleared(rule, cleared))
            .map(rule -> rule.rule() + " weakly tested, " + rule.percent() + "%")
            .findFirst());
  }
}
