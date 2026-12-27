package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.command.WarehouseEvent;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.port.out.Warehouse;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.GoldTable;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.jspecify.annotations.Nullable;

/** Loads the warehouse with plain SQL and COPY, as the role {@code etl_sink}. */
public final class PostgresWarehouse implements Warehouse {

  private static final String INSERT =
      "insert into raw.event (dataset_name, source_name, event_id, event_time, data)"
          + " values (?, ?, ?, ?, ?::jsonb) on conflict do nothing";
  private static final int SECONDS = 5;

  /** A null character in JSON, with the pairs of backslashes before it; jsonb cannot hold one. */
  private static final Pattern NUL = Pattern.compile("(?<!\\\\)((?:\\\\\\\\)*)\\\\u0000");

  private final DataSource database;
  private final GoldCopies copies;

  /** Connects with the data source and reads tables of the lake with the export. */
  public PostgresWarehouse(DataSource database, GoldExport export) {
    this.database = database;
    this.copies = new GoldCopies(export);
  }

  @Override
  public void store(List<WarehouseEvent> events) {
    try (Connection connection = database.getConnection();
        PreparedStatement insert = connection.prepareStatement(INSERT)) {
      connection.setAutoCommit(false);
      for (WarehouseEvent event : events) {
        insert.setString(1, event.dataset().value());
        insert.setString(2, event.source());
        insert.setString(3, event.eventId());
        insert.setTimestamp(4, Timestamp.from(event.time()));
        insert.setString(5, NUL.matcher(event.data()).replaceAll("$1\\\\ufffd"));
        insert.addBatch();
      }
      insert.executeBatch();
      connection.commit();
    } catch (SQLException e) {
      throw new WarehouseUnavailableException("The events cannot be stored", e);
    }
  }

  @Override
  public boolean load(GoldTable table, @Nullable TableSnapshot snapshot) {
    try (Connection connection = database.getConnection()) {
      connection.setAutoCommit(false);
      boolean isNew = copies.load(connection, table, snapshot);
      connection.commit();
      return isNew;
    } catch (SQLException e) {
      throw new StepFailedException(
          "The table " + table.name() + " cannot be loaded into the warehouse", e);
    }
  }

  @Override
  public long size() {
    return number("select pg_database_size(current_database())", 0);
  }

  @Override
  public int stopLongQueries(Duration allowed) {
    // Whoever is none of the service's own roles is a reader. An open transaction counts as well:
    // it can hold more than a workspace may, and nobody else sees how much.
    return (int)
        number(
            "select count(*) from (select case a.state when 'active' then pg_cancel_backend(a.pid)"
                + " else pg_terminate_backend(a.pid) end from pg_stat_activity a"
                + " join pg_roles r on r.rolname = a.usename"
                + " where a.datname = current_database() and a.state <> 'idle'"
                + " and a.usename not in ('etl_sink', 'etl_dbt') and not r.rolsuper"
                + " and a.xact_start < now() - make_interval(secs => ?)) stopped",
            allowed.toSeconds());
  }

  private long number(String sql, long parameter) {
    try (Connection connection = database.getConnection();
        PreparedStatement query = connection.prepareStatement(sql)) {
      query.setQueryTimeout(SECONDS);
      if (query.getParameterMetaData().getParameterCount() > 0) {
        query.setDouble(1, (double) parameter);
      }
      try (ResultSet row = query.executeQuery()) {
        row.next();
        return row.getLong(1);
      }
    } catch (SQLException e) {
      throw new WarehouseUnavailableException("The warehouse does not answer", e);
    }
  }
}
