package com.kbi.etl.adapter.in.spark;

import java.util.List;
import java.util.Map;

/**
 * One transform: SQL over Parquet files of the lake, whose result is written to new files.
 *
 * @param tables the files that the SQL can read, by table
 * @param steps intermediate results that later SQL can read by their names
 * @param lists small results that the answer holds
 * @param outputs what is written; nothing for a job that only asks
 */
record SparkJob(List<Table> tables, List<Query> steps, List<Query> lists, List<Output> outputs) {

  /** Files that are read as one table; a column that a file lacks is null. */
  record Table(String name, List<Column> columns, List<String> files) {}

  /** A column with a type of Spark. */
  record Column(String name, String type) {}

  /** SQL with a name for its result. */
  record Query(String name, String sql) {}

  /**
   * Where the result goes.
   *
   * @param folder a folder of the lake that does not exist yet
   */
  record Output(String sql, String folder) {}

  /** What the job did: the lists, each as rows of text, and the new files. */
  record Result(Map<String, List<List<String>>> lists, List<NewFile> files) {}

  /** A file with its key in the lake. */
  record NewFile(String path, long bytes, long records) {}
}
