package com.kbi.etl.domain.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * What the owner of a dataset promises about its data (PRD-023).
 *
 * @param quality one rule of each kind
 * @param persons the column that names a person, by the kind of person
 * @param retiredOn the day from which nothing of the dataset is kept; absent while it is in use
 */
public record DataCare(
    List<QualityRule> quality, Map<String, String> persons, @Nullable LocalDate retiredOn) {

  /** Refuses a dataset without a rule of each kind. */
  public DataCare {
    quality = List.copyOf(quality);
    persons = Map.copyOf(persons);
    Set<QualityRule.Kind> kinds =
        quality.stream().map(QualityRule::kind).collect(Collectors.toSet());
    if (kinds.size() != QualityRule.Kind.values().length || kinds.size() != quality.size()) {
      throw new IllegalArgumentException("A dataset has one quality rule of each kind");
    }
  }

  /** The rule of the kind. */
  public QualityRule rule(QualityRule.Kind kind) {
    return quality.stream().filter(rule -> rule.kind() == kind).findFirst().orElseThrow();
  }

  /** Whether nothing of the dataset is kept on the day. */
  public boolean isRetired(LocalDate day) {
    return retiredOn != null && !day.isBefore(retiredOn);
  }
}
