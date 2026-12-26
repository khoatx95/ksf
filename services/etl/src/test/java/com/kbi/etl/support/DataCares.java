package com.kbi.etl.support;

import com.kbi.etl.domain.model.DataCare;
import com.kbi.etl.domain.model.QualityRule;
import com.kbi.etl.domain.model.QualityRule.Kind;
import com.kbi.etl.domain.model.QualityRule.Severity;
import java.util.List;
import java.util.Map;

/** What datasets of tests promise. */
public final class DataCares {

  private DataCares() {}

  /** Rules that hold as long as there is a row with a value in the column. */
  public static DataCare of(String column, Map<String, String> persons) {
    return new DataCare(rules(column), persons, null);
  }

  /** The rules of {@link #of}. */
  public static List<QualityRule> rules(String column) {
    return List.of(
        new QualityRule(Kind.FRESH, Severity.WARNING, List.of(), 86400),
        new QualityRule(Kind.ROWS, Severity.BLOCKING, List.of(), 1),
        new QualityRule(Kind.UNIQUE, Severity.BLOCKING, List.of(), 0),
        new QualityRule(Kind.REQUIRED, Severity.BLOCKING, List.of(column), 0));
  }
}
