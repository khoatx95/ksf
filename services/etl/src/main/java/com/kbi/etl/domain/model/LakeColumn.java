package com.kbi.etl.domain.model;

import java.util.regex.Pattern;

/** A column of a table of the lake. Names that begin with an underscore are for the service. */
public record LakeColumn(String name, ColumnType type) {

  private static final Pattern SHAPE = Pattern.compile("[A-Za-z_][A-Za-z0-9_]{0,99}");

  /** Refuses a name that would need quoting. */
  public LakeColumn {
    if (!SHAPE.matcher(name).matches()) {
      throw new IllegalArgumentException(
          "A column name is made of letters, digits and underscores: " + name);
    }
  }
}
