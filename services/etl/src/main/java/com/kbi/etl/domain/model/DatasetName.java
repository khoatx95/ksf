package com.kbi.etl.domain.model;

import com.kbi.etl.domain.exception.InvalidSourceException;

/** The dataset that a source feeds; several sources may feed one. */
public record DatasetName(String value) {

  /** Refuses a name that a topic, a path or a table could not carry. */
  public DatasetName {
    if (value.length() > SourceName.MAX_LENGTH || !SourceName.SHAPE.matcher(value).matches()) {
      throw new InvalidSourceException("A dataset name is lowercase words joined by hyphens");
    }
  }

  /** The name as a table: snake case. */
  public String tableName() {
    return value.replace('-', '_');
  }
}
