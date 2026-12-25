package com.kbi.factory.domain.model;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * The mutation score of one numbered rule (PRD-010 FR-003): the part of the mutants in the code
 * that its tagged tests cover which those tests also kill.
 */
public record RuleScore(String rule, RuleStatus status, int covered, int detected) {

  /** Below this score a rule is weakly tested (NFR-003, DEC-022). */
  private static final int MINIMUM_PERCENT = 60;

  /** The id under which an approver can clear a weak score. */
  public String alarmId() {
    return "rule:" + rule;
  }

  /** The score in percent, rounded down; a rule that covers nothing scores 0. */
  public int percent() {
    return covered == 0 ? 0 : (int) (100L * detected / covered);
  }

  /**
   * The score of each rule of the spec. A rule that no test is tagged with is untested; a tagged
   * one whose tests cover no mutant, or kill too few, is weak.
   */
  public static List<RuleScore> of(
      List<String> specRules, List<String> taggedRules, List<RuleMutants> mutants) {
    Map<String, RuleMutants> measured =
        mutants.stream()
            .collect(Collectors.toMap(RuleMutants::rule, Function.identity(), (one, other) -> one));
    return specRules.stream()
        .map(rule -> score(rule, taggedRules.contains(rule), measured.get(rule)))
        .toList();
  }

  private static RuleScore score(String rule, boolean tagged, @Nullable RuleMutants measured) {
    if (!tagged) {
      return new RuleScore(rule, RuleStatus.UNTESTED, 0, 0);
    }
    int covered = measured == null ? 0 : measured.covered();
    int detected = measured == null ? 0 : measured.detected();
    boolean enough = covered > 0 && 100L * detected >= (long) MINIMUM_PERCENT * covered;
    return new RuleScore(rule, enough ? RuleStatus.TESTED : RuleStatus.WEAK, covered, detected);
  }
}
