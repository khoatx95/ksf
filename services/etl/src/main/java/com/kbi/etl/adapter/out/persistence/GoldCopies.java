package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.domain.model.ColumnType;
import com.kbi.etl.domain.model.GoldTable;
import com.kbi.etl.domain.model.LakeColumn;
import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.postgresql.PGConnection;

/** The copies of gold tables in the schema {@code raw} of the warehouse. */
final class GoldCopies {

  private final GoldExport export;

  GoldCopies(GoldExport export) {
    this.export = export;
  }

  /**
   * Replaces the copy within the caller's transaction, unless the version is there already.
   *
   * @param snapshot null while the lake has no such table
   */
  boolean load(Connection connection, GoldTable table, @Nullable TableSnapshot snapshot)
      throws SQLException {
    List<LakeColumn> columns = snapshot == null ? table.columns() : snapshot.columns();
    String types =
        columns.stream()
            .map(column -> "\"" + column.name() + "\" " + type(column.type()))
            .collect(Collectors.joining(", "));
    Loaded wanted = new Loaded(snapshot == null ? -1 : snapshot.version(), types);
    Optional<Loaded> loaded = loaded(connection, table.name());
    if (loaded.equals(Optional.of(wanted))) {
      return false;
    }
    String copy = "raw.gold_" + table.name().replace('-', '_');
    empty(connection, copy, types, loaded);
    if (snapshot != null) {
      export.read(snapshot, rows -> copy(connection, copy, rows));
    }
    note(connection, table.name(), wanted);
    return true;
  }

  private record Loaded(long version, String types) {}

  /** Makes the copy without rows, a new one when its columns are others now. */
  private static void empty(
      Connection connection, String copy, String types, Optional<Loaded> loaded)
      throws SQLException {
    if (loaded.map(Loaded::types).equals(Optional.of(types))) {
      execute(connection, "truncate table " + copy);
    } else {
      // Whatever reads it is made again by the next build.
      execute(connection, "drop table if exists " + copy + " cascade");
      execute(connection, "create table " + copy + " (" + types + ")");
    }
  }

  private static Optional<Loaded> loaded(Connection connection, String table) throws SQLException {
    try (PreparedStatement query =
        connection.prepareStatement(
            "select table_version, column_types from raw.lakehouse_table where table_name = ?")) {
      query.setString(1, table);
      try (ResultSet row = query.executeQuery()) {
        return row.next()
            ? Optional.of(new Loaded(row.getLong(1), row.getString(2)))
            : Optional.empty();
      }
    }
  }

  private static void note(Connection connection, String table, Loaded loaded) throws SQLException {
    try (PreparedStatement note =
        connection.prepareStatement(
            "insert into raw.lakehouse_table (table_name, table_version, column_types)"
                + " values (?, ?, ?) on conflict (table_name) do update set table_version ="
                + " excluded.table_version, column_types = excluded.column_types,"
                + " updated_at = now()")) {
      note.setString(1, table);
      note.setLong(2, loaded.version());
      note.setString(3, loaded.types());
      note.executeUpdate();
    }
  }

  private static void copy(Connection connection, String table, InputStream rows)
      throws SQLException, IOException {
    connection
        .unwrap(PGConnection.class)
        .getCopyAPI()
        .copyIn("copy " + table + " from stdin (format csv, null '\\N')", rows);
  }

  private static void execute(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }

  private static String type(ColumnType type) {
    return switch (type.name()) {
      case "STRING" -> "text";
      case "TIMESTAMP" -> "timestamptz";
      case "DOUBLE" -> "double precision";
      default -> type.name().toLowerCase(Locale.ROOT);
    };
  }
}
