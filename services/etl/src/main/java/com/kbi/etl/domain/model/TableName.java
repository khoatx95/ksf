package com.kbi.etl.domain.model;

import com.kbi.etl.domain.exception.InvalidRequestException;

/** A table of the lake. */
public record TableName(Layer layer, String name) {

  /** Refuses a name that is not lowercase words joined by hyphens. */
  public TableName {
    if (name.length() > SourceName.MAX_LENGTH || !SourceName.SHAPE.matcher(name).matches()) {
      throw new InvalidRequestException(
          "INVALID_TABLE", "A table name is lowercase words joined by hyphens");
    }
  }

  /** Where its files are in the lake. */
  public String folder() {
    return layer.folder() + "/" + name + "/";
  }
}
