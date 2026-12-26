package com.kbi.etl.domain.model;

import java.util.List;
import java.util.Locale;

/** How far the data of a table has come (PRD-021). */
public enum Layer {
  /** Records as they were received. */
  BRONZE,
  /** Typed records, one for each business key. */
  SILVER,
  /** Tables for readers. */
  GOLD;

  /** The columns by which the files of its tables are divided. */
  public List<String> partitions() {
    return this == BRONZE ? List.of("source", "date") : List.of();
  }

  /** Its folder in the lake. */
  public String folder() {
    return name().toLowerCase(Locale.ROOT);
  }
}
