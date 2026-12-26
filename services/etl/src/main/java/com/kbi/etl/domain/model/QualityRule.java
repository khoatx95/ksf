package com.kbi.etl.domain.model;

import java.util.List;

/**
 * What must be true of the rows of a dataset (PRD-023 FR-001).
 *
 * @param columns the columns that it looks at; empty for a rule about the whole table
 * @param limit the least number of rows, or the greatest age in seconds; 0 for the other kinds
 */
public record QualityRule(Kind kind, Severity severity, List<String> columns, long limit) {

  /** What a rule looks at. Each dataset has one rule of every kind. */
  public enum Kind {
    /** The latest record came within the limit. */
    FRESH,
    /** The table has at least so many rows. */
    ROWS,
    /** No two rows have the same values in the columns. */
    UNIQUE,
    /** Every row has a value in the columns. */
    REQUIRED
  }

  /** What a rule that is not met does. */
  public enum Severity {
    /** Readers keep the tables that they have. */
    BLOCKING,
    /** Somebody is told. */
    WARNING
  }

  /** Copies the columns. */
  public QualityRule {
    columns = List.copyOf(columns);
    if (kind == Kind.REQUIRED && columns.isEmpty()) {
      throw new IllegalArgumentException("A rule about required values names its columns");
    }
    if ((kind == Kind.FRESH || kind == Kind.ROWS) && limit <= 0) {
      throw new IllegalArgumentException("A rule about rows or age needs a limit");
    }
  }
}
