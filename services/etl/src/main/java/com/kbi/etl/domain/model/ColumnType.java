package com.kbi.etl.domain.model;

import java.util.regex.Pattern;

/** The type of a column: STRING, BIGINT, DOUBLE, BOOLEAN, TIMESTAMP, DATE or DECIMAL(p,s). */
public record ColumnType(String name) {

  // First, because the types below are checked with it.
  private static final Pattern SHAPE =
      Pattern.compile(
          "STRING|BIGINT|DOUBLE|BOOLEAN|TIMESTAMP|DATE"
              + "|DECIMAL\\(([1-9]|[12]\\d|3[0-8]),([0-9]|1\\d)\\)");

  public static final ColumnType STRING = new ColumnType("STRING");
  public static final ColumnType BIGINT = new ColumnType("BIGINT");
  public static final ColumnType DOUBLE = new ColumnType("DOUBLE");
  public static final ColumnType BOOLEAN = new ColumnType("BOOLEAN");

  /** A point in time, in microseconds. */
  public static final ColumnType TIMESTAMP = new ColumnType("TIMESTAMP");

  public static final ColumnType DATE = new ColumnType("DATE");

  /** Refuses other types. */
  public ColumnType {
    if (!SHAPE.matcher(name).matches()) {
      throw new IllegalArgumentException("Not a type of a column: " + name);
    }
  }
}
