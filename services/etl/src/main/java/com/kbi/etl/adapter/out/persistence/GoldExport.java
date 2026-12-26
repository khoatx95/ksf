package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.TableSnapshot;
import com.kbi.etl.application.port.out.LakeStore;
import com.kbi.etl.domain.exception.StepFailedException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Reads the rows of a table of the lake as CSV, with {@code \N} for null. */
public final class GoldExport {

  private final LakeStore lake;
  private final Path folder;
  private final String memory;

  /** What takes the rows. */
  @FunctionalInterface
  interface Reader {

    void read(InputStream rows) throws SQLException, IOException;
  }

  /** Works in the folder and holds at most this much in memory, such as 512MB. */
  public GoldExport(LakeStore lake, Path folder, String memory) {
    this.lake = lake;
    this.folder = folder;
    this.memory = memory;
  }

  /** Gives all rows to the reader. */
  void read(TableSnapshot table, Reader reader) throws SQLException {
    if (table.files().isEmpty()) {
      return;
    }
    try (WorkFolder work = new WorkFolder(folder);
        Connection duckDb = DuckDb.open(memory, work.path())) {
      List<String> copies = new ArrayList<>();
      for (DataFile file : table.files()) {
        Path copy = work.path().resolve(copies.size() + ".parquet");
        Files.write(
            copy,
            lake.read(file.path())
                .orElseThrow(
                    () -> new StepFailedException("The file " + file.path() + " is gone", null)));
        copies.add(DuckDb.literal(copy));
      }
      Path rows = work.path().resolve("rows.csv");
      DuckDb.execute(duckDb, "create temp table empty" + DuckDb.columns(table.columns()));
      DuckDb.execute(
          duckDb,
          "copy (select * from empty union all by name select * from read_parquet(["
              + String.join(", ", copies)
              + "], union_by_name = true, hive_partitioning = false)) to "
              + DuckDb.literal(rows)
              + " (format csv, header false, nullstr '\\N')");
      try (InputStream in = Files.newInputStream(rows)) {
        reader.read(in);
      }
    } catch (IOException e) {
      throw new StepFailedException("The table " + table.table().name() + " cannot be read", e);
    }
  }
}
