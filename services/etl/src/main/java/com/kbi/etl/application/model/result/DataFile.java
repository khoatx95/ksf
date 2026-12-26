package com.kbi.etl.application.model.result;

import java.util.Map;

/**
 * A Parquet file of a table.
 *
 * @param path its key in the lake
 * @param partition the values of the columns that divide the table
 */
public record DataFile(String path, Map<String, String> partition, long bytes, long records) {

  /** Copies the partition. */
  public DataFile {
    partition = Map.copyOf(partition);
  }
}
