package com.kbi.etl.application.model.query;

import com.kbi.etl.application.model.result.PublishedColumn;
import com.kbi.etl.application.model.result.PublishedDataset;
import java.util.List;
import java.util.Map;

/**
 * Which rows of a table to read, in the order of its key.
 *
 * @param equal the values that the rows have
 * @param after the key of the last row before them; empty for the first rows
 */
public record RowQuery(
    PublishedDataset dataset, Map<PublishedColumn, Object> equal, List<Object> after, int limit) {

  /** Copies the values. */
  public RowQuery {
    equal = Map.copyOf(equal);
    after = List.copyOf(after);
  }
}
