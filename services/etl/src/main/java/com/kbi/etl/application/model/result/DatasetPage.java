package com.kbi.etl.application.model.result;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Rows of a dataset.
 *
 * @param items the values by field; a restricted field is absent, an empty one null
 * @param refreshedAt when the data was last refreshed
 * @param next what the next page follows; null after the last page
 */
public record DatasetPage(
    List<Map<String, @Nullable Object>> items, Instant refreshedAt, @Nullable String next) {

  /** Copies the list. */
  public DatasetPage {
    items = List.copyOf(items);
  }
}
