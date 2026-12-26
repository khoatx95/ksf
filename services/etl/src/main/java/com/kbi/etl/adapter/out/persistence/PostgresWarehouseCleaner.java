package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.port.out.WarehouseCleaner;
import com.kbi.etl.domain.model.DatasetName;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import javax.sql.DataSource;

/** Deletes from the schema {@code raw} of the warehouse, as the role {@code etl_sink}. */
public final class PostgresWarehouseCleaner implements WarehouseCleaner {

  /** So many rows are deleted at a time, so that loads need not wait for long. */
  private static final int BATCH = 50_000;

  private static final Rows OLD =
      new Rows(
          "select count(*) from raw.event where event_time < ?",
          "delete from raw.event where ctid = any(array("
              + "select ctid from raw.event where event_time < ? limit 50000))");

  private static final Rows OF_DATASET =
      new Rows(
          "select count(*) from raw.event where dataset_name = ?",
          "delete from raw.event where ctid = any(array("
              + "select ctid from raw.event where dataset_name = ? limit 50000))");

  // A change of a row has the columns one level deeper.
  private static final Rows OF_PERSON =
      new Rows(
          "select count(*) from raw.event where dataset_name = ?"
              + " and coalesce(data ->> ?, data -> 'row' ->> ?) = ?",
          "delete from raw.event where ctid = any(array("
              + "select ctid from raw.event where dataset_name = ?"
              + " and coalesce(data ->> ?, data -> 'row' ->> ?) = ? limit 50000))");

  /** The statements that count and delete the same rows. */
  private record Rows(String count, String delete) {}

  private final DataSource database;

  /** Connects with the data source. */
  public PostgresWarehouseCleaner(DataSource database) {
    this.database = database;
  }

  @Override
  public long expire(Instant before, boolean isDeleting) {
    return clean(OLD, isDeleting, Timestamp.from(before));
  }

  @Override
  public long remove(DatasetName dataset, boolean isDeleting) {
    return clean(OF_DATASET, isDeleting, dataset.value());
  }

  @Override
  public long erase(DatasetName dataset, String column, String value, boolean isDeleting) {
    return clean(OF_PERSON, isDeleting, dataset.value(), column, column, value);
  }

  private long clean(Rows rows, boolean isDeleting, Object... parameters) {
    String sql = isDeleting ? rows.delete() : rows.count();
    try (Connection connection = database.getConnection();
        PreparedStatement statement = connection.prepareStatement(sql)) {
      for (int i = 0; i < parameters.length; i++) {
        statement.setObject(i + 1, parameters[i]);
      }
      return isDeleting ? deleted(statement) : counted(statement);
    } catch (SQLException e) {
      throw new WarehouseUnavailableException("Nothing can be deleted from the warehouse", e);
    }
  }

  private static long deleted(PreparedStatement statement) throws SQLException {
    long all = 0;
    int batch;
    do {
      batch = statement.executeUpdate();
      all += batch;
    } while (batch == BATCH);
    return all;
  }

  private static long counted(PreparedStatement statement) throws SQLException {
    try (ResultSet row = statement.executeQuery()) {
      row.next();
      return row.getLong(1);
    }
  }
}
