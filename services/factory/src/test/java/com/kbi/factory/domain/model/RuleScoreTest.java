package com.kbi.factory.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The score of a numbered rule (PRD-010 FR-003, NFR-003). */
class RuleScoreTest {

  @Test
  void marksRuleWithNoTestAsUntestedAndScoresItZero() {
    assertThat(RuleScore.of(List.of("BR-001"), List.of(), List.of()))
        .containsExactly(new RuleScore("BR-001", RuleStatus.UNTESTED, 0, 0));
  }

  @Test
  void callsRuleWeakBelowSixtyPercent() {
    List<RuleScore> scores =
        RuleScore.of(
            List.of("BR-001", "BR-002", "BR-003", "BR-004"),
            List.of("BR-001", "BR-002", "BR-003", "BR-004"),
            List.of(
                new RuleMutants("BR-001", 5, 3),
                new RuleMutants("BR-002", 1000, 599),
                new RuleMutants("BR-003", 2, 0)));

    assertThat(scores)
        .extracting(RuleScore::status)
        .containsExactly(RuleStatus.TESTED, RuleStatus.WEAK, RuleStatus.WEAK, RuleStatus.WEAK);
    assertThat(scores).extracting(RuleScore::percent).containsExactly(60, 59, 0, 0);
  }

  @Test
  void listsOnlyTheRulesOfTheSpec() {
    assertThat(
            RuleScore.of(
                List.of("BR-001"),
                List.of("BR-001", "BR-999"),
                List.of(new RuleMutants("BR-999", 1, 1))))
        .extracting(RuleScore::rule)
        .containsExactly("BR-001");
  }
}
