package com.kbi.etl.domain.model;

import java.util.List;
import java.util.Map;

/**
 * A table for readers.
 *
 * @param isInWarehouse whether the marts read it (PRD-022 FR-002)
 * @param persons the column that names a person, by the kind of person (PRD-023 FR-007)
 * @param sql a query over the table {@code silver}, in the words that all engines know
 */
public record GoldTable(
    String name,
    String owner,
    String description,
    List<LakeColumn> columns,
    boolean isInWarehouse,
    Map<String, String> persons,
    String sql) {

  /** Refuses a table that nobody answers for. */
  public GoldTable {
    if (owner.isBlank() || description.isBlank() || columns.isEmpty() || sql.isBlank()) {
      throw new IllegalArgumentException(name + " needs an owner, a description and columns");
    }
    columns = List.copyOf(columns);
    persons = Map.copyOf(persons);
  }

  /** The table in the lake. */
  public TableName table() {
    return new TableName(Layer.GOLD, name);
  }
}
