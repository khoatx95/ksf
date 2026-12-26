package com.kbi.etl.application.model.result;

import com.kbi.etl.domain.model.ColumnType;
import java.util.regex.Pattern;

/**
 * A column of a published dataset.
 *
 * @param name its name in the warehouse, in snake case
 * @param isRestricted whether readers need a scope of its own for it
 * @param isFilter whether clients can ask for the rows with one value of it
 */
public record PublishedColumn(
    String name, ColumnType type, String description, boolean isRestricted, boolean isFilter) {

  private static final Pattern SHAPE = Pattern.compile("[a-z][a-z0-9]*(_[a-z0-9]+)*");

  /** Refuses a name that would need quoting, and a filter that tells what is restricted. */
  public PublishedColumn {
    if (!SHAPE.matcher(name).matches()) {
      throw new IllegalArgumentException("Not a name of a published column: " + name);
    }
    if (isRestricted && isFilter) {
      throw new IllegalArgumentException("A filter tells the values of its column: " + name);
    }
  }

  /** The name that clients use, in camel case. */
  public String field() {
    return PublishedDataset.camel(name.split("_", -1));
  }
}
