package com.kbi.etl.application.model.query;

import java.util.Map;

/**
 * Which rows of a dataset a client wants.
 *
 * @param filters the value of fields as text; a row has all of them
 */
public record DatasetQuery(String dataset, Map<String, String> filters, PageQuery page) {

  /** Copies the filters. */
  public DatasetQuery {
    filters = Map.copyOf(filters);
  }
}
