package com.kbi.etl.adapter.out.persistence;

import com.kbi.etl.application.model.command.EngineJob;
import com.kbi.etl.application.model.result.DataFile;
import com.kbi.etl.application.model.result.EngineResult;
import com.kbi.etl.application.port.out.LakeStore;
import com.kbi.etl.application.port.out.TransformEngine;
import com.kbi.etl.domain.exception.StepFailedException;
import com.kbi.etl.domain.model.ColumnType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Transforms datasets inside this process with DuckDB (PRD-021 FR-006). It copies the files that it
 * needs, so it is for datasets that fit on the disk of the container.
 */
public final class DuckDbEngine implements TransformEngine {

  /** Larger results are divided, so that a later change writes less anew. */
  private static final String FILE_SIZE = "64MB";

  private final LakeStore lake;
  private final Path folder;
  private final String memory;

  /** Works in the folder and holds at most this much in memory, such as 512MB. */
  public DuckDbEngine(LakeStore lake, Path folder, String memory) {
    this.lake = lake;
    this.folder = folder;
    this.memory = memory;
  }

  @Override
  public String name() {
    return "transform-worker";
  }

  @Override
  public String quoted(String column) {
    return "\"" + column + "\"";
  }

  @Override
  public String field(String document, String field) {
    return "json_extract_string(" + document + ", '$." + field + "')";
  }

  @Override
  public String type(ColumnType type) {
    return DuckDb.type(type);
  }

  @Override
  public String seconds(String time) {
    return "cast(floor(epoch(" + time + ")) as bigint)";
  }

  @Override
  public EngineResult run(EngineJob job) {
    try (WorkFolder work = new WorkFolder(folder);
        Connection database = DuckDb.open(memory, work.path())) {
      Path lakeCopy = Files.createDirectory(work.path().resolve("lake"));
      for (EngineJob.Table table : job.tables()) {
        read(database, lakeCopy, table);
      }
      for (EngineJob.Query step : job.steps()) {
        DuckDb.execute(database, "create temp table " + step.name() + " as " + step.sql());
      }
      Map<String, List<List<String>>> lists = new HashMap<>();
      for (EngineJob.Query list : job.lists()) {
        lists.put(list.name(), DuckDb.rows(database, list.sql()));
      }
      return new EngineResult(
          lists,
          job.output() == null ? List.of() : write(database, work.path().resolve("output"), job));
    } catch (SQLException | IOException e) {
      throw new StepFailedException("The transform failed in DuckDB", e);
    }
  }

  private void read(Connection database, Path lakeCopy, EngineJob.Table table)
      throws SQLException, IOException {
    String empty = table.name() + "_empty";
    // Gives the columns that no file has yet.
    DuckDb.execute(database, "create temp table " + empty + DuckDb.columns(table.columns()));
    StringBuilder view =
        new StringBuilder("create temp view ")
            .append(table.name())
            .append(" as select *, null::varchar as _file from ")
            .append(empty);
    if (!table.files().isEmpty()) {
      for (String key : table.files()) {
        Path copy = lakeCopy.resolve(key);
        Files.createDirectories(copy.getParent());
        Files.write(
            copy,
            lake.read(key)
                .orElseThrow(() -> new StepFailedException("The file " + key + " is gone", null)));
      }
      view.append(" union all by name select * exclude (filename), substr(filename, ")
          .append(lakeCopy.toString().length() + 2)
          .append(") as _file from read_parquet([")
          .append(
              table.files().stream()
                  .map(key -> DuckDb.literal(lakeCopy.resolve(key)))
                  .collect(Collectors.joining(", ")))
          .append("], union_by_name = true, filename = true, hive_partitioning = false)");
    }
    DuckDb.execute(database, view.toString());
  }

  private List<DataFile> write(Connection database, Path output, EngineJob job)
      throws SQLException, IOException {
    DuckDb.execute(
        database,
        "copy ("
            + job.output()
            + ") to "
            + DuckDb.literal(output)
            + " (format parquet, compression zstd, file_size_bytes '"
            + FILE_SIZE
            + "')");
    List<DataFile> files = new ArrayList<>();
    for (List<String> file :
        DuckDb.rows(
            database,
            "select file_name, num_rows from parquet_file_metadata("
                + DuckDb.literal(output.resolve("*.parquet"))
                + ") where num_rows > 0 order by file_name")) {
      Path path = Path.of(file.getFirst());
      byte[] content = Files.readAllBytes(path);
      String key = job.folder() + "/" + path.getFileName();
      lake.put(key, content);
      files.add(new DataFile(key, Map.of(), content.length, Long.parseLong(file.getLast())));
    }
    return files;
  }
}
