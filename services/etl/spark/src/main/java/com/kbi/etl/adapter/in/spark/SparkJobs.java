package com.kbi.etl.adapter.in.spark;

import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.toMap;
import static org.apache.spark.sql.functions.count;
import static org.apache.spark.sql.functions.input_file_name;
import static org.apache.spark.sql.functions.lit;
import static org.apache.spark.sql.functions.substring;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.apache.hadoop.fs.FileStatus;
import org.apache.hadoop.fs.FileSystem;
import org.apache.hadoop.fs.Path;
import org.apache.spark.sql.Column;
import org.apache.spark.sql.Dataset;
import org.apache.spark.sql.Row;
import org.apache.spark.sql.SparkSession;
import org.apache.spark.sql.types.StructType;

/** Runs jobs in a session of their own, so that the names of one do not meet those of another. */
public final class SparkJobs {

  /** The key of the file that a row was read from. */
  private static final String FILE = "_file";

  private final SparkSession spark;
  private final String root;

  /** Reads and writes below the root, such as {@code s3a://bucket/}. */
  public SparkJobs(SparkSession spark, String root) {
    this.spark = spark;
    this.root = root;
  }

  /** Runs the job; its files exist when this returns. */
  SparkJob.Result run(SparkJob job) throws IOException {
    SparkSession session = spark.newSession();
    List<Dataset<Row>> kept = new ArrayList<>();
    try {
      job.tables().forEach(table -> read(session, table).createOrReplaceTempView(table.name()));
      for (SparkJob.Query step : job.steps()) {
        Dataset<Row> result = session.sql(step.sql()).persist();
        kept.add(result);
        result.createOrReplaceTempView(step.name());
      }
      Map<String, List<List<String>>> lists = new HashMap<>();
      job.lists().forEach(list -> lists.put(list.name(), rows(session.sql(list.sql()))));
      List<SparkJob.NewFile> written = new ArrayList<>();
      for (SparkJob.Output output : job.outputs()) {
        written.addAll(write(session, output));
      }
      return new SparkJob.Result(lists, written);
    } finally {
      kept.forEach(Dataset::unpersist);
    }
  }

  private Dataset<Row> read(SparkSession session, SparkJob.Table table) {
    StructType schema =
        StructType.fromDDL(
            table.columns().stream()
                .map(column -> "`" + column.name() + "` " + column.type())
                .collect(joining(", ")));
    Dataset<Row> rows =
        table.files().isEmpty()
            ? session.createDataFrame(List.<Row>of(), schema)
            : session
                .read()
                .schema(schema)
                .parquet(table.files().stream().map(root::concat).toArray(String[]::new));
    return rows.withColumn(FILE, key());
  }

  private Column key() {
    return substring(input_file_name(), root.length() + 1, Integer.MAX_VALUE);
  }

  private static List<List<String>> rows(Dataset<Row> result) {
    return result.collectAsList().stream()
        .map(row ->
            IntStream.range(0, row.size()).mapToObj(i -> String.valueOf(row.get(i))).toList())
        .toList();
  }

  private List<SparkJob.NewFile> write(SparkSession session, SparkJob.Output output)
      throws IOException {
    String folder = root + output.folder();
    session
        .sql(output.sql())
        .coalesce(session.sparkContext().defaultParallelism())
        .write()
        .parquet(folder);
    // Counted in what was written, not in what was meant to be.
    Map<String, Long> records =
        rows(session.read().parquet(folder).groupBy(key()).agg(count(lit(1)))).stream()
            .collect(toMap(List::getFirst, row -> Long.valueOf(row.getLast())));
    FileSystem files =
        FileSystem.get(URI.create(root), session.sparkContext().hadoopConfiguration());
    List<SparkJob.NewFile> written = new ArrayList<>();
    for (FileStatus file : files.listStatus(new Path(folder))) {
      String key = output.folder() + "/" + file.getPath().getName();
      Long count = records.get(key);
      // A part without rows is no loss.
      if (count != null) {
        written.add(new SparkJob.NewFile(key, file.getLen(), count));
      }
    }
    return written;
  }
}
