package com.kbi.etl.domain.model;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * A table, topic or stream of a source, and what of it may leave the source (PRD-020 FR-004).
 *
 * @param name its name in the source, for a table with its schema
 * @param columns the columns of a table that were looked at, with their classification
 * @param masked the columns whose text is replaced before it leaves the source
 */
public record CapturedData(
    String name, DatasetName dataset, Map<String, Classification> columns, Set<String> masked) {

  /** Copies the columns. */
  public CapturedData {
    columns = Collections.unmodifiableMap(new TreeMap<>(columns));
    masked = Set.copyOf(masked);
  }

  /** The columns that are read: a restricted one only when it is masked. */
  public List<String> captured() {
    return columns.entrySet().stream()
        .filter(column ->
            column.getValue() != Classification.RESTRICTED || masked.contains(column.getKey()))
        .map(Map.Entry::getKey)
        .toList();
  }
}
