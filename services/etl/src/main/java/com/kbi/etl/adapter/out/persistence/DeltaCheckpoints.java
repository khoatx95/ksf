package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.domain.exception.StepFailedException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** Writes and reads checkpoints: all actions of a table up to a version in one Parquet file. */
final class DeltaCheckpoints {

  private static final String MEMORY = "256MB";

  /** Readers of Delta tables expect these names and types. */
  private static final String COLUMNS =
      """
      {txn: 'STRUCT(appId VARCHAR, version BIGINT, lastUpdated BIGINT)',
       add: 'STRUCT(path VARCHAR, partitionValues MAP(VARCHAR, VARCHAR), size BIGINT,
         modificationTime BIGINT, dataChange BOOLEAN, stats VARCHAR)',
       remove: 'STRUCT(path VARCHAR, deletionTimestamp BIGINT, dataChange BOOLEAN)',
       metaData: 'STRUCT(id VARCHAR, format STRUCT(provider VARCHAR, options MAP(VARCHAR, VARCHAR)),
         schemaString VARCHAR, partitionColumns VARCHAR[], configuration MAP(VARCHAR, VARCHAR))',
       protocol: 'STRUCT(minReaderVersion INTEGER, minWriterVersion INTEGER)'}
      """;

  private final Path folder;

  DeltaCheckpoints(Path folder) {
    this.folder = folder;
  }

  byte[] write(List<String> actions) {
    try (WorkFolder work = new WorkFolder(folder);
        Connection database = DuckDb.open(MEMORY, work.path())) {
      Path lines = Files.write(work.path().resolve("actions.json"), actions);
      Path file = work.path().resolve("checkpoint.parquet");
      DuckDb.execute(
          database,
          "copy (select * from read_json("
              + DuckDb.literal(lines)
              + ", format = 'newline_delimited', maximum_object_size = 67108864, columns = "
              + COLUMNS
              + ")) to "
              + DuckDb.literal(file)
              + " (format parquet)");
      return Files.readAllBytes(file);
    } catch (SQLException | IOException e) {
      throw new StepFailedException("A checkpoint cannot be written", e);
    }
  }

  List<String> read(byte[] checkpoint) {
    try (WorkFolder work = new WorkFolder(folder);
        Connection database = DuckDb.open(MEMORY, work.path())) {
      Path file = Files.write(work.path().resolve("checkpoint.parquet"), checkpoint);
      return DuckDb.rows(
              database, "select to_json(c) from read_parquet(" + DuckDb.literal(file) + ") c")
          .stream()
          .map(List::getFirst)
          .toList();
    } catch (SQLException | IOException e) {
      throw new StepFailedException("A checkpoint cannot be read", e);
    }
  }
}
