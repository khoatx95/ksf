package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.LakeColumn;
import com.kbi.etl.domain.model.TableName;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * A table at one version.
 *
 * @param properties what the service notes about the table
 * @param positions how far the table has read each of its inputs
 */
public record TableSnapshot(
    TableName table,
    long version,
    Instant changedAt,
    List<LakeColumn> columns,
    Map<String, String> properties,
    List<DataFile> files,
    Map<String, Long> positions) {

  /** Copies the content. */
  public TableSnapshot {
    columns = List.copyOf(columns);
    properties = Map.copyOf(properties);
    files = List.copyOf(files);
    positions = Map.copyOf(positions);
  }

  /** How many rows the table has. */
  public long records() {
    return files.stream().mapToLong(DataFile::records).sum();
  }
}
