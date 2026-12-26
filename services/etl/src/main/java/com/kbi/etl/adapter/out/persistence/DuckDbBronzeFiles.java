package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.result.BronzeRecord;
import com.kbi.etl.application.port.out.BronzeFiles;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.ColumnType;
import com.kbi.etl.domain.model.LakeColumn;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.duckdb.DuckDBAppender;
import org.duckdb.DuckDBConnection;
import org.jspecify.annotations.Nullable;

/** Writes received records as Parquet with an embedded DuckDB. */
public final class DuckDbBronzeFiles implements BronzeFiles {

  private static final List<LakeColumn> COLUMNS =
      List.of(
          new LakeColumn("origin", ColumnType.STRING),
          new LakeColumn("position", ColumnType.BIGINT),
          new LakeColumn("event_id", ColumnType.STRING),
          new LakeColumn("received_at", ColumnType.TIMESTAMP),
          new LakeColumn("operation", ColumnType.STRING),
          new LakeColumn("changed_at", ColumnType.TIMESTAMP),
          new LakeColumn("payload", ColumnType.STRING),
          new LakeColumn("document", ColumnType.STRING),
          new LakeColumn("violation", ColumnType.STRING));

  private final Path folder;
  private final String memory;

  /** Uses the folder while a file is written. */
  public DuckDbBronzeFiles(Path folder, String memory) {
    this.folder = folder;
    this.memory = memory;
  }

  @Override
  public List<LakeColumn> columns() {
    return COLUMNS;
  }

  @Override
  public byte[] write(List<BronzeRecord> records) {
    try (WorkFolder work = new WorkFolder(folder);
        Connection database = DuckDb.open(memory, work.path())) {
      DuckDb.execute(database, "create table bronze " + DuckDb.columns(COLUMNS));
      try (DuckDBAppender rows =
          database.unwrap(DuckDBConnection.class).createAppender("main", "bronze")) {
        for (BronzeRecord record : records) {
          append(rows, record);
        }
      }
      Path file = work.path().resolve("bronze.parquet");
      DuckDb.execute(
          database,
          "copy bronze to " + DuckDb.literal(file) + " (format parquet, compression zstd)");
      return Files.readAllBytes(file);
    } catch (SQLException | IOException e) {
      throw new StepFailedException("The records cannot be written as Parquet", e);
    }
  }

  private static void append(DuckDBAppender rows, BronzeRecord record) throws SQLException {
    rows.beginRow();
    rows.append(record.origin());
    rows.append(record.position());
    text(rows, record.eventId());
    time(rows, record.receivedAt());
    text(rows, record.operation());
    time(rows, record.changedAt());
    rows.append(record.payload());
    text(rows, record.document());
    text(rows, record.violation());
    rows.endRow();
  }

  private static void text(DuckDBAppender rows, @Nullable String value) throws SQLException {
    if (value == null) {
      rows.appendNull();
    } else {
      rows.append(value);
    }
  }

  private static void time(DuckDBAppender rows, @Nullable Instant value) throws SQLException {
    if (value == null) {
      rows.appendNull();
    } else {
      rows.append(value.atOffset(ZoneOffset.UTC));
    }
  }
}
