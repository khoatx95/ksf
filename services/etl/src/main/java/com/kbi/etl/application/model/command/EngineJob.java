package com.kbi.etl.application.model.command;

import com.kbi.etl.domain.model.LakeColumn;
import java.util.List;

/**
 * SQL over files of the lake (PRD-021 FR-006).
 *
 * @param tables the files that the SQL reads, by table; each table also has the column {@code
 *     _file} with the key of the file
 * @param steps intermediate results, which later SQL can read by their names
 * @param lists small results that come back
 * @param output the rows to write
 * @param folder where new files go; it must not exist
 */
public record EngineJob(
    List<Table> tables, List<Query> steps, List<Query> lists, String output, String folder) {

  /** Copies the lists. */
  public EngineJob {
    tables = List.copyOf(tables);
    steps = List.copyOf(steps);
    lists = List.copyOf(lists);
  }

  /** Files that are read as one table; a column that a file lacks is null. */
  public record Table(String name, List<LakeColumn> columns, List<String> files) {

    /** Copies the lists. */
    public Table {
      columns = List.copyOf(columns);
      files = List.copyOf(files);
    }
  }

  /** SQL with a name for its result. */
  public record Query(String name, String sql) {}
}
