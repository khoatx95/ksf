package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.result.WorkspaceUse;
import com.kbi.etl.application.port.out.Workspaces;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Looks after the workspaces with functions of the warehouse, as the role {@code etl_sink}. */
public final class PostgresWorkspaces implements Workspaces {

  private final JdbcClient warehouse;

  /** Uses the connections of the role. */
  public PostgresWorkspaces(DataSource warehouse) {
    this.warehouse = JdbcClient.create(warehouse);
  }

  /** Gives each analyst a workspace and locks out all others, as the owner of the warehouse. */
  public static void open(DataSource owner, List<String> analysts) {
    JdbcClient.create(owner)
        .sql("select raw.open_workspaces(string_to_array(?, ' '))")
        .param(String.join(" ", analysts))
        .query()
        .listOfRows();
  }

  @Override
  public List<WorkspaceUse> measure() {
    return warehouse
        .sql("select analyst, byte_count, is_closed from raw.measure_workspaces()")
        .query(
            (row, number) -> new WorkspaceUse(row.getString(1), row.getLong(2), row.getBoolean(3)))
        .list();
  }

  @Override
  public void close(String analyst, boolean isClosed) {
    warehouse
        .sql("select raw.close_workspace(?, ?)")
        .params(analyst, isClosed)
        .query()
        .listOfRows();
  }

  @Override
  public long expire(Instant before, boolean isDeleting) {
    return warehouse
        .sql("select raw.expire_workspaces(?, ?)")
        .params(Timestamp.from(before), isDeleting)
        .query(Long.class)
        .single();
  }

  @Override
  public long erase(String identifier, boolean isDeleting) {
    return warehouse
        .sql("select raw.erase_from_workspaces(?, ?)")
        .params(identifier, isDeleting)
        .query(Long.class)
        .single();
  }
}
