package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.domain.model.ColumnType;
import com.kbi.etl.domain.model.LakeColumn;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** Opens databases in memory that are gone once they are closed. */
final class DuckDb {

  private DuckDb() {}

  /**
   * A database of its own, which loads nothing from the network.
   *
   * @param memory how much it may hold before it writes to the folder, such as 512MB
   */
  static Connection open(String memory, @Nullable Path overflow) throws SQLException {
    Properties settings = new Properties();
    settings.setProperty("autoinstall_known_extensions", "false");
    settings.setProperty("autoload_known_extensions", "false");
    settings.setProperty("memory_limit", memory);
    if (overflow != null) {
      settings.setProperty("temp_directory", overflow.toString());
    }
    Connection connection = DriverManager.getConnection("jdbc:duckdb:", settings);
    execute(connection, "set TimeZone = 'UTC'");
    return connection;
  }

  static void execute(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }

  /** The rows as text. */
  static List<List<String>> rows(Connection connection, String sql) throws SQLException {
    List<List<String>> rows = new ArrayList<>();
    try (Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery(sql)) {
      int columns = result.getMetaData().getColumnCount();
      while (result.next()) {
        List<String> row = new ArrayList<>();
        for (int i = 1; i <= columns; i++) {
          row.add(String.valueOf(result.getString(i)));
        }
        rows.add(row);
      }
    }
    return rows;
  }

  /** The text as a literal. */
  static String literal(Object text) {
    return "'" + text.toString().replace("'", "''") + "'";
  }

  /** The type as DuckDB names it; its TIMESTAMP is one without a time zone. */
  static String type(ColumnType type) {
    return switch (type.name()) {
      case "TIMESTAMP" -> "TIMESTAMPTZ";
      case "STRING" -> "VARCHAR";
      default -> type.name();
    };
  }

  /** The columns with their types, as a table is created with them. */
  static String columns(List<LakeColumn> columns) {
    return columns.stream()
        .map(column -> "\"" + column.name() + "\" " + type(column.type()))
        .collect(Collectors.joining(", ", "(", ")"));
  }
}
