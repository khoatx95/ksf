package com.kbi.etl.application.model.command;

import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.domain.model.LakeColumn;
import java.util.List;
import java.util.Map;

/**
 * What a new version of a table changes.
 *
 * @param operation what was done, such as MERGE
 * @param columns all columns of the table from now on
 * @param properties all properties of the table from now on
 * @param positions the positions that change
 */
public record TableChange(
    String operation,
    List<LakeColumn> columns,
    Map<String, String> properties,
    List<DataFile> added,
    List<DataFile> removed,
    Map<String, Long> positions) {

  /** Copies the content. */
  public TableChange {
    columns = List.copyOf(columns);
    properties = Map.copyOf(properties);
    added = List.copyOf(added);
    removed = List.copyOf(removed);
    positions = Map.copyOf(positions);
  }
}
