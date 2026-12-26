package com.kbi.etl.domain.model;

import com.kbi.etl.domain.exception.InvalidSourceException;
import java.util.List;
import java.util.regex.Pattern;

/** What is captured from a database or a partner; a reviewed file of the repository (FR-007). */
public record Capture(SourceName source, SourceType type, List<CapturedData> data) {

  private static final Pattern TABLE = Pattern.compile("[A-Za-z_]\\w*\\.[A-Za-z_]\\w*");
  private static final Pattern COLUMN = Pattern.compile("[A-Za-z_]\\w*");
  private static final Pattern TOPIC = Pattern.compile("[A-Za-z0-9._-]{1,200}");

  /** Refuses what a connector could read as a pattern for more than one name. */
  public Capture {
    data = List.copyOf(data);
    if (data.isEmpty()) {
      throw new InvalidSourceException("A capture lists what it reads: " + source.value());
    }
    for (CapturedData item : data) {
      if (type == SourceType.POSTGRESQL || type == SourceType.MYSQL) {
        checkTable(item);
      } else if (!TOPIC.matcher(item.name()).matches() || !item.columns().isEmpty()) {
        throw new InvalidSourceException("A topic has a plain name and no columns: " + item.name());
      }
    }
  }

  private static void checkTable(CapturedData table) {
    if (!TABLE.matcher(table.name()).matches()) {
      throw new InvalidSourceException("A table is named as schema.table: " + table.name());
    }
    if (!table.columns().keySet().stream().allMatch(name -> COLUMN.matcher(name).matches())) {
      throw new InvalidSourceException("A column has a plain name: " + table.name());
    }
    if (table.captured().isEmpty() || !table.columns().keySet().containsAll(table.masked())) {
      throw new InvalidSourceException("The columns of a table are listed: " + table.name());
    }
  }

  /** The replication slot and publication of a PostgreSQL source. */
  public String slot() {
    return "etl_" + source.value().replace('-', '_');
  }
}
