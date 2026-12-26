package com.kbi.etl.support;

import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.test.context.DynamicPropertyRegistry;

/**
 * The process of the container that runs Spark, from the build in {@code spark}. A process here
 * takes less time than an image; the deployed tests use the image.
 */
public final class SparkContainer {

  private static final String PASSWORD = UUID.randomUUID().toString();

  private static @Nullable SparkContainer shared;

  private final int port = KafkaBroker.freePort();

  private SparkContainer() throws IOException {
    Path jar = Path.of("spark", "target", "libs", "etl-spark-0.1.0.jar").toAbsolutePath();
    if (!Files.exists(jar)) {
      throw new IllegalStateException("Build it first: cd spark && ../mvnw package");
    }
    Path work = Files.createTempDirectory("spark");
    ProcessBuilder command =
        new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx768m",
                "-jar",
                jar.toString())
            .redirectErrorStream(true)
            .redirectOutput(Path.of("target", "spark.log").toFile());
    command.environment().putAll(Lake.shared().sparkSettings());
    command
        .environment()
        .putAll(
            Map.of(
                "ETL_SPARK_PORT",
                Integer.toString(port),
                "ETL_SPARK_PASSWORD",
                PASSWORD,
                "ETL_SPARK_WORK_DIRECTORY",
                work.toString()));
    Process process = command.start();
    Runtime.getRuntime().addShutdownHook(new Thread(process::destroyForcibly));
    await().atMost(Duration.ofSeconds(90)).until(() -> status("GET", "/health", null) == 200);
  }

  /** The process shared by the tests of one JVM; started on first use. */
  public static synchronized SparkContainer shared() {
    if (shared == null) {
      try {
        shared = new SparkContainer();
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
    return shared;
  }

  /** Points the application at it. */
  public void register(DynamicPropertyRegistry registry) {
    registry.add("etl.lakehouse.spark.url", () -> "http://localhost:" + port);
    registry.add("etl.lakehouse.spark.password", () -> PASSWORD);
  }

  /** The status of its answer; 0 when it does not listen. */
  public int status(String method, String path, @Nullable String password)
      throws InterruptedException {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .method(method, HttpRequest.BodyPublishers.ofString("{}"));
    if (password != null) {
      request.header("Authorization", "Bearer " + password);
    }
    try (HttpClient client = HttpClient.newHttpClient()) {
      return client.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    } catch (IOException e) {
      return 0;
    }
  }
}
