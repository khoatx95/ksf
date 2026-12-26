package com.kbi.etl.bootstrap.spark;

import com.kbi.etl.adapter.in.spark.JobHandler;
import com.kbi.etl.adapter.in.spark.SparkJobs;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Executors;
import org.apache.spark.sql.SparkSession;

/** Starts Spark inside this process and the port that takes its jobs. */
public final class SparkServer {

  private static final int PARALLEL_JOBS = 2;

  private SparkServer() {}

  /** Runs until the process is stopped. The settings come from ETL_SPARK_* variables. */
  public static void main(String[] args) throws IOException {
    SparkSession spark = session(System.getenv());
    HttpServer server =
        HttpServer.create(
            new InetSocketAddress(Integer.parseInt(setting(System.getenv(), "PORT"))), 0);
    server.createContext(
        "/jobs",
        new JobHandler(
            new SparkJobs(spark, "s3a://" + setting(System.getenv(), "LAKE_BUCKET") + "/"),
            setting(System.getenv(), "PASSWORD")));
    server.createContext(
        "/health",
        exchange -> {
          try (exchange) {
            exchange.sendResponseHeaders(spark.sparkContext().isStopped() ? 503 : 200, -1);
          }
        });
    // One more thread than jobs, so that the health check gets an answer during them.
    server.setExecutor(Executors.newFixedThreadPool(PARALLEL_JOBS + 1));
    server.start();
  }

  private static String setting(Map<String, String> settings, String name) {
    return Objects.requireNonNull(settings.get("ETL_SPARK_" + name), "ETL_SPARK_" + name);
  }

  private static SparkSession session(Map<String, String> settings) {
    return SparkSession.builder()
        .appName("etl-spark")
        // One container; a cluster needs only another master here.
        .master("local[*]")
        .config("spark.ui.enabled", false)
        .config("spark.driver.host", "127.0.0.1")
        .config("spark.driver.bindAddress", "127.0.0.1")
        .config("spark.local.dir", setting(settings, "WORK_DIRECTORY"))
        // Its library is in the image; the default would unpack itself to /tmp.
        .config("spark.io.compression.codec", "zstd")
        .config("spark.sql.warehouse.dir", setting(settings, "WORK_DIRECTORY") + "/warehouse")
        .config("spark.sql.session.timeZone", "UTC")
        .config("spark.sql.parquet.outputTimestampType", "TIMESTAMP_MICROS")
        .config("spark.sql.parquet.compression.codec", "zstd")
        // The parts of a shuffle; the default of 200 is for clusters.
        .config("spark.sql.shuffle.partitions", 16)
        .config("spark.hadoop.fs.s3a.endpoint", setting(settings, "LAKE_ENDPOINT"))
        .config("spark.hadoop.fs.s3a.endpoint.region", "us-east-1")
        .config("spark.hadoop.fs.s3a.path.style.access", true)
        .config("spark.hadoop.fs.s3a.connection.ssl.enabled", false)
        .config("spark.hadoop.fs.s3a.access.key", setting(settings, "LAKE_ACCESS_KEY"))
        .config("spark.hadoop.fs.s3a.secret.key", setting(settings, "LAKE_SECRET_KEY"))
        .config("spark.hadoop.fs.s3a.buffer.dir", setting(settings, "WORK_DIRECTORY"))
        .getOrCreate();
  }
}
