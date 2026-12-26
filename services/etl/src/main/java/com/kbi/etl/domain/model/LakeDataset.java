package com.kbi.etl.domain.model;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * How the tables of a dataset are made, as a reviewed file describes it (PRD-021 FR-003, FR-004).
 *
 * @param key the columns whose values name one thing
 * @param latestBy the time that tells which of several records is the latest; absent when it is the
 *     one received last
 * @param types types that differ from those of the schema
 * @param retired columns that the sources may leave out from now on
 * @param care the quality that its owner promises, and whom it is about (PRD-023)
 */
public record LakeDataset(
    DatasetName name,
    String owner,
    String description,
    List<String> key,
    @Nullable String latestBy,
    Map<String, ColumnType> types,
    Set<String> retired,
    List<GoldTable> gold,
    DataCare care) {

  /** Copies the lists. */
  public LakeDataset {
    if (key.isEmpty() || owner.isBlank() || description.isBlank()) {
      throw new IllegalArgumentException(name.value() + " needs a key, an owner and a description");
    }
    key = List.copyOf(key);
    types = Map.copyOf(types);
    retired = Set.copyOf(retired);
    gold = List.copyOf(gold);
  }

  /** Its table with the records as they came. */
  public TableName bronze() {
    return bronze(name);
  }

  /** The table with the records of a dataset as they came. */
  public static TableName bronze(DatasetName dataset) {
    return new TableName(Layer.BRONZE, dataset.value());
  }

  /** Its table with typed records. */
  public TableName silver() {
    return new TableName(Layer.SILVER, name.value());
  }
}
